package com.ordinirapidi.pos.data

import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.ordinirapidi.pos.BuildConfig
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Igual que nextInvoiceNumber()/formatInvoiceNo() en docs/index.html: un correlativo real
 * (00000001, 00000002...) para "Documento", compartido entre Caja/Dividir cuenta/Venta
 * directa y entre web y nativo (counters/invoices vive en Firestore, no en cada app). Usa una
 * transacción (no solo increment() + leer después) para que dos cobros al mismo tiempo, uno
 * desde el navegador y otro desde el celular, nunca terminen usando el mismo número. */
private suspend fun FirebaseFirestore.nextInvoiceNumber(): Long {
    val counterRef = collection("counters").document("invoices")
    return runTransaction { tx ->
        val current = tx.get(counterRef).getLong("value") ?: 0L
        val next = current + 1
        tx.set(counterRef, mapOf("value" to next))
        next
    }.await()
}

fun formatInvoiceNo(n: Long): String = String.format(Locale.US, "%08d", n)

/** Instancias únicas de Firebase. Por defecto habla con el proyecto REAL configurado en
 * google-services.json (uno por cliente, igual que la web app) — ya no con el Emulador,
 * que solo se usaba durante el desarrollo inicial. */
object Firebase {
    val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    private var emulatorsConnected = false

    /** Dejar esto solo para pruebas locales contra el Emulador de Firebase en la misma red
     * (ver firebase/firebase.json); no se llama en producción. */
    fun connectEmulatorsIfNeeded() {
        if (emulatorsConnected || !BuildConfig.USE_FIREBASE_EMULATOR) return
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        db.useEmulator(host, 8081)
        auth.useEmulator(host, 9099)
        emulatorsConnected = true
        Log.i("Firebase", "Conectado a los emuladores locales ($host)")
    }
}

/** Capa de acceso a datos: todo lo que las pantallas necesitan de Firestore. */
class FirestoreRepository {
    private val db = Firebase.db

    // ---------------- Licencia ----------------
    // Mismo mecanismo que la web app (ver docs/index.html → checkLicense()): el documento
    // config/license es de solo lectura desde la app (las reglas de Firestore lo bloquean
    // en escritura); solo el dueño del producto lo activa/renueva desde la consola Firebase.
    suspend fun checkLicense(): LicenseState {
        return try {
            val snap = db.collection("config").document("license").get().await()
            if (!snap.exists()) return LicenseState.Blocked("no-doc", null)
            val license = snap.toObject(License::class.java)
            if (license?.status != "activa") return LicenseState.Blocked("suspendida", license)
            val expiresAt = license.expiresAt?.toDate()
            if (expiresAt != null && expiresAt.time <= System.currentTimeMillis()) {
                return LicenseState.Blocked("vencida", license)
            }
            LicenseState.Ok
        } catch (e: Exception) {
            Log.e("FirestoreRepository", "Error revisando licencia", e)
            LicenseState.Blocked("error", null)
        }
    }

