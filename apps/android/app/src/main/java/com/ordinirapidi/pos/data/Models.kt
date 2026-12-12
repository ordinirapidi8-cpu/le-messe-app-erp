package com.ordinirapidi.pos.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.PropertyName

/**
 * Espejo de las colecciones de Firestore que ya usa la web app (docs/index.html) y que
 * define /firebase/firestore.rules. Mismo backend, misma base de datos: lo que cambia acá
 * es solo quién la lee/escribe (app nativa en vez de navegador).
 *
 * Importante: estos modelos deben mantenerse en sincronía a mano con los campos que la web
 * app realmente escribe en cada colección (no hay un esquema compartido entre JS y Kotlin).
 * Si se agrega un campo nuevo en docs/index.html, hay que replicarlo acá.
 */

// ---------------- tables ----------------
data class RestaurantTable(
    @DocumentId val id: String = "",
    val label: String = "",
    val status: String = "libre", // libre | ocupada | cuenta
    val openedAt: Timestamp? = null,
    // Igual que ZONES=["Comedor","Patio"] en la web: si el documento no trae "zone" (mesas
    // viejas creadas antes de este campo), se asume "Comedor" — mismo fallback que la web.
    val zone: String = "Comedor"
)

// ---------------- menu ----------------
data class ComboItem(
    val name: String = "",
    val qty: Long = 1,
    val station: String = ""
)

data class RecipeLine(
    val inventoryId: String = "",
    val qty: Double = 0.0
)

data class MenuItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val category: String = "",
    val station: String = "",
    val price: Double = 0.0,
    val description: String = "",
    val image: String? = null, // data URL (base64) o https
    @get:PropertyName("isCombo") @set:PropertyName("isCombo")
    var isCombo: Boolean = false,
    val comboItems: List<ComboItem> = emptyList(),
    val recipe: List<RecipeLine> = emptyList()
)

// ---------------- orders ----------------
data class OrderLine(
    val lineId: String = "",
    val name: String = "",
    val qty: Long = 1,
    val price: Double = 0.0,
    val description: String = ""
)

data class Order(
    @DocumentId val id: String = "",
    val tableId: String = "",
    val items: List<OrderLine> = emptyList(),
    val status: String = "abierto" // abierto | enviado | cerrado
)

// ---------------- kitchenTickets ----------------
data class KitchenTicket(
    @DocumentId val id: String = "",
    val tableId: String = "",
    val tableLabel: String = "",
    val lineId: String = "",
    val station: String = "", // Parrilla | Fritos | Sopas | Postres | Bebidas | ...
    val items: String = "", // texto ya armado, ej. "5× Sopa de Mondongo"
    val note: String = "",
    val status: Long = 0, // 0 pendiente, 1 en preparación, 2 listo, 3 entregado
    val cancelled: Boolean = false,
    val createdAt: Timestamp? = null
)

// ---------------- staff ----------------
data class StaffMember(
    @DocumentId val uid: String = "",
    val email: String = "",
    val name: String = "",
    val role: String = "mesero" // admin | mesero | cocina | bar | caja
)

// ---------------- config/restaurant ----------------
data class RestaurantConfig(
    val name: String = "",
    val rif: String = "",
    val address: String = "",
    val phone: String = "",
    val currency: String = "USD",
    val taxRate: Double = 0.16,
    val paymentMethods: List<String> = emptyList(),
    val closePin: String? = null,
    val barStations: List<String> = listOf("Bebidas"),
    val barEnabled: Boolean = false,
    // Igual que companyRateMode en la web: "manual" = usar manualRate de abajo; "auto" (o
    // null, el valor por defecto) = usar la tasa de la API pública, ver BcvRateProvider.kt.
    val rateMode: String? = null, // "manual" | "auto" | null
    val manualRate: Double? = null,
    val manualRateAt: String? = null
)

/** Solo la mitad "manual" de bcvRate/bcvRateSource en la web (ver RestaurantConfig.rateMode):
 * si el admin cargó una tasa manual válida, se usa esa; si no, devuelve null — para completar
 * la otra mitad (la tasa automática de la API cuando NO hay manual) hace falta
 * effectiveBcvRate(), en BcvRateProvider.kt, que es la función que hay que usar en pantallas y
 * cobros nuevos en vez de esta a secas. */
fun manualBcvRate(config: RestaurantConfig?): Double? {
    val rate = config?.manualRate
    return if (config?.rateMode == "manual" && rate != null && rate > 0) rate else null
}

/** Igual que formatBs() en la web: punto de miles y coma decimal (es-VE), 2 decimales. */
fun formatBs(n: Double): String {
    val fmt = java.text.NumberFormat.getNumberInstance(java.util.Locale("es", "VE"))
    fmt.minimumFractionDigits = 2
    fmt.maximumFractionDigits = 2
    return fmt.format(n)
}

