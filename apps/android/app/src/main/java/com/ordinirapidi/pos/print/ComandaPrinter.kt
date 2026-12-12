package com.ordinirapidi.pos.print

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.ordinirapidi.pos.data.DeliveryInfo
import com.ordinirapidi.pos.data.MenuItem
import com.ordinirapidi.pos.data.OrderLine
import com.ordinirapidi.pos.data.Printer
import com.ordinirapidi.pos.data.deliveryDisplayRows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

/** Un ítem ya "aplanado" (combos explotados en sus componentes), igual que el array `flat`
 * de groupOrderForPrinters() en docs/index.html. */
data class ComandaItem(val qty: Long, val name: String, val station: String, val note: String)

/** Un grupo de ítems que le corresponde a una tickera (groupName/printer null = sin ninguna
 * tickera de tipo "comanda" registrada todavía — la comanda igual queda en kitchenTickets). */
data class ComandaGroup(val groupName: String?, val printer: Printer?, val items: List<ComandaItem>)

/** El campo "station" de cada producto es texto libre que escribe el admin, así que para
 * decidir qué va al Bar se compara sin distinguir mayúsculas/minúsculas ni espacios de más —
 * igual que isBebidaStation() en docs/index.html. */
private fun isBebidaStation(station: String?): Boolean = station?.trim()?.lowercase() == "bebidas"

/** "Bar" si todos los ítems de la comanda son de la estación Bebidas, "Cocina" si ninguno lo
 * es, o null (encabezado genérico "COMANDA") si la tickera recibe de ambos tipos mezclados —
 * igual que comandaStationLabel() en docs/index.html. */
private fun comandaStationLabel(items: List<ComandaItem>): String? {
    val hasBebida = items.any { isBebidaStation(it.station) }
    val hasOtro = items.any { !isBebidaStation(it.station) }
    return when {
        hasBebida && !hasOtro -> "Bar"
        hasOtro && !hasBebida -> "Cocina"
        else -> null
    }
}

/** Igual que mergeComandaItems() en docs/index.html: junta en UNA sola fila (sumando la
 * cantidad) el mismo producto que aparece varias veces en "flat" — ej. una gaseosa pedida
 * suelta Y la misma gaseosa que trae el Combo 1 Y la que trae el Combo 2 son, antes de esto,
 * TRES filas idénticas de "1x Refrescos de Lata" en la comanda impresa, una por cada combo
 * del que viene — pedido del usuario: que no se repita así. Solo junta por nombre+estación
 * (una bebida de Cocina nunca se junta con una de Bar). La nota se combina: la descripción
 * propia del producto (si la hay, igual para cualquier pedido suelto de ese nombre) más,
 * si corresponde, "parte del combo: X" nombrando TODOS los combos que lo traen, en vez de
 * repetir una fila por cada uno. */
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

/**
 * Reparte los ítems de un pedido (combos incluidos, cada componente por separado, ya
 * combinados por mergeComandaItems) entre la tickera de Bar y la de Cocina — misma regla fija
 * que groupOrderForPrinters() en docs/index.html: solo las bebidas (station == "Bebidas") van
 * a una impresora cuyo `stations` incluya "Bebidas"; todo lo demás va a una impresora de tipo
 * "comanda" que NO tenga "Bebidas" en sus stations. Sin ninguna impresora de tipo "comanda"
 * registrada, todo queda en un solo grupo sin impresora (no se intenta imprimir, pero la
 * comanda ya se guardó en kitchenTickets para los tableros de Cocina/Bar).
 */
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

/** Igual que buildComandaText() en docs/index.html: el encabezado dice "COMANDA BAR" cuando
 * todos los ítems de este grupo son bebidas, "COMANDA COCINA" cuando ninguno lo es, y
 * "COMANDA" genérico cuando la tickera recibe de ambos tipos mezclados (una sola impresora
 * configurada, sin ninguna marcada como Bar). */
