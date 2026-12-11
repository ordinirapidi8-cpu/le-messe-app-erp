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
import com.ordinirapidi.pos.ui.theme.stationColor
import com.ordinirapidi.pos.ui.theme.stationIcon

private val STATUS_LABEL = listOf("Pendiente", "En preparación", "Listo")
private fun statusColor(status: Long) = when (status.toInt()) {
    0 -> Warn
    1 -> Info
    else -> Ok
}

/** Pestaña "Pedidos" (así se llama siempre, aunque esta pantalla internamente es la de
 * Cocina): con el Módulo de Bar apagado muestra TODAS las estaciones, bar incluido; con el
 * módulo encendido, las de bar se van a su propia pestaña (ver BarScreen) y acá solo quedan
 * las de cocina — igual que getKitchenStationList() en la web. */
@Composable
fun CocinaScreen(role: String?, vm: CocinaViewModel = viewModel()) {
    val menu by vm.menu.collectAsState()
    val config by vm.restaurantConfig.collectAsState()
    StationBoardScreen(
        title = "🍳 Cocina — Pedidos en curso",
        stations = kitchenStationList(menu, config),
        role = role,
        vm = vm,
        emptyBoardMsg = "Sin pedidos pendientes.",
        emptyStationsMsg = "Sin estaciones de cocina."
    )
}

/** Pestaña "Bar": solo aparece cuando el Módulo de Bar está encendido en Configuración (ver
 * AppNav → Dest.Bar), con las estaciones que el admin asignó como propias del bar. */
@Composable
fun BarScreen(role: String?, vm: CocinaViewModel = viewModel()) {
    val menu by vm.menu.collectAsState()
    val config by vm.restaurantConfig.collectAsState()
    StationBoardScreen(
        title = "🍸 Bar — Pedidos en curso",
        stations = barStationList(menu, config),
        role = role,
        vm = vm,
        emptyBoardMsg = "Sin pedidos pendientes en barra.",
        emptyStationsMsg = "No hay estaciones asignadas al Bar todavía. Configúralas en Config → Módulo de Bar."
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
    title: String,
    stations: List<String>,
    role: String?,
    vm: CocinaViewModel,
    emptyBoardMsg: String,
    emptyStationsMsg: String
) {
    val tickets by vm.tickets.collectAsState()

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Light)
        Spacer(Modifier.height(12.dp))
        if (stations.isEmpty()) {
            Text(emptyStationsMsg, color = Muted, style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        // Igual que renderStationBoard en la web: cada estación es una franja de ANCHO
        // COMPLETO, una debajo de otra (se baja con el dedo para ver todas). Antes era un
        // LazyRow de columnas angostas con scroll horizontal — se veía bien en tablet pero en
        // celular tocaba descubrir que había que deslizar de lado para ver "Bebidas" o
        // "Sopas", que quedaban fuera de pantalla sin ningún indicio.
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(stations) { station ->
                val stationTickets = tickets.filter { it.station == station && it.status < 3 && !it.cancelled }
                Column(Modifier.fillMaxWidth()) {
                    // Igual que .station-header en la web: franja de color propio de la
                    // estación (no un color genérico) con ícono + nombre + conteo.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(stationColor(station))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${stationIcon(station)} $station",
                            color = androidx.compose.ui.graphics.Color.White,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            "${stationTickets.size}",
                            color = androidx.compose.ui.graphics.Color.White,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (stationTickets.isEmpty()) {
                        Text(emptyBoardMsg, color = Muted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        // Cada estación va dentro de un ítem del LazyColumn de afuera, así
                        // que acá va un Column normal (no otro LazyColumn anidado) — la
                        // cantidad de comandas a la vez por estación es chica.
                        stationTickets.forEach { ticket ->
                            TicketCard(ticket, role, vm)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketCard(
    ticket: KitchenTicket,
    role: String?,
    vm: CocinaViewModel
) {
    val status = ticket.status.toInt()
    // Igual que en la web: cocina/bar solo avanzan Pendiente → En preparación → Listo
    // tocando la tarjeta; el mesero (o el admin) confirma la entrega aparte, con su propio
    // botón, y no puede tocar la tarjeta para saltarse pasos de cocina.
    val canTapToAdvance = (role == "cocina" || role == "bar" || role == "admin") && status < 2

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
                if (canTapToAdvance) Modifier.clickable { vm.advance(ticket, ticket.status + 1) }
                else Modifier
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
                STATUS_LABEL[status.coerceIn(0, 2)],
                color = statusColor(ticket.status),
                style = MaterialTheme.typography.labelSmall
            )
            // Cocina/Bar solo avanzan hasta "Listo"; el mesero (o el admin) confirma la
            // entrega a la mesa con este botón aparte.
            if (status == 2 && (role == "mesero" || role == "admin")) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = { vm.markDelivered(ticket) }) {
                    Text("✅ Entregado a la mesa")
                }
            } else if (role == "cocina" || role == "bar") {
                if (status == 2) {
                    Spacer(Modifier.height(4.dp))
                    Text("Esperando al mesero…", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            } else if (role == "mesero" && status < 2) {
                Spacer(Modifier.height(4.dp))
                Text("Todavía en cocina…", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
