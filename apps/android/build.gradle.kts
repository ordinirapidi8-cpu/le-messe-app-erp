plugins {
    id("com.android.application") version "8.7.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    // Desde Kotlin 2.0, Compose necesita su propio plugin de Gradle
    // (antes la versión del compilador de Compose se fijaba con
    // composeOptions.kotlinCompilerExtensionVersion; eso ya no alcanza).
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}
