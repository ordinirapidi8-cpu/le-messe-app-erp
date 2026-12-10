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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.Crit
import com.ordinirapidi.pos.ui.theme.Dark
import com.ordinirapidi.pos.ui.theme.Info
import com.ordinirapidi.pos.ui.theme.Ok
import java.util.Locale

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)

private fun statusColor(status: String) = when (status) {
    "ocupada" -> Accent
    "cuenta" -> Info
    else -> Ok
}

@Composable
fun MesasScreen(vm: MesasViewModel = viewModel()) {
    val tables by vm.tables.collectAsState()
    val menu by vm.menu.collectAsState()
    val drafts by vm.draftOrders.collectAsState()
    val lastSent by vm.lastSent.collectAsState()
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    val selectedId = vm.selectedTableId
    val selectedTable = tables.find { it.id == selectedId }
    val categories = menu.map { it.category }.distinct()
    val activeCategory = selectedCategory ?: categories.firstOrNull()
    val order = drafts[selectedId].orEmpty()
    val subtotal = order.sumOf { it.qty * it.price }
    val tax = subtotal * 0.16
    val total = subtotal + tax

    Row(Modifier.fillMaxSize().padding(16.dp)) {
        // Plano del salón
        Column(Modifier.fillMaxHeight().weight(2f)) {
            Text("Salón principal", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(tables, key = { it.id }) { table ->
                    val isSelected = table.id == selectedId
                    val color = statusColor(table.status)
                    Column(
                        Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (table.status == "libre") Color.White else color)
                            .border(
                                if (isSelected) 3.dp else 2.dp,
                                if (isSelected) Dark else color,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { vm.selectTable(table.id) }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        val textColor = if (table.status == "libre") color else Color.White
                        Text(table.label, color = textColor, style = MaterialTheme.typography.titleSmall)
                        Text(table.status, color = textColor, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Spacer(Modifier.width(16.dp))

        // Pedido de la mesa seleccionada
        Column(Modifier.fillMaxHeight().weight(1.3f)) {
            Text(
                "Pedido — ${selectedTable?.label ?: selectedId}",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    FilterChip(
                        selected = cat == activeCategory,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(menu.filter { it.category == activeCategory }) { item: MenuItem ->
                    ListItem(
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
                            color = Dark.copy(alpha = 0.5f)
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
                        Text("IVA (16%)"); Text(money(tax))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total", style = MaterialTheme.typography.titleSmall)
                        Text(money(total), style = MaterialTheme.typography.titleSmall)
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
    }
}
