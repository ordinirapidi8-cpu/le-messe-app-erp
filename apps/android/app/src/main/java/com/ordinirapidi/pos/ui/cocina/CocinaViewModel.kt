package com.ordinirapidi.pos.ui.cocina

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.KitchenTicket
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CocinaViewModel : ViewModel() {
    private val repo = FirestoreRepository()

    val tickets: StateFlow<List<KitchenTicket>> =
        repo.kitchenTickets().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun advance(ticket: KitchenTicket) {
        viewModelScope.launch { repo.advanceTicket(ticket.id, ticket.status) }
    }
}
