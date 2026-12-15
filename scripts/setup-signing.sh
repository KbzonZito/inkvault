#!/usr/bin/env bash
# Sube a GitHub la clave de firma de Bookloft (~/.config/biblioteca), para que los APK de CI
# tengan siempre la misma firma y se instalen como actualización. Se corre una sola vez.
#
#   scripts/setup-signing.sh [dueño/repo]
set -euo pipefail
REPO="${1:-KbzonZito/inkvault}"
DIR="$HOME/.config/biblioteca"
[ -f "$DIR/release.p12" ] || { echo "Falta $DIR/release.p12 (créala con setup-signing.sh de Bookloft)" >&2; exit 1; }

KEYSTORE_PASSWORD=$(grep '^KEYSTORE_PASSWORD=' "$DIR/signing.env" | cut -d= -f2-)
KEY_ALIAS=$(grep '^KEY_ALIAS=' "$DIR/signing.env" | cut -d= -f2-)
base64 < "$DIR/release.p12" | gh secret set KEYSTORE_BASE64 -R "$REPO"
gh secret set KEYSTORE_PASSWORD -R "$REPO" --body "$KEYSTORE_PASSWORD"
gh secret set KEY_ALIAS -R "$REPO" --body "$KEY_ALIAS"
echo "Secretos de firma configurados en $REPO."
