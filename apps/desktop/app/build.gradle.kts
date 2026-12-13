plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

// Sin "kotlin { jvmToolchain(17) }" a propósito: eso obligaba a Gradle a descargar un JDK
// 17 aparte (vía api.foojay.io) solo para compilar, y esa descarga se trabó en la PC del
// usuario (probablemente antivirus/firewall de su red). Sin esto, Kotlin compila con el
// mismo JDK que ya corre Gradle (el jbr de Android Studio) — no hace falta bajar nada más.
// Si el JDK de Android Studio es más nuevo que el que Kotlin soporta como "target" formal,
// Kotlin solo avisa con un warning y compila igual contra la versión soportada más alta
// que conozca; no rompe nada para una app que corre en esta misma PC.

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
