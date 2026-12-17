#!/usr/bin/env bash
# ============================================================
#  Marvel Ultimate Alliance (Android) — build do APK (sem Gradle)
#  Requer: Java 21, Android SDK em ~/Android/Sdk
#  Saída:  dist/marvel-ultimate-alliance-<versão>.apk
#
#  Sistema de build baseado no do projeto Abelha Skull
#  (mesmo autor): aapt2 + d8 + ECJ direto, sem Gradle.
# ============================================================
set -euo pipefail

# ---- caminhos ----
PROJECT="$(cd "$(dirname "$0")/.." && pwd)"     # pasta do projeto
APK="$PROJECT/android-apk"
SDK="$HOME/Android/Sdk"
BT="$SDK/build-tools/36.0.0"
AJAR="$SDK/platforms/android-37.0/android.jar"
ECJ="$HOME/.cache/abelha-skull-build/ecj.jar"
OUT="$APK/build"
DIST="$APK/dist"
PKG_DIR="com/moonskull/mua"

VER_NAME="1.0.0"
VER_CODE=1
APK_NAME="marvel-ultimate-alliance-${VER_NAME}.apk"

# Pasta onde estão os arquivos do usuário (ROM + layout de botões)
ROM_DIR="$PROJECT/../marvel ultimate aliance android"

echo "== Marvel Ultimate Alliance Android v$VER_NAME =="

# ---- pré-checagens ----
[ -f "$ECJ" ]      || { echo "ERRO: ecj.jar não encontrado em $ECJ" >&2; exit 1; }
[ -f "$AJAR" ]     || { echo "ERRO: android.jar não encontrado em $AJAR" >&2; exit 1; }
[ -d "$BT" ]       || { echo "ERRO: build-tools não encontrado em $BT" >&2; exit 1; }

# ---- limpa builds anteriores ----
rm -rf "$OUT" "$APK/res"
mkdir -p "$OUT" "$DIST"

# ---- 0. assets: layout de botões + capa (arquivos do usuário, fora do git) ----
echo "[0/8] Preparando assets..."
rm -rf "$APK/assets"
mkdir -p "$APK/assets"

BUTTONS_SRC="$ROM_DIR/c40cd53bed3144618ed550c7206edd2e.jpg"
if [ -f "$BUTTONS_SRC" ]; then
  cp "$BUTTONS_SRC" "$APK/assets/buttons.jpg"
  echo "       layout de botões incluído"
else
  echo "       AVISO: layout de botões não encontrado:" >&2
  echo "              $BUTTONS_SRC" >&2
fi

# Capa vira banner no app (webp direto) e vira ícone (convertida em PNG
# porque o Java não lê webp).
COVER_SRC="$ROM_DIR/cover.webp"
COVER_PNG="$OUT/cover.png"
if [ -f "$COVER_SRC" ]; then
  cp "$COVER_SRC" "$APK/assets/cover.webp"
  python3 -c "from PIL import Image; Image.open('$COVER_SRC').convert('RGB').save('$COVER_PNG')"
  echo "       capa incluída (banner + ícone)"
else
  COVER_PNG=""
  echo "       AVISO: capa não encontrada em $COVER_SRC" >&2
  echo "              (ícone fica no design de reserva)" >&2
fi

# ---- 1. gera ícones (capa cortada no centro, ou design de reserva) ----
echo "[1/8] Gerando ícones..."
if [ -n "$COVER_PNG" ] && [ -f "$COVER_PNG" ]; then
  java -Djava.awt.headless=true "$APK/tools/GenIcon.java" "$APK/res" "$COVER_PNG"
else
  java -Djava.awt.headless=true "$APK/tools/GenIcon.java" "$APK/res"
fi

# ---- 2. compila Java -> .class ----
echo "[2/8] Compilando Java (MainActivity + GameFileProvider)..."
java -jar "$ECJ" \
  -source 8 -target 8 \
  -classpath "$AJAR" \
  -d "$OUT/classes" \
  "$APK/src/$PKG_DIR"/*.java

# ---- 3. .class -> classes.dex ----
echo "[3/8] Gerando classes.dex..."
# cd para a pasta das classes: evita problemas de espaços no caminho
( cd "$OUT/classes/$PKG_DIR" && \
  "$BT/d8" --release --min-api 21 --lib "$AJAR" --output "$OUT" ./*.class )

# ---- 4. compila recursos (ícones) ----
echo "[4/8] Compilando recursos..."
"$BT/aapt2" compile --dir "$APK/res" -o "$OUT/res.zip"

# ---- 5. link: manifesto + recursos + assets -> APK base ----
echo "[5/8] Montando APK base..."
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

# ---- 6. injeta o dex no APK ----
echo "[6/8] Injetando classes.dex..."
cp "$OUT/base.apk" "$OUT/unsigned.apk"
( cd "$OUT" && zip -q -j unsigned.apk classes.dex )

# ---- 7. alinha ----
echo "[7/8] Zipalign..."
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# ---- 8. gera keystore (1a vez) e assina ----
KEYSTORE="$APK/marvelua.keystore"
if [ ! -f "$KEYSTORE" ]; then
  echo "       Gerando keystore de assinatura..."
  keytool -genkeypair \
    -keystore "$KEYSTORE" -alias marvelua \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass marvelua2026 -keypass marvelua2026 \
    -dname "CN=Marvel Ultimate Alliance Android, OU=Games, O=MoonSkulleu, C=BR"
fi

echo "[8/8] Assinando APK..."
rm -f "$DIST/$APK_NAME"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias marvelua \
  --ks-pass pass:marvelua2026 \
  --key-pass pass:marvelua2026 \
  --out "$DIST/$APK_NAME" \
  "$OUT/aligned.apk"

"$BT/apksigner" verify --print-certs "$DIST/$APK_NAME" > /dev/null

echo ""
echo "=========================================="
echo " OK: $DIST/$APK_NAME"
ls -lh "$DIST/$APK_NAME" | awk '{print " Tamanho:", $5}'
echo "=========================================="
