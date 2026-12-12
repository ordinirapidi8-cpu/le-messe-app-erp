package com.ordinirapidi.pos.data

import java.text.Normalizer

/**
 * "Compra del distribuidor" (import masivo aditivo de inventario, con costo) — igual en
 * espíritu a la función homónima de docs/index.html (buscar "Compra del distribuidor" ahí),
 * pero SOLO con CSV acá (no .xlsx/.xls como la web): este entorno de desarrollo no puede
 * compilar un Gradle real, así que no hay forma de verificar que una librería nueva para
 * leer Excel (ej. Apache POI) compile sin romper nada. CSV no necesita ninguna dependencia
 * nueva. Esta es una divergencia deliberada de Regla 2 que se le explica al usuario.
 *
 * A diferencia del import existente (que aún no existe en nativo, solo en la web, y
 * SOBRESCRIBE stock/min), esto SUMA la cantidad al stock actual de cada insumo y además
 * registra el costo/proveedor en purchaseOrders — igual que varias "+ Compra" (ver
 * PurchaseDialog/FirestoreRepository.registerPurchase) hechas de una sola vez.
 */

/** Igual que normalizeForMatch()/normalizeHeader() en docs/index.html, para que el
 * emparejamiento de nombres de insumos sea idéntico entre web y nativo (Regla 1/2). */
fun normalizeForMatch(s: String?): String {
    val lower = (s ?: "").lowercase()
    val decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD)
    return decomposed.replace(Regex("[̀-ͯ]"), "")
}

fun normalizeHeader(s: String?): String =
    normalizeForMatch(s).replace(Regex("[^a-z0-9]"), "")

/** Mismos alias que INV_PURCHASE_ALIASES/INV_IMPORT_ALIASES.name|unit en docs/index.html. */
object PurchaseImportAliases {
    val name = listOf("nombre", "name", "producto", "insumo", "item", "articulo", "descripcion")
    val unit = listOf("unidad", "unit", "um", "medida")
    val quantity = listOf("cantidad", "qty", "cant", "unidades", "unds", "bultos", "cajas")
    val cost = listOf(
        "costo total", "costo", "precio total", "precio unitario", "precio unit",
        "precio", "monto", "importe", "total", "subtotal", "valor", "pu"
    )
    val supplier = listOf("proveedor", "distribuidor", "supplier")
}

/** Igual que findImportColumn() en docs/index.html: coincidencia exacta primero, luego por
 * substring, excluyendo columnas ya asignadas a otro campo — así "Unidades" (cantidad) no
 * se vuelve a tomar como columna de "unidad" de medida (kg/L/u) solo porque "unidades"
 * contiene "unidad" como substring. */
fun findImportColumn(headerKeys: List<String>, aliases: List<String>, excludeKeys: Set<String> = emptySet()): String? {
    val candidates = headerKeys.filter { it !in excludeKeys }
    val normMap = candidates.map { it to normalizeHeader(it) }
    for (alias in aliases) {
        val aliasNorm = alias.replace(Regex("[^a-z0-9]"), "")
        normMap.firstOrNull { it.second == aliasNorm }?.let { return it.first }
    }
    for (alias in aliases) {
        val aliasNorm = alias.replace(Regex("[^a-z0-9]"), "")
        normMap.firstOrNull { it.second.contains(aliasNorm) }?.let { return it.first }
    }
    return null
}

/** Parser CSV mínimo (RFC4180: comas, comillas dobles, comillas escapadas "" y saltos de
 * línea dentro de un campo entre comillas). */
