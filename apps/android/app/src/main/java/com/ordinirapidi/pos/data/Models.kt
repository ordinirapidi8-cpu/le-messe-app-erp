package com.ordinirapidi.pos.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId

/** Espejo de las colecciones de Firestore que ya define /firebase/firestore.rules */

data class RestaurantTable(
    @DocumentId val id: String = "",
    val label: String = "",
    val status: String = "libre", // libre | ocupada | cuenta
    val openMin: Long = 0
)

data class MenuItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val category: String = "",
    val station: String = "",
    val price: Double = 0.0
)

data class OrderLine(
    val name: String = "",
    val qty: Long = 1,
    val price: Double = 0.0
)

data class Order(
    @DocumentId val id: String = "",
    val tableId: String = "",
    val items: List<OrderLine> = emptyList(),
    val status: String = "abierto" // abierto | enviado | cerrado
)

data class KitchenTicket(
    @DocumentId val id: String = "",
    val tableLabel: String = "",
    val station: String = "",
    val items: String = "",
    val status: Long = 0, // 0 pendiente, 1 en preparación, 2 listo
    val createdAt: Timestamp? = null
)

data class StaffMember(
    @DocumentId val uid: String = "",
    val email: String = "",
    val name: String = "",
    val role: String = "mesero" // admin | mesero | cocina | caja
)

data class RestaurantConfig(
    val name: String = "",
    val currency: String = "USD",
    val taxRate: Double = 0.16,
    val paymentMethods: List<String> = emptyList()
)
