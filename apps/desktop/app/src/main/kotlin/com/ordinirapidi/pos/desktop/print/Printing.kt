// Espejo de apps/android/.../print/ComandaPrinter.kt + EscPos.kt -- misma lógica de armado de
// texto y agrupado por tickera, pero con una sola forma de conexión directa real acá: IP/Red
// (socket crudo al puerto 9100, el estándar de facto de las tickeras térmicas ESC/POS con
// Ethernet o WiFi) en vez de las tres que tiene Android (IP, Bluetooth, USB).
//
// Por qué: BluetoothAdapter y el permiso USB son APIs de Android, no existen en un JVM de
// escritorio puro. En cambio, printNetworkRaw() de Android YA usa java.net.Socket -- ninguna
// API de Android -- así que ESE camino se porta tal cual, sin cambios de lógica. Una tickera
// configurada con connType "bluetooth" o "usb" en Config → Impresoras simplemente no imprime
// sola desde esta PC todavía (el pedido/la cuenta igual quedan guardados en Firestore, como en
// Android cuando falla cualquier impresión); una configurada con connType "ip" sí imprime
// igual que en Android/el celular.
package com.ordinirapidi.pos.desktop.print

import com.ordinirapidi.pos.desktop.data.MenuItem
import com.ordinirapidi.pos.desktop.data.OrderLine
import com.ordinirapidi.pos.desktop.data.Printer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Copia exacta de EscPos.kt de Android -- solo usa java.nio.charset.Charset, 100% portable. */
object EscPos {
    private val INIT = byteArrayOf(0x1B, 0x40)
    private val CANCEL_KANJI = byteArrayOf(0x1C, 0x2E)
    private val SELECT_CODEPAGE = byteArrayOf(0x1B, 0x74, 16)
    private val ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)
    private val CUT = byteArrayOf(0x1D, 0x56, 0x42, 0x00)

    private val charset: Charset = try {
        Charset.forName("windows-1252")
    } catch (e: Exception) {
        Charsets.ISO_8859_1
    }

    fun build(text: String, cut: Boolean): ByteArray {
        val body = (text.replace(' ', ' ').trimEnd('\n') + "\n\n\n").toByteArray(charset)
        var out = INIT + CANCEL_KANJI + ALIGN_LEFT + SELECT_CODEPAGE + body
        if (cut) out += CUT
        return out
    }
}

data class ComandaItem(val qty: Long, val name: String, val station: String, val note: String)
data class ComandaGroup(val groupName: String?, val printer: Printer?, val items: List<ComandaItem>)

private fun isBebidaStation(station: String?): Boolean = station?.trim()?.lowercase() == "bebidas"

private fun comandaStationLabel(items: List<ComandaItem>): String? {
    val hasBebida = items.any { isBebidaStation(it.station) }
    val hasOtro = items.any { !isBebidaStation(it.station) }
    return when {
        hasBebida && !hasOtro -> "Bar"
        hasOtro && !hasBebida -> "Cocina"
        else -> null
    }
}

private fun mergeComandaItems(flat: List<ComandaItem>): List<ComandaItem> {
    data class Group(var qty: Long = 0, val combos: MutableList<String> = mutableListOf(), var description: String = "")
    val byKey = linkedMapOf<Pair<String, String>, Group>()
    val comboNotePrefix = "Parte del combo: "
    flat.forEach { item ->
        val g = byKey.getOrPut(item.name to item.station) { Group() }
        g.qty += item.qty
        if (item.note.startsWith(comboNotePrefix)) {
            val comboName = item.note.removePrefix(comboNotePrefix)
            if (comboName !in g.combos) g.combos.add(comboName)
        } else if (item.note.isNotBlank() && g.description.isEmpty()) {
            g.description = item.note
        }
    }
    return byKey.entries.map { (key, g) ->
        val (name, station) = key
        var note = g.description
        if (g.combos.isNotEmpty()) {
            val comboPhrase = if (g.combos.size > 1) {
                "parte de los combos: ${g.combos.joinToString(", ")}"
            } else {
                "parte del combo: ${g.combos.first()}"
            }
            note = if (note.isNotEmpty()) "$note + $comboPhrase" else comboPhrase.replaceFirstChar { it.uppercase() }
        }
        ComandaItem(qty = g.qty, name = name, station = station, note = note)
    }
}

/** Igual que groupOrderForPrinters() en Android: reparte los ítems (combos explotados en sus
 * componentes) entre la tickera de Bar y la de Cocina según la estación de cada uno. */
