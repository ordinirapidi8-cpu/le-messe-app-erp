package com.ordinirapidi.pos.ui.caja

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.MenuItem
import com.ordinirapidi.pos.data.OrderLine
import com.ordinirapidi.pos.data.bsSubline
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
import kotlinx.coroutines.launch
import java.util.Locale

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
private fun pct(rate: Double): String {
    val p = rate * 100
    return if (p == p.toInt().toDouble()) "${p.toInt()}" else String.format(Locale.US, "%.1f", p)
}
// Igual que PAYMENT_METHODS en la web (docs/index.html): antes acá faltaba "Dólar
// efectivo" (cobro en dólares físicos, distinto de "Tarjeta crédito" que si admite Bs/US$).
// "Pago mixto" (dividir una cuenta entre varios métodos/monedas) queda afuera por ahora —
// es una función aparte, no solo un método más de esta lista.
private val METHODS = listOf("Efectivo", "Dólar efectivo", "Tarjeta débito", "Tarjeta crédito", "Pago móvil", "Transferencia", "Otros")

@Composable
fun CajaScreen(vm: CajaViewModel = viewModel()) {
    val tables by vm.tables.collectAsState()
    val selected by vm.selected.collectAsState()
    val order by vm.order.collectAsState()
    val paid by vm.paid.collectAsState()
    val config by vm.restaurantConfig.collectAsState()
    var method by remember { mutableStateOf(METHODS.first()) }
    var showQuickSale by remember { mutableStateOf(false) }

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
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) AccentSoft else Surface2)
                                    .border(1.dp, if (isSel) Accent else Border, RoundedCornerShape(10.dp))
                                    .clickable { vm.select(table.id) }
                                    .padding(12.dp)
                            ) {
                                Text(table.label, style = MaterialTheme.typography.titleSmall)
                                Text(table.status, style = MaterialTheme.typography.bodySmall, color = Muted)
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
                    Text("Método de pago", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    PaymentMethodGrid(method) { method = it }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { vm.charge(method) },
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
                    Text("Método de pago", color = Muted, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    PaymentMethodGrid(method) { method = it }
                    if (error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(error!!, color = Crit, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = cart.isNotEmpty() && !charging,
                            onClick = {
                                charging = true; error = null
                                scope.launch {
                                    try {
                                        repo.directSale(cart, method)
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
