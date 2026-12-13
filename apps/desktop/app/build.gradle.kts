plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // Mismas piezas de Compose que usa apps/android (Material3 + íconos extendidos),
    // en su versión de escritorio (Compose Multiplatform), para que las pantallas se
    // vean igual (Regla 1) sin reescribir los estilos desde cero.
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
}

compose.desktop {
    application {
        mainClass = "com.ordinirapidi.pos.desktop.MainKt"
    }
}
