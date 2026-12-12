package com.ordinirapidi.pos.ui.config

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.InventoryItem
import com.ordinirapidi.pos.data.License
import com.ordinirapidi.pos.data.MenuItem
import com.ordinirapidi.pos.data.Payment
import com.ordinirapidi.pos.data.PendingPurchaseImportRow
import com.ordinirapidi.pos.data.Printer
import com.ordinirapidi.pos.data.PurchaseCostMode
import com.ordinirapidi.pos.data.PurchaseOrder
import com.ordinirapidi.pos.data.RestaurantConfig
import com.ordinirapidi.pos.data.RestaurantTable
import com.ordinirapidi.pos.data.StaffMember
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date

/** Todo lo que necesita la pantalla de Configuración (ver view-config en docs/index.html):
 * un único ViewModel para sus 9 secciones, igual que la web app junta todo en el mismo
 * restaurantConfig/staff/menu/inventory que ya se cargan al entrar. */
class ConfigViewModel : ViewModel() {
    private val repo = FirestoreRepository()

    val restaurantConfig: StateFlow<RestaurantConfig?> =
        repo.restaurantConfig().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val staff: StateFlow<List<StaffMember>> =
        repo.staff().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val menu: StateFlow<List<MenuItem>> =
        repo.menu().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val inventory: StateFlow<List<InventoryItem>> =
        repo.inventory().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val printers: StateFlow<List<Printer>> =
        repo.printers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Para el Corte Z ("Ventas por canal"): resolver la zona ACTUAL de la mesa de un pago
    // viejo que no tiene el campo channel todavía — igual que tableZone()/ZONES en la web.
    val tables: StateFlow<List<RestaurantTable>> =
        repo.tables().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _license = MutableStateFlow<License?>(null)
    val license: StateFlow<License?> = _license

    // Uid del admin principal — ver RolesScreen/"👑 Admin principal" más abajo.
    private val _principalAdminUid = MutableStateFlow<String?>(null)
    val principalAdminUid: StateFlow<String?> = _principalAdminUid

    init {
        viewModelScope.launch { _license.value = repo.license() }
        viewModelScope.launch { _principalAdminUid.value = repo.principalAdminUid() }
    }

    fun claimPrincipalAdmin(uid: String, onDone: (Throwable?) -> Unit) {
        viewModelScope.launch {
            try {
                repo.claimPrincipalAdmin(uid)
                _principalAdminUid.value = uid
                onDone(null)
            } catch (e: Exception) {
                onDone(e)
            }
        }
    }

    // ---------------- Empresa / PIN / Módulo de Bar ----------------
    fun saveCompany(name: String, rif: String, address: String, phone: String, taxRatePercent: Double) {
        viewModelScope.launch {
            repo.updateRestaurantConfig(
                mapOf(
                    "name" to name, "rif" to rif, "address" to address,
                    "phone" to phone, "taxRate" to taxRatePercent / 100.0
                )
            )
        }
    }

