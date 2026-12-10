# App Android — POS de tablet (Mesas · Cocina · Caja)

Kotlin + Jetpack Compose. Pantallas operativas para el mesonero (Mesas),
la cocina (KDS) y la caja. El panel administrativo (Admin/Inventario/DRE)
es responsabilidad de la futura app web (`apps/web-admin`), no de esta app.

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

- Modelos (`data/Models.kt`) y repositorio (`data/FirestoreRepository.kt`)
  puestos al día con el esquema REAL que usa la web app hoy (combos,
  insumos/receta, impresoras, roles con Bar, licencia, lineId en los
  pedidos, nota en las comandas, etc.) — antes estaban muy desactualizados
  (de cuando se pausó esta app, antes de que la web app sumara casi todo lo
  que tiene ahora).
- **Licencia**: la app revisa `config/license` al abrir (y cada 15 min)
  igual que la web, y bloquea con una pantalla dedicada si no está activa
  o venció — antes esto no existía en la app nativa.
- **Roles**: cada quien solo ve sus pestañas (admin: todas; mesero: Mesas +
  Cocina + Bar; cocina: solo Cocina; bar: solo Bar; caja: solo Caja), igual
  que `getAllowedTabViews()` en la web.
- Pantallas operativas: Login, Mesas (carrito por mesa, enviar a cocina con
  combos explotados en sus componentes), Cocina y Bar (mismo tablero,
  filtrado por estación — cocina/bar avanzan hasta "Listo", mesero/admin
  confirman la entrega), Caja (cobro simple, un solo método de pago).
- **Todavía no se compiló ni se corrió** — hace falta Android Studio (está
  en tu PC Windows, no en este entorno). Al abrirlo es normal que pida
  sincronizar Gradle; eso se arregla solo con el asistente ("Sync Now").
- `compileSdk`/`targetSdk` están en 36 (Android 16), el mínimo que exige
  Google Play desde el 31 de agosto de 2026. Si para cuando publiques en
  Play Store ya hay una versión más nueva, Android Studio te lo va a
  avisar con un botón de "Update" — no hace falta tocarlo a mano.

## Pendiente (siguientes fases)

- **Venta directa** (venta sin mesa, como en la web).
- **Reportes / Corte Z** (cierre de caja diario).
- **Insumos y compras** (inventario, recetas ya están en el modelo pero sin
  pantalla propia; el descuento automático de stock al enviar a cocina
  tampoco está implementado todavía).
- **Impresión**: ni la comanda ni la factura se imprimen desde esta app
  todavía (ni por RawBT/Bluetooth ni por PDF) — hoy solo se muestran en
  pantalla. La impresión por Windows/USB en Caja seguirá siendo cosa de la
  web app en PC; lo que falta acá es sobre todo la comanda en Cocina/Bar.
- **Gestión de roles, impresoras y configuración** (son pantallas de admin;
  por ahora se siguen manejando desde la web app).
- **Bs/USD en Caja**: el cobro y el comprobante de esta app todavía están
  solo en USD (la web ya muestra Bs como moneda principal con el equivalente
  en US$ — ver Factura).
- Manejo de errores de red/offline más robusto (por ahora, si Firestore no
  responde, las pantallas se quedan con la última foto de datos que tenían).
