# App Android — RestPOS nativa (WebView + puente de impresión)

**Arquitectura actual:** la app es un `WebView` (ver `MainActivity.kt`) que
carga la MISMA web app que ya funciona en `docs/index.html` — empaquetada
como asset local (`app/src/main/assets/www/`, copiada ahí con
`./sync-web-assets.sh` cada vez que cambia `docs/index.html`). Así la app
tiene de entrada el 100% de lo que ya tiene la web (licencia, Mesas, Cocina,
Bar, Caja, Venta directa, Reportes, Insumos, Bs/USD, Configuración...), sin
reimplementar nada en Kotlin.

Lo único genuinamente nativo es el **puente de impresión**
(`app/src/main/java/com/ordinirapidi/pos/print/`): una clase Kotlin expuesta
al WebView como `window.AndroidPrinter`, que imprime comandas y facturas
**directo por Red/IP, Bluetooth o USB** (ESC/POS crudo, con comando de corte
incluido) sin pasar por RawBT ni por el panel de Compartir de Android.
`docs/index.html` detecta `window.AndroidPrinter` cuando existe y manda a
imprimir solo, automáticamente, al enviar una comanda a cocina o al cobrar
una factura — los botones manuales de imprimir/compartir que ya existían
siguen ahí, como respaldo para reimprimir o para cuando se usa la web desde
un navegador normal (sin el puente nativo).

Configura cada impresora (tipo de conexión, IP/puerto, o MAC de Bluetooth)
desde la propia web, en **⚙️ Configuración → 🖨️ Impresoras**.

> **Nota:** este proyecto conserva, sin usar, un prototipo anterior en
> Kotlin/Jetpack Compose (carpetas `ui/`, `data/`) que reconstruía las
> pantallas de Mesas/Cocina/Bar/Caja de forma nativa. Se dejó de lado al
> adoptar el enfoque WebView (evita reimplementar lo que la web ya hace
> bien), pero no se borró por si hiciera falta retomarlo. `MainActivity.kt`
> ya no lo invoca. Las secciones de flavors de Gradle / Firebase más abajo
> siguen existiendo solo porque esas pantallas viejas todavía las referencian
> — el WebView en sí no necesita el SDK nativo de Firebase para nada, ya que
> toda la conexión a Firestore la hace la propia web vía CDN.

## Arquitectura multi-cliente (flavors de Gradle)

Cada restaurante real = un proyecto Firebase propio (ver `/firebase`) = un
**flavor** de Gradle distinto, cada uno con su propio `google-services.json`
en `app/src/<flavor>/google-services.json` (archivo que **nunca** se
versiona — ver `.gitignore` en la raíz del repo).

- **`demo`** (incluido en este commit): apunta al Emulador local de
  Firebase (`firebase emulators:start`, puertos 8081/9099 — ver
  `/firebase/firebase.json`). No necesita ningún proyecto real ni
  conexión a internet con costo. Es el flavor para desarrollar en esta
  laptop mientras se resuelve lo de la RAM.
- **Un flavor nuevo por cada cliente real**, una vez que
  `firebase/new-restaurant.sh` aprovisiona su proyecto:

  ```bash
  firebase apps:create android \
    --package-name com.ordinirapidi.pos.<slug> \
    --project resto-<slug>

  firebase apps:sdkconfig android <APP_ID> \
    --project resto-<slug> \
    --out apps/android/app/src/<slug>/google-services.json
  ```

  Luego se agrega el bloque correspondiente en `app/build.gradle.kts`
  (hay un ejemplo comentado ahí mismo, dentro de `productFlavors`).

## Conectar al proyecto Firebase real (flavor `prod`)

Es el **mismo** proyecto Firebase que ya usa la web app (`restaurant-erp-d1117`
u otro, el que tengas activo) — misma base de datos, mismas mesas/menú/pedidos.
La app nativa no reemplaza a la web app todavía: las dos pueden convivir contra
el mismo backend mientras se pone al día (ver "Estado actual" más abajo).

1. En la [consola de Firebase](https://console.firebase.google.com/), entra al
   proyecto real → ⚙️ **Configuración del proyecto** → pestaña **General** →
   bajá hasta "Tus apps" → botón **Agregar app** → ícono de Android.
2. Nombre del paquete: `com.ordinirapidi.pos` (tal cual, sin nada después).
   Apodo: lo que quieras (ej. "RestPOS Android"). SHA-1: lo podés dejar en
   blanco por ahora (solo hace falta para Google Sign-In, que esta app no usa).
3. Descarga el `google-services.json` que te ofrece al final.
4. Colócalo en `apps/android/app/src/prod/google-services.json` (crea la
   carpeta `prod` si no existe). Ese archivo **nunca se sube a git** (está en
   `.gitignore`) porque trae claves del proyecto.
5. En Android Studio, sincroniza Gradle y selecciona el *Build Variant*
   `prodDebug` (o `prodRelease` para el APK que vas a instalar en las tablets).
6. Las reglas de Firestore (`/firebase/firestore.rules`) ya exigen una
   licencia activa (`config/license`) para poder leer o escribir cualquier
   cosa — si ves pantallas vacías o errores de permisos, revisa primero que
   ese documento exista y esté "activa" (ver `/firebase/README.md`, sección
   "Licencia / suscripción").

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
2. Abre la carpeta `apps/android` como proyecto.
3. Copia la plantilla de credenciales de desarrollo:
   ```bash
   cp app/src/demo/google-services.json.example app/src/demo/google-services.json
   ```
   (es un archivo de relleno — el Emulador de Firebase no valida las claves).
4. En otra terminal, desde la raíz del repo:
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
5. En Android Studio, selecciona el *Build Variant* `demoDebug`.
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

- **WebView**: `MainActivity.kt` carga `docs/index.html` empaquetado vía
  `WebViewAssetLoader` (origen virtual `https://appassets.androidplatform.net/`,
  evita problemas de CORS/mixed-content con los `<script type="module">` que
  importan el SDK de Firebase desde el CDN). Navegación atrás del WebView
  conectada al botón físico/gesto de atrás de Android.
- **Puente de impresión** (`print/PrinterBridge.kt`, `print/EscPos.kt`):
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
  - Comunicación JS↔Kotlin asíncrona vía Promise + `requestId` (ver
    `tryAutoPrint`/`callAndroidPrinter` en `docs/index.html`).
- **Impresión automática**: al enviar una comanda a cocina y al cobrar una
  factura, si la impresora correspondiente tiene conexión configurada
  (⚙️ Configuración → 🖨️ Impresoras) y la app corre dentro de este WebView,
  se imprime sola. Si falla o no aplica, quedan los botones manuales de
  siempre (PDF/Windows y RawBT) sin ningún cambio.
- **Todavía no se compiló ni se corrió** — hace falta Android Studio (está
  en tu PC Windows, no en este entorno). Al abrirlo es normal que pida
  sincronizar Gradle; eso se arregla solo con el asistente ("Sync Now").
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
- **Nota sobre la introducción de este README (arriba)**: describe el enfoque
  WebView como el actual, pero eso quedó desactualizado — `MainActivity.kt`
  ya arranca directo en `AppNav()` (Jetpack Compose nativo, carpetas `ui/` y
  `data/`), que es donde ha estado pasando el desarrollo real desde entonces.
  El flujo WebView (`docs/index.html` empaquetado + `PrinterBridge` como
  `window.AndroidPrinter`) sigue en el repo por si hiciera falta volver atrás,
  pero no es lo que corre hoy.