fun parseCsv(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var field = StringBuilder()
    var row = mutableListOf<String>()
    var inQuotes = false
    var i = 0
    val n = text.length
    while (i < n) {
        val c = text[i]
        if (inQuotes) {
            when {
                c == '"' && i + 1 < n && text[i + 1] == '"' -> { field.append('"'); i += 2 }
                c == '"' -> { inQuotes = false; i++ }
                else -> { field.append(c); i++ }
            }
        } else {
            when (c) {
                '"' -> { inQuotes = true; i++ }
                ',' -> { row.add(field.toString()); field = StringBuilder(); i++ }
                '\r' -> { i++ }
                '\n' -> {
                    row.add(field.toString())
                    field = StringBuilder()
                    rows.add(row)
                    row = mutableListOf()
                    i++
                }
                else -> { field.append(c); i++ }
            }
        }
    }
    if (field.isNotEmpty() || row.isNotEmpty()) {
        row.add(field.toString())
        rows.add(row)
    }
    return rows.filter { r -> r.any { it.isNotBlank() } }
}

/** Igual que XLSX.utils.sheet_to_json en la web: primera fila = encabezado. */
fun csvRowsToMaps(rows: List<List<String>>): List<Map<String, String>> {
    if (rows.size < 2) return emptyList()
    val header = rows[0]
    return rows.drop(1).map { r ->
        header.indices.associate { idx -> header[idx] to (r.getOrNull(idx) ?: "") }
    }
}

data class PurchaseImportColumns(
    val name: String?,
    val quantity: String?,
    val cost: String?,
    val supplier: String?,
    val unit: String?
)

data class PendingPurchaseImportRow(
    val name: String,
    val quantity: Double,
    val rawCost: Double,
    val unit: String,
    val supplier: String,
    val existingId: String?,
    val prevStock: Double?
) {
    fun totalCost(costMode: PurchaseCostMode): Double =
        if (costMode == PurchaseCostMode.UNIT) rawCost * quantity else rawCost
}

enum class PurchaseCostMode { TOTAL, UNIT }

/** Detecta columnas + arma las filas pendientes, igual que el handler de
 * inv-purchase-import-file-input en docs/index.html. */
fun buildPurchaseImportRows(
    rawRows: List<Map<String, String>>,
    inventory: List<InventoryItem>
): Pair<PurchaseImportColumns, List<PendingPurchaseImportRow>> {
    if (rawRows.isEmpty()) {
        return PurchaseImportColumns(null, null, null, null, null) to emptyList()
    }
    val headerKeys = rawRows[0].keys.toList()
    val colName = findImportColumn(headerKeys, PurchaseImportAliases.name)
    val colQuantity = findImportColumn(headerKeys, PurchaseImportAliases.quantity, setOfNotNull(colName))
    val colCost = findImportColumn(headerKeys, PurchaseImportAliases.cost, setOfNotNull(colName, colQuantity))
    val colSupplier = findImportColumn(headerKeys, PurchaseImportAliases.supplier, setOfNotNull(colName, colQuantity, colCost))
    val colUnit = findImportColumn(headerKeys, PurchaseImportAliases.unit, setOfNotNull(colName, colQuantity, colCost, colSupplier))
    val col = PurchaseImportColumns(colName, colQuantity, colCost, colSupplier, colUnit)

    if (colName == null || colQuantity == null) return col to emptyList()

    val byNormName = inventory.associateBy { normalizeForMatch(it.name) }
    val pending = rawRows.mapNotNull { r ->
        val name = (r[colName] ?: "").trim()
        if (name.isEmpty()) return@mapNotNull null
        val qty = (r[colQuantity] ?: "").toDoubleOrNull() ?: 0.0
        if (qty <= 0) return@mapNotNull null
        val existing = byNormName[normalizeForMatch(name)]
        val rawCost = colCost?.let { (r[it] ?: "").toDoubleOrNull() ?: 0.0 } ?: 0.0
        PendingPurchaseImportRow(
            name = name,
            quantity = qty,
            rawCost = rawCost,
            unit = colUnit?.let { (r[it] ?: "").trim() } ?: (existing?.unit ?: ""),
            supplier = colSupplier?.let { (r[it] ?: "").trim() } ?: "",
            existingId = existing?.id,
            prevStock = existing?.stock
        )
    }
    return col to pending
}
