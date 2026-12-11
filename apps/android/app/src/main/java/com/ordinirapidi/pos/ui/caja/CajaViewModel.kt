package com.ordinirapidi.pos.ui.caja

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.Order
import com.ordinirapidi.pos.data.RestaurantConfig
import com.ordinirapidi.pos.data.RestaurantTable
import com.ordinirapidi.pos.data.manualBcvRate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CajaViewModel : ViewModel() {
    private val repo = FirestoreRepository()

    val tables: StateFlow<List<RestaurantTable>> =
        repo.tables().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val restaurantConfig: StateFlow<RestaurantConfig?> =
        repo.restaurantConfig().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selected = MutableStateFlow<String?>(null)
    val selected: StateFlow<String?> = _selected

    private val _order = MutableStateFlow<Order?>(null)
    val order: StateFlow<Order?> = _order

    private val _paid = MutableStateFlow(false)
    val paid: StateFlow<Boolean> = _paid

    // Id del payment recién creado (ver recordPayment, que devuelve paymentRef.id igual que
    // en la web) — hace falta para armar el número de documento de la factura ("F-" + los
    // últimos 6 caracteres), igual que lastInvoice.invoiceNo en docs/index.html.
    private val _lastPaymentId = MutableStateFlow<String?>(null)
    val lastPaymentId: StateFlow<String?> = _lastPaymentId

    fun select(tableId: String) {
        _selected.value = tableId
        _paid.value = false
        _lastPaymentId.value = null
        viewModelScope.launch { _order.value = repo.getOrder(tableId) }
    }

    fun charge(method: String, splitPayments: List<Map<String, Any>>? = null) {
        val tableId = _selected.value ?: return
        val items = _order.value?.items ?: return
        if (items.isEmpty()) return
        val tableLabel = tables.value.find { it.id == tableId }?.label ?: tableId
        val subtotal = items.sumOf { it.qty * it.price }
        val tax = subtotal * (restaurantConfig.value?.taxRate ?: 0.16)
        val total = subtotal + tax
        viewModelScope.launch {
            val id = repo.recordPayment(tableId, tableLabel, items, subtotal, tax, total, method, bcvRate = manualBcvRate(restaurantConfig.value), splitPayments = splitPayments)
            _lastPaymentId.value = id
            _paid.value = true
        }
    }

    fun reset() {
        _paid.value = false
        _selected.value = null
        _order.value = null
        _lastPaymentId.value = null
    }
}
