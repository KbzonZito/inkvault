#!/usr/bin/env bash
# APK de prueba local, firmado con la misma clave que las releases de GitHub (la de Bookloft):
# se instala como actualización de la app del teléfono. No sube nada.
#
#   scripts/build-apk.sh      compila e instala si hay un teléfono conectado por USB/Wi-Fi
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh

KEYDIR="$HOME/.config/biblioteca"
if [ -f "$KEYDIR/release.p12" ]; then
  # signing.env de Bookloft trae también otras keys; solo se usan las de firma
  KEYSTORE_PASSWORD=$(grep '^KEYSTORE_PASSWORD=' "$KEYDIR/signing.env" | cut -d= -f2-)
  KEY_ALIAS=$(grep '^KEY_ALIAS=' "$KEYDIR/signing.env" | cut -d= -f2-)
  export KEYSTORE_PATH="$KEYDIR/release.p12" KEYSTORE_PASSWORD KEY_ALIAS
else
  echo "Aviso: falta la clave en $KEYDIR; el APK no se instalará encima de la app." >&2
fi

VERSION=$(grep '^appVersion=' gradle.properties | cut -d= -f2)
SUFFIX="-test.$(git rev-parse --short HEAD 2>/dev/null || echo local)"
[ -n "$(git status --porcelain 2>/dev/null)" ] && SUFFIX="$SUFFIX-wip"
export VERSION_SUFFIX="$SUFFIX"

./gradlew assembleRelease --quiet
mkdir -p builds
APK="builds/inkvault-$VERSION$SUFFIX.apk"
cp app/build/outputs/apk/release/app-release.apk "$APK"
echo "APK de prueba: $APK"

if adb get-state >/dev/null 2>&1; then
  echo "Instalando en el dispositivo conectado…"
  adb install -r "$APK"
fi
