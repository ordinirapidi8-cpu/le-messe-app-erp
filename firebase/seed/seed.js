#!/usr/bin/env node
/**
 * Siembra un tenant nuevo de Restaurant ERP: config, mesas, menú, inventario
 * y (opcional) el primer usuario administrador.
 *
 * Uso (proyecto real):
 *   node seed.js --project resto-sabor-criollo \
 *                --name "Sabor Criollo C.A." \
 *                --admin-email admin@saborcriollo.com
 *   (requiere credenciales: `gcloud auth application-default login`, o
 *   GOOGLE_APPLICATION_CREDENTIALS apuntando a un service account key)
 *
 * Uso (Emulador local — sin credenciales ni proyecto real):
 *   export FIRESTORE_EMULATOR_HOST=localhost:8081
 *   export FIREBASE_AUTH_EMULATOR_HOST=localhost:9099
 *   node seed.js --project ordinirapidi-demo --name "Demo" --admin-email admin@demo.local
 */
const admin = require('firebase-admin');

function arg(name, fallback) {
  const i = process.argv.indexOf(`--${name}`);
  return i !== -1 ? process.argv[i + 1] : fallback;
}

const projectId = arg('project');
const restaurantName = arg('name', 'Mi Restaurante');
const adminEmail = arg('admin-email', null);

if (!projectId) {
  console.error('Falta --project <id-del-proyecto-firebase>');
  process.exit(1);
}

// Contra el Emulador (FIRESTORE_EMULATOR_HOST / FIREBASE_AUTH_EMULATOR_HOST
// seteadas, ver README) no hace falta — ni existe — una credencial real.
// Contra un proyecto real sí, vía `gcloud auth application-default login`.
const usingEmulator = !!process.env.FIRESTORE_EMULATOR_HOST;
admin.initializeApp(
  usingEmulator
    ? { projectId }
    : { credential: admin.credential.applicationDefault(), projectId }
);

const db = admin.firestore();
const FieldValue = admin.firestore.FieldValue;

const MENU = [
  { name: 'Tequeños', category: 'Entradas', station: 'Fritos', price: 8 },
  { name: 'Empanadas', category: 'Entradas', station: 'Fritos', price: 6 },
  { name: 'Pabellón Criollo', category: 'Principales', station: 'Parrilla', price: 9.5 },
  { name: 'Parrilla Mixta', category: 'Principales', station: 'Parrilla', price: 14 },
  { name: 'Pasta Alfredo', category: 'Principales', station: 'Parrilla', price: 11 },
  { name: 'Cerveza nacional', category: 'Bebidas', station: 'Bebidas', price: 3 },
  { name: 'Refresco', category: 'Bebidas', station: 'Bebidas', price: 2.5 },
  { name: 'Jugo natural', category: 'Bebidas', station: 'Bebidas', price: 3.5 }
];

const INVENTORY = [
  { name: 'Carne de res', category: 'Carnes', unit: 'kg', min: 10 },
  { name: 'Pollo entero', category: 'Carnes', unit: 'kg', min: 12 },
  { name: 'Harina de maíz', category: 'Abarrotes', unit: 'kg', min: 15 },
  { name: 'Arroz', category: 'Abarrotes', unit: 'kg', min: 20 },
  { name: 'Queso blanco', category: 'Lácteos', unit: 'kg', min: 8 },
  { name: 'Leche', category: 'Lácteos', unit: 'L', min: 10 },
  { name: 'Cerveza nacional', category: 'Bebidas', unit: 'u', min: 60 },
  { name: 'Refrescos 350ml', category: 'Bebidas', unit: 'u', min: 40 },
  { name: 'Detergente', category: 'Limpieza', unit: 'u', min: 5 },
  { name: 'Guantes desechables', category: 'Limpieza', unit: 'cajas', min: 5 }
];

const TABLE_COUNT = 12;

function genPassword() {
  return Math.random().toString(36).slice(-10) + 'A1!';
}

async function seedConfig() {
  await db.doc('config/restaurant').set({
    name: restaurantName,
    currency: 'USD',
    taxRate: 0.16,
    paymentMethods: ['Efectivo', 'Tarjeta débito', 'Tarjeta crédito', 'Pago móvil', 'Transferencia', 'Otros'],
    createdAt: FieldValue.serverTimestamp()
  });
  console.log('✔ config/restaurant creado');
}

async function seedLicense() {
  // Arranca en prueba de 30 días; el dueño del producto la cambia a mensual/anual/única (o
  // la renueva) editando este documento directo en la consola de Firebase cuando se
  // concreta la venta. Las reglas de Firestore no dejan que nadie más lo escriba.
  const expiresAt = admin.firestore.Timestamp.fromDate(
    new Date(Date.now() + 30 * 24 * 60 * 60 * 1000)
  );
  await db.doc('config/license').set({
    plan: 'prueba',
    status: 'activa',
    startedAt: FieldValue.serverTimestamp(),
    expiresAt,
    notes: 'Prueba de 30 días creada por seed.js'
  });
  console.log('✔ config/license creado (prueba de 30 días)');
}

async function seedTables() {
  const batch = db.batch();
  for (let i = 1; i <= TABLE_COUNT; i++) {
    batch.set(db.doc(`tables/m${i}`), { label: `Mesa ${i}`, status: 'libre', openMin: 0 });
  }
  await batch.commit();
  console.log(`✔ ${TABLE_COUNT} mesas creadas (todas en estado libre)`);
}

async function seedMenu() {
  const batch = db.batch();
  MENU.forEach((item, i) => {
    batch.set(db.doc(`menu/item${i + 1}`), item);
  });
  await batch.commit();
  console.log(`✔ ${MENU.length} ítems de menú creados`);
}

async function seedInventory() {
  const batch = db.batch();
  INVENTORY.forEach((item, i) => {
    batch.set(db.doc(`inventory/item${i + 1}`), {
      ...item,
      stock: Math.round(item.min * 1.5)
    });
  });
  await batch.commit();
  console.log(`✔ ${INVENTORY.length} insumos de inventario creados (stock inicial saludable)`);
}

async function seedAdmin() {
  if (!adminEmail) {
    console.log('— Sin --admin-email: no se creó ningún usuario. Agrega el primer admin manualmente luego.');
    return;
  }
  const password = genPassword();
  const user = await admin.auth().createUser({
    email: adminEmail,
    password,
    displayName: 'Administrador'
  });
  await db.doc(`staff/${user.uid}`).set({
    email: adminEmail,
    name: 'Administrador',
    role: 'admin',
    createdAt: FieldValue.serverTimestamp()
  });
  // Admin principal: igual que en el setup inicial de la web (setup-run-btn) — este admin
  // queda protegido desde el día 1, no puede perder el rol ni borrarse (ver
  // firestore.rules: /config/principalAdmin y /staff).
  await db.doc('config/principalAdmin').set({ uid: user.uid });
  console.log(`✔ Usuario admin creado: ${adminEmail}`);
  console.log(`  Contraseña temporal: ${password}  (pídele que la cambie al primer login)`);
}

(async () => {
  console.log(`\nSembrando tenant "${restaurantName}" en el proyecto ${projectId}...\n`);
  await seedConfig();
  await seedLicense();
  await seedTables();
  await seedMenu();
  await seedInventory();
  await seedAdmin();
  console.log('\nListo. El restaurante ya tiene su base de datos inicial.\n');
  process.exit(0);
})().catch(err => {
  console.error('Error sembrando el tenant:', err);
  process.exit(1);
});
