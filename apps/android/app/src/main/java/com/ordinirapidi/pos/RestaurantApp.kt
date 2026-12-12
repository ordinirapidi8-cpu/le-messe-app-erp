package com.ordinirapidi.pos

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.ordinirapidi.pos.data.BcvRateProvider
import com.ordinirapidi.pos.data.Firebase
import com.ordinirapidi.pos.data.ProjectConfigPrefs

/**
 * Antes cada restaurante necesitaba su propio flavor de Gradle + google-services.json
 * horneado en el APK en tiempo de compilación (ver el historial de git de
 * app/build.gradle.kts). Ahora, en el flavor "prod", esos mismos 3 datos (projectId,
 * applicationId, apiKey — ver data/ProjectConfig.kt) se guardan en el dispositivo la primera
 * vez que se abre la app, en ui/setup/ProjectSetupScreen.kt — así un solo APK sirve para
 * cualquier restaurante, sin volver a compilar por cada cliente nuevo.
 *
 * El flavor "demo" (Emulador local de Firebase, ver /firebase/firebase.json) sigue igual que
 * siempre: no necesita ningún dato real, porque el Emulador no valida nada de esto contra un
 * proyecto de verdad.
 */
class RestaurantApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.USE_FIREBASE_EMULATOR) {
            FirebaseApp.initializeApp(
                this,
                FirebaseOptions.Builder()
                    .setProjectId("ordinirapidi-demo")
                    .setApplicationId("1:000000000000:android:0000000000000000000000")
                    .setApiKey("demo-no-valida-nada-real")
                    .build()
            )
            Firebase.connectEmulatorsIfNeeded()
        } else {
            val config = ProjectConfigPrefs.load(this)
            if (config != null) {
                initFirebaseFrom(config)
            }
            // Si config es null (tablet recién instalada, sin configurar todavía), NO se
            // inicializa Firebase acá todavía — AppNav muestra ProjectSetupScreen primero, y
            // esa pantalla llama a initFirebaseFrom() ella misma al guardar la configuración.
        }
        BcvRateProvider.startAutoRefresh()
    }

    /** Llamado desde acá al abrir la app ya configurada, y desde ProjectSetupScreen justo
     * después de guardar la configuración por primera vez (sin tener que reiniciar la app). */
    fun initFirebaseFrom(config: com.ordinirapidi.pos.data.FirebaseProjectConfig) {
        if (FirebaseApp.getApps(this).isNotEmpty()) return // ya inicializada (ej. un giro de pantalla)
        val builder = FirebaseOptions.Builder()
            .setProjectId(config.projectId)
            .setApplicationId(config.applicationId)
            .setApiKey(config.apiKey)
        config.storageBucket?.let { builder.setStorageBucket(it) }
        FirebaseApp.initializeApp(this, builder.build())
    }
}
