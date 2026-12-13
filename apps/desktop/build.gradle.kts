plugins {
    // Misma versión de Kotlin que apps/android (2.0.21), para no meter un segundo
    // compilador de Kotlin distinto en el mismo repo sin necesidad.
    kotlin("jvm") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    // Compose Multiplatform (la versión de escritorio de Jetpack Compose). La 1.7.0
    // es la primera estable confirmada compatible con Kotlin 2.0.21.
    id("org.jetbrains.compose") version "1.7.0" apply false
}
