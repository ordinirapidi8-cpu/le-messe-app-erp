package com.ordinirapidi.pos.ui.mesas

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ordinirapidi.pos.data.ComboItem
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.InventoryItem
import com.ordinirapidi.pos.data.MenuItem
import com.ordinirapidi.pos.data.OrderLine
import com.ordinirapidi.pos.data.RecipeLine
import com.ordinirapidi.pos.data.RestaurantConfig
import com.ordinirapidi.pos.data.RestaurantTable
import com.ordinirapidi.pos.data.BcvRateProvider
import com.ordinirapidi.pos.data.effectiveBcvRate
import com.ordinirapidi.pos.print.buildComandaText
import com.ordinirapidi.pos.print.buildCuentaText
import com.ordinirapidi.pos.print.groupOrderForPrinters
import com.ordinirapidi.pos.print.tryAutoPrintComanda
import com.ordinirapidi.pos.print.tryAutoPrintFactura
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * El carrito de cada mesa se arma localmente (como en la demo web) y solo
 * se escribe en Firestore cuando el mesero pulsa "Enviar a cocina".
 */
class MesasViewModel : ViewModel() {
    private val repo = FirestoreRepository()

    val tables: StateFlow<List<RestaurantTable>> =
        repo.tables().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val menu: StateFlow<List<MenuItem>> =
        repo.menu().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val restaurantConfig: StateFlow<RestaurantConfig?> =
        repo.restaurantConfig().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Insumos del inventario, para el selector de "Receta" del formulario de producto (ver
    // #recipe-rows en la web).
    val inventory: StateFlow<List<InventoryItem>> =
        repo.inventory().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var selectedTableId by mutableStateOf("m1")
        private set

    // Igual que selectedZone/ZONES en la web: el salón se divide en "Comedor"/"Patio" y el
    // grid de mesas muestra solo la zona activa.
    var selectedZone by mutableStateOf("Comedor")
        private set

    fun selectZone(zone: String) {
        selectedZone = zone
    }

    fun addTable() {
        viewModelScope.launch { repo.addTable(selectedZone) }
    }

    // ---------------- Menú: productos y categorías (igual que menu-admin-bar en la web,
    // visible solo para admin arriba de la grilla de categorías del pedido) ----------------
    fun saveMenuItem(
        id: String?,
        name: String,
        category: String,
        station: String,
        price: Double,
        description: String,
        image: String?,
        recipe: List<RecipeLine> = emptyList(),
        isCombo: Boolean = false,
        comboItems: List<ComboItem> = emptyList()
    ) {
        viewModelScope.launch {
            repo.saveMenuItem(id, name, category, station, price, description, image, recipe, isCombo, comboItems)
        }
    }

    fun deleteMenuItem(id: String) {
        viewModelScope.launch { repo.deleteMenuItem(id) }
    }

    // ---------------- Mesas: eliminar / mover-fusionar (igual que deleteTable()/
    // confirmMoveTableSelection() en la web) ----------------
    fun deleteTable(tableId: String) {
        viewModelScope.launch {
            repo.deleteTable(tableId)
            if (selectedTableId == tableId) selectedTableId = ""
        }
    }

    fun mergeTables(primaryId: String, sourceIds: List<String>) {
        viewModelScope.launch {
            repo.mergeTables(primaryId, sourceIds)
            if (sourceIds.contains(selectedTableId)) selectedTableId = primaryId
        }
    }

    // ---------------- Mesas: "Dar la cuenta" (ticket no fiscal con el monto a pagar, para
    // que el cliente lo vea sin tener que ir a Caja a preguntar — ver buildCuentaText) ----------------
    fun darLaCuenta(tableId: String, tableLabel: String, context: Context) {
        viewModelScope.launch {
            val order = repo.getOrder(tableId)
            val items = order?.items.orEmpty()
            if (items.isEmpty()) {
                Toast.makeText(context, "Esta mesa todavía no tiene un pedido enviado.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val taxRate = restaurantConfig.value?.taxRate ?: 0.16
            val subtotal = items.sumOf { it.qty * it.price }
            val tax = subtotal * taxRate
            val total = subtotal + tax
            val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy hh:mm a", java.util.Locale("es", "VE")).format(java.util.Date())
            val text = buildCuentaText(
                restaurantName = restaurantConfig.value?.name?.ifBlank { null } ?: "Restaurant ERP",
                tableLabel = tableLabel,
                dateStr = dateStr,
                items = items,
                subtotal = subtotal,
                tax = tax,
                total = total,
                bcvRate = effectiveBcvRate(restaurantConfig.value, BcvRateProvider.apiRate.value)
            )
            val printer = repo.printers().first().firstOrNull { it.type == "factura" }
            val ok = tryAutoPrintFactura(context, printer, text)
            val msg = if (ok) "🧾 Cuenta enviada a imprimir." else "No se pudo imprimir la cuenta automáticamente (revisa la tickera configurada en Config → Impresoras)."
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    fun updateMenuItemImage(id: String, image: String?) {
        viewModelScope.launch { repo.updateMenuItemImage(id, image) }
    }

    fun renameCategory(oldName: String, newName: String) {
        viewModelScope.launch { repo.renameCategory(oldName, newName) }
    }

    /** moveTarget null = borra también los productos de esa categoría. */
    fun deleteCategory(category: String, moveTarget: String?) {
        viewModelScope.launch { repo.deleteCategory(category, moveTarget) }
    }

    private val _draftOrders = MutableStateFlow<Map<String, List<OrderLine>>>(emptyMap())
    val draftOrders: StateFlow<Map<String, List<OrderLine>>> = _draftOrders

    private val _lastSent = MutableStateFlow<String?>(null)
    val lastSent: StateFlow<String?> = _lastSent

    fun selectTable(id: String) {
        selectedTableId = id
        _lastSent.value = null
    }

    fun addItem(item: MenuItem) {
        val current = _draftOrders.value.toMutableMap()
        val lines = current[selectedTableId]?.toMutableList() ?: mutableListOf()
        val idx = lines.indexOfFirst { it.name == item.name }
        if (idx >= 0) {
            lines[idx] = lines[idx].copy(qty = lines[idx].qty + 1)
        } else {
            lines.add(OrderLine(name = item.name, qty = 1, price = item.price, description = item.description))
        }
        current[selectedTableId] = lines
        _draftOrders.value = current
    }

    fun removeLine(index: Int) {
        val current = _draftOrders.value.toMutableMap()
        val lines = current[selectedTableId]?.toMutableList() ?: return
        if (index in lines.indices) lines.removeAt(index)
        current[selectedTableId] = lines
        _draftOrders.value = current
    }

    /** Resta una unidad (si llega a 0, quita la línea entera) en vez de borrar todo el
     * producto y tener que agregarlo de nuevo. */
    fun decrementLine(index: Int) {
        val current = _draftOrders.value.toMutableMap()
        val lines = current[selectedTableId]?.toMutableList() ?: return
        if (index !in lines.indices) return
        val line = lines[index]
        if (line.qty > 1) lines[index] = line.copy(qty = line.qty - 1) else lines.removeAt(index)
        current[selectedTableId] = lines
        _draftOrders.value = current
    }

    /** [context] solo hace falta para la impresión Bluetooth (verifica el permiso
     * BLUETOOTH_CONNECT); se guarda el applicationContext, nunca el de la Activity, porque
     * la impresión sigue corriendo en viewModelScope después de que se vuelva a la pantalla. */
    fun sendToKitchen(tableLabel: String, context: Context) {
        val lines = _draftOrders.value[selectedTableId].orEmpty()
        if (lines.isEmpty()) return
        val menuByName = menu.value.associateBy { it.name }
        val tableId = selectedTableId
        val appContext = context.applicationContext
        viewModelScope.launch {
            repo.sendOrderToKitchen(tableId, tableLabel, lines, menuByName)
            // Igual que send-kitchen-btn en la web: apenas se envía el pedido, se imprime la
            // comanda directo en la tickera de Cocina y/o Bar que corresponda, sin que nadie
            // tenga que tocar nada — comida y bebidas preparadas van a Cocina, refrescos/
            // cervezas/licores (station "Bebidas") van al Bar. Si una tickera no tiene
            // conexión directa configurada (o falla), el pedido ya quedó en kitchenTickets
            // de todas formas: un fallo de impresión nunca bloquea el envío del pedido.
            val printers = repo.printers().first()
            val groups = groupOrderForPrinters(lines, menuByName, printers)
            groups.forEach { group ->
                if (group.printer != null) {
                    tryAutoPrintComanda(appContext, group.printer, buildComandaText(tableLabel, group.items))
                }
            }
        }
        val current = _draftOrders.value.toMutableMap()
        current[tableId] = emptyList()
        _draftOrders.value = current
        _lastSent.value = tableLabel
    }
}
