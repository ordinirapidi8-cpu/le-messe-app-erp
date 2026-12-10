package com.ordinirapidi.pos.ui.cocina

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.KitchenTicket
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

    fun advance(ticket: KitchenTicket, nextStatus: Long) {
        viewModelScope.launch { repo.advanceTicket(ticket.id, nextStatus) }
    }

    fun markDelivered(ticket: KitchenTicket) {
        viewModelScope.launch { repo.advanceTicket(ticket.id, 3L) }
    }
}
