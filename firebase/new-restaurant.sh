#!/usr/bin/env bash
# Crea y aprovisiona un proyecto Firebase nuevo para UN restaurante cliente.
#
# Uso:
#   ./new-restaurant.sh <slug> "<Nombre del restaurante>" [BILLING_ACCOUNT_ID] [correo-admin]
#
# Ejemplo:
#   ./new-restaurant.sh sabor-criollo "Sabor Criollo C.A." 012345-6789AB-CDEF01 admin@saborcriollo.com

set -euo pipefail
cd "$(dirname "$0")"

SLUG="${1:-}"
DISPLAY_NAME="${2:-}"
BILLING_ACCOUNT="${3:-}"
ADMIN_EMAIL="${4:-}"

if [[ -z "$SLUG" || -z "$DISPLAY_NAME" ]]; then
  echo "Uso: ./new-restaurant.sh <slug> \"<Nombre del restaurante>\" [BILLING_ACCOUNT_ID] [correo-admin]"
  exit 1
fi

if ! [[ "$SLUG" =~ ^[a-z][a-z0-9-]{3,20}$ ]]; then
  echo "El slug debe ser minúsculas, dígitos y guiones, 4-21 caracteres (ej: sabor-criollo)."
  exit 1
fi

for cmd in firebase gcloud node; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "Falta '$cmd' en el PATH. Revisa el paso 0 del README.md."
    exit 1
  fi
done

PROJECT_ID="resto-${SLUG}"
REGION="southamerica-east1"   # cámbialo si el restaurante queda más cerca de otra región

echo ""
echo "==> Creando proyecto Firebase: ${PROJECT_ID} (${DISPLAY_NAME})"
firebase projects:create "${PROJECT_ID}" --display-name "${DISPLAY_NAME}"

if [[ -n "$BILLING_ACCOUNT" ]]; then
  echo ""
  echo "==> Vinculando cuenta de facturación ${BILLING_ACCOUNT}"
  gcloud billing projects link "${PROJECT_ID}" --billing-account="${BILLING_ACCOUNT}"
else
  echo ""
  echo "— Sin cuenta de facturación: el proyecto queda en Spark (gratis). Cloud Functions"
  echo "  y Storage nuevo no estarán disponibles hasta que lo vincules más adelante."
fi

echo ""
echo "==> Habilitando el inicio de sesión con correo/contraseña"
# Antes este paso quedaba pendiente a mano en la consola (Authentication → Sign-in
# method → Correo electrónico/contraseña) — sin él, seed.js ya crea el usuario admin
# (admin.auth().createUser(), que no depende de este interruptor) pero NADIE puede
# iniciar sesión desde la app hasta que alguien lo prenda. Se automatiza acá con la API
# de Identity Toolkit (misma que usa la consola por detrás).
gcloud services enable identitytoolkit.googleapis.com --project="${PROJECT_ID}"
ACCESS_TOKEN="$(gcloud auth print-access-token)"
curl -sS -X PATCH \
  "https://identitytoolkit.googleapis.com/admin/v2/projects/${PROJECT_ID}/config?updateMask=signIn.email.enabled,signIn.email.passwordRequired" \
  -H "Authorization: Bearer ${ACCESS_TOKEN}" \
  -H "Content-Type: application/json" \
  -d '{"signIn":{"email":{"enabled":true,"passwordRequired":true}}}' \
  | node -e "const d=JSON.parse(require('fs').readFileSync(0,'utf8')); if(d.error){console.error('Error al habilitar correo/contraseña:', d.error.message); process.exit(1);} console.log('   correo/contraseña: habilitado');"

echo ""
echo "==> Habilitando Firestore"
gcloud services enable firestore.googleapis.com --project="${PROJECT_ID}"

echo ""
echo "==> Creando base de datos Firestore (modo nativo, región ${REGION})"
gcloud firestore databases create --project="${PROJECT_ID}" --location="${REGION}" --type=firestore-native

echo ""
echo "==> Desplegando reglas de seguridad e índices"
firebase deploy --project "${PROJECT_ID}" --only firestore:rules,firestore:indexes

echo ""
echo "==> Registrando app Web (Panel Admin)"
firebase apps:create web "Panel Admin" --project "${PROJECT_ID}"

echo ""
echo "==> Config de la app Web (pégalo en tu proyecto web):"
firebase apps:sdkconfig web --project "${PROJECT_ID}"

if [[ -d "web-admin/dist" ]]; then
  echo ""
  echo "==> Publicando Hosting (web-admin/dist encontrado)"
  firebase deploy --project "${PROJECT_ID}" --only hosting
else
  echo ""
  echo "— No encontré web-admin/dist: me salto el deploy de Hosting por ahora."
fi

echo ""
echo "==> Sembrando datos iniciales (mesas, menú, inventario, admin)"
pushd seed >/dev/null
if [[ ! -d node_modules ]]; then
  npm install --silent
fi
SEED_ARGS=(--project "${PROJECT_ID}" --name "${DISPLAY_NAME}")
if [[ -n "$ADMIN_EMAIL" ]]; then
  SEED_ARGS+=(--admin-email "${ADMIN_EMAIL}")
fi
node seed.js "${SEED_ARGS[@]}"
popd >/dev/null

echo ""
echo "============================================================"
echo " Listo: ${PROJECT_ID} está creado, configurado y sembrado."
echo " Siguiente paso — registrar la app Android (el paquete es SIEMPRE"
echo " com.ordinirapidi.pos, el mismo para todos los restaurantes — ya no"
echo " hace falta un paquete por cliente, la app universal se conecta al"
echo " proyecto correcto con el google-services.json que esto genera):"
echo "   firebase apps:create android --package-name com.ordinirapidi.pos --project ${PROJECT_ID}"
echo "   firebase apps:sdkconfig android <APP_ID> --project ${PROJECT_ID} --out google-services.json"
echo " Después importa ese archivo en una tablet de ${DISPLAY_NAME}, en"
echo " \"Configurar este dispositivo\" (o Configuración → Este dispositivo"
echo " si la tablet ya tenía otro restaurante configurado)."
echo "============================================================"
