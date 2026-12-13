// Cliente genérico de la API REST de Firestore — la misma API que usan por detrás los SDK de
// Android/Web, hablada a mano porque no existe un SDK de Firestore para un escritorio
// Java/Kotlin puro. Cubre lo que FirestoreRepository.kt (Android) hace con el SDK: leer un
// documento, listar una colección (con paginación), crear, actualizar (reemplazo total o
// "merge" de ciertos campos) y borrar, más escrituras atómicas agrupadas (batch) y el
// incremento atómico de un contador (usado para el correlativo de facturas, igual que
// nextInvoiceNumber() en Android/web).
//
// Lo que esto NO tiene (a diferencia del SDK): listeners en tiempo real (onSnapshot /
// addSnapshotListener). La API REST simple no los da — hay que refrescar por polling
// (ver DesktopRepository.kt), a diferencia de Android/web que se enteran al instante de
// cualquier cambio. Es la limitación más importante de este enfoque, documentada también en
// README.md.
//
// Documentación: https://firebase.google.com/docs/firestore/reference/rest
package com.ordinirapidi.pos.desktop.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Una fila de una colección: su id de documento + sus campos ya decodificados a tipos
 * normales de Kotlin (ver FirestoreValue.kt). */
data class FirestoreDoc(val id: String, val fields: Map<String, Any?>)

/** Una escritura dentro de un batch atómico (ver [FirestoreRestClient.commit]) — mismo
 * espíritu que db.batch() en Android, donde varias escrituras se aplican todas juntas o
 * ninguna. */
sealed class FirestoreWrite {
    /** path relativo, ej. "tables/abc123". [mergeFields] null = reemplaza el documento entero
     * (igual a .set(data) sin merge); con una lista = solo toca esos campos (igual a
     * .update(...) o .set(data, merge=true)). */
    data class Update(val path: String, val fields: Map<String, Any?>, val mergeFields: List<String>? = null) : FirestoreWrite()
    data class Delete(val path: String) : FirestoreWrite()
    /** Incrementa [field] en [by] de forma atómica (igual que FieldValue.increment()) — el
     * valor resultante viene en la respuesta de [FirestoreRestClient.commit]. [by] puede ser
     * Long (ej. el correlativo de facturas) o Double (ej. descuentos de inventario con
     * fracciones, como 0.5 kg por plato vendido — igual que Android, que acepta Double ahí). */
    data class Increment(val path: String, val field: String, val by: Number) : FirestoreWrite()
}

object FirestoreRestClient {
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    private fun docsRoot(projectId: String) =
        "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents"

    private fun fullName(projectId: String, path: String) =
        "projects/$projectId/databases/(default)/documents/$path"

    private fun idFromName(name: String) = name.substringAfterLast("/")

    private fun authed(uri: String, idToken: String) =
        HttpRequest.newBuilder().uri(URI.create(uri)).header("Authorization", "Bearer $idToken")

    // ---------------- Leer un documento ----------------
    /** Equivalente REST de db.collection(...).document(id).get(). Un 404 (no existe) NO es un
     * error — se devuelve éxito con null, igual que toObject() dando null en Android. */
    fun getDocument(projectId: String, idToken: String, path: String): Result<FirestoreDoc?> {
        val request = authed("${docsRoot(projectId)}/$path", idToken).GET().build()
        return try {
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            when {
                response.statusCode() == 404 -> Result.success(null)
                response.statusCode() in 200..299 -> {
                    val json = JSONObject(response.body())
                    val fields = decodeFirestoreFields(json.optJSONObject("fields"))
                    Result.success(FirestoreDoc(idFromName(json.optString("name", path)), fields))
                }
                else -> Result.failure(firestoreError(response))
            }
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo conectar con Firestore: ${e.message}"))
        }
    }

