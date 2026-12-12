# App Android — RestPOS nativa (Jetpack Compose)

**Arquitectura actual:** la app es 100% **Jetpack Compose** nativo — ver
`MainActivity.kt`, que arranca directo en `AppNav()` (carpetas `ui/` y
`data/`). No es un WebView: Mesas, Cocina, Bar, Caja, Venta directa,
Reportes, Insumos y Configuración están reimplementadas en Kotlin, contra
el mismo Firestore que usa la web (`docs/index.html`) — mismo modelo de
datos, mismas reglas de seguridad. Cada cambio a una plataforma se evalúa
para portarlo a la otra (ver Reglas 1/2 del flujo de trabajo del proyecto).

> Nota histórica: un primer prototipo cargaba `docs/index.html` empaquetado
> dentro de un `WebView`, con el puente de impresión expuesto como
> `window.AndroidPrinter`. Se dejó de lado al pasar a Compose nativo — el
> código sigue en el repo por si hiciera falta como referencia, pero no es
> lo que corre hoy.

El **puente de impresión** (`app/src/main/java/com/ordinirapidi/pos/print/`,
sobre todo `ComandaPrinter.kt`) imprime comandas y facturas **directo por
Red/IP, Bluetooth o USB** (ESC/POS crudo, con comando de corte incluido),
llamado directamente desde Kotlin (ya no hace falta el puente JS↔Kotlin que
necesitaba el WebView — `PrinterBridge.kt` con ese diseño sigue en el repo,
sin usarse, junto con el resto del flujo WebView). Configura cada impresora
(tipo de conexión, IP/puerto, o MAC de Bluetooth) desde
**⚙️ Configuración → 🖨️ Impresoras**, dentro de la propia app.

## Conectar la app a un restaurante (sin Android Studio ni recompilar)

Antes, cada restaurante real necesitaba su propio flavor de Gradle con su
propio `google-services.json` horneado en el APK — dar de alta un cliente
nuevo significaba tocar `app/build.gradle.kts`, recompilar y distribuir un
APK distinto por cliente. **Ya no**: el mismo APK `prod`, instalado una sola
vez, sirve para cualquier restaurante. Cada tablet guarda su propio proyecto
Firebase la primera vez que se abre la app.

- **`demo`** (incluido en este commit): usa unas credenciales de relleno
  horneadas directamente en `RestaurantApp.kt` para apuntar al Emulador
  local de Firebase (`firebase emulators:start`, puertos 8081/9099 — ver
  `/firebase/firebase.json`). No pide nada al abrirse, no necesita ningún
  proyecto real ni conexión a internet con costo. Es el flavor para
  desarrollar en esta laptop mientras se resuelve lo de la RAM.
- **`prod`**: al abrir la app por primera vez en una tablet sin configurar,
  aparece **"Configurar este dispositivo"** (`ui/setup/ProjectSetupScreen.kt`)
  pidiendo el `google-services.json` del restaurante al que esa tablet se va
  a conectar — el mismo archivo que ya genera
  `firebase/new-restaurant.sh` (o el paso manual de la consola, ver
  `/firebase/README.md`) al dar de alta un cliente. Se puede elegir el
  archivo directamente o pegar su contenido. Una vez guardado
  (`data/ProjectConfig.kt` → `ProjectConfigPrefs`, por tablet, vía
  `SharedPreferences`), Firebase se inicializa con esos datos
  (`FirebaseOptions.Builder()...`) y no se vuelve a pedir — solo si alguien
  entra a **⚙️ Configuración → 📱 Este dispositivo → Reconfigurar / cambiar
  de restaurante** (reinicia la app y vuelve a pedirlo, pensado para
  reasignar una tablet a otro cliente, no para cambiar el restaurante en sí).

**Dar de alta un restaurante nuevo, de punta a punta:**
1. `firebase/new-restaurant.sh` (o el paso manual) crea el proyecto Firebase,
   habilita Auth/Firestore y siembra los datos iniciales — ver
   `/firebase/README.md`. Al final imprime/genera el `google-services.json`
   de ese restaurante.
2. Instala el APK `prod` (el mismo de siempre, no hay que compilar uno
   nuevo) en una tablet de ese restaurante e importa ahí ese
   `google-services.json` en "Configurar este dispositivo".
3. Listo — ninguna otra tablet de otros restaurantes se ve afectada, y no
   hace falta tocar `app/build.gradle.kts` ni Android Studio para nada de
   esto.

Las reglas de Firestore (`/firebase/firestore.rules`) ya exigen una
licencia activa (`config/license`) para poder leer o escribir cualquier
cosa — si ves pantallas vacías o errores de permisos en un restaurante,
revisa primero que ese documento exista y esté "activa" (ver
`/firebase/README.md`, sección "Licencia / suscripción").

## Versión de Gradle (importante)

