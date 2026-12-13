// Equivalente de escritorio a SessionPrefs.kt de Android. En Android, FirebaseAuth guarda la
// sesión sola (el SDK se encarga) y SessionPrefs solo decide si saltarse LoginScreen o no al
// reabrir la app (con un vencimiento de 24hs). Acá no hay SDK: esto guarda a mano lo necesario
// para restaurar la sesión (el refresh token) MÁS la misma regla de vencimiento a las 24 horas.
package com.ordinirapidi.pos.desktop.data

import java.util.prefs.Preferences

object SessionStore {
    private val prefs: Preferences = Preferences.userRoot().node("com/ordinirapidi/pos/desktop/session")
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_UID = "uid"
    private const val KEY_EMAIL = "email"
    private const val KEY_LOGIN_AT = "login_at_millis"

    /** 24 horas, en milisegundos — mismo valor que SESSION_MAX_AGE_MILLIS en Android. */
    const val SESSION_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000

    /** Llamar justo después de un login o un refresh de sesión exitoso. */
    fun markLogin(refreshToken: String, uid: String, email: String) {
        prefs.put(KEY_REFRESH_TOKEN, refreshToken)
        prefs.put(KEY_UID, uid)
        prefs.put(KEY_EMAIL, email)
        prefs.putLong(KEY_LOGIN_AT, System.currentTimeMillis())
        try { prefs.flush() } catch (_: Exception) { }
    }

    /** Llamar al cerrar sesión a mano, o cuando un refresh falla (sesión vencida/revocada). */
    fun clear() {
        prefs.remove(KEY_REFRESH_TOKEN)
        prefs.remove(KEY_UID)
        prefs.remove(KEY_EMAIL)
        prefs.remove(KEY_LOGIN_AT)
        try { prefs.flush() } catch (_: Exception) { }
    }

    /** true si hay una marca de login guardada y todavía no pasaron 24 horas desde esa marca
     * — igual que isSessionStillValid() en Android. */
    fun isSessionStillValid(): Boolean {
        val loginAt = prefs.getLong(KEY_LOGIN_AT, -1L)
        if (loginAt < 0) return false
        return (System.currentTimeMillis() - loginAt) < SESSION_MAX_AGE_MILLIS
    }

    fun savedRefreshToken(): String? = prefs.get(KEY_REFRESH_TOKEN, null)
}