fun buildComandaText(tableLabel: String, items: List<ComandaItem>): String {
    // Igual que toLocaleTimeString("es-VE", {hour:"2-digit", minute:"2-digit"}) en la web:
    // 12 horas con a. m./p. m., no 24 horas.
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

/**
 * Intenta imprimir directo por Red o Bluetooth, desde Kotlin puro (sin WebView): es el
 * equivalente nativo de tryAutoPrint() en docs/index.html, que ahí llama a
 * window.AndroidPrinter (ver PrinterBridge.kt) porque esa página corre dentro de un WebView.
 * Como la app nativa (Compose) no envuelve la web en un WebView, esta función hace la misma
 * conexión por socket/Bluetooth directamente, sin ese intermediario.
 *
 * Devuelve true si se mandó a imprimir sin error; false si la impresora no tiene conexión
 * directa configurada o si falló (incluido que el usuario rechace el permiso USB). En
 * cualquier caso el pedido ya quedó guardado en kitchenTickets: un fallo de impresión nunca
 * bloquea el envío del pedido, solo no sale el papel.
 *
 * USB (ver UsbPrinterBridge.kt): la PRIMERA vez que se imprime contra una tickera USB,
 * Android muestra el diálogo de permiso de sistema (una vez aceptado, lo recuerda mientras
 * el cable siga conectado) — por eso esta llamada puede demorar un poco más que IP/Bluetooth
 * la primera vez.
 */
suspend fun tryAutoPrintComanda(context: Context, printer: Printer?, text: String): Boolean {
    if (printer == null) return false
    return when (printer.connType) {
        "ip" -> printer.ip?.let { ip -> printNetworkRaw(ip, (printer.port ?: 9100L).toInt(), text) } ?: false
        "bluetooth" -> printer.mac?.let { mac -> printBluetoothRaw(context, mac, text) } ?: false
        "usb" -> UsbPrinterBridge.printUsbRaw(context, text)
        else -> false
    }
}

/**
 * Igual que tryAutoPrintComanda, pero para una impresora de tipo "factura" (ver
 * tryAutoPrint(facturaPrinterDoc, txt) en docs/index.html, llamado desde openFacturaModal()
 * justo después de cobrar). Misma conexión por socket/Bluetooth/USB.
 */
suspend fun tryAutoPrintFactura(context: Context, printer: Printer?, text: String): Boolean {
    if (printer == null) return false
    return when (printer.connType) {
        "ip" -> printer.ip?.let { ip -> printNetworkRaw(ip, (printer.port ?: 9100L).toInt(), text) } ?: false
        "bluetooth" -> printer.mac?.let { mac -> printBluetoothRaw(context, mac, text) } ?: false
        "usb" -> UsbPrinterBridge.printUsbRaw(context, text)
        else -> false
    }
}

/**
 * Igual que tryAutoPrintComanda/tryAutoPrintFactura, pero para el Corte Z de Reportes (ver
 * "🖨️ Imprimir reporte" en ReportesScreen, ConfigScreen.kt) — mismo tryAutoPrint(printerDoc,
 * text) de docs/index.html, llamado ahí desde el botón "🖨️ Imprimir reporte" del modal de
 * Reportes. Usa, igual que ya hace Factura en esta misma app nativa (ver "printers.firstOrNull
 * { it.type == "factura" }" en CajaScreen.kt), la primera tickera de tipo "factura" registrada
 * — la web deja elegir entre varias si hay 2+, pero la app nativa nunca lo hizo tampoco para
 * Factura, así que Reportes sigue esa misma convención ya existente en vez de introducir una
 * selección de impresora nueva solo para esta pantalla.
 */
suspend fun tryAutoPrintReporte(context: Context, printer: Printer?, text: String): Boolean {
    if (printer == null) return false
    return when (printer.connType) {
        "ip" -> printer.ip?.let { ip -> printNetworkRaw(ip, (printer.port ?: 9100L).toInt(), text) } ?: false
        "bluetooth" -> printer.mac?.let { mac -> printBluetoothRaw(context, mac, text) } ?: false
        "usb" -> UsbPrinterBridge.printUsbRaw(context, text)
        else -> false
    }
}

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
private fun formatBsLocal(n: Double) = String.format(Locale("es", "VE"), "%,.2f", n)

/**
 * Igual que la parte de texto plano armada en openFacturaModal() en docs/index.html (las
 * líneas que arman `txt`, justo debajo de donde se llena el HTML del comprobante) — mismo
 * contenido, mismo orden, para que lo que sale por la tickera de factura sea igual en web y
 * en nativo. `splitBreakdown` es la lista "· método: monto" cuando se cobró con Pago mixto
 * (vacía si se cobró con un solo método) — ver SplitPaymentEditor/splitPaymentsPayload más
 * arriba en este módulo.
 */
fun buildFacturaText(
    restaurantName: String,
    rif: String,
    address: String,
    phone: String,
    invoiceNo: String,
    tableLabel: String,
    dateStr: String,
    cashier: String,
    items: List<OrderLine>,
    subtotal: Double,
    tax: Double,
    total: Double,
    bcvRate: Double?,
    method: String,
    splitBreakdown: List<Pair<String, String>>,
    delivery: DeliveryInfo? = null
): String {
    val sb = StringBuilder()
    sb.append("$restaurantName\n")
    if (rif.isNotBlank()) sb.append("RIF: $rif\n")
    if (address.isNotBlank()) sb.append("$address\n")
    if (phone.isNotBlank()) sb.append("Tel: $phone\n")
    sb.append("--------------------------------\n")
    sb.append("Documento: $invoiceNo\n$tableLabel — $dateStr\nAtendido: ${cashier.ifBlank { "-" }}\n")
    // Igual que el bloque "if (inv.delivery)" en buildReportTextVersion/openFacturaModal de
    // la web: los campos de Delivery que el cajero llenó, antes de pasar al detalle de ítems.
    delivery?.let { d -> deliveryDisplayRows(d).forEach { (label, value) -> sb.append("$label: $value\n") } }
    sb.append("--------------------------------\n")
    sb.append(items.joinToString("\n") { "${it.qty}x ${it.name} ${money(it.qty * it.price)}" })
    sb.append("\n--------------------------------\n")
    if (bcvRate != null && bcvRate > 0) {
        sb.append("Subtotal: Bs ${formatBsLocal(subtotal * bcvRate)}\n")
        sb.append("IVA (16%): Bs ${formatBsLocal(tax * bcvRate)}\n")
        sb.append("TOTAL: Bs ${formatBsLocal(total * bcvRate)}\n")
        sb.append("TOTAL US$: ${money(total)}\n")
    } else {
        sb.append("Subtotal: ${money(subtotal)}\n")
        sb.append("IVA (16%): ${money(tax)}\n")
        sb.append("TOTAL US$: ${money(total)}\n")
    }
    // Si hay desglose (pago mixto), no se repite el resumen "Pago móvil + Dólar efectivo"
    // justo arriba de esas mismas dos formas de pago en el desglose — el desglose ya las
    // nombra, con su monto, así que alcanza con un encabezado sin repetir los nombres.
    if (splitBreakdown.isEmpty()) {
        sb.append("Forma de pago: $method\n")
    } else {
        sb.append("Forma de pago:\n")
        splitBreakdown.forEach { (label, amt) -> sb.append("  · $label: $amt\n") }
    }
    sb.append("\n¡Gracias por su visita!")
    return sb.toString()
}

/**
 * "Dar la cuenta": un ticket NO fiscal con lo que hay pedido en la mesa y el monto a pagar,
 * para que el mesero se lo entregue al cliente antes de ir a Caja a cobrar — así el cliente ve
 * cuánto le toca sin tener que preguntar. No lleva número de documento ni se guarda como
 * payment (a diferencia de buildFacturaText, que es el comprobante de un cobro ya hecho). Esta
 * función no existía antes en ninguna de las dos plataformas (ni web ni nativa): es una función
 * nueva, no un puerto de algo que la web ya tuviera.
 */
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

private suspend fun printBluetoothRaw(context: Context, mac: String, text: String): Boolean =
    withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, "android.permission.BLUETOOTH_CONNECT")
                != PackageManager.PERMISSION_GRANTED
            ) return@withContext false
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return@withContext false
            val device = adapter.bondedDevices.find { it.address == mac } ?: return@withContext false
            adapter.cancelDiscovery()
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()
            try {
                val out = socket.outputStream
                out.write(EscPos.build(text, true))
                out.flush()
            } finally {
                socket.close()
            }
            true
        } catch (e: Exception) {
            false
        }
    }
