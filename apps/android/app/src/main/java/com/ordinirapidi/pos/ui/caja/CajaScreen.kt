package com.ordinirapidi.pos.ui.caja

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ordinirapidi.pos.data.BcvRateProvider
import com.ordinirapidi.pos.data.DeliveryInfo
import com.ordinirapidi.pos.data.deliveryDisplayRows
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.MenuItem
import com.ordinirapidi.pos.data.OrderLine
import com.ordinirapidi.pos.data.RestaurantConfig
import com.ordinirapidi.pos.data.bsSubline
import com.ordinirapidi.pos.data.effectiveBcvRate
import com.ordinirapidi.pos.data.formatBs
import com.ordinirapidi.pos.data.formatInvoiceNo
import com.ordinirapidi.pos.print.buildFacturaText
import com.ordinirapidi.pos.print.tryAutoPrintFactura
import com.ordinirapidi.pos.ui.components.AdaptiveTwoPane
import com.ordinirapidi.pos.ui.components.CategoryTileGrid
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.AccentSoft
import com.ordinirapidi.pos.ui.theme.Bg
import com.ordinirapidi.pos.ui.theme.Border
import com.ordinirapidi.pos.ui.theme.Crit
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted
import com.ordinirapidi.pos.ui.theme.Ok
import com.ordinirapidi.pos.ui.theme.Surface
import com.ordinirapidi.pos.ui.theme.Surface2
import com.ordinirapidi.pos.ui.theme.Warn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
private fun pct(rate: Double): String {
    val p = rate * 100
    return if (p == p.toInt().toDouble()) "${p.toInt()}" else String.format(Locale.US, "%.1f", p)
}
// Igual que PAYMENT_METHODS en la web (docs/index.html).
private val METHODS = listOf("Efectivo", "Dólar efectivo", "Tarjeta débito", "Tarjeta crédito", "Pago móvil", "Transferencia", "Binance (USDT)", "Otros")

// ---------------- Pago mixto (varios métodos/monedas en una sola cuenta) ----------------
// Igual que PAYMENT_METHOD_CURRENCIES/newSplitLine/splitPayStatus en la web: una cuenta
// puede pagarse con más de un método/moneda a la vez (ej. parte en US$ efectivo y el resto
// en Bs por pago móvil). Compartido entre Caja (cobro de cuenta) y Venta directa.
// autoFilled: esta línea se recalcula sola con lo que falte por cobrar (ver
// applyAutoRemaining) — pedido del usuario: "coloco 10.000 Bs en pago móvil de una cuenta
// de 20.000 Bs y quiero que el resto se calcule solo en la siguiente opción de pago".
data class SplitPayLine(val method: String, val currency: String, val amount: String, val autoFilled: Boolean = false)

private val PAYMENT_METHOD_CURRENCIES = mapOf(
    "Efectivo" to listOf("Bs"),
    "Dólar efectivo" to listOf("USD"),
    "Tarjeta débito" to listOf("Bs"),
    "Tarjeta crédito" to listOf("Bs", "USD"),
    "Pago móvil" to listOf("Bs"),
    "Transferencia" to listOf("Bs"),
    "Binance (USDT)" to listOf("USD"),
    "Otros" to listOf("Bs", "USD")
)

private fun currenciesForMethod(method: String, bcvRate: Double?): List<String> {
    if (bcvRate == null) return listOf("USD")
    return PAYMENT_METHOD_CURRENCIES[method] ?: listOf("Bs", "USD")
}

private fun newSplitLine(bcvRate: Double?, method: String = METHODS.first()) =
    SplitPayLine(method, currenciesForMethod(method, bcvRate).first(), "")

// Acepta coma o punto como separador decimal (el teclado numérico puede escribir coma).
private fun sanitizeAmountStr(raw: String): String {
    val s = raw.trim()
    return if (s.contains(",") && s.contains(".")) s.replace(".", "").replace(",", ".")
    else s.replace(",", ".")
}

private fun splitLineUsdEquivalent(line: SplitPayLine, bcvRate: Double?): Double {
    val amt = line.amount.toDoubleOrNull() ?: 0.0
    return if (line.currency == "Bs") (if (bcvRate != null && bcvRate > 0) amt / bcvRate else 0.0) else amt
}

private fun splitLinesTotalUSD(lines: List<SplitPayLine>, bcvRate: Double?) =
    lines.sumOf { splitLineUsdEquivalent(it, bcvRate) }

// Igual que applyAutoRemaining en la web: recalcula en el momento la línea marcada
// autoFilled (si hay una) para que su monto sea exactamente lo que falte por cobrar del
// total, convertido a la moneda de esa línea. Como máximo una línea es "automática" a la
// vez (ver SplitPaymentEditor).
private fun applyAutoRemaining(lines: List<SplitPayLine>, bcvRate: Double?, total: Double): List<SplitPayLine> {
    val autoIdx = lines.indexOfFirst { it.autoFilled }
    if (autoIdx < 0) return lines
    val line = lines[autoIdx]
    val othersUsd = lines.filterIndexed { i, _ -> i != autoIdx }.sumOf { splitLineUsdEquivalent(it, bcvRate) }
    val remainingUsd = (total - othersUsd).coerceAtLeast(0.0)
    val remainingInCurrency = if (line.currency == "Bs" && bcvRate != null && bcvRate > 0) remainingUsd * bcvRate else remainingUsd
    val amountStr = if (remainingInCurrency > 0.0) String.format(Locale.US, "%.2f", remainingInCurrency) else ""
    return lines.toMutableList().also { it[autoIdx] = line.copy(amount = amountStr) }
}

private fun splitMethodSummary(lines: List<SplitPayLine>): String {
    val methods = lines.map { it.method }.distinct()
    return if (methods.isEmpty()) "Mixto" else methods.joinToString(" + ")
}

// Texto/color del indicador "Cobrado: ... de ... — falta ...", igual que splitPayStatus en
// la web (incluye el equivalente en Bs de lo que falta, si hay tasa BCV).
private fun splitPayStatusText(paid: Double, total: Double, bcvRate: Double?): Triple<String, Boolean, Color> {
    val matches = kotlin.math.abs(paid - total) < 0.01
    if (matches) return Triple("Cobrado: ${money(paid)} de ${money(total)} ✓", true, Ok)
    val remaining = (total - paid).coerceAtLeast(0.0)
    val remainingBs = if (bcvRate != null) " (≈ Bs ${formatBs(remaining * bcvRate)})" else ""
    return Triple("Cobrado: ${money(paid)} de ${money(total)} — falta ${money(remaining)}$remainingBs", false, Warn)
}

private fun splitPaymentsPayload(lines: List<SplitPayLine>, bcvRate: Double?): List<Map<String, Any>> =
    lines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 }.map {
        mapOf(
            "method" to it.method,
            "currency" to it.currency,
            "amount" to (it.amount.toDoubleOrNull() ?: 0.0),
            "usdEquivalent" to splitLineUsdEquivalent(it, bcvRate)
        )
    }

