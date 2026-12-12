package com.ordinirapidi.pos.data

import android.content.Context

/**
 * Guarda EN EL DISCO (SharedPreferences, sobrevive giros de pantalla y cierres de la app) la
 * fecha/hora del último inicio de sesión exitoso. FirebaseAuth ya guarda el token de sesión
 * por su cuenta y lo restaura solo con cada apertura de la app (igual que la web, que nunca
 * pide usuario/contraseña de nuevo mientras no se cierre sesión a mano) — lo que NO traía la
 * app nativa era: (1) usar ese inicio de sesión ya guardado para saltarse LoginScreen al
 * reabrir la app o tras un giro de pantalla (ver AppNav.kt), y (2) un vencimiento: esta clase
 * agrega las dos cosas, haciendo que la sesión se cierre sola si pasan más de 24 horas desde
 * el último login.
 */
object SessionPrefs {
    private const val PREFS_NAME = "session_prefs"
    private const val KEY_LOGIN_AT = "login_at_millis"

    /** 24 horas, en milisegundos. */
    const val SESSION_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Llamar justo después de un login exitoso (LoginScreen). */
    fun markLoginNow(context: Context) {
        prefs(context).edit().putLong(KEY_LOGIN_AT, System.currentTimeMillis()).apply()
    }

    /** Llamar al cerrar sesión (a mano, o porque se venció) para no dejar una marca vieja. */
    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_LOGIN_AT).apply()
    }

    /** Igual que [clear], pero escribe en el disco de forma síncrona (bloquea hasta terminar)
     * en vez de en segundo plano. Usar SOLO justo antes de matar el proceso a propósito (ver
     * "Reconfigurar" en ConfigScreen.kt) — con [clear] normal (apply(), asíncrono) la escritura
     * podía no alcanzar a llegar al disco antes de que Process.killProcess() cortara el proceso,
     * dejando la marca vieja guardada como si nada. */
    fun clearBlocking(context: Context) {
        prefs(context).edit().remove(KEY_LOGIN_AT).commit()
    }

    /** true si hay una marca de login guardada y todavía no pasaron 24 horas desde esa marca. */
    fun isSessionStillValid(context: Context): Boolean {
        val loginAt = prefs(context).getLong(KEY_LOGIN_AT, -1L)
        if (loginAt < 0) return false
        return (System.currentTimeMillis() - loginAt) < SESSION_MAX_AGE_MILLIS
    }
}
