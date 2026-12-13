# RestPOS Desktop (Kotlin + Compose Multiplatform)

Versión "de verdad nativa" de RestPOS para PC con Windows — una app Kotlin normal con su
propia ventana, nada de navegador por debajo. Esto es DISTINTO de `windows-kiosk/` (que sigue
siendo la opción ya en producción, probada, que reutiliza `docs/index.html` dentro de Edge en
modo kiosco). Esta carpeta es el punto de partida de un reemplazo nativo, todavía incompleto.

## Qué es esto ahora mismo (y qué NO es todavía)

- **Sí**: una ventana de escritorio real, con la misma pantalla de login y los mismos colores
  que la app Android (Regla 1) — `app/src/main/kotlin/com/ordinirapidi/pos/ui/theme/Theme.kt`
  es copia exacta del archivo de Android.
- **Sí**: login de verdad, hablando directo con las APIs REST de Firebase (Identity Toolkit
  para auth, Firestore REST para leer `staff/{uid}`) ya que no hay SDK de Firebase para un
  escritorio Java/Kotlin puro — ver `data/IdentityToolkitClient.kt` y
  `data/FirestoreRestClient.kt`. Incluye una pantalla de "Configurar esta PC" (pegar el bloque
  `firebaseConfig` del restaurante, la primera vez) y restaura la sesión sola al reabrir la app
  durante 24hs, igual que Android (ver `data/SessionStore.kt`).
- **Sí, pero PROVISORIO**: después de iniciar sesión se ve una pantalla simple que solo
  confirma el nombre/rol del personal (`ui/home/HomeScreen.kt`) — no son las pantallas reales
  de mesas/cocina/menú todavía.
- **Todavía NO**: el resto de las pantallas de la app (mesas, cocina, menú, caja, etc.).
- **Todavía NO**: empaquetado en un instalador (.msi/.exe). Por ahora se corre directo con
  Gradle (`run`), que alcanza para probar que todo compila y se ve bien.

## Requisitos

- Nada que instalar aparte: corre con el JDK que ya trae Android Studio (la carpeta `jbr`
  dentro de su instalación). No hace falta un IDE nuevo tampoco — Android Studio (o IntelliJ
  IDEA) puede abrir esta carpeta igual, porque para Gradle esto es un módulo Kotlin/JVM común.
- Importante: esto se probó en una PC donde ese `jbr` es **JDK 25** — por eso las versiones de
  Gradle/Kotlin/Compose de acá son más nuevas que las de `apps/android` (ver abajo). Si en otra
  PC el `jbr` de Android Studio fuera más viejo (17/21), debería funcionar igual sin cambiar
  nada — estas versiones son compatibles con esos JDK también, no solo con el 25.

## Cómo correrlo

```powershell
cd apps\desktop
.\gradlew.bat run
```

La primera vez tarda bastante (descarga Gradle 9.8.2, después Kotlin/Compose Multiplatform);
las siguientes son rápidas porque queda todo cacheado. Ya probado de punta a punta en la PC
del usuario: abre la ventana con el login.

También se puede abrir `apps/desktop` como proyecto en Android Studio/IntelliJ (File → Open) y
correr la función `main()` de `Main.kt` con el botón ▶ que aparece al lado, en vez de la
terminal.

## Versiones usadas, y por qué (no son las "normales")

Esto se armó primero con las mismas versiones que `apps/android` (Gradle 8.10.2, Kotlin
2.0.21) y se fue subiendo de a una según lo que realmente falló al correrlo en esta PC — todo
verificado corriendo `gradlew run` de verdad, no adivinado:

- **Gradle 9.8.2** (no 8.10.2 como Android): 8.10.2 solo sabe correr hasta JDK 23, y este
  `jbr` es JDK 25 — recién Gradle 9.1.0 agregó soporte para JDK 25.
- **Kotlin 2.1.20** (no 2.0.21 como Android) **+ Compose Multiplatform 1.8.0**: con 2.0.21 el
  propio compilador de Kotlin se caía con "Internal compiler error" al correr arriba de un
  JDK 25 (bug conocido, arreglado en la 2.1.20). 1.8.0 es la versión de Compose Multiplatform
  que JetBrains documenta como compatible con Kotlin 2.1.x.
- **Sin `jvmToolchain(...)`**: eso hace que Gradle intente bajar un JDK aparte desde
  api.foojay.io, y esa descarga se colgó en esta red (probablemente antivirus/firewall). En
  cambio, `app/build.gradle.kts` fija a mano `sourceCompatibility`/`targetCompatibility` (Java)
  y `jvmTarget` (Kotlin) a la versión 21 — así Java y Kotlin compilan consistentes entre sí,
  usando el mismo JDK que ya corre Gradle, sin descargar nada más.

`apps/android` se queda tal cual (Gradle 8.10.2, Kotlin 2.0.21): ahí se compila siempre con un
JDK 17 fijo, nunca pega con ninguno de estos problemas.

## Próximos pasos (en orden; los dos primeros ya cumplidos)

1. ~~Confirmar que `gradlew run` abre la ventana con el login~~ — listo.
2. ~~Implementar el cliente REST de Firestore/Identity Toolkit~~ — listo (login real,
   restaura sesión 24hs, pantalla de configurar dispositivo). Pendiente de que el usuario lo
   pruebe de punta a punta en su PC.
3. Portar pantalla por pantalla el resto de la app (mesas, cocina, menú, etc.), reusando
   `ui/theme/Theme.kt` y el mismo patrón de `LoginScreen.kt` — reemplazando la `HomeScreen.kt`
   provisoria de a poco.
4. Recién ahí pensar en empaquetar un instalador `.msi`/`.exe` de verdad
   (`compose.desktop.application.nativeDistributions`).