    /** Equivalente REST de db.collection("staff").document(uid).get() más el mapeo a
     * StaffMember, para no repetir ese mapeo en LoginScreen/Main. */
    fun getStaffMember(projectId: String, idToken: String, uid: String): Result<StaffMember?> =
        getDocument(projectId, idToken, "staff/$uid").map { doc ->
            doc?.let {
                StaffMember(
                    uid = uid,
                    email = it.fields["email"] as? String ?: "",
                    name = it.fields["name"] as? String ?: "",
                    role = (it.fields["role"] as? String)?.ifEmpty { "mesero" } ?: "mesero"
                )
            }
        }

    // ---------------- Listar una colección (con paginación) ----------------
    /** Equivalente REST de db.collection(path).get() (trae TODO de una vez, trayendo tantas
     * páginas como haga falta — Firestore solo da hasta pageSize documentos por respuesta). No
     * ordena en el servidor salvo que se pida [orderBy] (un índice simple de un campo alcanza
     * para los usos de acá: createdAt ascendente/descendente). */
    fun listDocuments(
        projectId: String,
        idToken: String,
        collectionPath: String,
        orderBy: String? = null,
        pageSize: Int = 300
    ): Result<List<FirestoreDoc>> {
        val all = mutableListOf<FirestoreDoc>()
        var pageToken: String? = null
        try {
            do {
                val params = mutableListOf("pageSize=$pageSize")
                if (orderBy != null) params += "orderBy=${URLEncoder.encode(orderBy, "UTF-8")}"
                if (pageToken != null) params += "pageToken=${URLEncoder.encode(pageToken, "UTF-8")}"
                val uri = "${docsRoot(projectId)}/$collectionPath?${params.joinToString("&")}"
                val request = authed(uri, idToken).GET().build()
                val response = http.send(request, HttpResponse.BodyHandlers.ofString())
                if (response.statusCode() !in 200..299) return Result.failure(firestoreError(response))
                val json = JSONObject(response.body())
                val docs = json.optJSONArray("documents") ?: JSONArray()
                for (i in 0 until docs.length()) {
                    val d = docs.getJSONObject(i)
                    all += FirestoreDoc(idFromName(d.optString("name")), decodeFirestoreFields(d.optJSONObject("fields")))
                }
                pageToken = json.optString("nextPageToken", "").ifEmpty { null }
            } while (pageToken != null)
            return Result.success(all)
        } catch (e: Exception) {
            return Result.failure(Exception("No se pudo conectar con Firestore: ${e.message}"))
        }
    }

