package com.ordinirapidi.pos.ui.cocina

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ordinirapidi.pos.data.KitchenTicket
import com.ordinirapidi.pos.ui.theme.Info
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted
import com.ordinirapidi.pos.ui.theme.Ok
import com.ordinirapidi.pos.ui.theme.Warn

private val STATUS_LABEL = listOf("Pendiente", "En preparación", "Listo")
private fun statusColor(status: Long) = when (status.toInt()) {
    0 -> Warn
    1 -> Info
    else -> Ok
}

/** Pantalla de Cocina: todas las estaciones excepto Bebidas (esas son de Bar). */
@Composable
fun CocinaScreen(role: String?, vm: CocinaViewModel = viewModel()) {
    StationBoardScreen(
        stations = listOf("Parrilla", "Fritos", "Sopas", "Postres"),
        role = role,
        vm = vm,
        emptyBoardMsg = "Sin pedidos pendientes en cocina."
    )
}

/** Pantalla de Bar: solo la estación Bebidas. */
@Composable
fun BarScreen(role: String?, vm: CocinaViewModel = viewModel()) {
    StationBoardScreen(
        stations = listOf("Bebidas"),
        role = role,
        vm = vm,
        emptyBoardMsg = "Sin pedidos pendientes en barra."
    )
}

/**
 * Tablero de comandas compartido por Cocina y Bar (ver renderStationBoard en
 * docs/index.html): cocina/bar tocan la tarjeta para avanzar Pendiente → En preparación →
 * Listo; el mesero/admin ven un botón "Entregado" cuando ya está Listo. Un ticket entregado
 * o anulado sale del tablero.
 */
@Composable
private fun StationBoardScreen(
    stations: List<String>,
    role: String?,
    vm: CocinaViewModel,
    emptyBoardMsg: String
) {
    val tickets by vm.tickets.collectAsState()
    val canOnlyAdvanceToListo = role == "cocina" || role == "bar"

    // LazyRow con columnas de ancho fijo (con scroll horizontal) en vez de un Row con
    // weight(1f) por estación: así se ve igual en celular y en tablet, sea horizontal o
    // vertical — con weight(1f), 4 estaciones en un celular en vertical quedaban
    // imposibles de leer.
    LazyRow(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(stations) { station ->
            val stationTickets = tickets.filter { it.station == station && it.status < 3 && !it.cancelled }
            Column(
                Modifier
                    .then(if (stations.size == 1) Modifier.fillParentMaxWidth() else Modifier.width(280.dp))
                    .fillMaxHeight()
            ) {
                Text(
                    "$station (${stationTickets.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = Muted
                )
                Spacer(Modifier.height(10.dp))
                if (stationTickets.isEmpty()) {
                    Text(emptyBoardMsg, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn {
                    items(stationTickets, key = { it.id }) { ticket ->
                        TicketCard(ticket, canOnlyAdvanceToListo, role, vm)
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketCard(
    ticket: KitchenTicket,
    canOnlyAdvanceToListo: Boolean,
    role: String?,
    vm: CocinaViewModel
) {
    // Igual que .ticket.status-N en docs/index.html: fondo con un tinte suave del color de
    // estado y una franja sólida del mismo color a la izquierda (en vez de un borde
    // completo alrededor de toda la tarjeta).
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(statusColor(ticket.status).copy(alpha = 0.16f))
            .then(
                if (ticket.status < 2) Modifier.clickable {
                    val next = (ticket.status + 1).coerceAtMost(if (canOnlyAdvanceToListo) 2L else 3L)
                    vm.advance(ticket, next)
                } else Modifier
            )
    ) {
        Box(
            Modifier
                .width(5.dp)
                .fillMaxHeight()
                .background(statusColor(ticket.status))
        )
        Column(Modifier.padding(12.dp)) {
            Text(ticket.tableLabel, color = Light, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            Text(ticket.items, color = Muted, style = MaterialTheme.typography.bodySmall)
            if (ticket.note.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(ticket.note, color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                STATUS_LABEL[ticket.status.toInt().coerceIn(0, 2)],
                color = statusColor(ticket.status),
                style = MaterialTheme.typography.labelSmall
            )
            // Cocina/Bar solo avanzan hasta "Listo"; el mesero (o el admin) confirma la
            // entrega a la mesa con este botón aparte.
            if (ticket.status.toInt() == 2 && (role == "mesero" || role == "admin")) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = { vm.markDelivered(ticket) }) {
                    Text("✅ Entregado a la mesa")
                }
            }
        }
    }
}
