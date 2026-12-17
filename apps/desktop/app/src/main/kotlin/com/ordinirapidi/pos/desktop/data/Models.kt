// Espejo de apps/android/.../data/Models.kt — mismas colecciones de Firestore, mismos campos,
// pero sin las anotaciones @DocumentId/@PropertyName de Firebase (acá los documentos se arman
// a mano desde FirestoreDoc.fields, no hay un SDK que los mapee solo). Si se agrega un campo
// nuevo en docs/index.html o en el Models.kt de Android, replicarlo también acá (Regla 2).
package com.ordinirapidi.pos.desktop.data

// ---------------- tables ----------------
data class RestaurantTable(
    val id: String = "",
    val label: String = "",
    val status: String = "libre", // libre | ocupada | cuenta
    val zone: String = "Comedor",
    val openedAt: FirestoreTimestamp? = null
) {
    companion object {
        fun from(doc: FirestoreDoc): RestaurantTable = with(doc.fields) {
            RestaurantTable(
                id = doc.id,
                label = str("label"),
                status = str("status", "libre"),
                zone = str("zone", "Comedor"),
                openedAt = this["openedAt"] as? FirestoreTimestamp
            )
        }
    }
}

/** Minutos desde que se abrió la mesa — igual que elapsedMinutes() en Android/web, usado para
 * el color de la mesa en el grilla (recién abierta / un rato / bastante tiempo). null si la
 * mesa está libre o el campo no vino. */
fun elapsedMinutes(table: RestaurantTable): Long? {
    val openedAt = table.openedAt ?: return null
    return try {
        val diffMs = System.currentTimeMillis() - java.time.Instant.parse(openedAt.iso).toEpochMilli()
        (diffMs / 60000L).coerceAtLeast(0)
    } catch (_: Exception) {
        null
    }
}

// ---------------- menu ----------------
data class ComboItem(val name: String = "", val qty: Long = 1, val station: String = "") {
    companion object {
        fun from(fields: Map<String, Any?>): ComboItem =
            ComboItem(name = fields.str("name"), qty = fields.long("qty", 1), station = fields.str("station"))
    }
}

data class RecipeLine(val inventoryId: String = "", val qty: Double = 0.0) {
    companion object {
        fun from(fields: Map<String, Any?>): RecipeLine =
            RecipeLine(inventoryId = fields.str("inventoryId"), qty = fields.num("qty"))
    }
}

data class MenuItem(
    val id: String = "",
    val name: String = "",
    val category: String = "",
    val station: String = "",
    val price: Double = 0.0,
    val description: String = "",
    val image: String? = null,
    val isCombo: Boolean = false,
    val comboItems: List<ComboItem> = emptyList(),
    val recipe: List<RecipeLine> = emptyList()
) {
    companion object {
        fun from(doc: FirestoreDoc): MenuItem = with(doc.fields) {
            MenuItem(
                id = doc.id,
                name = str("name"),
                category = str("category"),
                station = str("station"),
                price = num("price"),
                description = str("description"),
                image = strOrNull("image"),
                isCombo = bool("isCombo"),
                comboItems = mapList("comboItems").map { ComboItem.from(it) },
                recipe = mapList("recipe").map { RecipeLine.from(it) }
            )
        }
    }
}

// ---------------- orders ----------------
data class OrderLine(
    val lineId: String = "",
    val name: String = "",
    val qty: Long = 1,
    val price: Double = 0.0,
    val description: String = ""
) {
    fun toFields(): Map<String, Any?> =
        mapOf("lineId" to lineId, "name" to name, "qty" to qty, "price" to price, "description" to description)

    companion object {
        fun from(fields: Map<String, Any?>): OrderLine = OrderLine(
            lineId = fields.str("lineId"),
            name = fields.str("name"),
            qty = fields.long("qty", 1),
            price = fields.num("price"),
            description = fields.str("description")
        )
    }
}

