#!/usr/bin/env bash
# Publica una versión probada: fija la versión, fecha su sección del CHANGELOG, hace commit,
# etiqueta y sube. GitHub Actions compila el APK firmado y crea la release.
#
#   scripts/release.sh 0.1.0
#   scripts/release.sh 1.0.0-rc.1   (versión candidata: se publica como pre-release)
set -euo pipefail
cd "$(dirname "$0")/.."

VERSION="${1:?Uso: scripts/release.sh MAJOR.MINOR.PATCH}"
[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-rc\.[0-9]+)?$ ]] || { echo "Versión inválida: $VERSION" >&2; exit 1; }
[ "$(git branch --show-current)" = main ] || { echo "Hay que estar en main" >&2; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "Hay cambios sin commitear" >&2; exit 1; }
git rev-parse "v$VERSION" >/dev/null 2>&1 && { echo "La versión v$VERSION ya existe" >&2; exit 1; }

section() { awk '/^## \[Unreleased\]/{p=1; next} /^## /{p=0} p' "$1" | grep -v '^\s*$' || true; }
NOTES=$(section CHANGELOG.md)
NOTES_EN=$(section CHANGELOG.en.md)
[ -n "$NOTES" ] || { echo "CHANGELOG.md no tiene nada en [Unreleased]" >&2; exit 1; }
[ "$(printf '%s\n' "$NOTES" | grep -c '^- ')" = "$(printf '%s\n' "$NOTES_EN" | grep -c '^- ')" ] || {
  echo "CHANGELOG.en.md no tiene las mismas novedades que CHANGELOG.md en [Unreleased]" >&2
  exit 1
}

sed -i '' "s/^appVersion=.*/appVersion=$VERSION/" gradle.properties
TODAY=$(date +%Y-%m-%d)
for f in CHANGELOG.md CHANGELOG.en.md; do
  awk -v v="$VERSION" -v d="$TODAY" '
    /^## \[Unreleased\]/ { print; print ""; print "## [" v "] - " d; next }
    { print }
  ' "$f" > "$f.tmp" && mv "$f.tmp" "$f"
done

git add gradle.properties CHANGELOG.md CHANGELOG.en.md
git commit -m "Release v$VERSION"
git tag -a "v$VERSION" -m "Inkvault $VERSION"
git push origin main "v$VERSION"
echo "Publicado v$VERSION. GitHub Actions creará la release con el APK en unos minutos."
