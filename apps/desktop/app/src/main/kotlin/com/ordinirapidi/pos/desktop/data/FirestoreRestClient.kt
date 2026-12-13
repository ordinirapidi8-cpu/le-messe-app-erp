// Lee documentos de Firestore por su API REST — la misma API que usan por detrás los SDK de
// Android/Web. No hay SDK de Firestore para un escritorio Java/Kotlin puro. Por ahora solo
// lee staff/{uid} (lo mínimo para que el login funcione); leer el resto de las colecciones
// (mesas, menú, cocina, etc.) es parte de portar cada pantalla — todavía no empezado.
// Documentación: https://firebase.google.com/docs/firestore/reference/rest
package com.ordinirapidi.pos.desktop.data

import org.json.JSONObject
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

object FirestoreRestClient {
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    /** Equivalente REST de db.collection("staff").document(uid).get() en Android. Un 404 (el
     * uid no tiene documento de personal) NO es un error — se devuelve éxito con null, para
     * que quien llama muestre "este usuario no está registrado como personal", igual que hace
     * Android cuando toObject() da null. */
    fun getStaffMember(projectId: String, idToken: String, uid: String): Result<StaffMember?> {
        val uri = "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/staff/$uid"
        val request = HttpRequest.newBuilder()
            .uri(URI.create(uri))
            .header("Authorization", "Bearer $idToken")
            .GET()
            .build()
        return try {
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            when {
                response.statusCode() == 404 -> Result.success(null)
                response.statusCode() in 200..299 -> {
                    val fields = JSONObject(response.body()).optJSONObject("fields") ?: JSONObject()
                    Result.success(
                        StaffMember(
                            uid = uid,
                            email = stringField(fields, "email"),
                            name = stringField(fields, "name"),
                            role = stringField(fields, "role").ifEmpty { "mesero" }
                        )
                    )
                }
                else -> Result.failure(
                    Exception("Firestore respondió ${response.statusCode()}: ${response.body().take(200)}")
                )
            }
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo conectar con Firestore: ${e.message}"))
        }
    }

    /** Los valores de Firestore vienen envueltos según su tipo:
     * {"stringValue": "..."}, {"integerValue": "..."}, {"booleanValue": true}, etc. — ver
     * https://firebase.google.com/docs/firestore/reference/rest/v1/Value
     * Esto solo destapa el caso stringValue, que es todo lo que necesita StaffMember. */
    private fun stringField(fields: JSONObject, name: String): String =
        fields.optJSONObject(name)?.optString("stringValue", "").orEmpty()
}
