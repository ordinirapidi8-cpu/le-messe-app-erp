#!/usr/bin/env bash
# Copia la web app (docs/) a los assets de la app Android (app/src/main/assets/www/).
# Corre esto cada vez que cambie docs/index.html (o manifest.json/sw.js/iconos) y quieras
# que la app Android empaquetada lleve la versión más reciente.
#
# Uso: ./sync-web-assets.sh   (desde apps/android/, o desde cualquier lado — usa rutas
# relativas al propio script)
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
DOCS_DIR="$REPO_ROOT/docs"
ASSETS_DIR="$SCRIPT_DIR/app/src/main/assets/www"

mkdir -p "$ASSETS_DIR"
cp "$DOCS_DIR/index.html" "$DOCS_DIR/manifest.json" "$DOCS_DIR/sw.js" \
   "$DOCS_DIR/icon-192.png" "$DOCS_DIR/icon-512.png" "$DOCS_DIR/icon-512-maskable.png" \
   "$ASSETS_DIR/"

echo "Listo: docs/ copiado a $ASSETS_DIR"
echo "Recompila la app (o Build > Rebuild Project en Android Studio) para que tome el cambio."
