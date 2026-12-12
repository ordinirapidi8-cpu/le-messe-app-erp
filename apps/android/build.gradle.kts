plugins {
    id("com.android.application") version "8.7.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    // Desde Kotlin 2.0, Compose necesita su propio plugin de Gradle
    // (antes la versión del compilador de Compose se fijaba con
    // composeOptions.kotlinCompilerExtensionVersion; eso ya no alcanza).
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    // Ya NO se usa com.google.gms.google-services: desde que la configuración de Firebase de
    // cada restaurante se carga en tiempo de ejecución (ver RestaurantApp.kt y
    // data/ProjectConfig.kt) en vez de venir de un google-services.json horneado en el APK,
    // ese plugin no tiene nada que hacer — ningún flavor necesita ese archivo.
}
