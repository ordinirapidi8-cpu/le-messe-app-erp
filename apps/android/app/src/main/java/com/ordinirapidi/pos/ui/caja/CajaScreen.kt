package com.ordinirapidi.pos.ui.caja

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ordinirapidi.pos.ui.components.AdaptiveTwoPane
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.AccentSoft
import com.ordinirapidi.pos.ui.theme.Border
import com.ordinirapidi.pos.ui.theme.Muted
import com.ordinirapidi.pos.ui.theme.Ok
import com.ordinirapidi.pos.ui.theme.Surface2
import java.util.Locale

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
private val METHODS = listOf("Efectivo", "Tarjeta débito", "Tarjeta crédito", "Pago móvil", "Transferencia", "Otros")

@Composable
fun CajaScreen(vm: CajaViewModel = viewModel()) {
    val tables by vm.tables.collectAsState()
    val selected by vm.selected.collectAsState()
    val order by vm.order.collectAsState()
    val paid by vm.paid.collectAsState()
    var method by remember { mutableStateOf(METHODS.first()) }

    val cuentas = tables.filter { it.status != "libre" }
    val subtotal = order?.items?.sumOf { it.qty * it.price } ?: 0.0
    val tax = subtotal * 0.16
    val total = subtotal + tax

    AdaptiveTwoPane(
        modifier = Modifier.padding(16.dp),
        firstWeight = 1f,
        secondWeight = 1.5f,
        first = {
            Text("Cuentas por cobrar", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            LazyColumn {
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
        },
        second = {
            when {
                selected == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Selecciona una cuenta", color = Muted)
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
                        Text("IVA (16%)"); Text(money(tax))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total", style = MaterialTheme.typography.titleMedium)
                        Text(money(total), style = MaterialTheme.typography.titleMedium)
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
    )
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
