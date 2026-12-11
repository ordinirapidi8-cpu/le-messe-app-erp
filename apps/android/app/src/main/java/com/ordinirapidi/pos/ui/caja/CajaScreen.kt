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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.MenuItem
import com.ordinirapidi.pos.data.OrderLine
import com.ordinirapidi.pos.data.bsSubline
import com.ordinirapidi.pos.data.formatBs
import com.ordinirapidi.pos.data.manualBcvRate
import com.ordinirapidi.pos.ui.components.AdaptiveTwoPane
import com.ordinirapidi.pos.ui.components.CategoryTileGrid
import com.ordinirapidi.pos.ui.components.ProductImage
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.AccentSoft
import com.ordinirapidi.pos.ui.theme.Border
import com.ordinirapidi.pos.ui.theme.Crit
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted
import com.ordinirapidi.pos.ui.theme.Ok
import com.ordinirapidi.pos.ui.theme.Surface
import com.ordinirapidi.pos.ui.theme.Surface2
import com.ordinirapidi.pos.ui.theme.Warn
import kotlinx.coroutines.launch
import java.util.Locale

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
private fun pct(rate: Double): String {
    val p = rate * 100
    return if (p == p.toInt().toDouble()) "${p.toInt()}" else String.format(Locale.US, "%.1f", p)
}
// Igual que PAYMENT_METHODS en la web (docs/index.html).
private val METHODS = listOf("Efectivo", "Dólar efectivo", "Tarjeta débito", "Tarjeta crédito", "Pago móvil", "Transferencia", "Otros")

// ---------------- Pago mixto (varios métodos/monedas en una sola cuenta) ----------------
// Igual que PAYMENT_METHOD_CURRENCIES/newSplitLine/splitPayStatus en la web: una cuenta
// puede pagarse con más de un método/moneda a la vez (ej. parte en US$ efectivo y el resto
// en Bs por pago móvil). Compartido entre Caja (cobro de cuenta) y Venta directa.
data class SplitPayLine(val method: String, val currency: String, val amount: String)

