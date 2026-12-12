# Restaurant ERP — Aprovisionamiento multi-tenant en Firebase

Un proyecto de Firebase independiente por cada restaurante cliente (aislamiento total de datos).
Esta carpeta trae todo lo necesario para crear uno nuevo en minutos.

```
firebase-tenant-setup/
├── new-restaurant.sh       ← script que crea y configura el proyecto completo
├── firestore.rules         ← reglas de seguridad (mismas para todos los tenants)
├── firestore.indexes.json  ← índices compuestos que necesita el demo (Cocina, Pedidos, Compras)
├── firebase.json           ← config de Firestore + Hosting + Emuladores
├── seed/
│   ├── package.json
│   └── seed.js             ← crea config, mesas, menú, inventario base y el primer admin
└── README.md               ← este archivo
```

## 0. Método actual: instalación manual desde el navegador (sin PC, sin terminal)

El producto real hoy es **un solo archivo** (`docs/index.html`, el que corre en
`ordinirapidi8-cpu.github.io/le-messe-app-erp/`) con un botón de auto-configuración
ya integrado ("Primera vez — configuración inicial" en la pantalla de login), así que
NO hace falta correr `seed.js` a mano ni tener una terminal — todo esto se hace desde
el navegador del teléfono/tablet:

**Paso 1 — Crear el proyecto de Firebase (~5 min, desde el navegador)**
1. Entra a [console.firebase.google.com](https://console.firebase.google.com) → "Agregar proyecto"
   → nómbralo (ej. `resto-sabor-criollo`).
2. *Compilación → Authentication* → "Comenzar" → habilita el proveedor **Correo electrónico/contraseña**.
3. *Compilación → Firestore Database* → "Crear base de datos" → modo producción → elige la región
   más cercana al restaurante (`southamerica-east1`, São Paulo, es la más cercana a Venezuela).
4. Dentro de Firestore, pestaña **"Reglas"** → borra lo que haya → pega el contenido completo
   de `firestore.rules` (este mismo archivo, en esta carpeta) → **Publicar**.
5. Ícono de engranaje ⚙️ → *Configuración del proyecto* → sección "Tus apps" → agrega una
   **app Web** (ícono `</>`) → copia el bloque `firebaseConfig` que te muestra (apiKey,
   authDomain, projectId, etc.) — ese bloque es lo único que cambia por cliente.

**Paso 2 — Crear el sitio del cliente**
Dale a Claude el nombre del restaurante y el `firebaseConfig` del paso 1, y pídele que cree
el repositorio nuevo: copia `docs/index.html` de este repo, le reemplaza el bloque
`firebaseConfig` por el del cliente, lo sube a un repo de GitHub propio del cliente y activa
GitHub Pages (sirviendo desde `/docs`). Son unos minutos de trabajo repetible — no hace
falta que lo hagas tú a mano cada vez.

**Paso 3 — Primer admin y datos iniciales**
Abre la URL de GitHub Pages del cliente nuevo → en el login, toca **"Primera vez —
configuración inicial"** → llena nombre del restaurante, correo y contraseña del admin →
**"Crear datos iniciales"**. Esto crea automáticamente: el usuario admin, las 12 mesas,
el menú de ejemplo, el inventario base y una **licencia de prueba de 30 días** (ver Paso 4).
El cliente ya puede entrar y personalizar desde *Configuración* (Empresa, Impresoras,
categorías del menú, Roles de usuario).

**Paso 4 — Licencia / suscripción**
Cada proyecto tiene un documento `config/license` (plan, estado, fecha de vencimiento) que
las reglas de Firestore bloquean para TODOS los usuarios de la app, incluido el admin del
restaurante — solo tú, el dueño del producto, lo puedes crear o editar, y solo desde la
consola de Firebase (Firestore Database → pestaña **Datos** → colección `config` →
documento `license`), nunca desde la app.

- Al terminar el Paso 3 ya existe con `plan: "prueba"`, `status: "activa"` y vence a los
  30 días — el cliente puede usar la app de una vez, sin que tengas que tocar nada todavía.
- Cuando se concreta la venta, edita ese documento:
  - `plan`: `"mensual"`, `"anual"` o `"unica"` (pago único / de por vida).
  - `status`: `"activa"` (debe quedar así para que la app funcione) o cualquier otro valor
    para suspenderla de inmediato (ej. por falta de pago).
  - `expiresAt`: para mensual/anual, un timestamp a 1 mes o 1 año desde hoy (y lo vuelves a
    extender en cada renovación/pago); para `"unica"`, déjalo vacío/null — nunca vence
    mientras `status` siga en `"activa"`.
- El cliente ve su plan y fecha de vencimiento (solo lectura) en *Configuración → Licencia*
  dentro de la app, pero no puede cambiar nada ahí — si intenta editarlo vía Firestore, la
  regla de seguridad se lo rechaza.
- Si la licencia vence o la suspendes, a TODOS los roles (incluido admin) se les bloquea el
  acceso con una pantalla que dice "Licencia vencida/suspendida — contacta al proveedor del
  sistema", en vez de dejarlos con errores de permiso sueltos.

Aislamiento total: cada restaurante tiene su propio proyecto de Firebase y su propio
repositorio/sitio — ninguno ve datos de otro, y dar de baja a uno nunca afecta a los demás.

## 1. Alternativa: script automatizado (solo si en algún momento tienes PC con terminal)

Lo de abajo (`new-restaurant.sh` + `seed/seed.js`) hace lo mismo que el Paso 1 de arriba
pero por línea de comandos, y además te deja vincular una cuenta de facturación Blaze
si algún día usas Cloud Functions. Es más rápido si ya tienes el hábito de terminal, pero
no es necesario: el método manual de arriba es el flujo real que se está usando ahora.

```bash
npm install -g firebase-tools        # CLI de Firebase
curl https://sdk.cloud.google.com | bash   # CLI de Google Cloud (gcloud)
firebase login                       # con TU cuenta (la misma para todos los proyectos)
gcloud auth login
```

No necesitas una cuenta de Google nueva por cliente. Una sola cuenta tuya puede ser dueña
de todos los proyectos. Si Google te bloquea por cuota de proyectos, se pide el aumento
desde la consola — con unos pocos restaurantes no la vas a tocar.

### 1.1 (opcional, una sola vez) Tener una cuenta de facturación Blaze lista

Solo hace falta si vas a usar Cloud Functions. Se crea **una vez** en
https://console.cloud.google.com/billing y después se **reutiliza** para todos los
proyectos — no se crea una cuenta de facturación nueva por restaurante.

```bash
gcloud billing accounts list     # copia el BILLING_ACCOUNT_ID (formato XXXXXX-XXXXXX-XXXXXX)
```

### 1.2 Crear un restaurante nuevo por script

```bash
./new-restaurant.sh <slug> "<Nombre del restaurante>" [BILLING_ACCOUNT_ID] [correo-admin]
```

Ejemplo:

```bash
./new-restaurant.sh sabor-criollo "Sabor Criollo C.A." 012345-6789AB-CDEF01 admin@saborcriollo.com
```

El script:

1. Crea el proyecto Firebase `resto-sabor-criollo`.
2. Lo vincula a tu cuenta de facturación (si se la pasaste) — así puede usar Functions/Storage
   el día que lo necesites, sin tocar nada más.
3. **Habilita el inicio de sesión con correo/contraseña** (vía la API de Identity Toolkit,
   lo mismo que hace la consola en Authentication → Sign-in method). Antes esto quedaba
   pendiente a mano: `seed.js` ya creaba el usuario admin de todas formas, pero sin este
   paso nadie podía iniciar sesión desde la app hasta que alguien lo prendiera en la
   consola — ahora el script deja todo listo, cero clics en el navegador.
4. Habilita Firestore en modo nativo, región `southamerica-east1` (São Paulo — la más cercana
   a Venezuela con Firestore disponible; revisa `gcloud firestore locations list` si prefieres otra).
5. Despliega `firestore.rules` y los índices.
6. Registra una app Web (para el Panel Admin) y te imprime su `firebaseConfig`.
7. Corre `seed/seed.js`: crea la config del restaurante (IVA 16%, métodos de pago), las
   12 mesas en estado `libre`, el menú base y, si le diste un correo, el primer usuario admin.
   Nota: esto duplica lo que ya hace el botón "Crear datos iniciales" dentro de la app —
   úsalo solo si prefieres sembrar los datos antes de que el cliente abra la app por primera vez.

Al final imprime un resumen con:
- El `firebaseConfig` para pegar en el Panel Admin web.
- El comando para registrar también una app Android (`firebase apps:create android
  --package-name com.ordinirapidi.pos --project resto-<slug>`), que descarga el
  `google-services.json` que necesita la tablet de ese restaurante. Ese archivo ya no se
  coloca en ningún lado del repo de Android ni requiere recompilar nada — se importa
  directamente en la app, una vez, desde **⚙️ Configuración → 📱 Este dispositivo** (o la
  pantalla "Configurar este dispositivo" si es la primera vez que se abre la app en esa
  tablet). Ver `/apps/android/README.md`, sección "Conectar la app a un restaurante".

## 2. Qué queda manual (Firebase no lo deja scriptear)

- **Primera vez que subes a Blaze un proyecto**: Google a veces pide aceptar los términos
  de facturación desde la consola web la primera vez. Después de esa vez, los siguientes
  proyectos no lo piden.
- **Elegir la región de Firestore** es permanente por proyecto — por eso el script ya trae
  una por defecto; cámbiala en el script si tu restaurante está en otra zona horaria/región.
- **Dar de baja un cliente**: `firebase projects:delete resto-<slug>` — hay un período de
  gracia de unos días antes del borrado definitivo, así que si el restaurante se va, no se
  pierde nada de inmediato.

## 3. Desarrollo local gratis con el emulador

Para probar cambios de reglas o de la app sin tocar ningún proyecto real (y sin gastar cuota):

```bash
firebase emulators:start
```

`firebase.json` ya trae `"host": "0.0.0.0"` en cada emulador, para que también lo
alcance una tablet/celular físico en la misma red Wi-Fi, no solo el Emulador de
Android — ver `apps/android/README.md`.

Usa esto para seguir con el espíritu de "desarrollo 100% local" del proyecto — solo creas
un proyecto real de Firebase cuando vas a entregarle el sistema a un restaurante de verdad.
