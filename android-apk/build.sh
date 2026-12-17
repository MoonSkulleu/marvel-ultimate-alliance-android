#!/usr/bin/env bash
# ============================================================
#  Marvel Ultimate Alliance (Android) — APK build (no Gradle)
#  Requires: Java 21, Android SDK at ~/Android/Sdk
#  Output:  dist/marvel-ultimate-alliance-<version>.apk
#
#  Build pipeline based on the Abelha Skull project
#  (same author): aapt2 + d8 + ECJ directly, no Gradle.
# ============================================================
set -euo pipefail

# ---- paths ----
PROJECT="$(cd "$(dirname "$0")/.." && pwd)"     # project folder
APK="$PROJECT/android-apk"
SDK="$HOME/Android/Sdk"
BT="$SDK/build-tools/36.0.0"
AJAR="$SDK/platforms/android-37.0/android.jar"
ECJ="$HOME/.cache/abelha-skull-build/ecj.jar"
OUT="$APK/build"
DIST="$APK/dist"
PKG_DIR="com/moonskull/mua"

VER_NAME="1.0.0"
VER_CODE=2
APK_NAME="marvel-ultimate-alliance-${VER_NAME}.apk"

# Folder holding the user's files (ROM + cover art)
ROM_DIR="$PROJECT/../marvel ultimate aliance android"

echo "== Marvel Ultimate Alliance Android v$VER_NAME =="

# ---- pre-checks ----
[ -f "$ECJ" ]  || { echo "ERROR: ecj.jar not found at $ECJ" >&2; exit 1; }
[ -f "$AJAR" ] || { echo "ERROR: android.jar not found at $AJAR" >&2; exit 1; }
[ -d "$BT" ]   || { echo "ERROR: build-tools not found at $BT" >&2; exit 1; }

# ---- clean previous builds ----
rm -rf "$OUT" "$APK/res"
mkdir -p "$OUT" "$DIST"

# ---- 0. assets: cover art (user file, not in git) ----
echo "[0/8] Preparing assets..."
rm -rf "$APK/assets"
mkdir -p "$APK/assets"

# Cover becomes the home-screen banner and the launcher icon
# (converted to PNG for the icon because Java cannot read WebP).
COVER_SRC="$ROM_DIR/cover.webp"
COVER_PNG="$OUT/cover.png"
if [ -f "$COVER_SRC" ]; then
  cp "$COVER_SRC" "$APK/assets/cover.webp"
  python3 -c "from PIL import Image; Image.open('$COVER_SRC').convert('RGB').save('$COVER_PNG')"
  echo "       cover included (banner + icon)"
else
  COVER_PNG=""
  echo "       WARNING: cover not found at $COVER_SRC" >&2
  echo "                (icon falls back to the default design)" >&2
fi

# ---- 1. generate icons (center-cropped cover, or fallback design) ----
echo "[1/8] Generating icons..."
if [ -n "$COVER_PNG" ] && [ -f "$COVER_PNG" ]; then
  java -Djava.awt.headless=true "$APK/tools/GenIcon.java" "$APK/res" "$COVER_PNG"
else
  java -Djava.awt.headless=true "$APK/tools/GenIcon.java" "$APK/res"
fi

# ---- 2. compile Java -> .class ----
echo "[2/8] Compiling Java (MainActivity + GameFileProvider)..."
java -jar "$ECJ" \
  -source 8 -target 8 \
  -classpath "$AJAR" \
  -d "$OUT/classes" \
  "$APK/src/$PKG_DIR"/*.java

# ---- 3. .class -> classes.dex ----
echo "[3/8] Generating classes.dex..."
# cd into the classes folder: avoids spaces in the path breaking d8
( cd "$OUT/classes/$PKG_DIR" && \
  "$BT/d8" --release --min-api 21 --lib "$AJAR" --output "$OUT" ./*.class )

# ---- 4. compile resources (icons) ----
echo "[4/8] Compiling resources..."
"$BT/aapt2" compile --dir "$APK/res" -o "$OUT/res.zip"

# ---- 5. link: manifest + resources + assets -> base APK ----
echo "[5/8] Building base APK..."
"$BT/aapt2" link \
  --manifest "$APK/AndroidManifest.xml" \
  -I "$AJAR" \
  -o "$OUT/base.apk" \
  --min-sdk-version 21 \
  --target-sdk-version 34 \
  --version-code "$VER_CODE" \
  --version-name "$VER_NAME" \
  -A "$APK/assets" \
  "$OUT/res.zip"

# ---- 6. inject the dex into the APK ----
echo "[6/8] Injecting classes.dex..."
cp "$OUT/base.apk" "$OUT/unsigned.apk"
( cd "$OUT" && zip -q -j unsigned.apk classes.dex )

# ---- 7. align ----
echo "[7/8] Zipalign..."
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# ---- 8. generate keystore (1st time) and sign ----
# Signing secrets come from the environment — never from the repository.
KEYSTORE="$APK/marvelua.keystore"
KS_ALIAS="${PLAY_RELEASE_KEY_ALIAS:-marvelua}"
KS_PASS="${PLAY_RELEASE_STORE_PASSWORD:-}"
KEY_PASS="${PLAY_RELEASE_KEY_PASSWORD:-$KS_PASS}"
if [ ! -f "$KEYSTORE" ]; then
  if [ -z "$KS_PASS" ]; then
    echo "ERROR: PLAY_RELEASE_STORE_PASSWORD is not set and no keystore exists." >&2
    exit 1
  fi
  echo "       Generating signing keystore..."
  keytool -genkeypair \
    -keystore "$KEYSTORE" -alias "$KS_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KEY_PASS" \
    -dname "CN=Marvel Ultimate Alliance Android, OU=Games, O=MoonSkulleu, C=BR"
fi

echo "[8/8] Signing APK..."
rm -f "$DIST/$APK_NAME"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias "$KS_ALIAS" \
  --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KEY_PASS" \
  --out "$DIST/$APK_NAME" \
  "$OUT/aligned.apk"

"$BT/apksigner" verify --print-certs "$DIST/$APK_NAME" > /dev/null

echo ""
echo "=========================================="
echo " OK: $DIST/$APK_NAME"
ls -lh "$DIST/$APK_NAME" | awk '{print " Size:", $5}'
echo "=========================================="