    // ---------------- Crear (id automático o elegido) ----------------
    /** Equivalente REST de db.collection(path).add(fields) (id automático) o
     * db.collection(path).document(documentId).set(fields) si se pasa [documentId]. Devuelve
     * el id del documento creado. */
    fun createDocument(
        projectId: String,
        idToken: String,
        collectionPath: String,
        fields: Map<String, Any?>,
        documentId: String? = null
    ): Result<String> {
        val query = if (documentId != null) "?documentId=${URLEncoder.encode(documentId, "UTF-8")}" else ""
        val uri = "${docsRoot(projectId)}/$collectionPath$query"
        val body = JSONObject().put("fields", encodeFirestoreFields(fields)).toString()
        val request = authed(uri, idToken)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        return try {
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) return Result.failure(firestoreError(response))
            val json = JSONObject(response.body())
            Result.success(idFromName(json.optString("name")))
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo conectar con Firestore: ${e.message}"))
        }
    }

    // ---------------- Actualizar (reemplazo total o "merge" de campos puntuales) ----------------
    /** [mergeFields] null = reemplaza el documento entero con [fields] (igual a .set(data) sin
     * merge, y sirve también como upsert si el documento todavía no existe); con una lista =
     * solo toca esos campos top-level, el resto queda como estaba (igual a .update(...) o
     * .set(data, merge=true) de Android). */
    fun patchDocument(
        projectId: String,
        idToken: String,
        path: String,
        fields: Map<String, Any?>,
        mergeFields: List<String>? = null
    ): Result<Unit> {
        val query = if (mergeFields != null && mergeFields.isNotEmpty()) {
            "?" + mergeFields.joinToString("&") { "updateMask.fieldPaths=${URLEncoder.encode(it, "UTF-8")}" }
        } else ""
        val uri = "${docsRoot(projectId)}/$path$query"
        val body = JSONObject().put("fields", encodeFirestoreFields(fields)).toString()
        val request = authed(uri, idToken)
            .header("Content-Type", "application/json")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(body))
            .build()
        return try {
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) Result.failure(firestoreError(response)) else Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo conectar con Firestore: ${e.message}"))
        }
    }

    // ---------------- Borrar ----------------
    fun deleteDocument(projectId: String, idToken: String, path: String): Result<Unit> {
        val request = authed("${docsRoot(projectId)}/$path", idToken).DELETE().build()
        return try {
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) Result.failure(firestoreError(response)) else Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo conectar con Firestore: ${e.message}"))
        }
    }

    // ---------------- Escrituras atómicas agrupadas (batch) ----------------
    /** Aplica todas las [writes] juntas y en orden, o ninguna — igual que db.batch().commit()
     * en Android. Devuelve, por cada escritura, el "transformResults" que haya (solo las
     * [FirestoreWrite.Increment] lo usan, para leer el valor resultante sin un segundo viaje de
     * red). */
    fun commit(projectId: String, idToken: String, writes: List<FirestoreWrite>): Result<List<Number?>> {
        if (writes.isEmpty()) return Result.success(emptyList())
        val writesJson = JSONArray()
        writes.forEach { w ->
            val entry = JSONObject()
            when (w) {
                is FirestoreWrite.Update -> {
                    entry.put("update", JSONObject().put("name", fullName(projectId, w.path)).put("fields", encodeFirestoreFields(w.fields)))
                    if (w.mergeFields != null) {
                        entry.put("updateMask", JSONObject().put("fieldPaths", JSONArray(w.mergeFields)))
                    }
                }
                is FirestoreWrite.Delete -> entry.put("delete", fullName(projectId, w.path))
                is FirestoreWrite.Increment -> {
                    val transform = JSONObject().put("document", fullName(projectId, w.path))
                    val fieldTransform = JSONObject()
                        .put("fieldPath", w.field)
                        .put("increment", encodeFirestoreValue(w.by))
                    transform.put("fieldTransforms", JSONArray().put(fieldTransform))
                    entry.put("transform", transform)
                }
            }
            writesJson.put(entry)
        }
        val body = JSONObject().put("writes", writesJson).toString()
        val uri = "${docsRoot(projectId)}:commit"
        val request = authed(uri, idToken)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        return try {
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) return Result.failure(firestoreError(response))
            val json = JSONObject(response.body())
            val results = json.optJSONArray("writeResults") ?: JSONArray()
            val values = (0 until results.length()).map { i ->
                val transformResults = results.getJSONObject(i).optJSONArray("transformResults")
                if (transformResults != null && transformResults.length() > 0) {
                    (decodeFirestoreValue(transformResults.getJSONObject(0)) as? Number)
                } else null
            }
            Result.success(values)
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo conectar con Firestore: ${e.message}"))
        }
    }

    /** Incrementa [field] de forma atómica (varias PCs/celulares cobrando al mismo tiempo nunca
     * repiten el mismo número) y devuelve el valor YA incrementado — usado para
     * counters/invoices/value, igual que nextInvoiceNumber() en Android/web. */
    fun incrementAndGet(projectId: String, idToken: String, path: String, field: String, by: Long = 1L): Result<Long> =
        commit(projectId, idToken, listOf(FirestoreWrite.Increment(path, field, by))).mapCatching { results ->
            results.firstOrNull()?.toLong() ?: throw IllegalStateException("Firestore no devolvió el valor incrementado.")
        }

    private fun firestoreError(response: HttpResponse<String>): Exception {
        val detail = try {
            JSONObject(response.body()).optJSONObject("error")?.optString("message")
        } catch (_: Exception) { null }
        return Exception("Firestore respondió ${response.statusCode()}${detail?.let { ": $it" } ?: ""}")
    }
}
