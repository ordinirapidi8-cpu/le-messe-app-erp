// La config de Firebase de ESTE dispositivo (qué restaurante), igual en espíritu a
// ProjectConfig.kt de Android y al bloque equivalente de docs/index.html — pero en vez del
// google-services.json de Android, acá se acepta pegar el mismo bloque "firebaseConfig"
// (formato Web) que ya usan docs/index.html y firebase/sembrar-restaurante.html, porque es lo
// que el usuario ya tiene a mano para cada restaurante (son las dos cosas que necesita un
// cliente REST: projectId y apiKey — todo lo demás del bloque, como authDomain o appId, es
// para el SDK de JS del navegador y acá no se usa).
package com.ordinirapidi.pos.desktop.data

import org.json.JSONObject
import java.util.prefs.Preferences

data class FirebaseProjectConfig(
    val projectId: String,
    val apiKey: String
)

/** Por qué un bloque pegado no sirvió — en español, para quien configura la PC, no para quien
 * programa. */
sealed class ProjectConfigParseError(val message: String) {
    object Empty : ProjectConfigParseError(
        "Pegá el bloque de configuración de Firebase (\"firebaseConfig\") del restaurante."
    )
    object NotJson : ProjectConfigParseError(
        "Esto no parece el bloque de configuración de Firebase (no es JSON válido). " +
            "Verificá que copiaste el bloque completo, con las llaves { } incluidas."
    )
    data class MissingField(val field: String) : ProjectConfigParseError(
        "Falta \"$field\" en lo que pegaste — ¿es el bloque de una app WEB? " +
            "(sacalo de Firebase Console → Configuración del proyecto → tus apps → app Web)."
    )
}

class ProjectConfigParseException(val reason: ProjectConfigParseError) : Exception(reason.message)

// Mismas 5 transformaciones, en el mismo orden, que parseFirebaseConfigBlock() en
// docs/index.html y firebase/sembrar-restaurante.html — si se cambia una regla acá, replicarla
// también en esos dos archivos (y viceversa).
private val LEADING_DECL = Regex("""^\s*(const|var|let)\s+firebaseConfig\s*=\s*""")
private val TRAILING_SEMI = Regex(""";\s*$""")
private val UNQUOTED_KEY = Regex("""([{,]\s*)([A-Za-z_$][A-Za-z0-9_$]*)\s*:""")
private val SINGLE_QUOTED = Regex("""'([^']*)'""")
private val TRAILING_COMMA = Regex(""",(\s*[}\]])""")

/** Acepta pegar el bloque "const firebaseConfig = { apiKey: '...', projectId: '...', ... }"
 * tal cual aparece en la consola de Firebase, sin que el usuario tenga que limpiarlo a mano
 * (comillas simples, claves sin comillas, ";" al final, coma colgante). */
fun parseFirebaseConfigBlock(raw: String): Result<FirebaseProjectConfig> {
    var text = raw.trim()
    if (text.isEmpty()) {
        return Result.failure(ProjectConfigParseException(ProjectConfigParseError.Empty))
    }

    text = LEADING_DECL.replace(text, "")
    text = TRAILING_SEMI.replace(text, "")
    text = UNQUOTED_KEY.replace(text) { m -> "${m.groupValues[1]}\"${m.groupValues[2]}\":" }
    text = SINGLE_QUOTED.replace(text) { m -> "\"${m.groupValues[1]}\"" }
    text = TRAILING_COMMA.replace(text) { m -> m.groupValues[1] }

    val json = try {
        JSONObject(text)
    } catch (e: Exception) {
        return Result.failure(ProjectConfigParseException(ProjectConfigParseError.NotJson))
    }

    val projectId = json.optString("projectId", "").trim()
    if (projectId.isEmpty()) {
        return Result.failure(ProjectConfigParseException(ProjectConfigParseError.MissingField("projectId")))
    }
    val apiKey = json.optString("apiKey", "").trim()
    if (apiKey.isEmpty()) {
        return Result.failure(ProjectConfigParseException(ProjectConfigParseError.MissingField("apiKey")))
    }

    return Result.success(FirebaseProjectConfig(projectId = projectId, apiKey = apiKey))
}

/** Guarda la configuración de ESTA PC (un restaurante por PC) usando java.util.prefs — en
 * Windows vive en el Registro (HKCU\Software\JavaSoft\Prefs\...). Es el equivalente, en
 * escritorio, de SharedPreferences en Android y de localStorage en la web. */
object DeviceConfigStore {
    private val prefs: Preferences = Preferences.userRoot().node("com/ordinirapidi/pos/desktop/device")
    private const val KEY_PROJECT_ID = "project_id"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_LABEL = "label"

    fun save(config: FirebaseProjectConfig, label: String) {
        prefs.put(KEY_PROJECT_ID, config.projectId)
        prefs.put(KEY_API_KEY, config.apiKey)
        prefs.put(KEY_LABEL, label)
        try { prefs.flush() } catch (_: Exception) { /* no es crítico si esto falla */ }
    }

    fun load(): FirebaseProjectConfig? {
        val projectId = prefs.get(KEY_PROJECT_ID, null) ?: return null
        val apiKey = prefs.get(KEY_API_KEY, null) ?: return null
        return FirebaseProjectConfig(projectId = projectId, apiKey = apiKey)
    }

    fun label(): String = prefs.get(KEY_LABEL, "")

    /** Para "Reconfigurar" — igual que ProjectConfigPrefs.clear() en Android. */
    fun clear() {
        prefs.remove(KEY_PROJECT_ID)
        prefs.remove(KEY_API_KEY)
        prefs.remove(KEY_LABEL)
        try { prefs.flush() } catch (_: Exception) { }
    }
}
