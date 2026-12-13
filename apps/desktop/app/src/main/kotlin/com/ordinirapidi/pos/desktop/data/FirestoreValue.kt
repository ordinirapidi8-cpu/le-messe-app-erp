// Conversión entre valores "normales" de Kotlin (String, Long, Double, Boolean, List, Map, null)
// y el formato "typed value" que usa la API REST de Firestore para CADA campo de un documento
// (ej. un String no es solo "hola", es {"stringValue":"hola"}) — esto es lo que el SDK de
// Firebase hace por dentro y que acá hay que hacer a mano. Ver:
// https://firebase.google.com/docs/firestore/reference/rest/v1/Value
package com.ordinirapidi.pos.desktop.data

import org.json.JSONArray
import org.json.JSONObject

/** Un valor Kotlin "de verdad" (no un documento de Firestore) a su representación típica de
 * Firestore, ej. 5L -> {"integerValue":"5"}, "hola" -> {"stringValue":"hola"}. */
fun encodeFirestoreValue(value: Any?): JSONObject {
    val out = JSONObject()
    when (value) {
        null -> out.put("nullValue", JSONObject.NULL)
        is Boolean -> out.put("booleanValue", value)
        // Firestore codifica los enteros (int64) como STRING en JSON (para no perder precisión
        // en lenguajes como JS) — por eso v.toString(), no el número directo.
        is Int -> out.put("integerValue", value.toLong().toString())
        is Long -> out.put("integerValue", value.toString())
        is Double -> out.put("doubleValue", value)
        is Float -> out.put("doubleValue", value.toDouble())
        is String -> out.put("stringValue", value)
        is FirestoreTimestamp -> out.put("timestampValue", value.iso)
        is Map<*, *> -> {
            val fields = JSONObject()
            value.forEach { (k, v) -> fields.put(k.toString(), encodeFirestoreValue(v)) }
            out.put("mapValue", JSONObject().put("fields", fields))
        }
        is List<*> -> {
            val values = JSONArray()
            value.forEach { values.put(encodeFirestoreValue(it)) }
            out.put("arrayValue", JSONObject().put("values", values))
        }
        else -> out.put("stringValue", value.toString())
    }
    return out
}

/** La dirección inversa: lee un "typed value" de Firestore y devuelve el valor Kotlin normal
 * (Long para integerValue, Double para doubleValue, String para stringValue/timestampValue,
 * etc. — timestampValue se deja como String ISO-8601 tal cual, ver FirestoreTimestamp). */
fun decodeFirestoreValue(value: JSONObject?): Any? {
    if (value == null) return null
    return when {
        value.has("nullValue") -> null
        value.has("booleanValue") -> value.getBoolean("booleanValue")
        value.has("integerValue") -> value.getString("integerValue").toLongOrNull() ?: 0L
        value.has("doubleValue") -> value.getDouble("doubleValue")
        value.has("stringValue") -> value.getString("stringValue")
        value.has("timestampValue") -> FirestoreTimestamp(value.getString("timestampValue"))
        value.has("mapValue") -> {
            val fields = value.getJSONObject("mapValue").optJSONObject("fields") ?: JSONObject()
            val out = LinkedHashMap<String, Any?>()
            fields.keys().forEach { k -> out[k] = decodeFirestoreValue(fields.optJSONObject(k)) }
            out
        }
        value.has("arrayValue") -> {
            val values = value.getJSONObject("arrayValue").optJSONArray("values") ?: JSONArray()
            (0 until values.length()).map { i -> decodeFirestoreValue(values.optJSONObject(i)) }
        }
        else -> null
    }
}

/** Un mapa Kotlin (los campos de UN documento) a la forma {"fields": {...}} que espera/devuelve
 * la API REST de Firestore adentro de un Document. */
fun encodeFirestoreFields(fields: Map<String, Any?>): JSONObject {
    val out = JSONObject()
    fields.forEach { (k, v) -> out.put(k, encodeFirestoreValue(v)) }
    return out
}

fun decodeFirestoreFields(fields: JSONObject?): Map<String, Any?> {
    if (fields == null) return emptyMap()
    val out = LinkedHashMap<String, Any?>()
    fields.keys().forEach { k -> out[k] = decodeFirestoreValue(fields.optJSONObject(k)) }
    return out
}

/** Envoltorio simple para no confundir un String cualquiera con una fecha: ver "createdAt" en
 * KitchenTicket/Payment/PurchaseOrder. [iso] es texto ISO-8601 (java.time.Instant.toString()).
 * OJO: esto se calcula en el reloj de ESTA PC (a diferencia de FieldValue.serverTimestamp(),
 * que usa el reloj del servidor) — para una app de restaurante, con el reloj del sistema
 * razonablemente bien puesto, esto alcanza; si algún día da problemas de huso horario/reloj
 * desincronizado entre PCs, ahí sí migrar al transform "setToServerValue":"REQUEST_TIME". */
data class FirestoreTimestamp(val iso: String) {
    companion object {
        fun now(): FirestoreTimestamp = FirestoreTimestamp(java.time.Instant.now().toString())
    }
}
