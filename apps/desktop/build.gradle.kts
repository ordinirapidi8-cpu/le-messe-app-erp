plugins {
    // Originalmente 2.0.21 (igual que apps/android), pero ese compilador se cae con
    // "Internal compiler error" al correr sobre el JDK 25 que trae el Android Studio del
    // usuario: tenía hardcodeado un chequeo de "JDK < 25" al leer la versión de Java, y se
    // rompía justo con la 25. Se arregló recién en 2.1.20 — apps/android se queda en 2.0.21
    // porque ahí se compila con el JDK 17 fijo del proyecto Android, no con el 25.
    kotlin("jvm") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
    // Compose Multiplatform 1.8.0 es la version que JetBrains documenta junto a Kotlin 2.1.x.
    id("org.jetbrains.compose") version "1.8.0" apply false
}
