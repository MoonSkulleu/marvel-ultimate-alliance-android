#!/usr/bin/env bash
# ============================================================
#  Marvel Ultimate Alliance (Android) — full emulator APK
#
#  Clones the Play! PS2 emulator at a pinned commit, applies the
#  overlay in ./overlay (ROM verification, .zip import, boot
#  straight into the game, our name and icon) and builds a single
#  APK that runs the game by itself. Nothing else is needed but
#  the ROM.
#
#  Requires:
#    - JDK 21 (a FULL JDK: javac must exist, a JRE is not enough)
#    - Android SDK with: ndk;29.0.14206865, cmake;3.31.1,
#      platforms;android-35, build-tools;35.0.0
#    - network on the first run (Gradle + dependencies)
#
#  Output: dist/marvel-ultimate-alliance-1.0.0.apk
# ============================================================
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/.." && pwd)"

# Upstream commit this overlay was written against.
PLAY_COMMIT="c15873b58aeaa6ae6dd0e2886b6d4804afa9c76d"
PLAY_URL="https://github.com/jpd002/Play-.git"

# Point PLAY_SRC at an existing checkout to skip the clone.
BUILD_ROOT="${PLAY_SRC:-$HERE/build}"
PLAY_DIR="$BUILD_ROOT/play"
DIST="$HERE/dist"
# The APK carries the version declared in the overlay's build.gradle, so a
# version bump there is all that is needed to produce the next file name.
APK_VERSION="$(sed -n 's/^[[:space:]]*versionName "\([^"]*\)".*/\1/p' \
	"$HERE/overlay/build.gradle" | head -1)"
APK_NAME="marvel-ultimate-alliance-${APK_VERSION:-1.0.1}.apk"

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
KEYSTORE="${PLAY_RELEASE_STORE_FILE:-$REPO/android-apk/marvelua.keystore}"

echo "== Marvel Ultimate Alliance Android (full emulator) =="

# ---- JDK -----------------------------------------------------------------
# Gradle's toolchain needs a compiler, so a plain JRE will not do.
JDK_HOME="${JDK_HOME:-${JAVA_HOME:-}}"
if [ -z "$JDK_HOME" ] || [ ! -x "$JDK_HOME/bin/javac" ]; then
	for candidate in "$HOME"/.jdks/*/ /usr/lib/jvm/*-jdk*/ /usr/lib/jvm/*-openjdk*/; do
		if [ -x "$candidate/bin/javac" ]; then
			JDK_HOME="${candidate%/}"
			break
		fi
	done
fi
if [ ! -x "$JDK_HOME/bin/javac" ]; then
	echo "ERROR: no JDK found (bin/javac is missing). Install a JDK 21." >&2
	exit 1
fi
export JAVA_HOME="$JDK_HOME"
echo "       JDK: $JAVA_HOME"

# ---- 1. sources ----------------------------------------------------------
if [ ! -d "$PLAY_DIR/.git" ]; then
	echo "[1/5] Cloning Play! ..."
	mkdir -p "$BUILD_ROOT"
	git clone "$PLAY_URL" "$PLAY_DIR"
	git -C "$PLAY_DIR" checkout -q "$PLAY_COMMIT"
	git -C "$PLAY_DIR" submodule update --init --recursive
else
	echo "[1/5] Play! already present at $PLAY_DIR"
fi

# ---- 2. overlay ----------------------------------------------------------
echo "[2/5] Applying our overlay ..."
cp -r "$HERE/overlay/java/." "$PLAY_DIR/Source/ui_android/java/"
cp -r "$HERE/overlay/native/." "$PLAY_DIR/"
cp "$HERE/overlay/build.gradle" "$PLAY_DIR/build_android/build.gradle"
mkdir -p "$PLAY_DIR/build_android/src/main/res/values"
cp "$HERE/overlay/res/values/donottranslate.xml" \
	"$PLAY_DIR/build_android/src/main/res/values/donottranslate.xml"

# ---- 3. launcher icon (from the cover art, never committed) ---------------
echo "[3/5] Launcher icon ..."
COVER="$REPO/../marvel ultimate aliance android/cover.webp"
RES="$PLAY_DIR/build_android/src/main/res"
if [ -f "$COVER" ] && command -v python3 >/dev/null 2>&1 && python3 -c "import PIL" 2>/dev/null; then
	python3 - "$COVER" "$RES" <<'PY'
import os, sys
from PIL import Image

cover_path, res = sys.argv[1], sys.argv[2]
src = Image.open(cover_path).convert("RGB")
w, h = src.size

# Launcher icon: centre-cropped square, one PNG per density.
side = min(w, h)
sq = src.crop(((w - side) // 2, (h - side) // 2,
               (w - side) // 2 + side, (h - side) // 2 + side))
for density, size in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96),
                      ("xxhdpi", 144), ("xxxhdpi", 192)):
    out_dir = os.path.join(res, "drawable-" + density)
    os.makedirs(out_dir, exist_ok=True)
    sq.resize((size, size), Image.LANCZOS).save(
        os.path.join(out_dir, "ic_launcher.png"), "PNG")

# Android TV banner / logo: the whole cover letterboxed on 320x180.
bw, bh = 320, 180
canvas = Image.new("RGB", (bw, bh), (16, 16, 20))
nw = max(1, int(w * (bh / float(h))))
canvas.paste(src.resize((nw, bh), Image.LANCZOS), ((bw - nw) // 2, 0))
for name in ("ic_banner", "ic_logo"):
    canvas.save(os.path.join(res, "drawable", name + ".png"), "PNG")
PY
	echo "       icon generated from cover.webp"
else
	echo "       cover art not found -> keeping Play!'s default icon"
fi

# ---- 4. build ------------------------------------------------------------
echo "[4/5] Building the release APK (Gradle + CMake + NDK) ..."
export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"

GRADLE_ARGS=(
	--no-daemon
	"-Porg.gradle.java.installations.auto-detect=false"
	"-Porg.gradle.java.installations.paths=$JAVA_HOME"
)
# Signing secrets come from the environment — never from the repository.
KS_ALIAS="${PLAY_RELEASE_KEY_ALIAS:-marvelua}"
KS_PASS="${PLAY_RELEASE_STORE_PASSWORD:-}"
KEY_PASS="${PLAY_RELEASE_KEY_PASSWORD:-$KS_PASS}"

if [ -f "$KEYSTORE" ] && [ -n "$KS_PASS" ]; then
	GRADLE_ARGS+=(
		"-PPLAY_RELEASE_STORE_FILE=$KEYSTORE"
		"-PPLAY_RELEASE_STORE_PASSWORD=$KS_PASS"
		"-PPLAY_RELEASE_KEY_ALIAS=$KS_ALIAS"
		"-PPLAY_RELEASE_KEY_PASSWORD=$KEY_PASS"
	)
elif [ -f "$KEYSTORE" ]; then
	echo "       WARNING: PLAY_RELEASE_STORE_PASSWORD is not set" >&2
	echo "                the APK will be unsigned" >&2
else
	echo "       WARNING: keystore not found at $KEYSTORE" >&2
	echo "                the APK will be unsigned" >&2
fi

(cd "$PLAY_DIR/build_android" && ./gradlew assembleRelease "${GRADLE_ARGS[@]}")

# ---- 5. collect ----------------------------------------------------------
echo "[5/5] Collecting the APK ..."
APK_SRC="$(find "$PLAY_DIR/build_android/build/outputs/apk/release" -name "*.apk" -print -quit)"
if [ -z "$APK_SRC" ]; then
	echo "ERROR: no release APK was produced." >&2
	exit 1
fi

BT="$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)"
mkdir -p "$DIST"
OUT="$DIST/$APK_NAME"
cp "$APK_SRC" "$OUT"

# Sign by hand when Gradle did not (no keystore at configure time).
if [ -n "$BT" ] && ! "$BT/apksigner" verify "$OUT" >/dev/null 2>&1; then
	if [ -f "$KEYSTORE" ] && [ -n "$KS_PASS" ]; then
		"$BT/apksigner" sign \
			--ks "$KEYSTORE" --ks-key-alias "$KS_ALIAS" \
			--ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
			--out "$OUT.signed" "$OUT"
		mv "$OUT.signed" "$OUT"
		"$BT/apksigner" verify "$OUT" > /dev/null
	else
		echo "WARNING: APK is unsigned." >&2
	fi
fi

echo ""
echo "=========================================="
echo " OK: $OUT"
ls -lh "$OUT" | awk '{print " Size:", $5}'
if [ -n "$BT" ]; then
	"$BT/aapt2" dump badging "$OUT" 2>/dev/null | grep -E "^package|application-label:" | sed 's/^/ /'
fi
echo "=========================================="