Este proyecto trae su propio **Gradle Wrapper** (`gradlew`, `gradlew.bat`,
`gradle/wrapper/`), fijado en la versión **8.10.2** — compatible con el
Android Gradle Plugin 8.7.2 que usa este proyecto (ver `build.gradle.kts`
raíz). **No dejes que Android Studio reemplace el wrapper por una versión
más nueva** (por ejemplo si te ofrece "Update Gradle" con una 9.x): AGP 8.x
no funciona con Gradle 9.6 o superior — el build falla con un error del
estilo `Failed to apply plugin 'com.android.internal.application' ... relies
on 'org.gradle.api.problems.internal.InternalProblems'`, porque esa versión
de Gradle eliminó una API interna que AGP 8.x todavía usa. Si ves ese error,
revisa que `gradle/wrapper/gradle-wrapper.properties` siga apuntando a
`gradle-8.10.2-bin.zip` y no a una 9.x.

## Firmar el APK de release (distribución directa, sin Play Store)

Como se definió "distribución directa, sin Play Store" (ver "Pendiente" más
abajo), el certificado con el que firmes el APK es **tu propia identidad
permanente para esta app**: Android exige que TODA actualización futura esté
firmada con el MISMO certificado que la instalación que ya tienen tus
restaurantes — si lo pierdes, no hay forma de recuperarlo ni de "resetearlo"
con Google (eso solo existe con Play App Signing, que acá no aplica). La
única salida sería publicar la app con otro `applicationId`, lo que para
cada restaurante significa desinstalar la vieja (perdiendo lo que tenga en
caché local) e instalar la nueva desde cero.

**Dónde viven las credenciales** (ninguna de las dos se sube a git — ver
`.gitignore` en la raíz):
- `apps/android/keystore.properties` — `storeFile`, `storePassword`,
  `keyAlias`, `keyPassword`.
- `apps/android/keystore/release.jks` — el keystore mismo (formato PKCS12:
  una sola password sirve tanto para el store como para la clave).

Si ya existen ambos archivos, **no tienes que hacer nada más**: `app/build.gradle.kts`
los detecta solo (`hasReleaseKeystore`) y firma automáticamente cualquier
build `release` con ese certificado. Compila con:

```bash
cd apps/android
./gradlew assembleProdRelease
```

El APK firmado queda en
`apps/android/app/build/outputs/apk/prod/release/app-prod-release.apk`,
listo para copiar a una tablet e instalar (con "Orígenes desconocidos"
habilitado, ya que no viene de Play Store).

**Si todavía no existen** (por ejemplo, clonaste el repo en otra PC y es la
primera vez): generas tu propio keystore con `keytool` (viene con el JDK
que ya usa Android Studio) —

```bash
cd apps/android
mkdir -p keystore
keytool -genkeypair -v -keystore keystore/release.jks -alias restpos \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=RestPOS, OU=RestPOS, O=RestPOS, L=Caracas, ST=Distrito Capital, C=VE"
```

Te va a pedir una contraseña (dos veces, para el store y para la clave —
`keytool` avisa que con PKCS12 usa la misma para ambas, está bien). Después
creas `apps/android/keystore.properties` con ese mismo formato:

```properties
storeFile=keystore/release.jks
storePassword=TU_PASSWORD
keyAlias=restpos
keyPassword=TU_PASSWORD
```

**En cuanto termines, respalda `keystore.properties` y `keystore/release.jks`
juntos, fuera de este repo** (un gestor de contraseñas, un disco externo, un
Drive privado) — son, literalmente, la única copia de tu identidad de firma.

## Instalar/actualizar varias tablets a la vez (sin USB/Drive por tablet)

Pasar el `.apk` por USB o Drive tablet por tablet funciona, pero no escala si
tienes varias. Con **ADB** (viene con el SDK que ya instaló Android Studio)
se puede instalar o actualizar en todas las tablets conectadas con un solo
comando:

```powershell
cd apps/android
.\install-all.ps1          # instala el APK ya compilado en cada tablet conectada
.\install-all.ps1 -Build   # compila de nuevo y luego instala
```

(o doble clic en `install-all.bat`, que corre lo mismo).

**Preparación, una sola vez por tablet:**
1. Ajustes → Acerca de la tablet → toca "Número de compilación" 7 veces
   (activa "Opciones de desarrollador").
2. Ajustes → Sistema → Opciones de desarrollador → activa **"Depuración USB"**.
3. Conecta el cable USB a tu PC → en la tablet aparece "¿Permitir depuración
   USB?" → acepta y marca "Permitir siempre desde esta computadora".

Desde ahí, cada vez que corras el script con esa tablet conectada, se
actualiza sola — sin copiar ningún archivo a mano.

**Sin cable, por Wi-Fi (Android 11+):** en la misma tablet, dentro de
Opciones de desarrollador, activa **"Depuración inalámbrica"** → "Emparejar
dispositivo con código" → te da una IP:puerto y un código de 6 dígitos.
En tu PC, una sola vez:

```powershell
adb pair <ip>:<puerto_de_emparejado> <código>
adb connect <ip>:<puerto_que_muestra_la_pantalla_principal>
```

De ahí en adelante, mientras la tablet esté en la misma red Wi-Fi,
`install-all.ps1` la encuentra sola — no hace falta volver a conectar el
cable para instalar actualizaciones.

