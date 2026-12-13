// Habla directo con la API REST de Identity Toolkit — la misma API que usan por detrás el SDK
// de Firebase Auth de Android y de Web. No hay SDK oficial de Firebase Auth para un escritorio
// Java/Kotlin puro, así que esto reemplaza a FirebaseAuth.signInWithEmailAndPassword de
// Android (ver apps/android/.../data/FirestoreRepository.kt → signIn()).
// Documentación de estos dos endpoints: https://firebase.google.com/docs/reference/rest/auth
package com.ordinirapidi.pos.desktop.data

import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Lo que devuelve un login o un refresh exitoso — el equivalente, en REST, al estado que el
 * SDK de Firebase Auth maneja solo en Android/Web. */
data class AuthSession(
    val idToken: String,
    val refreshToken: String,
    val uid: String,
    val email: String
)

class AuthException(message: String) : Exception(message)

object IdentityToolkitClient {
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    /** Equivalente REST de signInWithEmailAndPassword(). */
    fun signInWithPassword(apiKey: String, email: String, password: String): Result<AuthSession> {
        val body = JSONObject()
            .put("email", email)
            .put("password", password)
            .put("returnSecureToken", true)
            .toString()
        val request = HttpRequest.newBuilder()
            .uri(URI.create("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$apiKey"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        return send(request) { json ->
            AuthSession(
                idToken = json.getString("idToken"),
                refreshToken = json.getString("refreshToken"),
                uid = json.getString("localId"),
                email = json.optString("email", "")
            )
        }
    }

    /** Cambia un refresh token guardado por un idToken nuevo, para restaurar la sesión al
     * reabrir la app sin pedir usuario/contraseña de nuevo (ver SessionStore.kt) — este
     * endpoint es DISTINTO del de arriba (securetoken, no identitytoolkit) y espera el cuerpo
     * como form-urlencoded, no como JSON; así lo documenta Google. */
    fun refreshIdToken(apiKey: String, refreshToken: String): Result<AuthSession> {
        val form = "grant_type=refresh_token&refresh_token=" +
            URLEncoder.encode(refreshToken, "UTF-8")
        val request = HttpRequest.newBuilder()
            .uri(URI.create("https://securetoken.googleapis.com/v1/token?key=$apiKey"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build()
        return send(request) { json ->
            AuthSession(
                idToken = json.getString("id_token"),
                refreshToken = json.getString("refresh_token"),
                uid = json.getString("user_id"),
                email = "" // este endpoint no devuelve el email, a diferencia del de login
            )
        }
    }

    private fun send(request: HttpRequest, onSuccess: (JSONObject) -> AuthSession): Result<AuthSession> {
        return try {
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            val json = JSONObject(response.body())
            if (response.statusCode() in 200..299) {
                Result.success(onSuccess(json))
            } else {
                Result.failure(AuthException(friendlyError(json)))
            }
        } catch (e: Exception) {
            Result.failure(AuthException("No se pudo conectar con el servidor: ${e.message}"))
        }
    }

    /** Traduce los códigos de error de Identity Toolkit (en inglés, pensados para
     * programadores) a mensajes en español para quien está parado frente al POS. */
    private fun friendlyError(json: JSONObject): String {
        val code = json.optJSONObject("error")?.optString("message", "").orEmpty()
        return when {
            code.startsWith("EMAIL_NOT_FOUND") ||
                code.startsWith("INVALID_LOGIN_CREDENTIALS") ||
                code.startsWith("INVALID_PASSWORD") -> "Correo o contraseña incorrectos."
            code.startsWith("USER_DISABLED") -> "Este usuario fue deshabilitado."
            code.startsWith("TOO_MANY_ATTEMPTS_TRY_LATER") ->
                "Demasiados intentos — esperá un momento y probá de nuevo."
            code.startsWith("INVALID_EMAIL") -> "Ese correo no es válido."
            code.isEmpty() -> "No se pudo iniciar sesión."
            else -> "No se pudo iniciar sesión: $code"
        }
    }
}
