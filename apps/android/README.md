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
- **Ícono/nombre de la app** y firma del APK para distribución directa
  (sin Play Store, según se definió).
- El prototipo Kotlin/Compose (`ui/`, `data/`) quedó sin usar — evaluar más
  adelante si se borra o si en algún momento conviene retomarlo.