    // ---------------- Config del restaurante ----------------
    fun restaurantConfig(): Flow<RestaurantConfig?> = callbackFlow {
        val registration = db.collection("config").document("restaurant")
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    Log.e("FirestoreRepository", "Error escuchando config/restaurant", error)
                    return@addSnapshotListener
                }
                trySend(snap?.toObject(RestaurantConfig::class.java))
            }
        awaitClose { registration.remove() }
    }

    // ---------------- Colecciones ----------------
    fun tables(): Flow<List<RestaurantTable>> =
        collectionFlow("tables") { it.toObject(RestaurantTable::class.java) }

    fun menu(): Flow<List<MenuItem>> =
        collectionFlow("menu") { it.toObject(MenuItem::class.java) }

    fun kitchenTickets(): Flow<List<KitchenTicket>> =
        collectionFlow("kitchenTickets", orderBy = "createdAt") { it.toObject(KitchenTicket::class.java) }

    fun printers(): Flow<List<Printer>> =
        collectionFlow("printers") { it.toObject(Printer::class.java) }

    fun inventory(): Flow<List<InventoryItem>> =
        collectionFlow("inventory") { it.toObject(InventoryItem::class.java) }

    fun staff(): Flow<List<StaffMember>> =
        collectionFlow("staff") { it.toObject(StaffMember::class.java) }

    fun payments(): Flow<List<Payment>> =
        collectionFlow("payments", orderBy = "createdAt") { it.toObject(Payment::class.java) }

    private fun <T> collectionFlow(
        path: String,
        orderBy: String? = null,
        mapper: (DocumentSnapshot) -> T?
    ): Flow<List<T>> = callbackFlow {
        var query: Query = db.collection(path)
        if (orderBy != null) query = query.orderBy(orderBy)
        val registration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e("FirestoreRepository", "Error escuchando $path", error)
                return@addSnapshotListener
            }
            trySend(snapshot?.documents?.mapNotNull(mapper) ?: emptyList())
        }
        awaitClose { registration.remove() }
    }

    suspend fun setTableStatus(tableId: String, status: String) {
        db.collection("tables").document(tableId).update("status", status).await()
    }

    /** Igual que deleteTable(t) en la web: borra la mesa sin más (no revisa si tiene una
     * cuenta abierta — el aviso de "no se puede deshacer" lo muestra quien llama antes de
     * confirmar, igual que el confirm() de la web). */
    suspend fun deleteTable(tableId: String) {
        db.collection("tables").document(tableId).delete().await()
    }

    /** Igual que confirmMoveTableSelection() en la web (docs/index.html): junta en [primaryId]
     * los ítems de su propia cuenta más los de cada mesa de [sourceIds] (la mesa de origen que
     * se estaba moviendo, más cualquier otra marcada para fusionar), deja esas mesas de origen
     * libres y "muda" los tickets de cocina/bar que ya estaban en curso para que el tablero de
     * Cocina siga mostrando la mesa correcta. */
    suspend fun mergeTables(primaryId: String, sourceIds: List<String>) {
        if (sourceIds.isEmpty()) return
        val primarySnap = db.collection("orders").document(primaryId).get().await()
        val primaryItems = primarySnap.toObject(Order::class.java)?.items ?: emptyList()
        val mergedItems = primaryItems.toMutableList()
        sourceIds.forEach { srcId ->
            val snap = db.collection("orders").document(srcId).get().await()
            mergedItems += snap.toObject(Order::class.java)?.items ?: emptyList()
        }

        val batch = db.batch()
        batch.set(
            db.collection("orders").document(primaryId),
            mapOf("tableId" to primaryId, "items" to mergedItems, "status" to if (mergedItems.isNotEmpty()) "enviado" else "sin_pedido")
        )
        sourceIds.forEach { srcId ->
            batch.set(db.collection("orders").document(srcId), mapOf("tableId" to srcId, "items" to emptyList<OrderLine>(), "status" to "trasladado"))
            batch.update(db.collection("tables").document(srcId), mapOf("status" to "libre", "openedAt" to null))
        }
        val primaryTable = db.collection("tables").document(primaryId).get().await()
        if (primaryTable.getString("status") == "libre") {
            batch.update(db.collection("tables").document(primaryId), mapOf("status" to "ocupada", "openedAt" to FieldValue.serverTimestamp()))
        }
        val sourceSet = sourceIds.toSet()
        val tickets = db.collection("kitchenTickets").get().await()
        tickets.documents.forEach { tk ->
            val tkTableId = tk.getString("tableId")
            if (tkTableId != null && sourceSet.contains(tkTableId)) {
                val primaryLabel = primaryTable.getString("label") ?: primaryId
                batch.update(tk.reference, mapOf("tableId" to primaryId, "tableLabel" to primaryLabel))
            }
        }
        batch.commit().await()
    }

    /** Igual que addTable()/"add-table-btn" en la web (docs/index.html): el número de la
     * mesa nueva es el mayor número ya usado en CUALQUIER zona, más uno (no reinicia por
     * zona), para que nunca se repita "Mesa 3" en Comedor y en Patio a la vez. */
    suspend fun addTable(zone: String) {
        val snap = db.collection("tables").get().await()
        val nums = snap.documents.mapNotNull { doc ->
            Regex("(\\d+)").find(doc.getString("label") ?: "")?.groupValues?.get(1)?.toIntOrNull()
        }
        val nextNum = (nums.maxOrNull() ?: 0) + 1
        db.collection("tables").add(
            mapOf(
                "label" to "Mesa $nextNum",
                "status" to "libre",
                "zone" to zone.ifBlank { "Comedor" }
            )
        ).await()
    }

    suspend fun getOrder(tableId: String): Order? {
        val snap = db.collection("orders").document(tableId).get().await()
        return snap.toObject(Order::class.java)
    }

    /**
     * Crea una comanda por cada línea del pedido (explotando combos en sus componentes,
     * igual que la web app — ver groupOrderForPrinters()/send-kitchen-btn en docs/index.html)
     * y marca la mesa como ocupada. Suma al pedido existente en vez de reemplazarlo, por si
     * ya se había mandado otra ronda antes para la misma mesa.
     */
    suspend fun sendOrderToKitchen(
        tableId: String,
        tableLabel: String,
        lines: List<OrderLine>,
        menuByName: Map<String, MenuItem>
    ) {
        val linesWithId = lines.map { if (it.lineId.isNotEmpty()) it else it.copy(lineId = UUID.randomUUID().toString()) }

        val batch = db.batch()
        linesWithId.forEach { line ->
            val menuItem = menuByName[line.name]
            if (menuItem != null && menuItem.isCombo && menuItem.comboItems.isNotEmpty()) {
                menuItem.comboItems.forEach { ci ->
                    val ref = db.collection("kitchenTickets").document()
                    batch.set(
                        ref,
                        mapOf(
                            "tableId" to tableId, "tableLabel" to tableLabel, "lineId" to line.lineId,
                            "station" to ci.station.ifEmpty { "Parrilla" },
                            "items" to "${line.qty * (if (ci.qty > 0) ci.qty else 1)}× ${ci.name}",
                            "note" to "Parte del combo: ${line.name}",
                            "status" to 0L,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            } else {
                val ref = db.collection("kitchenTickets").document()
                batch.set(
                    ref,
                    mapOf(
                        "tableId" to tableId, "tableLabel" to tableLabel, "lineId" to line.lineId,
                        "station" to (menuItem?.station?.ifEmpty { "Parrilla" } ?: "Parrilla"),
                        "items" to "${line.qty}× ${line.name}",
                        "note" to (menuItem?.description ?: ""),
                        "status" to 0L,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }

        val existingOrder = getOrder(tableId)
        val existingItems = existingOrder?.items ?: emptyList()
        val orderRef = db.collection("orders").document(tableId)
        batch.set(orderRef, mapOf("tableId" to tableId, "items" to existingItems + linesWithId, "status" to "enviado"))
        batch.update(db.collection("tables").document(tableId), "status", "ocupada")

        // Igual que aggregateIngredientUsage()/applyInventoryUsageToBatch() en la web: al
        // mandar el pedido a cocina se descuenta del inventario la receta de cada línea
        // vendida (esto faltaba acá — directSale() ya lo hacía para Venta directa, pero una
        // mesa normal nunca pasaba por ese descuento).
        linesWithId.forEach { line ->
            val recipe = menuByName[line.name]?.recipe ?: emptyList()
            recipe.forEach { r ->
                if (r.inventoryId.isNotEmpty() && r.qty > 0) {
                    batch.update(
                        db.collection("inventory").document(r.inventoryId),
                        "stock", FieldValue.increment(-(r.qty * line.qty))
                    )
                }
            }
        }

        batch.commit().await()
    }

    /** Cocina/Bar solo avanzan Pendiente(0) → En preparación(1) → Listo(2); el mesero (o el
     * admin) confirma la entrega (2 → 3). No es un módulo circular como antes. */
    suspend fun advanceTicket(ticketId: String, nextStatus: Long) {
        db.collection("kitchenTickets").document(ticketId).update("status", nextStatus).await()
    }

    /** Registra el cobro y libera la mesa. "splitPayments" es igual que
     * paymentData.splitPayments en la web: una lista de {method, currency, amount,
     * usdEquivalent} cuando se cobró con Pago mixto. (Dividir cuenta por ítems, cuando varios
     * comensales de una misma mesa pagan cada uno lo suyo, es recordSplitBillPayment, abajo.) */
    suspend fun recordPayment(
        tableId: String,
        tableLabel: String,
        channel: String,
        items: List<OrderLine>,
        subtotal: Double,
        tax: Double,
        amount: Double,
        method: String,
        bcvRate: Double?,
        splitPayments: List<Map<String, Any>>? = null
    ): Long {
        val invoiceNumber = db.nextInvoiceNumber()
        val paymentData = mutableMapOf<String, Any?>(
            "tableId" to tableId, "tableLabel" to tableLabel, "channel" to channel, "items" to items,
            "subtotal" to subtotal, "tax" to tax, "amount" to amount, "method" to method,
            "bcvRate" to bcvRate, "splitBill" to false, "invoiceNumber" to invoiceNumber,
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (splitPayments != null) paymentData["splitPayments"] = splitPayments
        db.collection("payments").add(paymentData).await()
        db.collection("orders").document(tableId)
            .set(mapOf("tableId" to tableId, "items" to emptyList<OrderLine>(), "status" to "cerrado"))
            .await()
        db.collection("tables").document(tableId).update(mapOf("status" to "libre", "openedAt" to null)).await()
        return invoiceNumber
    }

    /** Dividir cuenta: cuando varios comensales en una misma mesa quieren pagar cada uno lo
     * suyo. Igual que confirmSplitBillPayment() en la web: solo se cobran los ítems marcados
     * (selectedItems) — el resto de la cuenta (remainingItems) sigue abierto en la mesa para
     * cobrarlo después (a la misma persona o a otra). Solo se libera la mesa si no queda nada
     * por cobrar; si queda algo, el pedido se deja en "enviado" con lo que falta. */
    suspend fun recordSplitBillPayment(
        tableId: String,
        tableLabel: String,
        channel: String,
        selectedItems: List<OrderLine>,
        remainingItems: List<OrderLine>,
        subtotal: Double,
        tax: Double,
        amount: Double,
        method: String,
        bcvRate: Double?,
        splitPayments: List<Map<String, Any>>? = null
    ): Long {
        val invoiceNumber = db.nextInvoiceNumber()
        val paymentData = mutableMapOf<String, Any?>(
            "tableId" to tableId, "tableLabel" to tableLabel, "channel" to channel, "items" to selectedItems,
            "subtotal" to subtotal, "tax" to tax, "amount" to amount, "method" to method,
            "bcvRate" to bcvRate, "splitBill" to true, "invoiceNumber" to invoiceNumber,
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (splitPayments != null) paymentData["splitPayments"] = splitPayments
        db.collection("payments").add(paymentData).await()
        db.collection("orders").document(tableId)
            .set(mapOf("tableId" to tableId, "items" to remainingItems, "status" to if (remainingItems.isEmpty()) "cerrado" else "enviado"))
            .await()
        if (remainingItems.isEmpty()) {
            db.collection("tables").document(tableId).update(mapOf("status" to "libre", "openedAt" to null)).await()
        }
        return invoiceNumber
    }

    // ---------------- Configuración (Config → Empresa / PIN / Módulo de Bar) ----------------
    /** Mezcla (merge) los campos dados en config/restaurant, igual que setDoc(..., {merge:true})
     * en la web: no pisa los campos que no se mandan acá. */
    suspend fun updateRestaurantConfig(fields: Map<String, Any?>) {
        db.collection("config").document("restaurant").set(fields, com.google.firebase.firestore.SetOptions.merge()).await()
    }

    suspend fun license(): License? {
        val snap = db.collection("config").document("license").get().await()
        return snap.toObject(License::class.java)
    }

    // ---------------- Roles de usuario (Config → Roles de usuario) ----------------
    /**
     * Crea la cuenta de un nuevo miembro del equipo. Igual truco que la web (ver
     * docs/index.html → "staff-create-" + Date.now()): se usa una instancia secundaria y
     * desechable de FirebaseApp/FirebaseAuth para que createUserWithEmailAndPassword no
     * reemplace la sesión del admin que está creando la cuenta (si se usara la instancia
     * default, el SDK deja automáticamente logueado al usuario recién creado).
     */
    suspend fun createStaffAccount(email: String, password: String, name: String, role: String) {
        val defaultApp = FirebaseApp.getInstance()
        val secondaryApp = FirebaseApp.initializeApp(
            defaultApp.applicationContext,
            defaultApp.options,
            "staff-create-${System.currentTimeMillis()}"
        ) ?: throw IllegalStateException("No se pudo iniciar una sesión secundaria")
        try {
            val secondaryAuth = FirebaseAuth.getInstance(secondaryApp)
            val cred = secondaryAuth.createUserWithEmailAndPassword(email, password).await()
            val uid = cred.user?.uid ?: throw IllegalStateException("No se pudo crear el usuario")
            db.collection("staff").document(uid)
                .set(mapOf("email" to email, "name" to name, "role" to role)).await()
            secondaryAuth.signOut()
        } finally {
            secondaryApp.delete()
        }
    }

    suspend fun updateStaffRole(uid: String, role: String) {
        db.collection("staff").document(uid).update("role", role).await()
    }

    /** Igual que el botón 🗑️ en renderRolesList() de la web: quita el acceso (borra
     * staff/{uid}, no la cuenta de correo/contraseña — esa queda en Firebase Auth pero ya
     * no podrá iniciar sesión, igual que confirmOk en la web). Las reglas de Firestore
     * (/staff en firestore.rules) rechazan esto si uid es el admin principal. */
    suspend fun deleteStaffAccess(uid: String) {
        db.collection("staff").document(uid).delete().await()
    }

    /** Uid del admin principal (dueño del negocio) — ver config/principalAdmin y las reglas
     * de /staff en firestore.rules. Null si todavía nadie lo reclamó (restaurante creado
     * antes de que existiera esta protección, o uno nuevo donde el primer admin se creó
     * desde la web pero todavía no abrió Roles acá). Igual que principalAdminUid en
     * docs/index.html. */
    suspend fun principalAdminUid(): String? =
        db.collection("config").document("principalAdmin").get().await().getString("uid")

    /** Igual que el botón "👑 Marcarme como admin principal" en la web: solo funciona la
     * PRIMERA vez (las reglas de Firestore rechazan un segundo intento, el doc ya existe),
     * y solo con el propio uid de quien llama. */
    suspend fun claimPrincipalAdmin(uid: String) {
        db.collection("config").document("principalAdmin").set(mapOf("uid" to uid)).await()
    }

    // ---------------- Insumos y compras (Config → Insumos y compras) ----------------
    suspend fun addInventoryItem(name: String, category: String, unit: String, min: Double, stock: Double) {
        db.collection("inventory").add(
            mapOf(
                "name" to name, "category" to category, "unit" to unit,
                "min" to min, "stock" to stock, "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    /** Registra una compra (quedando en el historial de purchaseOrders) y suma esa cantidad
     * al stock actual del insumo, igual que la web (ver "purchase-save-btn"). */
    suspend fun registerPurchase(
        item: InventoryItem,
        quantity: Double,
        totalCost: Double,
        supplier: String?,
        createdBy: String
    ) {
        db.collection("purchaseOrders").add(
            mapOf(
                "itemId" to item.id, "itemName" to item.name, "quantity" to quantity,
                "unit" to item.unit, "totalCost" to totalCost, "supplier" to supplier,
                "createdAt" to FieldValue.serverTimestamp(), "createdBy" to createdBy
            )
        ).await()
        db.collection("inventory").document(item.id)
            .update("stock", FieldValue.increment(quantity)).await()
    }

    /** "Compra del distribuidor" (import masivo aditivo, igual en espíritu a la función
     * homónima de docs/index.html, ver PurchaseImportCsv.kt): por cada fila, SUMA la
     * cantidad al stock del insumo (o lo crea si no existía) y registra una compra en
     * purchaseOrders — igual que varias registerPurchase() de una sola vez, pero en
     * batches de Firestore para no hacer cientos de escrituras sueltas. CHUNK=200 porque
     * cada fila necesita hasta 2 operaciones (inventory + purchaseOrders), muy por debajo
     * del límite de 500 operaciones por batch de Firestore. */
    suspend fun registerPurchaseImportBatch(rows: List<PendingPurchaseImportRow>, costMode: PurchaseCostMode, globalSupplier: String?, createdBy: String) {
        val CHUNK = 200
        rows.chunked(CHUNK).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { r ->
                val ref = if (r.existingId != null) {
                    db.collection("inventory").document(r.existingId)
                } else {
                    db.collection("inventory").document()
                }
                if (r.existingId != null) {
                    batch.update(ref, "stock", FieldValue.increment(r.quantity))
                } else {
                    batch.set(
                        ref,
                        mapOf(
                            "name" to r.name, "category" to "", "unit" to r.unit, "min" to 0.0,
                            "stock" to r.quantity, "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                val poRef = db.collection("purchaseOrders").document()
                val supplier = r.supplier.ifBlank { globalSupplier?.takeIf { it.isNotBlank() } }
                batch.set(
                    poRef,
                    mapOf(
                        "itemId" to ref.id, "itemName" to r.name, "quantity" to r.quantity,
                        "unit" to r.unit, "totalCost" to r.totalCost(costMode), "supplier" to supplier,
                        "createdAt" to FieldValue.serverTimestamp(), "createdBy" to createdBy
                    )
                )
            }
            batch.commit().await()
        }
    }

    /** Igual que loadAndRenderPurchaseHistory() en la web: últimas compras (más reciente
     * primero, tope 100), para el botón "📤 Exportar compras (CSV)" en Insumos — ver
     * InsumosScreen/CsvExport.kt. Trae todo de una vez (no es un listener en vivo, como
     * paymentsBetween() para Reportes). */
    suspend fun recentPurchaseOrders(limit: Long = 100): List<PurchaseOrder> {
        val snap = db.collection("purchaseOrders")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limit)
            .get().await()
        return snap.documents.mapNotNull { it.toObject(PurchaseOrder::class.java) }
    }

    // ---------------- Impresoras (Config → Impresoras) ----------------
    /** Igual que "pr-new-save-btn" en la web: registra una tickera física. connType null =
     * "Sin conexión directa" (solo un registro organizativo, como hasta ahora). */
    suspend fun addPrinter(
        name: String,
        type: String,
        stations: List<String>,
        ip: String?,
        connType: String?,
        port: Long?,
        mac: String?
    ) {
        db.collection("printers").add(
            mapOf(
                "name" to name, "type" to type, "stations" to stations, "ip" to ip,
                "connType" to connType,
                "port" to (if (connType == "ip") (port ?: 9100L) else null),
                "mac" to (if (connType == "bluetooth") mac else null),
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun updatePrinter(
        id: String,
        name: String,
        type: String,
        stations: List<String>,
        ip: String?,
        connType: String?,
        port: Long?,
        mac: String?
    ) {
        db.collection("printers").document(id).set(
            mapOf(
                "name" to name, "type" to type, "stations" to stations, "ip" to ip,
                "connType" to connType,
                "port" to (if (connType == "ip") (port ?: 9100L) else null),
                "mac" to (if (connType == "bluetooth") mac else null)
            ),
            com.google.firebase.firestore.SetOptions.merge()
        ).await()
    }

    suspend fun deletePrinter(id: String) {
        db.collection("printers").document(id).delete().await()
    }

    // ---------------- Menú: productos y categorías (Mesas → pestaña Menú) ----------------
    /** Igual que saveProduct() en la web: crea o actualiza (si se pasa id) un producto del
     * menú, con su receta (insumos que descuenta del inventario al venderse — ver
     * aggregateIngredientUsage() en la web y el descuento en sendOrderToKitchen()/directSale()
     * acá) y [isCombo]/[comboItems] (ver el checkbox "Es un combo" en ProductFormDialog, igual
     * que np-is-combo/combo-builder en la web). */
    suspend fun saveMenuItem(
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
        val data = mapOf(
            "name" to name, "category" to category, "station" to station,
            "price" to price, "description" to description, "image" to image,
            "isCombo" to isCombo,
            "comboItems" to comboItems.map { mapOf("name" to it.name, "qty" to it.qty, "station" to it.station) },
            "recipe" to recipe.map { mapOf("inventoryId" to it.inventoryId, "qty" to it.qty) }
        )
        if (id.isNullOrBlank()) {
            db.collection("menu").add(data).await()
        } else {
            db.collection("menu").document(id).set(data, com.google.firebase.firestore.SetOptions.merge()).await()
        }
    }

    suspend fun deleteMenuItem(id: String) {
        db.collection("menu").document(id).delete().await()
    }

    /** Igual que deleteCategory() en la web: moveTarget null = borra también los productos
     * de esa categoría; moveTarget con nombre = los mueve a esa otra categoría en vez de
     * borrarlos. */
    suspend fun deleteCategory(category: String, moveTarget: String?) {
        val snap = db.collection("menu").whereEqualTo("category", category).get().await()
        if (!snap.isEmpty) {
            val batch = db.batch()
            snap.documents.forEach { doc ->
                if (moveTarget == null) batch.delete(doc.reference)
                else batch.update(doc.reference, "category", moveTarget)
            }
            batch.commit().await()
        }
    }

    /** Igual que renameCategory() en la web: cambia el nombre de categoría en todos sus
     * productos de una vez (batch). */
    suspend fun renameCategory(oldName: String, newName: String) {
        val snap = db.collection("menu").whereEqualTo("category", oldName).get().await()
        if (!snap.isEmpty) {
            val batch = db.batch()
            snap.documents.forEach { doc -> batch.update(doc.reference, "category", newName) }
            batch.commit().await()
        }
    }

    /** Igual que menuImageInput.addEventListener("change", ...) en la web: solo actualiza el
     * campo image (foto ya comprimida a data URL en el cliente, ver ImageUtil.kt). */
    suspend fun updateMenuItemImage(id: String, image: String?) {
        db.collection("menu").document(id).update("image", image).await()
    }

    // ---------------- Ventas / Reportes (Config → Ventas, Reportes) ----------------
    /** Pagos entre dos fechas (ambas inclusive), para el resumen de Ventas y el Corte Z del
     * día. Trae todo y filtra/suma en el cliente, igual de simple que lo que hace la web con
     * loadAndRenderSales()/loadAndRenderReport() para un restaurante de este tamaño. */
    suspend fun paymentsBetween(from: Date, to: Date): List<Payment> {
        val snap = db.collection("payments")
            .whereGreaterThanOrEqualTo("createdAt", com.google.firebase.Timestamp(from))
            .whereLessThanOrEqualTo("createdAt", com.google.firebase.Timestamp(to))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .get().await()
        return snap.documents.mapNotNull { it.toObject(Payment::class.java) }
    }

    // ---------------- Venta directa (Caja → Venta directa, sin mesa) ----------------
    /** Cobra de una vez, sin pasar por cocina ni ocupar una mesa (ver "qs-cobrar-btn" en la
     * web): registra el pago con tableId null / tableLabel "Venta directa" y descuenta de una
     * vez el inventario de receta de lo vendido (en una mesa normal ese descuento ya pasó al
     * mandar a cocina; acá, como nunca pasa por cocina, es el único momento en que se
     * "consume" lo vendido). */
    // tableLabel/channel por defecto son los de Venta directa (el único canal sin mesa que
    // había antes de Delivery); DeliveryScreen.kt llama esto mismo con
    // tableLabel = "Delivery", channel = "Delivery" y delivery = los 4 campos que haya
    // llenado el cajero (ver DeliveryInfo) — comparten toda esta función porque ambos canales
    // cobran de una vez y nunca pasan por cocina, así que el descuento de inventario (abajo)
    // es idéntico para los dos.
    suspend fun directSale(
        items: List<OrderLine>,
        method: String,
        splitPayments: List<Map<String, Any>>? = null,
        tableLabel: String = "Venta directa",
        channel: String = "Venta Directa",
        delivery: DeliveryInfo? = null
    ): Long {
        val subtotal = items.sumOf { it.qty * it.price }
        val config = db.collection("config").document("restaurant").get().await().toObject(RestaurantConfig::class.java)
        val tax = subtotal * (config?.taxRate ?: 0.16)
        val total = subtotal + tax
        val invoiceNumber = db.nextInvoiceNumber()
        val paymentData = mutableMapOf<String, Any?>(
            "tableId" to null, "tableLabel" to tableLabel, "channel" to channel, "items" to items,
            "subtotal" to subtotal, "tax" to tax, "amount" to total, "method" to method,
            "bcvRate" to effectiveBcvRate(config, BcvRateProvider.apiRate.value), "splitBill" to false,
            "invoiceNumber" to invoiceNumber,
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (splitPayments != null) paymentData["splitPayments"] = splitPayments
        if (delivery != null) {
            paymentData["delivery"] = mapOf(
                "customerName" to delivery.customerName,
                "customerPhone" to delivery.customerPhone,
                "address" to delivery.address,
                "courier" to delivery.courier
            )
        }
        db.collection("payments").add(paymentData).await()
        val menuByName = db.collection("menu").get().await().documents
            .mapNotNull { it.toObject(MenuItem::class.java) }.associateBy { it.name }
        val batch = db.batch()
        var hasUsage = false
        items.forEach { line ->
            val recipe = menuByName[line.name]?.recipe ?: emptyList()
            recipe.forEach { r ->
                if (r.inventoryId.isNotEmpty() && r.qty > 0) {
                    hasUsage = true
                    batch.update(
                        db.collection("inventory").document(r.inventoryId),
                        "stock", FieldValue.increment(-(r.qty * line.qty))
                    )
                }
            }
        }
        if (hasUsage) batch.commit().await()
        return invoiceNumber
    }

    suspend fun signIn(email: String, password: String) =
        Firebase.auth.signInWithEmailAndPassword(email, password).await()

    fun signOut() = Firebase.auth.signOut()

    /** true si FirebaseAuth ya tiene una sesión abierta en este dispositivo (quedó guardada de
     * un login anterior) — se usa en AppNav.kt para restaurar la sesión sola al abrir la app o
     * tras un giro de pantalla, en vez de mandar siempre a LoginScreen. */
    fun hasFirebaseSession(): Boolean = Firebase.auth.currentUser != null

    suspend fun currentStaff(): StaffMember? {
        val uid = Firebase.auth.currentUser?.uid ?: return null
        val snap = db.collection("staff").document(uid).get().await()
        return snap.toObject(StaffMember::class.java)
    }
}