private val PAYMENT_METHOD_CURRENCIES = mapOf(
    "Efectivo" to listOf("Bs"),
    "Dólar efectivo" to listOf("USD"),
    "Tarjeta débito" to listOf("Bs"),
    "Tarjeta crédito" to listOf("Bs", "USD"),
    "Pago móvil" to listOf("Bs"),
    "Transferencia" to listOf("Bs"),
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

// Igual que renderCajaSplitRows/renderQsSplitRows en la web: una fila por método (selector
// de método, moneda fija o a elegir según el método, monto, botón de quitar), el botón
// "+ Agregar método" y la barra de estado "Cobrado: ... — falta ...".
@Composable
private fun SplitPaymentEditor(
    lines: List<SplitPayLine>,
    bcvRate: Double?,
    total: Double,
    onChange: (List<SplitPayLine>) -> Unit
) {
    Column {
        lines.forEachIndexed { idx, line ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                var methodExpanded by remember { mutableStateOf(false) }
                Box(Modifier.weight(1.3f)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Surface2)
                            .clickable { methodExpanded = true }
                            .padding(horizontal = 8.dp, vertical = 7.dp)
                    ) {
                        Text(line.method, color = Light, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                    DropdownMenu(expanded = methodExpanded, onDismissRequest = { methodExpanded = false }) {
                        METHODS.forEach { m ->
                            DropdownMenuItem(text = { Text(m) }, onClick = {
                                val opts = currenciesForMethod(m, bcvRate)
                                val newCur = if (line.currency in opts) line.currency else opts.first()
                                onChange(lines.toMutableList().also { it[idx] = line.copy(method = m, currency = newCur) })
                                methodExpanded = false
                            })
                        }
                    }
                }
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
                                .background(Surface2)
                                .clickable { curExpanded = true }
                                .padding(horizontal = 8.dp, vertical = 7.dp)
                        ) {
                            Text(if (line.currency == "USD") "US$" else "Bs", color = Light, style = MaterialTheme.typography.labelSmall)
                        }
                        DropdownMenu(expanded = curExpanded, onDismissRequest = { curExpanded = false }) {
                            curOpts.forEach { c ->
                                DropdownMenuItem(text = { Text(if (c == "USD") "US$" else "Bs") }, onClick = {
                                    onChange(lines.toMutableList().also { it[idx] = line.copy(currency = c) })
                                    curExpanded = false
                                })
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = line.amount,
                    onValueChange = { v ->
                        onChange(lines.toMutableList().also { it[idx] = line.copy(amount = sanitizeAmountStr(v)) })
                    },
                    modifier = Modifier.width(92.dp),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    placeholder = { Text("0.00") },
                    textStyle = MaterialTheme.typography.bodySmall
                )
                Text(
                    "✕",
                    color = Crit,
                    modifier = Modifier.clickable {
                        val next = lines.toMutableList().also { it.removeAt(idx) }
                        onChange(if (next.isEmpty()) listOf(newSplitLine(bcvRate)) else next)
                    }
                )
            }
        }
        TextButton(onClick = { onChange(lines + newSplitLine(bcvRate)) }) {
            Text("+ Agregar método", style = MaterialTheme.typography.labelSmall)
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
fun CajaScreen(vm: CajaViewModel = viewModel()) {
    val tables by vm.tables.collectAsState()
    val selected by vm.selected.collectAsState()
    val order by vm.order.collectAsState()
    val paid by vm.paid.collectAsState()
    val config by vm.restaurantConfig.collectAsState()
    var method by remember { mutableStateOf(METHODS.first()) }
    var showQuickSale by remember { mutableStateOf(false) }
    var splitMode by remember { mutableStateOf(false) }
    var splitLines by remember { mutableStateOf(listOf<SplitPayLine>()) }

    // Al cambiar de mesa seleccionada, el método/Pago mixto vuelve a su estado inicial —
    // igual que selectCuenta en la web, que reinicia cajaMethod/cajaSplitMode/cajaSplitLines.
    LaunchedEffect(selected) {
        method = METHODS.first()
        splitMode = false
        splitLines = emptyList()
    }

    val cuentas = tables.filter { it.status != "libre" }
    val taxRate = config?.taxRate ?: 0.16
    val subtotal = order?.items?.sumOf { it.qty * it.price } ?: 0.0
    val tax = subtotal * taxRate
    val total = subtotal + tax
    val bcvRate = manualBcvRate(config)

    Box(Modifier.fillMaxSize()) {
    AdaptiveTwoPane(
        modifier = Modifier.padding(16.dp),
        firstWeight = 1f,
        secondWeight = 1.5f,
        first = {
            // Igual que .cuentas-col en la web: tarjeta propia (fondo Surface, borde,
            // esquinas redondeadas), con el título "💳 Cuentas por cobrar" + contador en
            // píldora, y el mensaje de lista vacía (antes esta columna no tenía tarjeta ni
            // mensaje: quedaba un título suelto sobre el fondo negro).
            Column(
                Modifier
                    .fillMaxHeight()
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
                    LazyColumn(Modifier.weight(1f)) {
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
                    Text("Cuenta: $selected", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(Modifier.weight(1f)) {
                        items(order?.items ?: emptyList()) { line ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${line.qty}× ${line.name}")
                                Text(money(line.qty * line.price))
                            }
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
    )

        // Igual que .fab-quick-sale en la web: un botón flotante en la esquina para cobrar
        // de una vez a alguien que no va a ocupar mesa, sin pasar por cocina.
        ExtendedFloatingActionButton(
            onClick = { showQuickSale = true },
            containerColor = Accent,
            contentColor = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            icon = { Text("🛍️") },
            text = { Text("Venta directa") }
        )
    }

    if (showQuickSale) {
        QuickSaleDialog(onDismiss = { showQuickSale = false })
    }
}

@Composable
private fun QuickSaleDialog(onDismiss: () -> Unit) {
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
    var done by remember { mutableStateOf(false) }

    val taxRate = config?.taxRate ?: 0.16
    val subtotal = cart.sumOf { it.qty * it.price }
    val tax = subtotal * taxRate
    val total = subtotal + tax
    val bcvRate = manualBcvRate(config)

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

    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Surface)
                .padding(16.dp)
        ) {
            if (done) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Venta registrada", style = MaterialTheme.typography.titleLarge, color = Ok)
                    Spacer(Modifier.height(8.dp))
                    Text("${money(total)} · $method", color = Light)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                        Text("Cerrar")
                    }
                }
            } else {
            AdaptiveTwoPane(
                breakpoint = 480.dp,
                firstWeight = 1.3f,
                secondWeight = 1f,
                first = {
                    // Scroll propio en vez de "weight(1f)" contra el alto ya repartido con
                    // "second": dentro de un diálogo (alto acotado a 620dp) ese reparto podía
                    // dejar la grilla de categorías recortada a mitad de la última fila — se
                    // veía la tarjeta de color pero sin ícono/texto/conteo, porque esos
                    // quedaban debajo del borde recortado (mismo problema que en Mesas).
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Text("🛍️ Venta directa", style = MaterialTheme.typography.titleMedium, color = Light)
                    Text(
                        "Para un cliente que no va a ocupar mesa: cobra de una vez, sin pasar por cocina.",
                        color = Muted, style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    // Igual que .cat-grid/.cat-chip en la web: bloques de color de 3
                    // columnas con ícono + nombre + conteo (ya no los FilterChip chicos).
                    CategoryTileGrid(
                        categories = categories,
                        counts = categories.associateWith { c -> menu.count { it.category == c } },
                        selected = category,
                        countLabel = { "$it" },
                        onSelect = { category = it }
                    )
                    Spacer(Modifier.height(10.dp))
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
                            ) {
                                ProductImage(
                                    image = item.image,
                                    modifier = Modifier.fillMaxWidth().height(80.dp)
                                )
                                Column(Modifier.padding(10.dp)) {
                                    Text(item.name, color = Light, style = MaterialTheme.typography.labelMedium)
                                    Text(money(item.price), color = Accent, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    }
                },
                second = {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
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
                    Spacer(Modifier.height(10.dp))
                    val qsCanCharge = cart.isNotEmpty() && !charging &&
                        (!splitMode || kotlin.math.abs(splitLinesTotalUSD(splitLines, bcvRate) - total) < 0.01)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = qsCanCharge,
                            onClick = {
                                charging = true; error = null
                                val chargeMethod = if (splitMode) {
                                    splitMethodSummary(splitLines.filter { (it.amount.toDoubleOrNull() ?: 0.0) > 0 })
                                } else method
                                val payload = if (splitMode) splitPaymentsPayload(splitLines, bcvRate) else null
                                scope.launch {
                                    try {
                                        repo.directSale(cart, chargeMethod, payload)
                                        method = chargeMethod
                                        done = true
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
            )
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
