import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

// Host del Emulador de Firebase para el flavor "demo". Por defecto 10.0.2.2
// (el alias que el Emulador de ANDROID usa para ver el localhost de tu PC).
// En una tablet/celular FÍSICO eso no funciona: cada desarrollador agrega a
// su propio local.properties (nunca se versiona, ver .gitignore) la línea:
//   firebase.emulator.host=192.168.x.x   (la IP de su PC en la red Wi-Fi)
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val firebaseEmulatorHost = (localProps.getProperty("firebase.emulator.host") ?: "10.0.2.2")

// Firma de release: credenciales en apps/android/keystore.properties, que NUNCA se sube a
// git (ver .gitignore) — el .jks real vive en apps/android/keystore/release.jks, también
// gitignored. Generado con keytool -genkeypair (ver apps/android/README.md: "Firmar el APK
// de release"). Si este archivo no existe (ej. clonaste el repo en otra PC y todavía no
// tienes el keystore), el release queda SIN FIRMAR: compila igual, pero no se puede
// instalar hasta tener el keystore y volver a compilar.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKeystore = keystoreProps.getProperty("storeFile") != null

android {
    namespace = "com.ordinirapidi.pos"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ordinirapidi.pos"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("boolean", "USE_FIREBASE_EMULATOR", "false")
        buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"10.0.2.2\"")
    }

    // Un "flavor" (sabor) de Gradle = una variante de la app con su propia
    // config de Firebase. Así compilamos un APK distinto por cada restaurante,
    // cada uno apuntando a su propio proyecto Firebase (ver firebase/README.md).
    flavorDimensions += "tenant"
    productFlavors {
        create("demo") {
            dimension = "tenant"
            applicationIdSuffix = ".demo"
            versionNameSuffix = "-demo"
            // Esta variante usa el emulador local de Firebase (ver raíz del
            // repo: firebase/firebase.json) — no necesita ningún proyecto real.
            buildConfigField("boolean", "USE_FIREBASE_EMULATOR", "true")
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"$firebaseEmulatorHost\"")
        }

        // Flavor "prod": el proyecto Firebase REAL que ya usa la web app
        // (restaurant-erp-d1117, ver /firebase/README.md). Mismo backend,
        // misma base de datos que la web — solo cambia quién la lee/escribe.
        // Necesita app/src/prod/google-services.json (ver README.md de esta
        // carpeta: "Conectar al proyecto Firebase real").
        create("prod") {
            dimension = "tenant"
            buildConfigField("boolean", "USE_FIREBASE_EMULATOR", "false")
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"\"")
        }

        // Al cerrar un cliente nuevo (instalación en OTRO restaurante, con su
        // propio proyecto Firebase aislado):
        // 1. ./firebase/new-restaurant.sh <slug> "<Nombre>" ...
        // 2. firebase apps:create android --package-name com.ordinirapidi.pos.<slug> --project resto-<slug>
        // 3. firebase apps:sdkconfig android <APP_ID> --project resto-<slug> --out app/src/<slug>/google-services.json
        // 4. Copia el bloque de abajo con el <slug> real:
        //
        // create("saborCriollo") {
        //     dimension = "tenant"
        //     applicationIdSuffix = ".saborcriollo"
        //     buildConfigField("boolean", "USE_FIREBASE_EMULATOR", "false")
        // }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    // Ya no hace falta composeOptions.kotlinCompilerExtensionVersion: el
    // plugin org.jetbrains.kotlin.plugin.compose (arriba) fija la versión
    // del compilador de Compose automáticamente según la versión de Kotlin.

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    packaging {
        resources.excludes.add("META-INF/*")
    }

    lint {
        // Falso positivo conocido (bug 152554847 de androidx.activity): esta regla asume que
        // cualquier uso de registerForActivityResult() depende de FragmentActivity con un
        // Fragment viejo (<1.3.0) con onRequestPermissionsResult() roto. MainActivity extiende
        // ComponentActivity (no FragmentActivity) y este proyecto no usa la librería Fragment
        // para nada — es 100% Compose — así que la condición que detecta no aplica acá.
        disable += "InvalidFragmentVersionForActivityResult"
    }
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.google.firebase:firebase-auth-ktx")

    // WebViewAssetLoader: sirve la web app empaquetada en assets/www bajo un origen
    // https:// virtual (appassets.androidplatform.net) en vez de file://, que es lo que
    // Google recomienda para que los <script type="module"> y el SDK de Firebase (CDN)
    // funcionen sin líos de CORS/mixed-content dentro del WebView.
    implementation("androidx.webkit:webkit:1.12.1")

    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // Fotos de producto (menu.image en Firestore: URL https o data URL base64, igual que la
    // web) — antes la app nativa no mostraba ninguna imagen, solo texto.
    implementation("io.coil-kt:coil-compose:2.7.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
