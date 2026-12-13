// Mantiene viva la sesión (idToken) mientras la app está abierta, refrescándola sola antes de
// que venza. Los idToken de Identity Toolkit duran 1 hora; sin esto, cualquier pantalla que
// haga polling de datos (Mesas, Cocina, Caja, Config) se quedaría sin poder leer/escribir
// Firestore después de la primera hora de uso, sin aviso ni forma obvia de reconectar. Un solo
// lugar central para todas las pantallas, en vez de que cada una reimplemente su propio
// refresco (y para no tener que pasar session/config a mano por cada Composable).
package com.ordinirapidi.pos.desktop.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object AuthSessionManager {
    private val mutex = Mutex()
    private var config: FirebaseProjectConfig? = null
    private var session: AuthSession? = null
    private var expiresAtMs: Long = 0L

    // Los idToken de Identity Toolkit duran 3600s — refrescamos a los 50 min, con margen
    // cómodo en vez de esperar al límite exacto.
    private const val LIFETIME_MS = 50L * 60_000L

    /** Llamar justo después de un login o una restauración de sesión exitosa. */
    fun start(config: FirebaseProjectConfig, session: AuthSession) {
        this.config = config
        this.session = session
        this.expiresAtMs = System.currentTimeMillis() + LIFETIME_MS
    }

    /** Llamar al cerrar sesión o reconfigurar el dispositivo. */
    fun clear() {
        config = null
        session = null
        expiresAtMs = 0L
    }

    val projectId: String? get() = config?.projectId
    val uid: String? get() = session?.uid

    /** El idToken vigente para una llamada REST — lo refresca solo si ya está por vencer.
     * null solo si todavía no hay sesión iniciada (no debería llamarse antes de [start]). */
    suspend fun idToken(): String? = mutex.withLock {
        val cfg = config ?: return@withLock null
        val current = session ?: return@withLock null
        if (System.currentTimeMillis() < expiresAtMs) return@withLock current.idToken

        IdentityToolkitClient.refreshIdToken(cfg.apiKey, current.refreshToken).fold(
            onSuccess = { refreshed ->
                // refreshIdToken no devuelve el email (ver IdentityToolkitClient) — se
                // conserva el que ya teníamos, todo lo demás se reemplaza.
                val merged = refreshed.copy(email = current.email)
                session = merged
                expiresAtMs = System.currentTimeMillis() + LIFETIME_MS
                SessionStore.markLogin(merged.refreshToken, merged.uid, merged.email)
                merged.idToken
            },
            onFailure = { null }
        )
    }
}
