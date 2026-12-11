#!/bin/sh
# Downloads the pinned UI libraries into src/main/webapp/vendor, so that the editor works offline
# and does not depend on a CDN. Run from the project root; the result is committed.
set -eu

SHOELACE=2.20.1
WUNDERBAUM=0.15.0
BOOTSTRAP_ICONS=1.13.2

VENDOR=src/main/webapp/vendor
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

fetch() { # package version
  npm pack --silent --pack-destination "$TMP" "$1@$2" >/dev/null
  mkdir -p "$TMP/$3"
  tar -xzf "$TMP"/*"$3"*.tgz -C "$TMP/$3"
}

fetch @shoelace-style/shoelace "$SHOELACE" shoelace
fetch wunderbaum "$WUNDERBAUM" wunderbaum
fetch bootstrap-icons "$BOOTSTRAP_ICONS" bootstrap-icons

rm -rf "$VENDOR/shoelace" "$VENDOR/wunderbaum" "$VENDOR/bootstrap-icons"
mkdir -p "$VENDOR/shoelace" "$VENDOR/wunderbaum" "$VENDOR/bootstrap-icons"

# Shoelace: the CDN build (self-contained ES modules), themes and the system icons it uses
cp -R "$TMP/shoelace/package/cdn/." "$VENDOR/shoelace/"
rm -rf "$VENDOR/shoelace/react" "$VENDOR/shoelace/translations" "$VENDOR/shoelace/types"
rm -f "$VENDOR/shoelace/custom-elements.json" "$VENDOR/shoelace/vscode.html-custom-data.json" "$VENDOR/shoelace/web-types.json"
find "$VENDOR/shoelace" \( -name '*.map' -o -name '*.d.ts' \) -delete
# Only the icons that the page uses: any quoted word in the page or its script that names an icon
ICONS=$(grep -ho '"[a-z0-9-]*"' src/main/webapp/index.html $(find src/main/ts -name "*.ts") | tr -d '"' | sort -u)
mkdir "$TMP/icons"
for icon in $ICONS; do
  if [ -f "$VENDOR/shoelace/assets/icons/$icon.svg" ]; then cp "$VENDOR/shoelace/assets/icons/$icon.svg" "$TMP/icons/"; fi
done
rm -rf "$VENDOR/shoelace/assets/icons"
mkdir -p "$VENDOR/shoelace/assets/icons"
cp "$TMP"/icons/*.svg "$VENDOR/shoelace/assets/icons/" 2>/dev/null || true
cp "$TMP/shoelace/package/LICENSE.md" "$VENDOR/shoelace/LICENSE.md"

# Wunderbaum: the UMD build and its stylesheet
cp "$TMP/wunderbaum/package/dist/wunderbaum.umd.min.js" "$VENDOR/wunderbaum/"
cp "$TMP/wunderbaum/package/dist/wunderbaum.css" "$VENDOR/wunderbaum/"
cp "$TMP/wunderbaum/package/LICENSE" "$VENDOR/wunderbaum/LICENSE"

# Bootstrap Icons font, used by Wunderbaum for its expanders and status icons
cp "$TMP/bootstrap-icons/package/font/bootstrap-icons.min.css" "$VENDOR/bootstrap-icons/"
mkdir -p "$VENDOR/bootstrap-icons/fonts"
cp "$TMP/bootstrap-icons/package/font/fonts/bootstrap-icons.woff2" "$VENDOR/bootstrap-icons/fonts/"
cp "$TMP/bootstrap-icons/package/LICENSE" "$VENDOR/bootstrap-icons/LICENSE"

echo "Shoelace $SHOELACE and Wunderbaum $WUNDERBAUM are in $VENDOR"