/** Igual que bsSub()/"≈ Bs X" en la web: null si no hay tasa cargada (no se muestra nada). */
fun bsSubline(usd: Double, rate: Double?): String? {
    if (rate == null || rate <= 0) return null
    return "≈ Bs " + formatBs(usd * rate)
}

// ---------------- config/license ----------------
data class License(
    val plan: String? = null, // mensual | anual | unica | prueba
    val status: String? = null, // activa | (cualquier otro valor = suspendida)
    val startedAt: Timestamp? = null,
    val expiresAt: Timestamp? = null,
    val notes: String? = null
)

sealed class LicenseState {
    object Checking : LicenseState()
    object Ok : LicenseState()
    data class Blocked(val reason: String, val license: License?) : LicenseState()
    // reason: "no-doc" | "suspendida" | "vencida" | "error"
}

// ---------------- printers ----------------
data class Printer(
    @DocumentId val id: String = "",
    val name: String = "",
    val type: String = "comanda", // comanda | factura
    val stations: List<String> = emptyList(), // ["Bebidas"] si es la de Bar; [] = Cocina/general
    val ip: String? = null,
    // Igual que connType/port/mac en la web (ver printers-overlay → pr-new-conn-chips):
    // impresión automática dentro de la app, aparte del registro solo-organizativo de
    // arriba. null = "Sin conexión directa" (como hasta ahora, con RawBT/PDF manual).
    val connType: String? = null, // "ip" | "bluetooth" | "usb" | null
    val port: Long? = null,
    val mac: String? = null
)

// ---------------- inventory ----------------
data class InventoryItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val category: String = "",
    val unit: String = "",
    val min: Double = 0.0,
    val stock: Double = 0.0
)

// ---------------- purchaseOrders ----------------
data class PurchaseOrder(
    @DocumentId val id: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val quantity: Double = 0.0,
    val unit: String = "",
    val totalCost: Double = 0.0,
    val supplier: String? = null,
    val createdAt: Timestamp? = null,
    val createdBy: String = "-"
)

// ---------------- payments ----------------
data class SplitPayment(
    val method: String = "",
    val currency: String = "USD", // USD | Bs
    val amount: Double = 0.0,
    val usdEquivalent: Double = 0.0
)

data class Payment(
    @DocumentId val id: String = "",
    val tableId: String = "",
    val tableLabel: String = "",
    // "Comedor" | "Patio" | "Delivery" | "Venta Directa" — igual que channel en la web.
    // Los pagos de antes de este campo lo tienen vacío/null; ver paymentChannel() en
    // SalesSummaryBody/buildCorteZText para cómo se infiere el canal en ese caso.
    val channel: String? = null,
    val delivery: DeliveryInfo? = null,
    val items: List<OrderLine> = emptyList(),
    val subtotal: Double = 0.0,
    val tax: Double = 0.0,
    val amount: Double = 0.0,
    val method: String = "",
    val bcvRate: Double? = null,
    val splitBill: Boolean = false,
    val splitPayments: List<SplitPayment>? = null,
    val createdAt: Timestamp? = null
)

/** Datos de un pedido de Delivery, todos opcionales — igual que DELIVERY_FIELD_IDS/
 * DELIVERY_LABELS en docs/index.html. Solo se guarda cuando el canal es "Delivery" y el
 * cajero llenó al menos uno de los 4 campos (ver DeliveryScreen.kt). */
data class DeliveryInfo(
    val customerName: String? = null,
    val customerPhone: String? = null,
    val address: String? = null,
    val courier: String? = null
)

/** Igual que DELIVERY_LABELS + el filtro de deliveryRowsHtml en la web: una fila (etiqueta,
 * valor) por cada campo que el cajero llenó, en el mismo orden en que se ven en el modal de
 * Delivery — usado tanto en el comprobante en pantalla (CajaScreen.kt) como en el texto que
 * se manda a imprimir (ComandaPrinter.kt), para no duplicar esta lista en los dos lugares. */
fun deliveryDisplayRows(d: DeliveryInfo): List<Pair<String, String>> {
    val rows = mutableListOf<Pair<String, String>>()
    d.customerName?.let { rows.add("Cliente" to it) }
    d.customerPhone?.let { rows.add("Teléfono" to it) }
    d.address?.let { rows.add("Dirección" to it) }
    d.courier?.let { rows.add("Repartidor" to it) }
    return rows
}

/** Comprobante/factura armado en memoria justo después de cobrar, para mostrar/imprimir
 * (no es una colección propia: se arma a partir de un Payment recién creado). */
data class Invoice(
    val invoiceNo: String,
    val tableLabel: String,
    val items: List<OrderLine>,
    val subtotal: Double,
    val tax: Double,
    val total: Double,
    val method: String,
    val bcvRate: Double?,
    val paidAt: java.util.Date,
    val splitPayments: List<SplitPayment>? = null,
    val cashier: String = "-"
)
