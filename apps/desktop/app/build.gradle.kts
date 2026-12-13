plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

// Sin "kotlin { jvmToolchain(17) }" a propósito: eso obligaba a Gradle a descargar un JDK
// 17 aparte (vía api.foojay.io) solo para compilar, y esa descarga se trabó en la PC del
// usuario (probablemente antivirus/firewall de su red). En cambio, fijamos a mano el mismo
// bytecode target (21) para Java y para Kotlin — sin pedir un toolchain, el JDK que ya corre
// Gradle (el jbr de Android Studio) puede compilar igual hacia una versión más vieja, sin
// descargar nada más. Lo que SÍ rompía antes de este cambio: sin fijarlo, Java usaba el
// target del JDK que corre Gradle (25) mientras Kotlin se quedaba en el máximo que reconoce
// (22 en esta versión) — ese desacople entre las dos tareas es justamente lo que Gradle
// rechazaba como "Inconsistent JVM-target compatibility".
java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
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
