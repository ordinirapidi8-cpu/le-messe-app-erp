package com.ordinirapidi.pos.data

import android.content.Context
import org.json.JSONException
import org.json.JSONObject

/**
 * Los datos de UN restaurante que antes venían fijos en apps/android/app/src/<flavor>/
 * google-services.json (uno por cliente, horneado en el APK en tiempo de compilación) — ahora
 * se cargan en tiempo de EJECUCIÓN, pegando o importando ese mismo archivo desde la pantalla
 * de primera configuración (ver ui/setup/ProjectSetupScreen.kt). Así un solo APK "prod" sirve
 * para todos los restaurantes: cada tablet guarda el suyo, nadie tiene que tocar Android Studio
 * ni compilar de nuevo para dar de alta un cliente nuevo.
 *
 * `label` es solo para que quien instala la tablet no se confunda entre restaurantes — Firebase
 * nunca lo ve, no afecta a qué proyecto conecta (eso lo decide projectId).
 */
data class FirebaseProjectConfig(
    val projectId: String,
    val applicationId: String,
    val apiKey: String,
    val storageBucket: String?,
    val label: String
)

/**
 * Por qué un google-services.json pegado/importado no sirvió. Mostrado tal cual en
 * ProjectSetupScreen — en español, pensado para quien da de alta el restaurante, no para un
 * programador.
 */
sealed class ProjectConfigParseError(val message: String) {
    object Empty : ProjectConfigParseError("Pega o elige el archivo google-services.json del restaurante.")
    object NotJson : ProjectConfigParseError(
        "Esto no parece el contenido de un google-services.json (no es JSON válido). " +
            "Verifica que copiaste el archivo completo."
    )
    data class MissingField(val field: String) : ProjectConfigParseError(
        "Falta \"$field\" en el archivo — ¿es el google-services.json de una app ANDROID? " +
            "(el de una app Web no sirve acá, tiene una forma distinta)."
    )
}

/** Mismos 3 campos que requiere FirebaseOptions.Builder en Android — ver RestaurantApp.kt. Los
 * saca de donde los deja el Firebase Console al generar google-services.json para una app
 * Android: project_info.project_id, client[0].client_info.mobilesdk_app_id (el "App ID" que
 * Firebase le llama) y client[0].api_key[0].current_key (la "Web API Key" del proyecto, que
 * pese al nombre es la misma que usan las apps Android). storage_bucket no lo usa esta app
 * (no hay Storage, solo Firestore + Auth) pero se guarda por si hiciera falta más adelante. */
fun parseGoogleServicesJson(raw: String): Result<FirebaseProjectConfig> {
    val text = raw.trim()
    if (text.isEmpty()) return Result.failure(ProjectConfigParseException(ProjectConfigParseError.Empty))

    val root: JSONObject
    try {
        root = JSONObject(text)
    } catch (e: JSONException) {
        return Result.failure(ProjectConfigParseException(ProjectConfigParseError.NotJson))
    }

    val projectInfo = root.optJSONObject("project_info")
        ?: return Result.failure(ProjectConfigParseException(ProjectConfigParseError.MissingField("project_info.project_id")))
    val projectId = projectInfo.optString("project_id", "").trim()
    if (projectId.isEmpty()) {
        return Result.failure(ProjectConfigParseException(ProjectConfigParseError.MissingField("project_info.project_id")))
    }
    val storageBucket = projectInfo.optString("storage_bucket", "").trim().ifEmpty { null }

    val clients = root.optJSONArray("client")
    val firstClient = (if (clients != null && clients.length() > 0) clients.optJSONObject(0) else null)
        ?: return Result.failure(ProjectConfigParseException(ProjectConfigParseError.MissingField("client")))

    val clientInfo = firstClient.optJSONObject("client_info")
        ?: return Result.failure(ProjectConfigParseException(ProjectConfigParseError.MissingField("client[0].client_info")))
    val applicationId = clientInfo.optString("mobilesdk_app_id", "").trim()
    if (applicationId.isEmpty()) {
        return Result.failure(ProjectConfigParseException(ProjectConfigParseError.MissingField("client[0].client_info.mobilesdk_app_id")))
    }

    val apiKeys = firstClient.optJSONArray("api_key")
    val apiKey = (if (apiKeys != null && apiKeys.length() > 0) {
        apiKeys.optJSONObject(0)?.optString("current_key", "")
    } else null)?.trim().orEmpty()
    if (apiKey.isEmpty()) {
        return Result.failure(ProjectConfigParseException(ProjectConfigParseError.MissingField("client[0].api_key[0].current_key")))
    }

    return Result.success(
        FirebaseProjectConfig(
            projectId = projectId,
            applicationId = applicationId,
            apiKey = apiKey,
            storageBucket = storageBucket,
            label = ""
        )
    )
}

class ProjectConfigParseException(val reason: ProjectConfigParseError) : Exception(reason.message)

/** Guarda en SharedPreferences (sobrevive cierres de la app y reinicios de la tablet, igual que
 * SessionPrefs) el google-services.json ya parseado de ESTE restaurante — uno por tablet. */
object ProjectConfigPrefs {
    private const val PREFS_NAME = "project_config_prefs"
    private const val KEY_PROJECT_ID = "project_id"
    private const val KEY_APPLICATION_ID = "application_id"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_STORAGE_BUCKET = "storage_bucket"
    private const val KEY_LABEL = "label"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(context: Context, config: FirebaseProjectConfig) {
        prefs(context).edit()
            .putString(KEY_PROJECT_ID, config.projectId)
            .putString(KEY_APPLICATION_ID, config.applicationId)
            .putString(KEY_API_KEY, config.apiKey)
            .putString(KEY_STORAGE_BUCKET, config.storageBucket)
            .putString(KEY_LABEL, config.label)
            .apply()
    }

    fun load(context: Context): FirebaseProjectConfig? {
        val p = prefs(context)
        val projectId = p.getString(KEY_PROJECT_ID, null) ?: return null
        val applicationId = p.getString(KEY_APPLICATION_ID, null) ?: return null
        val apiKey = p.getString(KEY_API_KEY, null) ?: return null
        return FirebaseProjectConfig(
            projectId = projectId,
            applicationId = applicationId,
            apiKey = apiKey,
            storageBucket = p.getString(KEY_STORAGE_BUCKET, null),
            label = p.getString(KEY_LABEL, null) ?: ""
        )
    }

    /** Para "Reconfigurar / cambiar de restaurante" en Configuración — ver ConfigScreen.kt.
     * commit() (síncrono, bloquea hasta terminar) y NO apply() (asíncrono) a propósito: justo
     * después de esto, ese mismo botón mata el proceso a propósito (Process.killProcess) — con
     * apply() esa escritura podía no alcanzar a llegar al disco antes de que el proceso muriera,
     * dejando el restaurante viejo guardado como si nunca se hubiera tocado "Reconfigurar". */
    fun clear(context: Context) {
        prefs(context).edit().clear().commit()
    }

    fun hasConfig(context: Context): Boolean = load(context) != null
}
