// Atajos para leer un Map<String, Any?> (los campos ya decodificados de un FirestoreDoc, ver
// FirestoreValue.kt) con un valor por defecto cuando el campo no está o vino de otro tipo —
// mismo espíritu que lo que .toObject(Clase::class.java) hace solo en Android.
package com.ordinirapidi.pos.desktop.data

fun Map<String, Any?>.str(key: String, default: String = ""): String =
    this[key] as? String ?: default

fun Map<String, Any?>.strOrNull(key: String): String? = this[key] as? String

fun Map<String, Any?>.num(key: String, default: Double = 0.0): Double =
    (this[key] as? Number)?.toDouble() ?: default

fun Map<String, Any?>.numOrNull(key: String): Double? = (this[key] as? Number)?.toDouble()

fun Map<String, Any?>.long(key: String, default: Long = 0L): Long =
    (this[key] as? Number)?.toLong() ?: default

fun Map<String, Any?>.longOrNull(key: String): Long? = (this[key] as? Number)?.toLong()

fun Map<String, Any?>.bool(key: String, default: Boolean = false): Boolean =
    this[key] as? Boolean ?: default

@Suppress("UNCHECKED_CAST")
fun Map<String, Any?>.stringList(key: String): List<String> =
    (this[key] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

@Suppress("UNCHECKED_CAST")
fun Map<String, Any?>.mapList(key: String): List<Map<String, Any?>> =
    (this[key] as? List<*>)?.mapNotNull { it as? Map<String, Any?> } ?: emptyList()