fun groupOrderForPrinters(
    lines: List<OrderLine>,
    menuByName: Map<String, MenuItem>,
    printers: List<Printer>
): List<ComandaGroup> {
    val flat = mutableListOf<ComandaItem>()
    lines.forEach { line ->
        val menuItem = menuByName[line.name]
        if (menuItem != null && menuItem.isCombo && menuItem.comboItems.isNotEmpty()) {
            menuItem.comboItems.forEach { ci ->
                flat.add(
                    ComandaItem(
                        qty = line.qty * (if (ci.qty > 0) ci.qty else 1),
                        name = ci.name,
                        station = ci.station.ifEmpty { "Parrilla" },
                        note = "Parte del combo: ${line.name}"
                    )
                )
            }
        } else {
            flat.add(
                ComandaItem(
                    qty = line.qty,
                    name = line.name,
                    station = menuItem?.station?.ifEmpty { "Parrilla" } ?: "Parrilla",
                    note = line.description
                )
            )
        }
    }
    val merged = mergeComandaItems(flat)

    val comandaPrinters = printers.filter { it.type == "comanda" }
    if (comandaPrinters.isEmpty()) {
        return listOf(ComandaGroup(null, null, merged))
    }

    val barPrinters = comandaPrinters.filter { p -> p.stations.any { isBebidaStation(it) } }
    val cocinaPrinters = comandaPrinters.filter { p -> p.stations.none { isBebidaStation(it) } }
    val itemsByPrinterId = linkedMapOf<String, MutableList<ComandaItem>>()
    val sinAsignar = mutableListOf<ComandaItem>()

    merged.forEach { item ->
        val target = if (isBebidaStation(item.station)) {
            barPrinters.firstOrNull() ?: cocinaPrinters.firstOrNull()
        } else {
            cocinaPrinters.firstOrNull()
        }
        if (target != null) {
            itemsByPrinterId.getOrPut(target.id) { mutableListOf() }.add(item)
        } else {
            sinAsignar.add(item)
        }
    }

    val printerById = comandaPrinters.associateBy { it.id }
    val groups = itemsByPrinterId.entries
        .filter { it.value.isNotEmpty() }
        .map { (id, items) -> ComandaGroup(printerById[id]?.name, printerById[id], items) }
        .toMutableList()
    if (sinAsignar.isNotEmpty()) groups.add(ComandaGroup("Sin impresora asignada", null, sinAsignar))
    return groups
}

fun buildComandaText(tableLabel: String, items: List<ComandaItem>): String {
    val timeStr = SimpleDateFormat("hh:mm a", Locale("es", "VE")).format(Date())
    val label = comandaStationLabel(items)
    val header = "*COMANDA${if (label != null) " " + label.uppercase() else ""}*\n$tableLabel — $timeStr\n\n"
    val body = items.joinToString("\n") { it ->
        var row = "${it.qty}x ${it.name}"
        if (it.note.isNotBlank()) row += "\n   (${it.note})"
        row
    }
    return header + body
}

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
private fun formatBsLocal(n: Double) = String.format(Locale("es", "VE"), "%,.2f", n)

/** Igual que buildCuentaText() en Android: ticket NO fiscal con lo pedido y el monto a pagar,
 * para que el mesero se lo entregue al cliente antes de ir a Caja a cobrar. */
fun buildCuentaText(
    restaurantName: String,
    tableLabel: String,
    dateStr: String,
    items: List<OrderLine>,
    subtotal: Double,
    tax: Double,
    total: Double,
    bcvRate: Double?
): String {
    val sb = StringBuilder()
    sb.append("$restaurantName\n")
    sb.append("--------------------------------\n")
    sb.append("CUENTA — $tableLabel\n$dateStr\n")
    sb.append("--------------------------------\n")
    sb.append(items.joinToString("\n") { "${it.qty}x ${it.name} ${money(it.qty * it.price)}" })
    sb.append("\n--------------------------------\n")
    if (bcvRate != null && bcvRate > 0) {
        sb.append("Subtotal: Bs ${formatBsLocal(subtotal * bcvRate)}\n")
        sb.append("IVA (16%): Bs ${formatBsLocal(tax * bcvRate)}\n")
        sb.append("TOTAL A PAGAR: Bs ${formatBsLocal(total * bcvRate)}\n")
        sb.append("TOTAL US$: ${money(total)}\n")
    } else {
        sb.append("Subtotal: ${money(subtotal)}\n")
        sb.append("IVA (16%): ${money(tax)}\n")
        sb.append("TOTAL A PAGAR: ${money(total)}\n")
    }
    sb.append("\nEsto no es una factura. Presenta este ticket en caja para pagar.")
    return sb.toString()
}

private suspend fun printNetworkRaw(ip: String, port: Int, text: String): Boolean =
    withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), 5000)
                val out = socket.getOutputStream()
                out.write(EscPos.build(text, true))
                out.flush()
            }
            true
        } catch (e: Exception) {
            false
        }
    }

/** Desktop v1: solo "ip" imprime de verdad acá (ver nota arriba de archivo). "bluetooth"/"usb"
 * devuelven false siempre -- el pedido ya quedó guardado en Firestore de todas formas. */
suspend fun tryAutoPrintComanda(printer: Printer?, text: String): Boolean {
    if (printer == null) return false
    return when (printer.connType) {
        "ip" -> printer.ip?.let { ip -> printNetworkRaw(ip, (printer.port ?: 9100L).toInt(), text) } ?: false
        else -> false
    }
}

suspend fun tryAutoPrintFactura(printer: Printer?, text: String): Boolean {
    if (printer == null) return false
    return when (printer.connType) {
        "ip" -> printer.ip?.let { ip -> printNetworkRaw(ip, (printer.port ?: 9100L).toInt(), text) } ?: false
        else -> false
    }
}
