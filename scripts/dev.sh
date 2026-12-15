#!/usr/bin/env bash
# Compila la versión de desarrollo (Inkvault Dev), la instala y la abre en un emulador o teléfono.
#
#   scripts/dev.sh            usa el dispositivo conectado o abre el emulador "Telefono"
#   scripts/dev.sh Tablet     abre el emulador "Tablet"
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh

AVD="${1:-Telefono}"
# Abre el emulador si no hay nada conectado, o si se pidió uno y no hay emulador corriendo
if ! adb get-state >/dev/null 2>&1 || { [ -n "${1:-}" ] && ! adb devices | grep -q '^emulator'; }; then
  echo "Abriendo el emulador $AVD…"
  nohup emulator -avd "$AVD" -no-snapshot-save -no-audio >/dev/null 2>&1 &
  adb wait-for-device
  until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 1; done
fi

./gradlew installDebug --quiet
adb shell am start -n dev.martinvergara.pizarra.debug/dev.martinvergara.pizarra.MainActivity >/dev/null
echo "Inkvault Dev abierta."
