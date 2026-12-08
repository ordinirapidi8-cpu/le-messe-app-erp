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
  Firebase (`firebase emulators:start`, puertos 8080/9099 — ver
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
   export FIRESTORE_EMULATOR_HOST=localhost:8080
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

- Código fuente completo (login, Mesas, Cocina, Caja) escrito y con la
  estructura de un proyecto Gradle estándar.
- **Todavía no se compiló ni se corrió** — este entorno no tiene el SDK
  de Android instalado (igual que la laptop, según el diagnóstico de la
  Etapa 1). Al abrirlo en Android Studio es normal que pida sincronizar
  Gradle y quizás marque 2-3 imports para auto-resolver; eso se arregla
  solo con el asistente de Android Studio (Alt+Enter / "Sync Now").
- `compileSdk`/`targetSdk` están en 36 (Android 16), el mínimo que exige
  Google Play desde el 31 de agosto de 2026. Si para cuando publiques en
  Play Store ya hay una versión más nueva, Android Studio te lo va a
  avisar con un botón de "Update" — no hace falta tocarlo a mano.

## Pendiente

- Pantalla de Inventario y Admin (quedan en la app web).
- Integración con impresora térmica (Print Bridge, ver README raíz del repo).
- Manejo de errores de red/offline más robusto (por ahora, si el
  Emulador/Firestore no responde, las pantallas se quedan con la última
  foto de datos que tenían).