data class Order(
    val id: String = "",
    val tableId: String = "",
    val items: List<OrderLine> = emptyList(),
    val status: String = "abierto" // abierto | enviado | cerrado
) {
    companion object {
        fun from(doc: FirestoreDoc): Order = with(doc.fields) {
            Order(
                id = doc.id,
                tableId = str("tableId"),
                items = mapList("items").map { OrderLine.from(it) },
                status = str("status", "abierto")
            )
        }
    }
}

// ---------------- kitchenTickets ----------------
data class KitchenTicket(
    val id: String = "",
    val tableId: String = "",
    val tableLabel: String = "",
    val lineId: String = "",
    val station: String = "",
    val items: String = "",
    val note: String = "",
    val status: Long = 0, // 0 pendiente, 1 en preparación, 2 listo, 3 entregado
    val cancelled: Boolean = false
) {
    companion object {
        fun from(doc: FirestoreDoc): KitchenTicket = with(doc.fields) {
            KitchenTicket(
                id = doc.id,
                tableId = str("tableId"),
                tableLabel = str("tableLabel"),
                lineId = str("lineId"),
                station = str("station"),
                items = str("items"),
                note = str("note"),
                status = long("status"),
                cancelled = bool("cancelled")
            )
        }
    }
}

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
    val rateMode: String? = null,
    val manualRate: Double? = null
) {
    companion object {
        fun from(doc: FirestoreDoc?): RestaurantConfig? {
            if (doc == null) return null
            return with(doc.fields) {
                RestaurantConfig(
                    name = str("name"),
                    rif = str("rif"),
                    address = str("address"),
                    phone = str("phone"),
                    currency = str("currency", "USD"),
                    taxRate = num("taxRate", 0.16),
                    paymentMethods = stringList("paymentMethods"),
                    closePin = strOrNull("closePin"),
                    barStations = stringList("barStations").ifEmpty { listOf("Bebidas") },
                    barEnabled = bool("barEnabled"),
                    rateMode = strOrNull("rateMode"),
                    manualRate = numOrNull("manualRate")
                )
            }
        }
    }
}

/** Igual que manualBcvRate() en Android/web. */
fun manualBcvRate(config: RestaurantConfig?): Double? {
    val rate = config?.manualRate
    return if (config?.rateMode == "manual" && rate != null && rate > 0) rate else null
}

// ---------------- config/license ----------------
data class License(
    val plan: String? = null,
    val status: String? = null,
    val expiresAtIso: String? = null,
    val notes: String? = null
) {
    companion object {
        fun from(doc: FirestoreDoc?): License? {
            if (doc == null) return null
            return with(doc.fields) {
                License(
                    plan = strOrNull("plan"),
                    status = strOrNull("status"),
                    expiresAtIso = (this["expiresAt"] as? FirestoreTimestamp)?.iso,
                    notes = strOrNull("notes")
                )
            }
        }
    }
}

sealed class LicenseState {
    object Checking : LicenseState()
    object Ok : LicenseState()
    data class Blocked(val reason: String, val license: License?) : LicenseState()
    // reason: "no-doc" | "suspendida" | "vencida" | "error"
}

// ---------------- inventory ----------------
data class InventoryItem(
    val id: String = "",
    val name: String = "",
    val category: String = "",
    val unit: String = "",
    val min: Double = 0.0,
    val stock: Double = 0.0
) {
    companion object {
        fun from(doc: FirestoreDoc): InventoryItem = with(doc.fields) {
            InventoryItem(
                id = doc.id,
                name = str("name"),
                category = str("category"),
                unit = str("unit"),
                min = num("min"),
                stock = num("stock")
            )
        }
    }
}

// ---------------- printers ----------------
data class Printer(
    val id: String = "",
    val name: String = "",
    val type: String = "comanda",
    val stations: List<String> = emptyList(),
    val ip: String? = null,
    val connType: String? = null,
    val port: Long? = null,
    val mac: String? = null
) {
    companion object {
        fun from(doc: FirestoreDoc): Printer = with(doc.fields) {
            Printer(
                id = doc.id,
                name = str("name"),
                type = str("type", "comanda"),
                stations = stringList("stations"),
                ip = strOrNull("ip"),
                connType = strOrNull("connType"),
                port = longOrNull("port"),
                mac = strOrNull("mac")
            )
        }
    }
}
