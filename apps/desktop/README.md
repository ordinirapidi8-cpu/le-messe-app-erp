# RestPOS Desktop (Kotlin + Compose Multiplatform)

Versión "de verdad nativa" de RestPOS para PC con Windows — una app Kotlin normal con su
propia ventana, nada de navegador por debajo. Esto es DISTINTO de `windows-kiosk/` (que sigue
siendo la opción ya en producción, probada, que reutiliza `docs/index.html` dentro de Edge en
modo kiosco). Esta carpeta es el punto de partida de un reemplazo nativo, todavía incompleto.

## Qué es esto ahora mismo (y qué NO es todavía)

- **Sí**: una ventana de escritorio real, con la misma pantalla de login y los mismos colores
  que la app Android (Regla 1) — `app/src/main/kotlin/com/ordinirapidi/pos/ui/theme/Theme.kt`
  es copia exacta del archivo de Android, y `ui/login/LoginScreen.kt` tiene la misma estructura
  visual que `apps/android/.../ui/login/LoginScreen.kt`.
- **Todavía NO**: conexión real a Firestore. El botón "Entrar" solo muestra un mensaje fijo.
  Firebase Auth/Firestore no tienen SDK oficial para un escritorio Java/Kotlin puro (sí para
  Android y para navegador/web) — hay que hablarle a su API REST a mano. Ese es el siguiente
  paso grande, no está hecho todavía.
- **Todavía NO**: empaquetado en un instalador (.msi/.exe). Por ahora se corre directo con
  Gradle (`run`), que alcanza para probar que todo compila y se ve bien.

## Requisitos

- JDK 17 o más nuevo (Android Studio ya trae uno propio integrado; si corres esto fuera de
  Android Studio con el JDK del sistema, `java -version` tiene que dar 17+).
- Nada más que el repo ya no tenga: **no hace falta instalar un IDE nuevo**. Como
  `apps/android` ya usa Gradle + Kotlin, Android Studio (o IntelliJ IDEA, si preferís) puede
  abrir esta carpeta y correrla igual — Compose Multiplatform para escritorio es, para Gradle,
  un módulo Kotlin/JVM común y corriente, no algo exclusivo de Android.

## Cómo correrlo

Primera vez (sincronizar dependencias) y después para correr la ventana:

```powershell
cd apps\desktop
.\gradlew.bat run
```

La primera corrida va a tardar: Gradle descarga Compose Multiplatform 1.7.0 (unos cuantos
JAR) desde Maven Central + el Gradle Plugin Portal — ya están declarados en
`settings.gradle.kts`, no hace falta tocar nada ahí. Si da un error de "plugin not found" para
`org.jetbrains.compose`, avisame: existe un repositorio extra
(`maven.pkg.jetbrains.space/public/p/compose/dev`) que versiones viejas necesitaban y que acá
no agregué porque no debería hacer falta para la 1.7.0 estable — pero no lo pude probar de
verdad desde este entorno (ver "Qué no pude verificar yo mismo" más abajo).

También se puede abrir `apps/desktop` como proyecto en Android Studio/IntelliJ (File → Open) y
correr la función `main()` de `Main.kt` con el botón ▶ que aparece al lado, en vez de la
terminal.

## Qué no pude verificar yo mismo

Firebase SDK aparte, esta vez el límite fue otro: desde este entorno no tengo salida de red a
Maven Central/Google (ya me pasó antes este mismo proyecto, al intentar instalar `kotlinc`), así
que no pude correr `gradlew run` de verdad para confirmar que compila. Sí verifiqué a mano:
llaves/paréntesis balanceados en los 3 archivos `.kt`, los imports contra la documentación
oficial de Compose Multiplatform (los mismos nombres de paquete que ya usa Android, porque
Compose Multiplatform expone las mismas APIs de `androidx.compose.*`), y que la versión del
plugin (1.7.0) es la primera estable confirmada compatible con Kotlin 2.0.21 (la misma versión
de Kotlin que ya usa `apps/android`, para no meter un segundo compilador de Kotlin en el repo).
La compilación real, como con `windows-kiosk/instalar.ps1`, queda pendiente de que la corras
vos y me cuentes qué tal salió.

## Próximos pasos (en orden, ninguno empezado todavía)

1. Confirmar que `gradlew run` abre la ventana con el login (este paso).
2. Implementar el cliente REST de Firestore/Identity Toolkit (reemplaza a
   `FirestoreRepository`/`SessionPrefs` de Android, que dependen del SDK de Android).
3. Portar pantalla por pantalla el resto de la app (mesas, cocina, menú, etc.), reusando
   `ui/theme/Theme.kt` y el mismo patrón de `LoginScreen.kt`.
4. Recién ahí pensar en empaquetar un instalador `.msi`/`.exe` de verdad
   (`compose.desktop.application.nativeDistributions`).
