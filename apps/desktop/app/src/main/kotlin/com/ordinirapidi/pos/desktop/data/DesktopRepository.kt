// Capa de datos para escritorio: mismo rol que FirestoreRepository.kt en Android, pero hablando
// la API REST de Firestore (ver FirestoreRestClient.kt) en vez del SDK oficial (que no existe
// para un escritorio Java/Kotlin puro). La diferencia más importante frente a Android/web: el
// SDK avisa SOLO cuando algo cambia (addSnapshotListener, tiempo real); acá no hay esa opción
// simple por REST, así que tables/menu/inventory/config se refrescan por *polling* cada
// POLL_INTERVAL_MS — un cambio hecho desde la web o el celular puede tardar hasta ese rato en
// aparecer acá. Documentado también en README.md como limitación conocida de este enfoque.
package com.ordinirapidi.pos.desktop.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.UUID

object DesktopRepository {
    private const val POLL_INTERVAL_MS = 3000L

    private var scope: CoroutineScope? = null

    private val _tables = MutableStateFlow<List<RestaurantTable>>(emptyList())
    val tables: StateFlow<List<RestaurantTable>> = _tables

    private val _menu = MutableStateFlow<List<MenuItem>>(emptyList())
    val menu: StateFlow<List<MenuItem>> = _menu

    private val _inventory = MutableStateFlow<List<InventoryItem>>(emptyList())
    val inventory: StateFlow<List<InventoryItem>> = _inventory

    private val _restaurantConfig = MutableStateFlow<RestaurantConfig?>(null)
    val restaurantConfig: StateFlow<RestaurantConfig?> = _restaurantConfig

    private val _printers = MutableStateFlow<List<Printer>>(emptyList())
    val printers: StateFlow<List<Printer>> = _printers

