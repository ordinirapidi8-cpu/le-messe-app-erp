# RestPOS en modo kiosco (PC/Windows con pantalla touch)

## Por qué existe esto

La app nativa (`apps/android`) es un `.apk` — solo corre en tablets Android. Si el
restaurante tiene pantallas touch que son **PCs con Windows** (no Android), ahí no se
puede instalar ese `.apk`. Esta carpeta hace que esa PC se vea y se comporte igual que
la app nativa (Regla 1 del proyecto): el mismo sitio web (`docs/index.html`), pero:

- Servido **localmente** desde la propia PC (no depende de internet ni del sitio
  público de GitHub Pages, que es solo para desarrollo).
- Abierto en **modo kiosco**: pantalla completa, sin barra de direcciones, sin pestañas,
  sin forma de navegar a otro lado por accidente — igual de "cerrado" que la app nativa.
- Con la impresión térmica ya integrada (no hace falta instalar `print-bridge/` aparte;
  `windows-kiosk/server.js` ya incluye exactamente lo mismo, en el mismo proceso).
- Arranca solo cada vez que se prende la PC — nadie tiene que acordarse de abrir nada.

Es **configurable por dispositivo**, igual que la app Android: cada PC se conecta al
restaurante que le indiques la primera vez (pegando su código de Firebase), no viene
fijo a uno solo. Sirve para instalar en cualquier cliente.

## Requisitos (una sola vez por PC)

- **Node.js** — si no está instalado: https://nodejs.org (bajar la versión "LTS",
  instalar con las opciones por defecto).
- **Microsoft Edge** — ya viene instalado de fábrica en Windows 10 y 11, no hace falta
  instalar nada aparte.

## Instalación

### Opción simple: un solo archivo

Pedile a Claude `RestPOS-Setup.bat` (un instalador de un solo archivo que ya trae
`docs/` y `windows-kiosk/` adentro, comprimidos — no es parte del repositorio, hay
que generarlo de nuevo cada vez que cambie algo en esas dos carpetas). Copialo a la
PC como quieras (USB, un enlace, un chat) y hacele doble clic: pregunta en qué
carpeta instalar (por defecto `%USERPROFILE%\RestPOS`), copia todo ahí y deja el
arranque automático listo — sin clonar nada, sin Git, sin ZIP de GitHub. Después
seguí desde el paso 3 de abajo.

### Opción manual (clonando o descargando el repositorio)

1. Copia **estas dos carpetas juntas** (una al lado de la otra, mismo padre) a la PC:
   `docs/` y `windows-kiosk/`. Si la PC tiene Git, lo más simple es clonar todo el
   repositorio ahí (`git clone https://github.com/ordinirapidi8-cpu/le-messe-app-erp`);
   si no, descárgalo como ZIP desde GitHub (botón verde "Code" → "Download ZIP") y
   descomprímelo.
2. Doble clic en **`instalar.bat`** (dentro de `windows-kiosk/`). Esto deja todo listo
   para que arranque solo la próxima vez que se prenda la PC — no hace falta tocarlo
   de nuevo salvo que reinstales Windows.
3. Para probarlo ahora mismo sin reiniciar la PC, doble clic en **`iniciar.bat`**.
4. La primera vez vas a ver la pantalla **"Configurar este dispositivo"**: pega ahí el
   `firebaseConfig` de ese restaurante (el mismo bloque que usaste en
   `firebase/sembrar-restaurante.html` al darlo de alta — ver la guía "Guía: instalar
   RestPOS en un restaurante", Parte 2) y tocá "Guardar y continuar". Después de eso
   la PC queda conectada a ese restaurante para siempre (hasta que alguien la
   reconfigure a propósito).

## Cómo salir del modo kiosco (mantenimiento)

Esto corre como una pantalla fija, pensada para que el personal del restaurante no
pueda salir de ahí por accidente. Para un técnico que necesite salir a propósito:

- Con teclado conectado: `Alt+F4` cierra la ventana de Edge — pero el "vigilante" la
  vuelve a abrir solo a los pocos segundos (es la idea: que nunca quede en blanco por
  error). Para salir de verdad: `Ctrl+Alt+Supr` → Administrador de tareas → terminar
  **"RestPOS Server"** (o el proceso `node.exe`) y **Microsoft Edge** — recién ahí deja
  de reaparecer.
- Reiniciar la PC también sirve para volver al estado normal una vez terminado el
  mantenimiento (arranca solo de nuevo).

## Reconfigurar (cambiar a qué restaurante se conecta esta PC)

Dentro de la app: `⚙️ Config. → Reconfigurar dispositivo`. Si por algún motivo no
podés ni iniciar sesión (config mal pegado), en la pantalla de login hay un link
**"¿Problema para conectar? Reconfigurar este dispositivo"** que hace lo mismo.

## Actualizar

Un `git pull` (o reemplazar la carpeta `docs/` por una más nueva) alcanza — no hace
falta reinstalar nada de `windows-kiosk/`. El servidor sirve siempre el `docs/index.html`
que esté en el disco en ese momento (sin caché del navegador).

## Si algo no anda

- **No abre nada / pantalla en blanco**: revisá que la ventana minimizada
  "RestPOS Server" esté corriendo (barra de tareas) y que diga
  `RestPOS escuchando en http://127.0.0.1:9123`. Si no aparece, es que Node.js no
  está instalado — ver "Requisitos" arriba.
- **No imprime**: igual que antes (ver la sección de impresoras de la guía) — la
  impresora tiene que estar en la misma red y configurada con su IP en
  `⚙️ Config → Impresoras`.
- **Quiero conectarla a otro restaurante**: ver "Reconfigurar" arriba.