Si vas a manejar muchas tablets en varios restaurantes y ADB empieza a quedar
corto, lo siguiente en escala es una solución de MDM (ej. Hexnode, Miradore,
Scalefusion — todas tienen un plan gratis para pocos dispositivos) que
instala/actualiza la app sola, por aire, sin tocar cada tablet. No hace
falta hoy con pocas tablets, pero vale saber que existe si el proyecto crece.

## Primer arranque (en Android Studio)

1. Instala Android Studio (incluye el SDK y un emulador de Android).
2. Abre la carpeta `apps/android` como proyecto. El flavor `demo` no pide
   ningún `google-services.json` — sus credenciales de relleno ya están
   horneadas en `RestaurantApp.kt` (el Emulador de Firebase no valida las
   claves, así que no hace falta que sean reales).
3. En otra terminal, desde la raíz del repo:
   ```bash
   cd firebase
   firebase emulators:start
   ```
   (`firebase.json` ya trae `"host": "0.0.0.0"` en cada emulador, para
   que escuchen en toda la red y no solo en localhost — lo necesitas
   si vas a probar desde una tablet/celular físico y no desde el
   Emulador de Android).
   En otra terminal, cárgale datos de prueba:
   ```bash
   cd firebase/seed
   export FIRESTORE_EMULATOR_HOST=localhost:8081
   export FIREBASE_AUTH_EMULATOR_HOST=localhost:9099
   node seed.js --project ordinirapidi-demo --name "Demo" --admin-email admin@demo.local
   ```
4. En Android Studio, selecciona el *Build Variant* `demoDebug`.
   - **Para correr en el Emulador de Android**: listo, no hagas nada más —
     `10.0.2.2` (el valor por defecto) ya es como el Emulador ve el
     localhost de tu PC.
   - **Para correr en una tablet/celular físico** (recomendado si tu PC
     anda corto de RAM para el Emulador): agrega esta línea a
     `local.properties` (archivo que ya existe, nunca se versiona):
     ```properties
     firebase.emulator.host=192.168.X.X
     ```
     con la IP de tu PC en la red Wi-Fi (`ipconfig` en Windows, busca
     "Dirección IPv4"). Sincroniza Gradle de nuevo para que tome el
     cambio, y asegúrate de que el firewall de Windows deje pasar a
     `node.exe` cuando lo pregunte al arrancar el emulador.

## Estado actual

- **Compose nativo**: `MainActivity.kt` arranca directo en `AppNav()` — sin
  WebView. En `prod`, antes de `AppNav()` se muestra
  `ProjectSetupScreen` si esta tablet todavía no tiene guardado a qué
  restaurante conectarse (ver "Conectar la app a un restaurante" arriba);
  en `demo` eso no aplica, Firebase ya se inicializó sola en `onCreate()`.
- **Puente de impresión** (`print/ComandaPrinter.kt`, `print/EscPos.kt`):
  - Red/IP: socket TCP crudo al puerto 9100 (estándar AppSocket/JetDirect).
  - Bluetooth: SPP clásico contra dispositivos ya emparejados por Android
    (no hace descubrimiento propio — hay que emparejar la impresora primero
    desde los ajustes de Bluetooth del sistema).
  - USB: USB Host API, pide permiso la primera vez, manda por el endpoint
    bulk OUT.
  - En los tres casos arma los bytes ESC/POS ella misma (inicialización,
    tabla de caracteres WPC1252 para acentos/ñ, y el comando de corte
    `GS V 66 0`) — ya no depende de que RawBT decida esos comandos, que es
    lo que antes impedía el corte automático.
  - Llamado directo desde las pantallas/ViewModels de Compose
    (`tryAutoPrintComanda`/`tryAutoPrintFactura`/`tryAutoPrintReporte`), sin
    puente JS de por medio.
- **Impresión automática**: al enviar una comanda a cocina y al cobrar una
  factura, si la impresora correspondiente tiene conexión configurada
  (⚙️ Configuración → 🖨️ Impresoras), se imprime sola. Si falla o no aplica,
  queda el botón manual de reimprimir/compartir, sin ningún cambio.
- **Compilado, firmado e instalado**: ya existe un APK `prod` firmado y
  funcionando (ver "Firmar el APK de release" arriba), distribuido por fuera
  de Play Store.
- `compileSdk`/`targetSdk` están en 36 (Android 16).

## Pendiente (siguientes fases)

- **Probar en Android Studio**: compilar, correr en una tablet con una
  impresora térmica real por cada tipo de conexión (Red/Bluetooth/USB) y
  confirmar que el corte automático funciona con tu modelo de impresora
  (si los acentos salen mal, revisar el comentario sobre `SELECT_CODEPAGE`
  en `EscPos.kt` — puede que tu impresora use otro número de tabla).
- **Ícono/nombre de la app**: todavía pendiente (la firma del APK para
  distribución directa ya está resuelta — ver "Firmar el APK de release"
  arriba).
- **Pantalla nativa de historial de compras** (solo lectura/listado — hoy
  solo existe exportación a CSV en Insumos).