    /** Arranca el polling — llamar una sola vez, justo después de AuthSessionManager.start(). */
    fun start() {
        if (scope != null) return
        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = s
        s.launch {
            while (true) {
                refreshOnce()
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    /** Al cerrar sesión/reconfigurar: deja de pegarle a Firestore con una sesión que ya no es
     * válida, y limpia lo que estaba en pantalla. */
    fun stop() {
        scope?.cancel()
        scope = null
        _tables.value = emptyList()
        _menu.value = emptyList()
        _inventory.value = emptyList()
        _restaurantConfig.value = null
        _printers.value = emptyList()
    }

    private suspend fun refreshOnce() {
        val (projectId, token) = auth() ?: return
        FirestoreRestClient.listDocuments(projectId, token, "tables").onSuccess { docs ->
            _tables.value = docs.map { RestaurantTable.from(it) }
        }
        FirestoreRestClient.listDocuments(projectId, token, "menu").onSuccess { docs ->
            _menu.value = docs.map { MenuItem.from(it) }
        }
        FirestoreRestClient.listDocuments(projectId, token, "inventory").onSuccess { docs ->
            _inventory.value = docs.map { InventoryItem.from(it) }
        }
        FirestoreRestClient.listDocuments(projectId, token, "printers").onSuccess { docs ->
            _printers.value = docs.map { Printer.from(it) }
        }
        FirestoreRestClient.getDocument(projectId, token, "config/restaurant").onSuccess { doc ->
            _restaurantConfig.value = RestaurantConfig.from(doc)
        }
    }

    private suspend fun auth(): Pair<String, String>? {
        val projectId = AuthSessionManager.projectId ?: return null
        val token = AuthSessionManager.idToken() ?: return null
        return projectId to token
    }

    private fun noSession(): Result<Unit> = Result.failure(IllegalStateException("Sin sesión."))

    // ---------------- Licencia ----------------
    // Mismo mecanismo que Android/web: config/license es de solo lectura desde la app (las
    // reglas de Firestore lo bloquean en escritura); solo el dueño del producto lo activa o
    // renueva desde la consola de Firebase.
    suspend fun checkLicense(): LicenseState {
        val (projectId, token) = auth() ?: return LicenseState.Blocked("error", null)
        return try {
            val doc = FirestoreRestClient.getDocument(projectId, token, "config/license").getOrThrow()
                ?: return LicenseState.Blocked("no-doc", null)
            val license = License.from(doc)
            if (license?.status != "activa") return LicenseState.Blocked("suspendida", license)
            val expiresAt = license.expiresAtIso?.let { java.time.Instant.parse(it) }
            if (expiresAt != null && expiresAt.isBefore(java.time.Instant.now())) {
                return LicenseState.Blocked("vencida", license)
            }
            LicenseState.Ok
        } catch (e: Exception) {
            LicenseState.Blocked("error", null)
        }
    }

    // ---------------- Mesas: agregar / borrar / fusionar ----------------
    /** Igual que addTable() en Android/web: el número de la mesa nueva es el mayor número ya
     * usado en CUALQUIER zona, más uno (no reinicia por zona). */
    suspend fun addTable(zone: String): Result<Unit> {
        val (projectId, token) = auth() ?: return noSession()
        val existing = FirestoreRestClient.listDocuments(projectId, token, "tables").getOrElse { return Result.failure(it) }
        val nums = existing.mapNotNull { doc ->
            Regex("(\\d+)").find(doc.fields.str("label"))?.groupValues?.get(1)?.toIntOrNull()
        }
        val nextNum = (nums.maxOrNull() ?: 0) + 1
        return FirestoreRestClient.createDocument(
            projectId, token, "tables",
            mapOf("label" to "Mesa $nextNum", "status" to "libre", "zone" to zone.ifBlank { "Comedor" })
        ).map { }
    }

    suspend fun deleteTable(tableId: String): Result<Unit> {
        val (projectId, token) = auth() ?: return noSession()
        return FirestoreRestClient.deleteDocument(projectId, token, "tables/$tableId")
    }

    suspend fun getOrder(tableId: String): Order? {
        val (projectId, token) = auth() ?: return null
        return FirestoreRestClient.getDocument(projectId, token, "orders/$tableId").getOrNull()?.let { Order.from(it) }
    }

    /** Igual que mergeTables() en Android: junta en [primaryId] los ítems de su cuenta más los
     * de cada mesa de [sourceIds], libera las mesas de origen y muda los tickets de cocina en
     * curso para que el tablero de Cocina siga mostrando la mesa correcta — todo en un solo
     * commit atómico, como el batch de Android. */
    suspend fun mergeTables(primaryId: String, sourceIds: List<String>): Result<Unit> {
        if (sourceIds.isEmpty()) return Result.success(Unit)
        val (projectId, token) = auth() ?: return noSession()

        val primaryOrder = FirestoreRestClient.getDocument(projectId, token, "orders/$primaryId").getOrNull()?.let { Order.from(it) }
        val mergedItems = (primaryOrder?.items ?: emptyList()).toMutableList()
        sourceIds.forEach { srcId ->
            val order = FirestoreRestClient.getDocument(projectId, token, "orders/$srcId").getOrNull()?.let { Order.from(it) }
            mergedItems += order?.items.orEmpty()
        }

        val primaryTable = FirestoreRestClient.getDocument(projectId, token, "tables/$primaryId").getOrNull()?.let { RestaurantTable.from(it) }

        val writes = mutableListOf<FirestoreWrite>()
        writes += FirestoreWrite.Update(
            "orders/$primaryId",
            mapOf("tableId" to primaryId, "items" to mergedItems.map { it.toFields() }, "status" to if (mergedItems.isNotEmpty()) "enviado" else "sin_pedido")
        )
        sourceIds.forEach { srcId ->
            writes += FirestoreWrite.Update("orders/$srcId", mapOf("tableId" to srcId, "items" to emptyList<Any?>(), "status" to "trasladado"))
            writes += FirestoreWrite.Update("tables/$srcId", mapOf("status" to "libre", "openedAt" to null), mergeFields = listOf("status", "openedAt"))
        }
        if (primaryTable?.status == "libre") {
            writes += FirestoreWrite.Update(
                "tables/$primaryId",
                mapOf("status" to "ocupada", "openedAt" to FirestoreTimestamp.now()),
                mergeFields = listOf("status", "openedAt")
            )
        }

        val sourceSet = sourceIds.toSet()
        val tickets = FirestoreRestClient.listDocuments(projectId, token, "kitchenTickets").getOrElse { emptyList() }
        val primaryLabel = primaryTable?.label ?: primaryId
        tickets.forEach { tk ->
            if (sourceSet.contains(tk.fields.str("tableId"))) {
                writes += FirestoreWrite.Update(
                    "kitchenTickets/${tk.id}",
                    mapOf("tableId" to primaryId, "tableLabel" to primaryLabel),
                    mergeFields = listOf("tableId", "tableLabel")
                )
            }
        }

        return FirestoreRestClient.commit(projectId, token, writes).map { }
    }

    /** Igual que sendOrderToKitchen() en Android: una comanda por cada línea (explotando combos
     * en sus componentes), suma al pedido existente (por si ya se había mandado otra ronda),
     * marca la mesa ocupada y descuenta del inventario la receta de lo vendido — todo en un
     * solo commit atómico.
     *
     * Nota: esta función solo guarda en Firestore (kitchenTickets/orders/tables/inventory). La
     * impresión real de la comanda en la tickera de Cocina/Bar la dispara quien llama a esto
     * (ver MesasScreen.sendToKitchen() + print/Printing.kt), igual que Android separa
     * sendOrderToKitchen() del auto-print en el ViewModel. */
    suspend fun sendOrderToKitchen(tableId: String, tableLabel: String, lines: List<OrderLine>, menuByName: Map<String, MenuItem>): Result<Unit> {
        val (projectId, token) = auth() ?: return noSession()
        val linesWithId = lines.map { if (it.lineId.isNotEmpty()) it else it.copy(lineId = UUID.randomUUID().toString()) }

        val writes = mutableListOf<FirestoreWrite>()
        linesWithId.forEach { line ->
            val menuItem = menuByName[line.name]
            if (menuItem != null && menuItem.isCombo && menuItem.comboItems.isNotEmpty()) {
                menuItem.comboItems.forEach { ci ->
                    writes += FirestoreWrite.Update(
                        "kitchenTickets/${UUID.randomUUID()}",
                        mapOf(
                            "tableId" to tableId, "tableLabel" to tableLabel, "lineId" to line.lineId,
                            "station" to ci.station.ifEmpty { "Parrilla" },
                            "items" to "${line.qty * (if (ci.qty > 0) ci.qty else 1)}× ${ci.name}",
                            "note" to "Parte del combo: ${line.name}",
                            "status" to 0L,
                            "cancelled" to false,
                            "createdAt" to FirestoreTimestamp.now()
                        )
                    )
                }
            } else {
                writes += FirestoreWrite.Update(
                    "kitchenTickets/${UUID.randomUUID()}",
                    mapOf(
                        "tableId" to tableId, "tableLabel" to tableLabel, "lineId" to line.lineId,
                        "station" to (menuItem?.station?.ifEmpty { "Parrilla" } ?: "Parrilla"),
                        "items" to "${line.qty}× ${line.name}",
                        "note" to (menuItem?.description ?: ""),
                        "status" to 0L,
                        "cancelled" to false,
                        "createdAt" to FirestoreTimestamp.now()
                    )
                )
            }
        }

        val existingOrder = FirestoreRestClient.getDocument(projectId, token, "orders/$tableId").getOrNull()?.let { Order.from(it) }
        val existingItems = existingOrder?.items ?: emptyList()
        writes += FirestoreWrite.Update(
            "orders/$tableId",
            mapOf("tableId" to tableId, "items" to (existingItems + linesWithId).map { it.toFields() }, "status" to "enviado")
        )
        writes += FirestoreWrite.Update("tables/$tableId", mapOf("status" to "ocupada"), mergeFields = listOf("status"))

        linesWithId.forEach { line ->
            val recipe = menuByName[line.name]?.recipe ?: emptyList()
            recipe.forEach { r ->
                if (r.inventoryId.isNotEmpty() && r.qty > 0) {
                    writes += FirestoreWrite.Increment("inventory/${r.inventoryId}", "stock", -(r.qty * line.qty))
                }
            }
        }

        return FirestoreRestClient.commit(projectId, token, writes).map { }
    }

    // ---------------- Menú: productos y categorías ----------------
    suspend fun saveMenuItem(
        id: String?, name: String, category: String, station: String, price: Double,
        description: String, image: String?, recipe: List<RecipeLine>, isCombo: Boolean, comboItems: List<ComboItem>
    ): Result<Unit> {
        val (projectId, token) = auth() ?: return noSession()
        val data = mapOf(
            "name" to name, "category" to category, "station" to station, "price" to price,
            "description" to description, "image" to image, "isCombo" to isCombo,
            "comboItems" to comboItems.map { mapOf("name" to it.name, "qty" to it.qty, "station" to it.station) },
            "recipe" to recipe.map { mapOf("inventoryId" to it.inventoryId, "qty" to it.qty) }
        )
        return if (id.isNullOrBlank()) {
            FirestoreRestClient.createDocument(projectId, token, "menu", data).map { }
        } else {
            FirestoreRestClient.patchDocument(projectId, token, "menu/$id", data, mergeFields = data.keys.toList())
        }
    }

    suspend fun deleteMenuItem(id: String): Result<Unit> {
        val (projectId, token) = auth() ?: return noSession()
        return FirestoreRestClient.deleteDocument(projectId, token, "menu/$id")
    }

    suspend fun updateMenuItemImage(id: String, image: String?): Result<Unit> {
        val (projectId, token) = auth() ?: return noSession()
        return FirestoreRestClient.patchDocument(projectId, token, "menu/$id", mapOf("image" to image), mergeFields = listOf("image"))
    }

    suspend fun renameCategory(oldName: String, newName: String): Result<Unit> {
        val (projectId, token) = auth() ?: return noSession()
        val matching = FirestoreRestClient.listDocuments(projectId, token, "menu").getOrElse { return Result.failure(it) }
            .filter { it.fields.str("category") == oldName }
        if (matching.isEmpty()) return Result.success(Unit)
        val writes = matching.map { FirestoreWrite.Update("menu/${it.id}", mapOf("category" to newName), mergeFields = listOf("category")) }
        return FirestoreRestClient.commit(projectId, token, writes).map { }
    }

    /** moveTarget null = borra también los productos de esa categoría (igual que en Android). */
    suspend fun deleteCategory(category: String, moveTarget: String?): Result<Unit> {
        val (projectId, token) = auth() ?: return noSession()
        val matching = FirestoreRestClient.listDocuments(projectId, token, "menu").getOrElse { return Result.failure(it) }
            .filter { it.fields.str("category") == category }
        if (matching.isEmpty()) return Result.success(Unit)
        val writes = if (moveTarget == null) {
            matching.map { FirestoreWrite.Delete("menu/${it.id}") }
        } else {
            matching.map { FirestoreWrite.Update("menu/${it.id}", mapOf("category" to moveTarget), mergeFields = listOf("category")) }
        }
        return FirestoreRestClient.commit(projectId, token, writes).map { }
    }
}