// Igual que splitPayGroupHtml/wireSplitPayGroups en la web: por cada línea, una tarjeta con
// cabecera (número + quitar), los mismos botones de "Método de pago" que en modo un solo
// método (ya no un dropdown), y moneda/monto debajo. Como mucho una línea es "resto
// automático" (autoFilled): su monto se recalcula solo con lo que falte por cobrar cada vez
// que cambia otra línea — pedido del usuario (ver SplitPayLine/applyAutoRemaining).
@Composable
private fun SplitPaymentEditor(
    lines: List<SplitPayLine>,
    bcvRate: Double?,
    total: Double,
    onChange: (List<SplitPayLine>) -> Unit
) {
    fun update(next: List<SplitPayLine>) {
        onChange(applyAutoRemaining(next, bcvRate, total))
    }

    // Qué línea está abierta/editable ahora mismo. null = regla por defecto: solo la ÚLTIMA
    // línea (la más reciente) queda abierta; las anteriores, que ya tienen método y monto
    // cargados, se ven como una fila angosta con su resumen — pedido del usuario: al elegir
    // el segundo/tercer/cuarto método, el primero debe guardar su monto y cerrarse para no
    // llenar la pantalla de tarjetas. Tocar una fila cerrada la vuelve a abrir para corregirla.
    // Con remember(lines.size): al agregar o quitar un método, este estado nace de nuevo en
    // null (vuelve a la regla por defecto, la nueva última línea queda abierta) en vez de
    // arrastrar un índice que ya no es el que el usuario tocó.
    var expandedIdx by remember(lines.size) { mutableStateOf<Int?>(null) }

    Column {
        lines.forEachIndexed { idx, line ->
            val isOpen = (expandedIdx ?: lines.lastIndex) == idx
            if (!isOpen) {
                // Fila cerrada: resumen de método + monto ya cargados, en una sola línea.
                val amt = line.amount.toDoubleOrNull() ?: 0.0
                val amountText = if (line.currency == "Bs") "Bs ${formatBs(amt)}" else money(amt)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Surface2)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable { expandedIdx = idx }
                    ) {
                        Text(
                            "Método ${idx + 1}" + if (line.autoFilled) " · resto automático" else "",
                            color = Muted,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            "${line.method} · $amountText",
                            color = Light,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        "✕ Quitar",
                        color = Crit,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.clickable {
                            val next = lines.toMutableList().also { it.removeAt(idx) }
                            update(if (next.isEmpty()) listOf(newSplitLine(bcvRate)) else next)
                        }
                    )
                }
                return@forEachIndexed
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Surface2)
                    .padding(8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Método ${idx + 1}" + if (line.autoFilled) " · resto automático" else "",
                        color = Muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        "✕ Quitar",
                        color = Crit,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.clickable {
                            val next = lines.toMutableList().also { it.removeAt(idx) }
                            update(if (next.isEmpty()) listOf(newSplitLine(bcvRate)) else next)
                        }
                    )
                }
                Spacer(Modifier.height(4.dp))
                // Igual que los botones de "Método de pago" en modo un solo método: cada
                // línea de pago mixto elige su método tocando una tarjeta, no un dropdown.
                PaymentMethodGrid(line.method) { m ->
                    val opts = currenciesForMethod(m, bcvRate)
                    val newCur = if (line.currency in opts) line.currency else opts.first()
                    update(lines.toMutableList().also { it[idx] = line.copy(method = m, currency = newCur) })
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val curOpts = currenciesForMethod(line.method, bcvRate)
                    if (curOpts.size <= 1) {
                        if (bcvRate != null) {
                            Text(
                                if (curOpts.firstOrNull() == "USD") "US$" else "Bs",
                                color = Muted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    } else {
                        var curExpanded by remember { mutableStateOf(false) }
                        Box {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Surface)
                                    .clickable { curExpanded = true }
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                            ) {
                                Text(if (line.currency == "USD") "US$" else "Bs", color = Light, style = MaterialTheme.typography.labelSmall)
                            }
                            DropdownMenu(expanded = curExpanded, onDismissRequest = { curExpanded = false }) {
                                curOpts.forEach { c ->
                                    DropdownMenuItem(text = { Text(if (c == "USD") "US$" else "Bs") }, onClick = {
                                        update(lines.toMutableList().also { it[idx] = line.copy(currency = c) })
                                        curExpanded = false
                                    })
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = line.amount,
                        onValueChange = { v ->
                            // El usuario está escribiendo a mano: esta línea deja de ser
                            // "resto automático" (si lo era) para no pisarse con el recálculo.
                            update(lines.toMutableList().also { it[idx] = line.copy(amount = sanitizeAmountStr(v), autoFilled = false) })
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        placeholder = { Text("0.00") },
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        TextButton(onClick = {
            // La línea nueva nace "resto automático"; las demás dejan de serlo (si alguna
            // lo era) para que solo haya una línea recalculándose a la vez.
            val frozen = lines.map { it.copy(autoFilled = false) }
            update(frozen + newSplitLine(bcvRate).copy(autoFilled = true))
        }) {
            Text("+ Agregar método (resto automático)", style = MaterialTheme.typography.labelSmall)
        }
        val paid = splitLinesTotalUSD(lines, bcvRate)
        val (statusText, _, statusColor) = splitPayStatusText(paid, total, bcvRate)
        Text(
            statusText,
            color = statusColor,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(statusColor.copy(alpha = 0.15f))
                .padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun CajaScreen(vm: CajaViewModel = viewModel(), cashierName: String = "-") {
    val tables by vm.tables.collectAsState()
    val selected by vm.selected.collectAsState()
    val order by vm.order.collectAsState()
    val paid by vm.paid.collectAsState()
    val lastInvoiceNumber by vm.lastInvoiceNumber.collectAsState()
    val config by vm.restaurantConfig.collectAsState()
    var method by remember { mutableStateOf(METHODS.first()) }
    var showQuickSale by remember { mutableStateOf(false) }
    var showDelivery by remember { mutableStateOf(false) }
    var splitMode by remember { mutableStateOf(false) }
    var splitLines by remember { mutableStateOf(listOf<SplitPayLine>()) }
    // Igual que split-bill-overlay en la web: el modal de "Dividir cuenta" (cobro individual
    // por comensal). splitBillFullyPaid marca si el cobro que se acaba de hacer ahí dejó la
    // cuenta en $0 (sin ítems pendientes) — si es así, al cerrar el comprobante se va a
    // "Nueva cuenta" en vez de quedarse en la misma cuenta ya recortada (ver FacturaDialog
    // más abajo). No se reutiliza "paid" para esto: "paid" sigue significando solo "se cobró
    // TODA la cuenta de una vez por el botón Cobrar normal" (ver LaunchedEffect(paid) abajo),
    // que arma su propio comprobante leyendo order/method/splitLines — si Dividir cuenta
    // también pusiera paid=true, ese efecto se dispararía solo y pisaría el comprobante
    // "(parte)" que ya armó y mostró SplitBillDialog, con una factura vacía (el pedido ya
    // quedó recortado a remainingItems=[] en ese momento).
    var showSplitBill by remember { mutableStateOf(false) }
    var splitBillFullyPaid by remember { mutableStateOf(false) }
    // La factura/comprobante que se muestra (e intenta imprimir sola) apenas se cobra una
    // cuenta o una Venta directa — ver FacturaDialog más abajo. Antes de esto, cobrar no
    // mostraba ni imprimía ningún comprobante, ni acá ni en Venta directa.
    var factura by remember { mutableStateOf<FacturaData?>(null) }

    // Al cambiar de mesa seleccionada, el método/Pago mixto vuelve a su estado inicial —
    // igual que selectCuenta en la web, que reinicia cajaMethod/cajaSplitMode/cajaSplitLines.
    LaunchedEffect(selected) {
        method = METHODS.first()
        splitMode = false
        splitLines = emptyList()
        showSplitBill = false
    }

    val cuentas = tables.filter { it.status != "libre" }
    val taxRate = config?.taxRate ?: 0.16
    val subtotal = order?.items?.sumOf { it.qty * it.price } ?: 0.0
    val tax = subtotal * taxRate
    val total = subtotal + tax
    val apiBcvRate by BcvRateProvider.apiRate.collectAsState()
    val bcvRate = effectiveBcvRate(config, apiBcvRate)

    // Apenas vm.charge() termina (paid pasa a true), arma el comprobante con los datos que
    // se usaron para cobrar — selected/order/method/splitLines todavía son los de esta cuenta
    // en este momento, porque solo se reinician cuando selected cambia (ver LaunchedEffect de
    // arriba) o al tocar "Nueva cuenta" (vm.reset()).
    LaunchedEffect(paid) {
        if (paid) {
            val tableLabel = tables.find { it.id == selected }?.label ?: (selected ?: "-")
            val breakdown = if (splitMode) {
                splitLines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 }.map {
                    it.method to (if (it.currency == "Bs") "Bs ${formatBs((it.amount.toDoubleOrNull() ?: 0.0))}" else money(it.amount.toDoubleOrNull() ?: 0.0))
                }
            } else emptyList()
            factura = FacturaData(
                invoiceNo = lastInvoiceNumber?.let { formatInvoiceNo(it) } ?: "--------",
                tableLabel = tableLabel,
                items = order?.items ?: emptyList(),
                subtotal = subtotal, tax = tax, total = total,
                method = method, bcvRate = bcvRate,
                cashier = cashierName,
                splitBreakdown = breakdown
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
    AdaptiveTwoPane(
        modifier = Modifier.padding(16.dp),
        firstWeight = 1f,
        secondWeight = 1.5f,
        // En celular vertical, "Cuentas por cobrar" ya no reparte un porcentaje fijo del
        // alto (quedaba un cajón medio vacío con 1 sola mesa): se ajusta a su contenido,
        // con un tope (ver heightIn más abajo en el LazyColumn) para cuando se acumulan
        // varias mesas, y "Cuenta" se queda con todo el alto que sobra.
        firstWrapsContent = true,
        first = {
            // Igual que .cuentas-col en la web: tarjeta propia (fondo Surface, borde,
            // esquinas redondeadas), con el título "💳 Cuentas por cobrar" + contador en
            // píldora, y el mensaje de lista vacía (antes esta columna no tenía tarjeta ni
            // mensaje: quedaba un título suelto sobre el fondo negro).
            Column(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Surface)
                    .border(1.dp, Border, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("💳 Cuentas por cobrar", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${cuentas.size}",
                        color = Muted,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Surface2)
                            .padding(horizontal = 9.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Divider(color = Border)
                Spacer(Modifier.height(10.dp))
                if (cuentas.isEmpty()) {
                    Text(
                        "Ninguna mesa tiene cuenta abierta todavía.",
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    // Tope de alto (en vez de weight(1f), que estiraba esto a ocupar todo
                    // el cajón aunque hubiera 1 sola mesa): con pocas mesas el cajón se
                    // ajusta a esa cantidad; al acumularse varias, crece hasta este tope y
                    // de ahí en adelante esta lista scrollea sola.
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(cuentas, key = { it.id }) { table ->
                            val isSel = table.id == selected
                            // Igual que .cuenta-row/.st en la web: la etiqueta a la izquierda
                            // y el estado como píldora a la derecha (en mayúsculas), no dos
                            // líneas de texto apiladas.
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) AccentSoft else Surface2)
                                    .border(1.dp, if (isSel) Accent else Border, RoundedCornerShape(10.dp))
                                    .clickable { vm.select(table.id) }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(table.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    table.status.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSel) Accent else Muted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .then(
                                            if (isSel) Modifier.border(1.dp, Accent, RoundedCornerShape(20.dp))
                                            else Modifier.background(Surface).border(1.dp, Border, RoundedCornerShape(20.dp))
                                        )
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        second = {
            // Igual que .detalle-col en la web: misma tarjeta (fondo Surface, borde,
            // esquinas redondeadas) envolviendo los 3 estados posibles (nada seleccionado,
            // pagado, cuenta abierta).
            Column(
                Modifier
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Surface)
                    .border(1.dp, Border, RoundedCornerShape(16.dp))
                    .padding(18.dp)
            ) {
            when {
                selected == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("🧾", fontSize = 40.sp, modifier = Modifier.alpha(0.6f))
                            Text("Selecciona una cuenta", color = Muted)
                            Text(
                                "Elige una mesa de la lista para ver su factura y registrar el cobro.",
                                color = Muted,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(max = 220.dp)
                            )
                        }
                    }
                }
                paid -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Pago registrado", style = MaterialTheme.typography.titleLarge, color = Ok)
                            Spacer(Modifier.height(8.dp))
                            Text("${money(total)} · $method")
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = { vm.reset() }) { Text("Nueva cuenta") }
                        }
                    }
                }
                else -> {
                    // Igual que .detalle-col en la web (que no tiene alto fijo: la página
                    // entera scrollea si hace falta), este panel necesita poder scrollear su
                    // contenido. Antes estaba en un Column con fillMaxHeight()+clip() y SIN
                    // verticalScroll: en una pantalla chica (o con varios métodos de pago/
                    // ítems), el contenido de más abajo —el botón "Cobrar"— quedaba fuera del
                    // área visible y recortado por el clip(), sin forma de llegar a él.
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                    Text("Cuenta: $selected", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    // Igual que split-bill-open-btn en la web: solo tiene sentido dividir la
                    // cuenta si hay más de un ítem (con uno solo no hay nada que repartir).
                    if ((order?.items?.size ?: 0) > 1) {
                        Button(
                            onClick = { showSplitBill = true },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                        ) {
                            Text("🧾 Dividir cuenta")
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    // Lista de ítems sin Lazy/weight: ya está dentro de un Column con scroll
                    // propio arriba, y la cantidad de líneas de una cuenta es chica (no hace
                    // falta virtualización); un LazyColumn con weight(1f) acá exigiría un alto
                    // acotado del padre, que el scroll de arriba no puede dar (sería infinito).
                    (order?.items ?: emptyList()).forEach { line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${line.qty}× ${line.name}")
                            Text(money(line.qty * line.price))
                        }
                    }
                    Divider(Modifier.padding(vertical = 8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Subtotal"); Text(money(subtotal))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("IVA (${pct(taxRate)}%)"); Text(money(tax))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total", style = MaterialTheme.typography.titleMedium)
                        Text(money(total), style = MaterialTheme.typography.titleMedium)
                    }
                    bsSubline(total, bcvRate)?.let { bs ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text(bs, color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Método de pago", style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = {
                            splitMode = !splitMode
                            if (splitMode && splitLines.isEmpty()) splitLines = listOf(newSplitLine(bcvRate))
                        }) {
                            Text(
                                if (splitMode) "Un solo método" else "➗ Pago mixto",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (splitMode) {
                        SplitPaymentEditor(
                            lines = splitLines,
                            bcvRate = bcvRate,
                            total = total,
                            onChange = { splitLines = it }
                        )
                    } else {
                        PaymentMethodGrid(method) { method = it }
                    }
                    Spacer(Modifier.height(16.dp))
                    val canCharge = !splitMode || kotlin.math.abs(splitLinesTotalUSD(splitLines, bcvRate) - total) < 0.01
                    Button(
                        onClick = {
                            if (splitMode) {
                                val summary = splitMethodSummary(splitLines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 })
                                method = summary
                                vm.charge(summary, splitPaymentsPayload(splitLines, bcvRate))
                            } else {
                                vm.charge(method)
                            }
                        },
                        enabled = canCharge,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) {
                        Text("Cobrar ${money(total)}")
                    }
                    }
                }
            }
            }
        }
    )

        // Igual que .fab-quick-sale en la web: un botón flotante en la esquina para cobrar
        // de una vez a alguien que no va a ocupar mesa, sin pasar por cocina. En la web, al
        // abrir el modal, el overlay (position:fixed, inset:0, z-index:50) tapa visualmente
        // el FAB sin que haga falta ocultarlo a propósito. Acá el FAB vive en este mismo Box
        // y no desaparece solo (ni cuando "Venta directa" ya no es un Dialog aparte, ni con
        // el comprobante de factura, que sigue siendo un Dialog) — por eso hay que ocultarlo
        // explícitamente mientras cualquiera de los dos esté abierto. La web también lo
        // oculta apenas hay
        // una cuenta seleccionada (updateQuickSaleFabVisibility: fab.style.display = "none"
        // si cajaSelected) — acá faltaba ese caso, y por eso el FAB quedaba flotando ENCIMA
        // del panel de detalle (tapando el bloque "Cobrado: ... — falta ..." del pago mixto
        // y, en pantallas chicas, hasta el botón "Cobrar") en vez de desaparecer al elegir
        // una mesa, como pasa en la web.
        if (!showQuickSale && !showDelivery && factura == null && selected == null) {
            ExtendedFloatingActionButton(
                onClick = { showQuickSale = true },
                containerColor = Accent,
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                icon = { Text("🛍️") },
                text = { Text("Venta directa") }
            )
            // Apilado arriba del de Venta directa (86dp ≈ 16dp del de abajo + ~56dp de alto +
            // ~14dp de aire), igual que .fab-delivery en la web.
            ExtendedFloatingActionButton(
                onClick = { showDelivery = true },
                containerColor = Surface2,
                contentColor = Light,
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 86.dp, end = 16.dp),
                icon = { Text("🛵") },
                text = { Text("Delivery") }
            )
        }
    }

    if (showQuickSale) {
        QuickSaleScreen(
            cashierName = cashierName,
            onDismiss = { showQuickSale = false },
            onCharged = { data ->
                factura = data
                showQuickSale = false
            }
        )
    }

    if (showDelivery) {
        DeliveryScreen(
            cashierName = cashierName,
            onDismiss = { showDelivery = false },
            onCharged = { data ->
                factura = data
                showDelivery = false
            }
        )
    }

    if (showSplitBill && selected != null) {
        SplitBillDialog(
            tableId = selected!!,
            tableLabel = tables.find { it.id == selected }?.label ?: selected!!,
            channel = tables.find { it.id == selected }?.zone ?: "Comedor",
            items = order?.items ?: emptyList(),
            taxRate = taxRate,
            bcvRate = bcvRate,
            cashierName = cashierName,
            onDismiss = { showSplitBill = false },
            onCharged = { data, remainingItems ->
                vm.applySplitBillCharge(remainingItems)
                splitBillFullyPaid = remainingItems.isEmpty()
                factura = data
                showSplitBill = false
            }
        )
    }

    // Comprobante de la cuenta recién cobrada (mesa) o de la Venta directa recién cobrada —
    // se arma apenas se cobra (ver LaunchedEffect(paid) de arriba, onCharged de QuickSale y
    // onCharged de SplitBillDialog) e intenta imprimirse sola en la tickera de tipo "factura"
    // configurada, si hay una.
    factura?.let { data ->
        FacturaDialog(
            data = data,
            config = config,
            onClose = {
                factura = null
                if (paid || splitBillFullyPaid) {
                    splitBillFullyPaid = false
                    vm.reset()
                }
            }
        )
    }
}

@Composable
private fun QuickSaleScreen(cashierName: String, onDismiss: () -> Unit, onCharged: (FacturaData) -> Unit) {
    val repo = remember { FirestoreRepository() }
    val scope = rememberCoroutineScope()
    // OJO: repo.menu()/repo.restaurantConfig() crean un Flow NUEVO cada vez que se llaman.
    // Sin "remember", cada recomposición (tocar una categoría, agregar un producto al
    // carrito...) llamaba a repo.menu() de nuevo, collectAsState() veía un Flow distinto,
    // cancelaba el listener de Firestore anterior y arrancaba uno nuevo desde "initial =
    // emptyList()" — por eso nunca llegaban a verse productos ni carrito, se reiniciaba antes
    // de que Firestore alcanzara a responder. Con remember, el Flow se crea una sola vez.
    val menuFlow = remember { repo.menu() }
    val configFlow = remember { repo.restaurantConfig() }
    val menu by menuFlow.collectAsState(initial = emptyList())
    val config by configFlow.collectAsState(initial = null)
    val categories = menu.map { it.category }.distinct()
    var category by remember(categories) { mutableStateOf(categories.firstOrNull()) }
    var cart by remember { mutableStateOf(listOf<OrderLine>()) }
    var method by remember { mutableStateOf(METHODS.first()) }
    var splitMode by remember { mutableStateOf(false) }
    var splitLines by remember { mutableStateOf(listOf<SplitPayLine>()) }
    var charging by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val taxRate = config?.taxRate ?: 0.16
    val subtotal = cart.sumOf { it.qty * it.price }
    val tax = subtotal * taxRate
    val total = subtotal + tax
    val apiBcvRate by BcvRateProvider.apiRate.collectAsState()
    val bcvRate = effectiveBcvRate(config, apiBcvRate)

    fun addItem(item: MenuItem) {
        val idx = cart.indexOfFirst { it.name == item.name }
        cart = if (idx >= 0) {
            cart.toMutableList().also { it[idx] = it[idx].copy(qty = it[idx].qty + 1) }
        } else {
            cart + OrderLine(name = item.name, qty = 1, price = item.price, description = item.description)
        }
    }

    fun removeLine(index: Int) {
        cart = cart.toMutableList().also { it.removeAt(index) }
    }

    // Igual que decrementQuickSaleLine en la web: quita una unidad (la línea entera si
    // llega a 0), a diferencia de removeLine que quita todo de una vez.
    fun decrementLine(index: Int) {
        cart = cart.toMutableList().also {
            val line = it[index]
            if (line.qty > 1) it[index] = line.copy(qty = line.qty - 1) else it.removeAt(index)
        }
    }

    // ANTES esto era un Dialog(...) a pantalla casi completa (usePlatformDefaultWidth=false
    // + fillMaxSize()). Se quitó por pedido del usuario: un Dialog abre su PROPIA ventana de
    // Android, separada de la Activity principal — y esa ventana aparte es justo lo que traía
    // todo el lío de la barra de navegación (insets en 0, toques de "Cobrar" interceptados
    // por el botón de atrás del sistema, etc.), porque el resto de la app SÍ funciona bien con
    // la barra de navegación — lo que fallaba era específicamente la ventana extra del
    // Dialog, no la app en general. Ahora "Venta directa" es un módulo más, como Roles o
    // Mesas: un Box de pantalla completa dibujado DENTRO de la misma Activity/Scaffold que ya
    // maneja bien los insets para cada otra pantalla, sin ventana aparte.
    Box(
        Modifier
            .fillMaxSize()
            .background(Bg)
            // Por las dudas (debería ser 0 acá, a diferencia del Dialog de antes, porque esta
            // Box ya no se dibuja en una ventana separada "edge-to-edge" — el Scaffold de
            // AppNav ya le reserva su espacio a la barra de navegación antes de llegar acá).
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("🛍️ Venta directa", style = MaterialTheme.typography.titleMedium, color = Light)
                        Text(
                            "Para un cliente que no va a ocupar mesa: cobra de una vez, sin pasar por cocina.",
                            color = Muted, style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    // Botón de cerrar explícito (igual que "✕ Salir" en caja-close-btn de la
                    // web): vuelve a Cuentas por cobrar — onDismiss ya hace exactamente eso
                    // (showQuickSale = false en CajaScreen), igual que "Cancelar" de abajo.
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Surface2)
                            .clickable { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("✕", color = Muted, style = MaterialTheme.typography.titleSmall)
                    }
                }
                Spacer(Modifier.height(10.dp))
                AdaptiveTwoPane(
                modifier = Modifier.weight(1f),
                breakpoint = 480.dp,
                firstWeight = 1.3f,
                secondWeight = 1f,
                // En celular (angosto, menos de 480dp) repartir el alto 1.3:1 entre
                // productos/categorías y carrito/pago dejaba a cada mitad con SU PROPIO
                // scroll interno, a ciegas de cuánto contenido tenía la otra — con 8
                // categorías + varios métodos de pago, cada mitad terminaba cortada a medio
                // renglón, sin ningún indicio visual de que hiciera falta scrollear esa
                // mitad en particular (se veía igual que "cramped"/roto). Con
                // stackedScrollTogether, "first" y "second" van en UN solo scroll
                // compartido, uno debajo del otro — no compiten por una fracción fija de
                // alto, cada uno ocupa lo que necesita y el conjunto se scrollea entero.
                stackedScrollTogether = true,
                first = {
                    // El título ya va en el encabezado de arriba, no acá. Ya NO lleva su
                    // propio weight()/verticalScroll(): con stackedScrollTogether eso lo
                    // maneja AdaptiveTwoPane para "first" y "second" juntos.
                    Column(Modifier.fillMaxWidth()) {
                    // Igual que en el Menú de Mesas: las tarjetas de producto van ANTES que
                    // la grilla de categorías (pedido del usuario, igual que en la web).
                    // Pedido del usuario: "más sencillo" — ya no la imagen del producto,
                    // solo el nombre (blanco) y el precio (naranja), para hacerlo más
                    // compacto y dejarle más espacio a las categorías/carrito de abajo.
                    LazyVerticalGrid(
                        modifier = Modifier.heightIn(max = 260.dp),
                        columns = GridCells.Adaptive(minSize = 140.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(menu.filter { it.category == category }) { item ->
                            Column(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Surface2)
                                    .clickable { addItem(item) }
                                    .padding(10.dp)
                            ) {
                                Text(item.name, color = Light, style = MaterialTheme.typography.labelMedium)
                                Text(money(item.price), color = Accent, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    // Pedido del usuario: categorías más delgadas, una abajo de la otra (en
                    // vez de la grilla de 3 columnas con tarjetas altas) — compact=true, sin
                    // tocar el modo normal que sigue usando Mesas.
                    CategoryTileGrid(
                        categories = categories,
                        counts = categories.associateWith { c -> menu.count { it.category == c } },
                        selected = category,
                        countLabel = { "$it" },
                        onSelect = { category = it },
                        compact = true
                    )
                    }
                },
                second = {
                    // Tampoco lleva ya su propio weight()/verticalScroll() — ver comentario
                    // en "first" de más arriba.
                    Column(Modifier.fillMaxWidth()) {
                    Text("Cuenta", style = MaterialTheme.typography.titleSmall, color = Light)
                    Spacer(Modifier.height(6.dp))
                    if (cart.isEmpty()) {
                        Text("Sin ítems todavía.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 180.dp)) {
                            items(cart.size) { index ->
                                val line = cart[index]
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${line.qty}× ${line.name}", color = Light, style = MaterialTheme.typography.bodySmall)
                                    Row {
                                        Text(money(line.qty * line.price), color = Light, style = MaterialTheme.typography.bodySmall)
                                        Spacer(Modifier.width(8.dp))
                                        Text("−", color = Muted, modifier = Modifier.clickable { decrementLine(index) })
                                        Spacer(Modifier.width(8.dp))
                                        Text("✕", color = Crit, modifier = Modifier.clickable { removeLine(index) })
                                    }
                                }
                            }
                        }
                    }
                    Divider(Modifier.padding(vertical = 8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Subtotal", color = Muted); Text(money(subtotal), color = Light)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("IVA (${pct(taxRate)}%)", color = Muted); Text(money(tax), color = Light)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total", style = MaterialTheme.typography.titleSmall, color = Light)
                        Text(money(total), style = MaterialTheme.typography.titleSmall, color = Accent)
                    }
                    bsSubline(total, bcvRate)?.let { bs ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text(bs, color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Método de pago", color = Muted, style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = {
                            splitMode = !splitMode
                            if (splitMode && splitLines.isEmpty()) splitLines = listOf(newSplitLine(bcvRate))
                        }) {
                            Text(
                                if (splitMode) "Un solo método" else "➗ Pago mixto",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (splitMode) {
                        SplitPaymentEditor(
                            lines = splitLines,
                            bcvRate = bcvRate,
                            total = total,
                            onChange = { splitLines = it }
                        )
                    } else {
                        PaymentMethodGrid(method) { method = it }
                    }
                    if (error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(error!!, color = Crit, style = MaterialTheme.typography.bodySmall)
                    }
                    }
                }
                )
                // Footer fijo, FUERA del scroll de "second": antes "Cobrar"/"Cancelar" vivían
                // adentro de ese scroll, y con poco espacio asignado (varios métodos de pago,
                // pago mixto abierto, carrito largo, etc.) quedaban fuera del área visible sin
                // forma de llegar a ellos. Ahora siempre están a la vista, sin importar cuánto
                // contenido haya arriba.
                Spacer(Modifier.height(10.dp))
                val qsCanCharge = cart.isNotEmpty() && !charging &&
                    (!splitMode || kotlin.math.abs(splitLinesTotalUSD(splitLines, bcvRate) - total) < 0.01)
                // Además de .navigationBarsPadding() (que en tu captura anterior seguía sin
                // despejar la barra — el inset que debería reportar la ventana del diálogo
                // seguía dando 0 pese a WindowCompat.setDecorFitsSystemWindows), un margen
                // fijo de 28dp acá abajo: no depende de que ese inset se calcule bien, así
                // que da un respiro garantizado pase lo que pase con esa API en tu equipo.
                Row(
                    Modifier.padding(bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = qsCanCharge,
                        onClick = {
                            charging = true; error = null
                            val chargeMethod = if (splitMode) {
                                splitMethodSummary(splitLines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 })
                            } else method
                            val payload = if (splitMode) splitPaymentsPayload(splitLines, bcvRate) else null
                            val cartSnapshot = cart
                            val breakdown = if (splitMode) {
                                splitLines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 }.map {
                                    it.method to (if (it.currency == "Bs") "Bs ${formatBs((it.amount.toDoubleOrNull() ?: 0.0))}" else money(it.amount.toDoubleOrNull() ?: 0.0))
                                }
                            } else emptyList()
                            scope.launch {
                                try {
                                    val invoiceNumber = repo.directSale(cart, chargeMethod, payload)
                                    method = chargeMethod
                                    // Igual que closeQuickSale(); openFacturaModal(lastInvoice) en la web: se
                                    // cierra este diálogo y se abre el comprobante en su lugar (ver onCharged
                                    // en CajaScreen, que también intenta imprimirlo solo).
                                    onCharged(
                                        FacturaData(
                                            invoiceNo = formatInvoiceNo(invoiceNumber),
                                            tableLabel = "Venta directa",
                                            items = cartSnapshot,
                                            subtotal = subtotal, tax = tax, total = total,
                                            method = chargeMethod, bcvRate = bcvRate,
                                            cashier = cashierName,
                                            splitBreakdown = breakdown
                                        )
                                    )
                                } catch (e: Exception) {
                                    error = "No se pudo cobrar: ${e.message}"
                                } finally {
                                    charging = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) { Text(if (charging) "Cobrando…" else "Cobrar ${money(total)}") }
                    Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                        Text("Cancelar")
                    }
                }
            }
        }
    }

/**
 * Igual que Venta directa (QuickSaleScreen arriba: se cobra de una vez, sin pasar por
 * cocina), con 4 campos opcionales arriba del todo (cliente/teléfono/dirección/repartidor —
 * igual que DELIVERY_FIELD_IDS/DELIVERY_LABELS en docs/index.html) para que quede registrado
 * a dónde va el pedido. Es casi un calco de QuickSaleScreen con su propio estado, para no
 * pisar el carrito de Venta directa si alguna de las dos pantallas queda abierta por error.
 */
@Composable
private fun DeliveryScreen(cashierName: String, onDismiss: () -> Unit, onCharged: (FacturaData) -> Unit) {
    val repo = remember { FirestoreRepository() }
    val scope = rememberCoroutineScope()
    val menuFlow = remember { repo.menu() }
    val configFlow = remember { repo.restaurantConfig() }
    val menu by menuFlow.collectAsState(initial = emptyList())
    val config by configFlow.collectAsState(initial = null)
    val categories = menu.map { it.category }.distinct()
    var category by remember(categories) { mutableStateOf(categories.firstOrNull()) }
    var cart by remember { mutableStateOf(listOf<OrderLine>()) }
    var method by remember { mutableStateOf(METHODS.first()) }
    var splitMode by remember { mutableStateOf(false) }
    var splitLines by remember { mutableStateOf(listOf<SplitPayLine>()) }
    var charging by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var courier by remember { mutableStateOf("") }

    val taxRate = config?.taxRate ?: 0.16
    val subtotal = cart.sumOf { it.qty * it.price }
    val tax = subtotal * taxRate
    val total = subtotal + tax
    val apiBcvRate by BcvRateProvider.apiRate.collectAsState()
    val bcvRate = effectiveBcvRate(config, apiBcvRate)

    fun addItem(item: MenuItem) {
        val idx = cart.indexOfFirst { it.name == item.name }
        cart = if (idx >= 0) {
            cart.toMutableList().also { it[idx] = it[idx].copy(qty = it[idx].qty + 1) }
        } else {
            cart + OrderLine(name = item.name, qty = 1, price = item.price, description = item.description)
        }
    }

    fun removeLine(index: Int) {
        cart = cart.toMutableList().also { it.removeAt(index) }
    }

    fun decrementLine(index: Int) {
        cart = cart.toMutableList().also {
            val line = it[index]
            if (line.qty > 1) it[index] = line.copy(qty = line.qty - 1) else it.removeAt(index)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("🛵 Delivery", style = MaterialTheme.typography.titleMedium, color = Light)
                        Text(
                            "Pedido para entregar: cobra de una vez, sin pasar por cocina.",
                            color = Muted, style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Surface2)
                            .clickable { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("✕", color = Muted, style = MaterialTheme.typography.titleSmall)
                    }
                }
                Spacer(Modifier.height(10.dp))
                // Los 4 campos son opcionales — igual que en la web, ninguno tiene asterisco
                // ni bloquea "Cobrar" si se dejan vacíos.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customerName, onValueChange = { customerName = it },
                        label = { Text("Cliente") }, placeholder = { Text("Opcional") },
                        singleLine = true, modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = customerPhone, onValueChange = { customerPhone = it },
                        label = { Text("Teléfono") }, placeholder = { Text("Opcional") },
                        singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = address, onValueChange = { address = it },
                        label = { Text("Dirección") }, placeholder = { Text("Opcional") },
                        singleLine = true, modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = courier, onValueChange = { courier = it },
                        label = { Text("Repartidor") }, placeholder = { Text("Opcional") },
                        singleLine = true, modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(10.dp))
                AdaptiveTwoPane(
                modifier = Modifier.weight(1f),
                breakpoint = 480.dp,
                firstWeight = 1.3f,
                secondWeight = 1f,
                stackedScrollTogether = true,
                first = {
                    Column(Modifier.fillMaxWidth()) {
                    LazyVerticalGrid(
                        modifier = Modifier.heightIn(max = 260.dp),
                        columns = GridCells.Adaptive(minSize = 140.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(menu.filter { it.category == category }) { item ->
                            Column(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Surface2)
                                    .clickable { addItem(item) }
                                    .padding(10.dp)
                            ) {
                                Text(item.name, color = Light, style = MaterialTheme.typography.labelMedium)
                                Text(money(item.price), color = Accent, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    CategoryTileGrid(
                        categories = categories,
                        counts = categories.associateWith { c -> menu.count { it.category == c } },
                        selected = category,
                        countLabel = { "$it" },
                        onSelect = { category = it },
                        compact = true
                    )
                    }
                },
                second = {
                    Column(Modifier.fillMaxWidth()) {
                    Text("Cuenta", style = MaterialTheme.typography.titleSmall, color = Light)
                    Spacer(Modifier.height(6.dp))
                    if (cart.isEmpty()) {
                        Text("Sin ítems todavía.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 180.dp)) {
                            items(cart.size) { index ->
                                val line = cart[index]
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${line.qty}× ${line.name}", color = Light, style = MaterialTheme.typography.bodySmall)
                                    Row {
                                        Text(money(line.qty * line.price), color = Light, style = MaterialTheme.typography.bodySmall)
                                        Spacer(Modifier.width(8.dp))
                                        Text("−", color = Muted, modifier = Modifier.clickable { decrementLine(index) })
                                        Spacer(Modifier.width(8.dp))
                                        Text("✕", color = Crit, modifier = Modifier.clickable { removeLine(index) })
                                    }
                                }
                            }
                        }
                    }
                    Divider(Modifier.padding(vertical = 8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Subtotal", color = Muted); Text(money(subtotal), color = Light)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("IVA (${pct(taxRate)}%)", color = Muted); Text(money(tax), color = Light)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total", style = MaterialTheme.typography.titleSmall, color = Light)
                        Text(money(total), style = MaterialTheme.typography.titleSmall, color = Accent)
                    }
                    bsSubline(total, bcvRate)?.let { bs ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text(bs, color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Método de pago", color = Muted, style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = {
                            splitMode = !splitMode
                            if (splitMode && splitLines.isEmpty()) splitLines = listOf(newSplitLine(bcvRate))
                        }) {
                            Text(
                                if (splitMode) "Un solo método" else "➗ Pago mixto",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (splitMode) {
                        SplitPaymentEditor(
                            lines = splitLines,
                            bcvRate = bcvRate,
                            total = total,
                            onChange = { splitLines = it }
                        )
                    } else {
                        PaymentMethodGrid(method) { method = it }
                    }
                    if (error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(error!!, color = Crit, style = MaterialTheme.typography.bodySmall)
                    }
                    }
                }
                )
                Spacer(Modifier.height(10.dp))
                val canCharge = cart.isNotEmpty() && !charging &&
                    (!splitMode || kotlin.math.abs(splitLinesTotalUSD(splitLines, bcvRate) - total) < 0.01)
                Row(
                    Modifier.padding(bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = canCharge,
                        onClick = {
                            charging = true; error = null
                            val chargeMethod = if (splitMode) {
                                splitMethodSummary(splitLines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 })
                            } else method
                            val payload = if (splitMode) splitPaymentsPayload(splitLines, bcvRate) else null
                            val cartSnapshot = cart
                            val breakdown = if (splitMode) {
                                splitLines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 }.map {
                                    it.method to (if (it.currency == "Bs") "Bs ${formatBs((it.amount.toDoubleOrNull() ?: 0.0))}" else money(it.amount.toDoubleOrNull() ?: 0.0))
                                }
                            } else emptyList()
                            // Los 4 campos son opcionales: si quedan vacíos, deliveryInfo queda
                            // null (no se guarda un objeto con puras cadenas vacías), igual
                            // que en la web.
                            val deliveryInfo = DeliveryInfo(
                                customerName = customerName.trim().ifEmpty { null },
                                customerPhone = customerPhone.trim().ifEmpty { null },
                                address = address.trim().ifEmpty { null },
                                courier = courier.trim().ifEmpty { null }
                            ).takeIf {
                                it.customerName != null || it.customerPhone != null ||
                                    it.address != null || it.courier != null
                            }
                            scope.launch {
                                try {
                                    val invoiceNumber = repo.directSale(
                                        cart, chargeMethod, payload,
                                        tableLabel = "Delivery", channel = "Delivery", delivery = deliveryInfo
                                    )
                                    method = chargeMethod
                                    onCharged(
                                        FacturaData(
                                            invoiceNo = formatInvoiceNo(invoiceNumber),
                                            tableLabel = "Delivery",
                                            items = cartSnapshot,
                                            subtotal = subtotal, tax = tax, total = total,
                                            method = chargeMethod, bcvRate = bcvRate,
                                            cashier = cashierName,
                                            splitBreakdown = breakdown,
                                            delivery = deliveryInfo
                                        )
                                    )
                                } catch (e: Exception) {
                                    error = "No se pudo cobrar: ${e.message}"
                                } finally {
                                    charging = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) { Text(if (charging) "Cobrando…" else "Cobrar ${money(total)}") }
                    Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                        Text("Cancelar")
                    }
                }
            }
        }
    }

/**
 * Igual que openSplitBillModal()/renderSplitBillModal()/confirmSplitBillPayment() en la web:
 * "Dividir cuenta" — varias personas en una misma mesa, cada una paga solo lo suyo. Se marcan
 * los ítems que corresponden a esa persona (checkbox por línea) y se cobra solo esa parte; el
 * resto de la cuenta (remainingItems) sigue abierto en la mesa para cobrarlo después, a la
 * misma persona o a otra — no hace falta volver a enviar nada a cocina, ya está servido.
 */
@Composable
private fun SplitBillDialog(
    tableId: String,
    tableLabel: String,
    channel: String,
    items: List<OrderLine>,
    taxRate: Double,
    bcvRate: Double?,
    cashierName: String,
    onDismiss: () -> Unit,
    onCharged: (FacturaData, remainingItems: List<OrderLine>) -> Unit
) {
    val repo = remember { FirestoreRepository() }
    val scope = rememberCoroutineScope()
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var method by remember { mutableStateOf(METHODS.first()) }
    var splitMode by remember { mutableStateOf(false) }
    var splitLines by remember { mutableStateOf(listOf<SplitPayLine>()) }
    var charging by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val selItems = items.filter { it.lineId in selectedIds }
    val subtotal = selItems.sumOf { it.qty * it.price }
    val tax = subtotal * taxRate
    val total = subtotal + tax

    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Surface)
                .padding(16.dp)
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("🧾 Dividir cuenta", style = MaterialTheme.typography.titleMedium, color = Light)
                Text("Mesa: $tableLabel", color = Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                // Igual que .split-bill-item-row en la web: un checkbox por línea del pedido,
                // sin Lazy (la cantidad de líneas de una cuenta es chica).
                items.forEach { line ->
                    val checked = line.lineId in selectedIds
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedIds = if (checked) selectedIds - line.lineId else selectedIds + line.lineId
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = {
                            selectedIds = if (checked) selectedIds - line.lineId else selectedIds + line.lineId
                        })
                        Text(
                            "${line.qty}× ${line.name}",
                            color = Light,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(money(line.qty * line.price), color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Divider(Modifier.padding(vertical = 8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Subtotal", color = Muted); Text(money(subtotal), color = Light)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("IVA (${pct(taxRate)}%)", color = Muted); Text(money(tax), color = Light)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total a cobrar", style = MaterialTheme.typography.titleSmall, color = Light)
                    Text(money(total), style = MaterialTheme.typography.titleSmall, color = Accent)
                }
                bsSubline(total, bcvRate)?.let { bs ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(bs, color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Método de pago", color = Muted, style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = {
                        splitMode = !splitMode
                        if (splitMode && splitLines.isEmpty()) splitLines = listOf(newSplitLine(bcvRate))
                    }) {
                        Text(
                            if (splitMode) "Un solo método" else "➗ Pago mixto",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (splitMode) {
                    SplitPaymentEditor(
                        lines = splitLines,
                        bcvRate = bcvRate,
                        total = total,
                        onChange = { splitLines = it }
                    )
                } else {
                    PaymentMethodGrid(method) { method = it }
                }
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = Crit, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                val canCharge = selItems.isNotEmpty() && !charging &&
                    (!splitMode || kotlin.math.abs(splitLinesTotalUSD(splitLines, bcvRate) - total) < 0.01)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = canCharge,
                        onClick = {
                            charging = true; error = null
                            val chargeMethod = if (splitMode) {
                                splitMethodSummary(splitLines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 })
                            } else method
                            val payload = if (splitMode) splitPaymentsPayload(splitLines, bcvRate) else null
                            val selSnapshot = selItems
                            val remainingItems = items.filter { it.lineId !in selectedIds }
                            val breakdown = if (splitMode) {
                                splitLines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 }.map {
                                    it.method to (if (it.currency == "Bs") "Bs ${formatBs((it.amount.toDoubleOrNull() ?: 0.0))}" else money(it.amount.toDoubleOrNull() ?: 0.0))
                                }
                            } else emptyList()
                            scope.launch {
                                try {
                                    val invoiceNumber = repo.recordSplitBillPayment(
                                        tableId, tableLabel, channel, selSnapshot, remainingItems,
                                        subtotal, tax, total, chargeMethod, bcvRate, payload
                                    )
                                    // Igual que "(invoice.tableLabel = `${tableLabel} (parte)`)" en
                                    // confirmSplitBillPayment: el comprobante deja claro que es solo
                                    // una parte de la cuenta de esa mesa, no la cuenta completa.
                                    onCharged(
                                        FacturaData(
                                            invoiceNo = formatInvoiceNo(invoiceNumber),
                                            tableLabel = "$tableLabel (parte)",
                                            items = selSnapshot,
                                            subtotal = subtotal, tax = tax, total = total,
                                            method = chargeMethod, bcvRate = bcvRate,
                                            cashier = cashierName,
                                            splitBreakdown = breakdown
                                        ),
                                        remainingItems
                                    )
                                } catch (e: Exception) {
                                    error = "No se pudo cobrar: ${e.message}"
                                } finally {
                                    charging = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) { Text(if (charging) "Cobrando…" else "Cobrar ${money(total)}") }
                    Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                        Text("Cancelar")
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentMethodGrid(selected: String, onSelect: (String) -> Unit) {
    // Grid simple de 3 columnas por fila, sin depender de FlowRow (experimental).
    Column {
        METHODS.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { m ->
                    FilterChip(
                        selected = m == selected,
                        onClick = { onSelect(m) },
                        label = { Text(m, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent,
                            selectedLabelColor = Color.White,
                            containerColor = Surface2,
                            labelColor = Muted
                        )
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ---------------- Factura / comprobante de pago ----------------
// Datos ya resueltos (snapshot del momento del cobro) para armar y mostrar el comprobante;
// equivalente a lastInvoice en la web (docs/index.html), pero con el desglose de Pago mixto
// ya convertido a texto ("splitBreakdown") en vez del tipo Payment.splitPayments de
// Firestore, para no tener que ir y volver por ese modelo solo para mostrar/imprimir.
private data class FacturaData(
    val invoiceNo: String,
    val tableLabel: String,
    val items: List<OrderLine>,
    val subtotal: Double,
    val tax: Double,
    val total: Double,
    val method: String,
    val bcvRate: Double?,
    val cashier: String,
    val splitBreakdown: List<Pair<String, String>>,
    // Solo presente para un pedido de Delivery (ver DeliveryScreen.kt) — igual que
    // inv.delivery en openFacturaModal() de la web.
    val delivery: DeliveryInfo? = null
)

/**
 * Igual que openFacturaModal(inv) en la web: arma y muestra el comprobante apenas se cobra
 * (una cuenta de mesa o una Venta directa), e intenta imprimirlo solo en la tickera de tipo
 * "factura" configurada (ver tryAutoPrintFactura) — antes de esto, cobrar en la app nativa no
 * mostraba ni imprimía ningún comprobante, a diferencia de la web.
 */
@Composable
private fun FacturaDialog(data: FacturaData, config: RestaurantConfig?, onClose: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { FirestoreRepository() }
    val printersFlow = remember { repo.printers() }
    val printers by printersFlow.collectAsState(initial = emptyList())
    var attempted by remember { mutableStateOf(false) }
    var printedOk by remember { mutableStateOf(false) }

    val restaurantName = (config?.name?.takeIf { it.isNotBlank() }) ?: "Restaurant ERP"
    val dateStr = remember { SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale("es", "VE")).format(Date()) }
    val facturaText = remember(data, config, dateStr) {
        buildFacturaText(
            restaurantName = restaurantName,
            rif = config?.rif ?: "",
            address = config?.address ?: "",
            phone = config?.phone ?: "",
            invoiceNo = data.invoiceNo,
            tableLabel = data.tableLabel,
            dateStr = dateStr,
            cashier = data.cashier,
            items = data.items,
            subtotal = data.subtotal,
            tax = data.tax,
            total = data.total,
            bcvRate = data.bcvRate,
            method = data.method,
            splitBreakdown = data.splitBreakdown,
            delivery = data.delivery
        )
    }

    // Se intenta UNA vez (igual que tryAutoPrint(facturaPrinterDoc, txt) al abrir el modal de
    // factura en la web). Con 2+ tickeras de tipo "factura" usa la primera — la web deja
    // elegir con chips y recuerda la preferencia en localStorage; no se portó ese selector acá
    // todavía, por simplicidad (la gran mayoría de locales solo tiene una tickera de factura).
    LaunchedEffect(printers, facturaText) {
        val facturaPrinter = printers.firstOrNull { it.type == "factura" }
        printedOk = tryAutoPrintFactura(context, facturaPrinter, facturaText)
        attempted = true
    }

    Dialog(onDismissRequest = onClose) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Surface)
                .padding(16.dp)
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("🧾 Comprobante de pago", style = MaterialTheme.typography.titleMedium, color = Light)
                Spacer(Modifier.height(6.dp))
                Text(restaurantName, color = Light, style = MaterialTheme.typography.titleSmall)
                if (!config?.rif.isNullOrBlank()) Text("RIF: ${config?.rif}", color = Muted, style = MaterialTheme.typography.bodySmall)
                if (!config?.address.isNullOrBlank()) Text(config?.address ?: "", color = Muted, style = MaterialTheme.typography.bodySmall)
                if (!config?.phone.isNullOrBlank()) Text("Tel: ${config?.phone}", color = Muted, style = MaterialTheme.typography.bodySmall)
                Divider(Modifier.padding(vertical = 10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Documento N°", color = Muted, style = MaterialTheme.typography.bodySmall); Text(data.invoiceNo, color = Light, style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Fecha y hora", color = Muted, style = MaterialTheme.typography.bodySmall); Text(dateStr, color = Light, style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Mesa", color = Muted, style = MaterialTheme.typography.bodySmall); Text(data.tableLabel, color = Light, style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Atendido", color = Muted, style = MaterialTheme.typography.bodySmall); Text(data.cashier.ifBlank { "-" }, color = Light, style = MaterialTheme.typography.bodySmall)
                }
                // Datos del pedido de Delivery (los 4 son opcionales: solo sale la fila de los
                // que el cajero llenó) — igual que deliveryRowsHtml en openFacturaModal() de
                // la web, para que el repartidor sepa a quién y a dónde llevarlo.
                data.delivery?.let { d ->
                    deliveryDisplayRows(d).forEach { (label, value) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, color = Muted, style = MaterialTheme.typography.bodySmall)
                            Text(value, color = Light, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Divider(Modifier.padding(vertical = 10.dp))
                data.items.forEach { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${line.qty}× ${line.name}", color = Light, style = MaterialTheme.typography.bodySmall)
                        Text(money(line.qty * line.price), color = Light, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Divider(Modifier.padding(vertical = 10.dp))
                val bsTotal = data.bcvRate?.takeIf { it > 0 }?.let { it * data.total }
                if (bsTotal != null) {
                    val rate = data.bcvRate!!
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Subtotal", color = Muted); Text("Bs ${formatBs(data.subtotal * rate)}", color = Light) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("IVA (16%)", color = Muted); Text("Bs ${formatBs(data.tax * rate)}", color = Light) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("TOTAL", style = MaterialTheme.typography.titleSmall, color = Light)
                        Text("Bs ${formatBs(bsTotal)}", style = MaterialTheme.typography.titleSmall, color = Accent)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text("TOTAL US$ ${money(data.total)}", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Subtotal", color = Muted); Text(money(data.subtotal), color = Light) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("IVA (16%)", color = Muted); Text(money(data.tax), color = Light) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("TOTAL", style = MaterialTheme.typography.titleSmall, color = Light)
                        Text(money(data.total), style = MaterialTheme.typography.titleSmall, color = Accent)
                    }
                }
                Spacer(Modifier.height(8.dp))
                // Si hay desglose (pago mixto), no se repite "Pago móvil + Dólar efectivo"
                // justo arriba de esas mismas dos formas de pago en el desglose de abajo — el
                // desglose ya las nombra, con su monto, así que alcanza con la etiqueta sola.
                if (data.splitBreakdown.isEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Forma de pago", color = Muted, style = MaterialTheme.typography.bodySmall); Text(data.method, color = Light, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("Forma de pago", color = Muted, style = MaterialTheme.typography.bodySmall)
                    data.splitBreakdown.forEach { (label, amt) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("· $label", color = Light, style = MaterialTheme.typography.bodySmall)
                            Text(amt, color = Light, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("¡Gracias por su visita!", color = Light, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Documento generado por el sistema del restaurante. No es una factura fiscal autorizada por el SENIAT.",
                    color = Muted, style = MaterialTheme.typography.labelSmall
                )
                if (attempted) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (printedOk) "✅ Comprobante impreso automáticamente." else "⚪ No se imprimió sola (sin tickera de factura configurada, o falló la conexión). Revisá Config → Impresoras.",
                        color = if (printedOk) Ok else Muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Spacer(Modifier.height(14.dp))
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                    Text("Cerrar")
                }
            }
        }
    }
}
