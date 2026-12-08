package com.ordinirapidi.pos.data

import android.util.Log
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

/** Instancias únicas de Firebase + conexión a los emuladores locales. */
object Firebase {
    val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    private var emulatorsConnected = false

    fun connectEmulatorsIfNeeded() {
        if (emulatorsConnected || !BuildConfig.USE_FIREBASE_EMULATOR) return
        // BuildConfig.FIREBASE_EMULATOR_HOST sale de local.properties (ver
        // app/build.gradle.kts): "10.0.2.2" por defecto (válido solo en el
        // Emulador de Android), o la IP de tu PC en la red Wi-Fi si vas a
        // probar en una tablet/celular físico. Corre además
        // El `firebase.json` del repo ya trae "host": "0.0.0.0" por
        // emulador, para que escuche en la red y no solo en localhost.
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        // Puerto 8081 (no el 8080 por defecto): en varias laptops el 8080 ya
        // está ocupado por otro servicio (por ejemplo un httpd.exe de otro
        // programa), así que el Firestore Emulator de este proyecto usa 8081
        // (ver firebase/firebase.json).
        db.useEmulator(host, 8081)
        auth.useEmulator(host, 9099)
        emulatorsConnected = true
        Log.i("Firebase", "Conectado a los emuladores locales ($host)")
    }
}

/** Capa de acceso a datos: todo lo que las pantallas necesitan de Firestore. */
class FirestoreRepository {
    private val db = Firebase.db

    fun tables(): Flow<List<RestaurantTable>> =
        collectionFlow("tables") { it.toObject(RestaurantTable::class.java) }

    fun menu(): Flow<List<MenuItem>> =
        collectionFlow("menu") { it.toObject(MenuItem::class.java) }

    fun kitchenTickets(): Flow<List<KitchenTicket>> =
        collectionFlow("kitchenTickets", orderBy = "createdAt") { it.toObject(KitchenTicket::class.java) }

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

    suspend fun getOrder(tableId: String): Order? {
        val snap = db.collection("orders").document(tableId).get().await()
        return snap.toObject(Order::class.java)
    }

    /** Crea una comanda por cada línea del pedido y marca la mesa como ocupada. */
    suspend fun sendOrderToKitchen(
        tableId: String,
        tableLabel: String,
        items: List<OrderLine>,
        stationOf: (String) -> String
    ) {
        val batch = db.batch()
        items.forEach { line ->
            val ref = db.collection("kitchenTickets").document()
            batch.set(
                ref,
                mapOf(
                    "tableLabel" to tableLabel,
                    "station" to stationOf(line.name),
                    "items" to "${line.qty}× ${line.name}",
                    "status" to 0L,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
        }
        val orderRef = db.collection("orders").document(tableId)
        batch.set(orderRef, mapOf("tableId" to tableId, "items" to items, "status" to "enviado"))
        batch.update(db.collection("tables").document(tableId), "status", "ocupada")
        batch.commit().await()
    }

    suspend fun advanceTicket(ticketId: String, currentStatus: Long) {
        val next = (currentStatus + 1) % 3
        db.collection("kitchenTickets").document(ticketId).update("status", next).await()
    }

    /** Registra el pago y libera la mesa. */
    suspend fun recordPayment(tableId: String, amount: Double, method: String) {
        db.collection("payments").add(
            mapOf(
                "tableId" to tableId,
                "amount" to amount,
                "method" to method,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        db.collection("orders").document(tableId)
            .set(mapOf("tableId" to tableId, "items" to emptyList<OrderLine>(), "status" to "cerrado"))
            .await()
        setTableStatus(tableId, "libre")
    }

    suspend fun signIn(email: String, password: String) =
        Firebase.auth.signInWithEmailAndPassword(email, password).await()

    suspend fun currentStaff(): StaffMember? {
        val uid = Firebase.auth.currentUser?.uid ?: return null
        val snap = db.collection("staff").document(uid).get().await()
        return snap.toObject(StaffMember::class.java)
    }
}
