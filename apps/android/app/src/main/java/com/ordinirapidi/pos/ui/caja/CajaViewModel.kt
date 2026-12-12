package com.ordinirapidi.pos.ui.caja

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.Order
import com.ordinirapidi.pos.data.OrderLine
import com.ordinirapidi.pos.data.RestaurantConfig
import com.ordinirapidi.pos.data.RestaurantTable
import com.ordinirapidi.pos.data.BcvRateProvider
import com.ordinirapidi.pos.data.effectiveBcvRate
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

    // Correlativo de "Documento" del cobro recién hecho (ver recordPayment, que ahora
    // devuelve el número de nextInvoiceNumber() en vez del id del payment) — igual que
    // lastInvoice.invoiceNo en docs/index.html, formateado con formatInvoiceNo().
    private val _lastInvoiceNumber = MutableStateFlow<Long?>(null)
    val lastInvoiceNumber: StateFlow<Long?> = _lastInvoiceNumber

    fun select(tableId: String) {
        _selected.value = tableId
        _paid.value = false
        _lastInvoiceNumber.value = null
        viewModelScope.launch { _order.value = repo.getOrder(tableId) }
    }

    fun charge(method: String, splitPayments: List<Map<String, Any>>? = null) {
        val tableId = _selected.value ?: return
        val items = _order.value?.items ?: return
        if (items.isEmpty()) return
        val table = tables.value.find { it.id == tableId }
        val tableLabel = table?.label ?: tableId
        // Igual que tableZone() en la web: la zona ACTUAL de la mesa (Comedor/Patio), no la
        // que tenía cuando se abrió — para que el Corte Z sepa en qué canal cae esta venta.
        val channel = table?.zone ?: "Comedor"
        val subtotal = items.sumOf { it.qty * it.price }
        val tax = subtotal * (restaurantConfig.value?.taxRate ?: 0.16)
        val total = subtotal + tax
        viewModelScope.launch {
            val bcvRate = effectiveBcvRate(restaurantConfig.value, BcvRateProvider.apiRate.value)
            val invoiceNumber = repo.recordPayment(tableId, tableLabel, channel, items, subtotal, tax, total, method, bcvRate = bcvRate, splitPayments = splitPayments)
            _lastInvoiceNumber.value = invoiceNumber
            _paid.value = true
        }
    }

    /** Igual que "cajaOrder = {...cajaOrder, items: remainingItems}" en la web, justo después
     * de confirmSplitBillPayment: la cuenta sigue abierta en la misma mesa con lo que falte
     * por cobrar (si queda algo). El comprobante "(parte)" ya lo arma y muestra el propio
     * SplitBillDialog (ver onCharged en CajaScreen) — acá solo se refleja el pedido recortado
     * para que la cuenta abierta (lista de ítems/Subtotal/Total) quede al día. "paid" (la
     * pantalla de "Pago registrado") no se toca acá a propósito: si no queda nada por cobrar,
     * CajaScreen decide ir a "Nueva cuenta" recién cuando el usuario cierra el comprobante,
     * no antes — ver splitBillFullyPaid en CajaScreen. */
    fun applySplitBillCharge(remainingItems: List<OrderLine>) {
        _order.value = _order.value?.copy(items = remainingItems, status = if (remainingItems.isEmpty()) "cerrado" else "enviado")
    }

    fun reset() {
        _paid.value = false
        _selected.value = null
        _order.value = null
        _lastInvoiceNumber.value = null
    }
}
