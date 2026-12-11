package com.ordinirapidi.pos.ui.mesas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ordinirapidi.pos.data.MenuItem
import com.ordinirapidi.pos.data.RestaurantTable
import com.ordinirapidi.pos.data.bsSubline
import com.ordinirapidi.pos.data.manualBcvRate
import com.ordinirapidi.pos.ui.components.AdaptiveTwoPane
import com.ordinirapidi.pos.ui.components.CategoryTileGrid
import com.ordinirapidi.pos.ui.components.ProductImage
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.Border
import com.ordinirapidi.pos.ui.theme.Crit
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted
import com.ordinirapidi.pos.ui.theme.Ok
import com.ordinirapidi.pos.ui.theme.Surface2
import com.ordinirapidi.pos.ui.theme.TableFresh
import com.ordinirapidi.pos.ui.theme.TableFreshBorder
import java.util.Locale

// Igual que ZONES=["Comedor","Patio"] en la web (docs/index.html).
private val ZONES = listOf("Comedor", "Patio")

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
private fun pct(rate: Double): String {
    val p = rate * 100
    return if (p == p.toInt().toDouble()) "${p.toInt()}" else String.format(Locale.US, "%.1f", p)
}

// Mismo umbral que elapsedMinutes()/tableColorClass() en docs/index.html: una mesa
// "ocupada" cambia de color según cuánto lleva abierta (recién abierta / un rato /
// bastante tiempo, hay que atenderla), y "cuenta" (pidieron la cuenta) siempre es verde,
// sin importar el tiempo.
private fun elapsedMinutes(table: RestaurantTable): Long? {
    val openedAt = table.openedAt ?: return null
    val diffMs = System.currentTimeMillis() - openedAt.toDate().time
    return (diffMs / 60000L).coerceAtLeast(0)
}

private data class TableStyle(val bg: Color, val border: Color, val text: Color, val label: String)

private fun tableStyle(table: RestaurantTable): TableStyle {
    if (table.status == "cuenta") return TableStyle(Ok, Ok, Color.White, "pedir cuenta")
    if (table.status != "ocupada") return TableStyle(Surface2, Border, Muted, "libre")

    val min = elapsedMinutes(table)
    val label = when {
        min == null -> table.status
        min < 60 -> "$min min"
        else -> "${min / 60}:${(min % 60).toString().padStart(2, '0')}"
    }
    return when {
        min == null || min < 15 -> TableStyle(TableFresh, TableFreshBorder, Color.White, label)
        min < 40 -> TableStyle(Accent, Accent, Color.White, label)
        else -> TableStyle(Crit, Crit, Color.White, label)
    }
}

@Composable
fun MesasScreen(role: String = "admin", vm: MesasViewModel = viewModel()) {
    val tables by vm.tables.collectAsState()
    val menu by vm.menu.collectAsState()
    val drafts by vm.draftOrders.collectAsState()
    val lastSent by vm.lastSent.collectAsState()
    val config by vm.restaurantConfig.collectAsState()
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    val selectedZone = vm.selectedZone
    val zoneTables = tables.filter { (it.zone.ifBlank { "Comedor" }) == selectedZone }
    val selectedId = vm.selectedTableId
    val selectedTable = tables.find { it.id == selectedId }
    val categories = menu.map { it.category }.distinct()
    val activeCategory = selectedCategory ?: categories.firstOrNull()
    val order = drafts[selectedId].orEmpty()
    val taxRate = config?.taxRate ?: 0.16
    val subtotal = order.sumOf { it.qty * it.price }
    val tax = subtotal * taxRate
    val total = subtotal + tax
    val bcvRate = manualBcvRate(config)

    AdaptiveTwoPane(
        modifier = Modifier.padding(16.dp),
        firstWeight = 2f,
        secondWeight = 1.3f,
        first = {
            // Igual que .zone-tab en la web: el salón se divide en Comedor/Patio, con la
            // cantidad de mesas de cada uno junto al nombre; "+ Mesa" solo para admin
            // (igual que add-table-btn, que la web solo muestra si isAdminNow).
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZONES.forEach { zone ->
                        val count = tables.count { (it.zone.ifBlank { "Comedor" }) == zone }
                        FilterChip(
                            selected = zone == selectedZone,
                            onClick = { vm.selectZone(zone) },
                            label = { Text("$zone ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Accent,
                                selectedLabelColor = Color.White,
                                containerColor = Surface2,
                                labelColor = Muted
                            )
                        )
                    }
                }
                if (role == "admin") {
                    FilledIconButton(onClick = { vm.addTable() }) {
                        Icon(Icons.Filled.Add, contentDescription = "Agregar mesa")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 76.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(zoneTables, key = { it.id }) { table ->
                    val isSelected = table.id == selectedId
                    val style = tableStyle(table)
                    Column(
                        Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(style.bg)
                            .border(
                                if (isSelected) 3.dp else 2.dp,
                                if (isSelected) Light else style.border,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { vm.selectTable(table.id) }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(table.label, color = style.text, style = MaterialTheme.typography.titleSmall)
                        Text(style.label, color = style.text, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        second = {
            // Pedido de la mesa seleccionada
            Text(
                "Pedido — ${selectedTable?.label ?: selectedId}",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(10.dp))
            // Igual que .cat-grid/.cat-chip en la web: bloques de color de 3 columnas con
            // ícono + nombre + conteo (ya no los FilterChip chicos).
            CategoryTileGrid(
                categories = categories,
                counts = categories.associateWith { c -> menu.count { it.category == c } },
                selected = activeCategory,
                countLabel = { "$it artículo${if (it == 1) "" else "s"}" },
                onSelect = { selectedCategory = it }
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(menu.filter { it.category == activeCategory }) { item: MenuItem ->
                    ListItem(
                        leadingContent = {
                            ProductImage(
                                image = item.image,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        },
                        headlineContent = { Text(item.name) },
                        supportingContent = { Text(money(item.price)) },
                        trailingContent = {
                            FilledIconButton(onClick = { vm.addItem(item) }) {
                                Icon(Icons.Filled.Add, contentDescription = "Agregar")
                            }
                        }
                    )
                    Divider()
                }
            }
            Spacer(Modifier.height(8.dp))
            Card {
                Column(Modifier.padding(12.dp)) {
                    if (order.isEmpty()) {
                        Text(
                            "Sin ítems todavía.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    } else {
                        order.forEachIndexed { index, line ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${line.qty}× ${line.name}")
                                Row {
                                    Text(money(line.qty * line.price))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "✕",
                                        color = Crit,
                                        modifier = Modifier.clickable { vm.removeLine(index) }
                                    )
                                }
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
                        Text("Total", style = MaterialTheme.typography.titleSmall)
                        Text(money(total), style = MaterialTheme.typography.titleSmall)
                    }
                    bsSubline(total, bcvRate)?.let { bs ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text(bs, color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { vm.sendToKitchen(selectedTable?.label ?: selectedId) },
                        enabled = order.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) {
                        Text("Enviar a cocina →")
                    }
                    if (lastSent != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Pedido de $lastSent enviado a cocina.",
                            color = Ok,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    )
}
