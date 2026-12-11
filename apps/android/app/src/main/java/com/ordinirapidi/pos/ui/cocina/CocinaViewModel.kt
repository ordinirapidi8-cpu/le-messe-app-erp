package com.ordinirapidi.pos.ui.cocina

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.KitchenTicket
import com.ordinirapidi.pos.data.MenuItem
import com.ordinirapidi.pos.data.RestaurantConfig
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Igual que BASE_STATIONS en la web (docs/index.html): estas 4 siempre se muestran, y
// cualquier estación nueva que el admin use al crear un producto (ej. "Asado", "Sopas")
// aparece automáticamente como columna adicional, en el orden en que se usó por primera vez.
private val BASE_STATIONS = listOf("Parrilla", "Fritos", "Bebidas", "Postres")

/** Igual que getStationList() en la web: BASE_STATIONS siempre, más cualquier estación extra
 * que se use en el menú (ej. "Sopas", "Asado"), en el orden en que se usó por primera vez.
 * Pública porque Config → Módulo de Bar también la necesita, para elegir qué estaciones son
 * del bar. */
fun allStationList(menu: List<MenuItem>): List<String> = stationList(menu)

private fun stationList(menu: List<MenuItem>): List<String> {
    val used = LinkedHashSet<String>()
    menu.forEach { if (it.station.isNotBlank()) used.add(it.station) }
    val extra = used.filterNot { BASE_STATIONS.contains(it) }
    return BASE_STATIONS + extra
}

private fun isBarModuleEnabled(config: RestaurantConfig?) = config?.barEnabled == true

private fun barStations(config: RestaurantConfig?): List<String> =
    config?.barStations?.takeIf { it.isNotEmpty() } ?: listOf("Bebidas")

/** Igual que getKitchenStationList() en la web: con el Módulo de Bar apagado, el tablero de
 * "Pedidos" (pestaña única) muestra TODAS las estaciones, bar incluido; con el módulo
 * encendido, las estaciones del bar se quitan de acá y pasan a su propio tablero. */
fun kitchenStationList(menu: List<MenuItem>, config: RestaurantConfig?): List<String> {
    val all = stationList(menu)
    if (!isBarModuleEnabled(config)) return all
    val bar = barStations(config)
    return all.filterNot { it in bar }
}

/** Igual que getBarStationList(): vacío mientras el Módulo de Bar esté apagado (sus pedidos
 * caen en Cocina/Pedidos mientras tanto). */
fun barStationList(menu: List<MenuItem>, config: RestaurantConfig?): List<String> {
    if (!isBarModuleEnabled(config)) return emptyList()
    val bar = barStations(config)
    return stationList(menu).filter { it in bar }
}

/**
 * Tablero de comandas, compartido por Cocina y Bar (que son la misma colección
 * kitchenTickets, filtrada por estación — ver CocinaScreen/BarScreen). Mismas reglas que la
 * web app (renderStationBoard en docs/index.html): cocina/bar solo avanzan
 * Pendiente(0) → En preparación(1) → Listo(2); el mesero o el admin confirman la entrega
 * (2 → 3), y un ticket "Entregado" o anulado sale del tablero.
 */
class CocinaViewModel : ViewModel() {
    private val repo = FirestoreRepository()

    val tickets: StateFlow<List<KitchenTicket>> =
        repo.kitchenTickets().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val menu: StateFlow<List<MenuItem>> =
        repo.menu().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val restaurantConfig: StateFlow<RestaurantConfig?> =
        repo.restaurantConfig().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun advance(ticket: KitchenTicket, nextStatus: Long) {
        viewModelScope.launch { repo.advanceTicket(ticket.id, nextStatus) }
    }

    fun markDelivered(ticket: KitchenTicket) {
        viewModelScope.launch { repo.advanceTicket(ticket.id, 3L) }
    }
}
