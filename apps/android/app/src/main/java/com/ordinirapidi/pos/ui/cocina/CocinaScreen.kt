package com.ordinirapidi.pos.ui.cocina

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ordinirapidi.pos.ui.theme.Dark
import com.ordinirapidi.pos.ui.theme.Info
import com.ordinirapidi.pos.ui.theme.Ok
import com.ordinirapidi.pos.ui.theme.Warn

private val STATUS_LABEL = listOf("Pendiente", "En preparación", "Listo")
private fun statusColor(status: Long) = when (status.toInt()) {
    0 -> Warn
    1 -> Info
    else -> Ok
}

@Composable
fun CocinaScreen(vm: CocinaViewModel = viewModel()) {
    val tickets by vm.tickets.collectAsState()
    val stations = listOf("Parrilla", "Fritos", "Bebidas", "Postres")

    Row(Modifier.fillMaxSize().padding(16.dp)) {
        stations.forEach { station ->
            Column(Modifier.weight(1f).fillMaxHeight().padding(end = 8.dp)) {
                Text(
                    station,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFF8A8178)
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn {
                    items(tickets.filter { it.station == station }, key = { it.id }) { ticket ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Dark)
                                .border(2.dp, statusColor(ticket.status), RoundedCornerShape(12.dp))
                                .clickable { vm.advance(ticket) }
                                .padding(12.dp)
                        ) {
                            Text(
                                ticket.tableLabel,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                ticket.items,
                                color = Color(0xFFD8CFC2),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                STATUS_LABEL[ticket.status.toInt().coerceIn(0, 2)],
                                color = statusColor(ticket.status),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}