    // Igual que companyRateMode==="manual" en la web: solo guarda una fecha nueva si la tasa
    // realmente cambió, para no "refrescar" la vigencia sin querer (ver company-settings-save-btn).
    fun saveManualRate(rate: Double) {
        viewModelScope.launch {
            val current = restaurantConfig.value
            val payload = mutableMapOf<String, Any?>("rateMode" to "manual", "manualRate" to rate)
            if (current?.manualRate != rate || current?.rateMode != "manual") {
                payload["manualRateAt"] = java.text.SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US
                ).format(java.util.Date())
            }
            repo.updateRestaurantConfig(payload)
        }
    }

    fun savePin(pin: String) {
        viewModelScope.launch { repo.updateRestaurantConfig(mapOf("closePin" to pin.ifBlank { null })) }
    }

    fun saveBarModule(enabled: Boolean, stations: List<String>) {
        viewModelScope.launch {
            repo.updateRestaurantConfig(
                mapOf("barEnabled" to enabled, "barStations" to stations.ifEmpty { listOf("Bebidas") })
            )
        }
    }

    // ---------------- Roles de usuario ----------------
    fun createStaff(email: String, password: String, name: String, role: String, onDone: (Throwable?) -> Unit) {
        viewModelScope.launch {
            try {
                repo.createStaffAccount(email, password, name, role)
                onDone(null)
            } catch (e: Exception) {
                onDone(e)
            }
        }
    }

    fun changeStaffRole(uid: String, role: String) {
        viewModelScope.launch { repo.updateStaffRole(uid, role) }
    }

    fun deleteStaff(uid: String, onDone: (Throwable?) -> Unit) {
        viewModelScope.launch {
            try {
                repo.deleteStaffAccess(uid)
                onDone(null)
            } catch (e: Exception) {
                onDone(e)
            }
        }
    }

    // ---------------- Insumos y compras ----------------
    fun addInventoryItem(name: String, category: String, unit: String, min: Double, stock: Double) {
        viewModelScope.launch { repo.addInventoryItem(name, category, unit, min, stock) }
    }

    fun registerPurchase(item: InventoryItem, quantity: Double, totalCost: Double, supplier: String?, createdBy: String) {
        viewModelScope.launch { repo.registerPurchase(item, quantity, totalCost, supplier, createdBy) }
    }

    /** "Compra del distribuidor" (import masivo aditivo, CSV) — ver PurchaseImportCsv.kt. */
    fun registerPurchaseImportBatch(
        rows: List<PendingPurchaseImportRow>,
        costMode: PurchaseCostMode,
        globalSupplier: String?,
        createdBy: String,
        onDone: (Throwable?) -> Unit
    ) {
        viewModelScope.launch {
            try {
                repo.registerPurchaseImportBatch(rows, costMode, globalSupplier, createdBy)
                onDone(null)
            } catch (e: Exception) {
                onDone(e)
            }
        }
    }

    // Igual que lastPurchaseRows en la web (se llena al abrir Insumos, ver InsumosScreen),
    // para el botón "📤 Exportar compras (CSV)" — no es un listener en vivo, se recarga cada
    // vez que se llama loadPurchaseHistory().
    private val _purchaseHistory = MutableStateFlow<List<PurchaseOrder>>(emptyList())
    val purchaseHistory: StateFlow<List<PurchaseOrder>> = _purchaseHistory

    fun loadPurchaseHistory() {
        viewModelScope.launch { _purchaseHistory.value = repo.recentPurchaseOrders() }
    }

    // ---------------- Impresoras ----------------
    fun addPrinter(name: String, type: String, stations: List<String>, ip: String?, connType: String?, port: Long?, mac: String?) {
        viewModelScope.launch { repo.addPrinter(name, type, stations, ip, connType, port, mac) }
    }

    fun updatePrinter(id: String, name: String, type: String, stations: List<String>, ip: String?, connType: String?, port: Long?, mac: String?) {
        viewModelScope.launch { repo.updatePrinter(id, name, type, stations, ip, connType, port, mac) }
    }

    fun deletePrinter(id: String) {
        viewModelScope.launch { repo.deletePrinter(id) }
    }

    // ---------------- Ventas / Reportes ----------------
    private val _rangePayments = MutableStateFlow<List<Payment>>(emptyList())
    val rangePayments: StateFlow<List<Payment>> = _rangePayments

    fun loadRange(from: Date, to: Date) {
        viewModelScope.launch { _rangePayments.value = repo.paymentsBetween(from, to) }
    }
}

// ---------------- Rangos de fecha compartidos por Ventas y Reportes ----------------
fun startOfToday(): Date = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.time

fun endOfToday(): Date = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
}.time

fun startOfWeek(): Date = Calendar.getInstance().apply {
    firstDayOfWeek = Calendar.MONDAY
    set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.time

fun startOfMonth(): Date = Calendar.getInstance().apply {
    set(Calendar.DAY_OF_MONTH, 1)
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.time
