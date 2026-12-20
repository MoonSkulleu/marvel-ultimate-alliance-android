#!/usr/bin/env bash
# ============================================================
#  Marvel Ultimate Alliance (Android) — PSX2 build (v2.x)
#
#  Clones PSX2 (an Android port of PCSX2) at a pinned commit,
#  applies the overlay in ./psx2-overlay (SHA-1 ROM gate for the
#  USA and Europe discs, .zip ROM and BIOS import, custom
#  first-run screen with Import ROM / Import BIOS buttons,
#  boot straight into the game, our name and icon) and builds
#  a single signed APK.
#
#  A PS2 BIOS file is required at runtime — it is NEVER included.
#
#  Requires:
#    - JDK 21 (a FULL JDK: javac must exist, a JRE is not enough)
#    - Android SDK with: ndk;30.0.15729638 (r30-beta2),
#      cmake;3.22.1, build-tools;36.1.0, platforms;android-37
#    - network on the first run (Gradle + dependencies)
#
#  Signing secrets come from the environment with the SAME names
#  as the Play! build — never from the repository:
#    PLAY_RELEASE_STORE_FILE / PLAY_RELEASE_STORE_PASSWORD
#    PLAY_RELEASE_KEY_ALIAS / PLAY_RELEASE_KEY_PASSWORD
#
#  Output: emulator/dist/marvel-ultimate-alliance-<version>.apk
# ============================================================
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/.." && pwd)"

# Upstream commit this overlay was written against.
PSX2_COMMIT="ab0562659d9d2e807528aaf3a7c81bb7ac399f5e"
PSX2_URL="https://github.com/izzy2lost/PSX2.git"

# Point PSX2_SRC at an existing checkout to skip the clone.
if [ -n "${PSX2_SRC:-}" ]; then
	PSX2_DIR="$PSX2_SRC"
else
	PSX2_DIR="$HERE/psx2-build/PSX2"
fi
DIST="$HERE/dist"

# The APK carries the version declared in the overlay's build.gradle.kts, so a
# version bump there is all that is needed to produce the next file name.
APK_VERSION="$(sed -n 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' \
	"$HERE/psx2-overlay/app/build.gradle.kts" | head -1)"
APK_NAME="marvel-ultimate-alliance-${APK_VERSION:-2.0.0}.apk"

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
KEYSTORE="${PLAY_RELEASE_STORE_FILE:-$REPO/android-apk/marvelua.keystore}"

echo "== Marvel Ultimate Alliance Android (PSX2 / PCSX2 core) =="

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

# ---- SDK components (PSX2 pins exact versions) ---------------------------
for spec in "ndk/30.0.15729638" "cmake/3.22.1" "build-tools/36.1.0"; do
	if [ ! -d "$SDK/$spec" ]; then
		echo "       WARNING: $SDK/$spec is missing." >&2
		echo "                Install it with: sdkmanager \"$spec\"" >&2
	fi
done

# ---- 1. sources ----------------------------------------------------------
if [ ! -d "$PSX2_DIR/.git" ]; then
	echo "[1/5] Cloning PSX2 ..."
	mkdir -p "$(dirname "$PSX2_DIR")"
	git init -q "$PSX2_DIR"
	git -C "$PSX2_DIR" remote add origin "$PSX2_URL"
	git -C "$PSX2_DIR" fetch -q --depth 1 origin "$PSX2_COMMIT"
	git -C "$PSX2_DIR" checkout -q FETCH_HEAD
else
	echo "[1/5] PSX2 already present at $PSX2_DIR"
fi
chmod +x "$PSX2_DIR/gradlew" 2>/dev/null || true

# ---- 2. overlay ----------------------------------------------------------
echo "[2/5] Applying our overlay ..."
cp -r "$HERE/psx2-overlay/app/." "$PSX2_DIR/app/"

# This is a single-game port: the upstream games library, setup wizard and
# texture-pack/cover downloaders have no role here and are dropped so no
# emulator-only screen can ever be reached (and so nothing references them).
APP_SRC="$PSX2_DIR/app/src/main"
for f in \
	"java/com/izzy2lost/psx2/SetupWizardDialogFragment.java" \
	"java/com/izzy2lost/psx2/GamesCoverDialogFragment.java" \
	"java/com/izzy2lost/psx2/GameLibraryScreen.kt" \
	"java/com/izzy2lost/psx2/GameSettingsDialogFragment.java" \
	"java/com/izzy2lost/psx2/TexturePackManagerDialogFragment.java" \
	"java/com/izzy2lost/psx2/TexturePackAdapter.java" \
	"java/com/izzy2lost/psx2/TexturePackCatalog.java" \
	"java/com/izzy2lost/psx2/TexturePackDownloadWorker.java" \
	"java/com/izzy2lost/psx2/TexturePackInstaller.java" \
	"java/com/izzy2lost/psx2/CoverDownloadWorker.java" \
	"java/com/izzy2lost/psx2/CoverCache.java" \
	"java/com/izzy2lost/psx2/TitleResolver.java" \
	"java/com/izzy2lost/psx2/ArcadeGameManifest.java" \
	"res/layout/dialog_setup_intro.xml" \
	"res/layout/item_setup_intro_page.xml" \
	"res/layout/dialog_covers_grid.xml" \
	"res/layout/dialog_game_settings.xml" \
	"res/layout/dialog_texture_pack_manager.xml" \
	"res/layout/item_texture_pack.xml" \
	"res/drawable/setup_indicator_active.xml" \
	"res/drawable/setup_indicator_inactive.xml"
do
	rm -f "$APP_SRC/$f"
done

# The overlay drops the adaptive/round launcher icons (manifest uses the flat
# PNG only); remove the upstream files so nothing references them.
RES="$PSX2_DIR/app/src/main/res"
rm -f "$RES/mipmap-anydpi-v26/ic_launcher.xml" "$RES/mipmap-anydpi-v26/ic_launcher_round.xml"
rmdir "$RES/mipmap-anydpi-v26" 2>/dev/null || true
rm -f "$RES"/mipmap-*/ic_launcher_round.png "$RES"/mipmap-*/ic_launcher_foreground.png
rm -f "$RES/drawable/ic_launcher_background.xml" "$RES/drawable/ic_launcher_foreground.xml"
rm -f "$RES/values/ic_launcher_background.xml"

# ---- 3. launcher icon (from the cover art, never committed) ---------------
echo "[3/5] Launcher icon ..."
COVER="$REPO/../marvel ultimate aliance android/cover.webp"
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
    out_dir = os.path.join(res, "mipmap-" + density)
    os.makedirs(out_dir, exist_ok=True)
    sq.resize((size, size), Image.LANCZOS).save(
        os.path.join(out_dir, "ic_launcher.png"), "PNG")
PY
	echo "       icon generated from cover.webp"
else
	echo "       cover art not found -> keeping PSX2's default icon"
fi

# ---- 4. signing config + build -------------------------------------------
echo "[4/5] Building the release APK (Gradle + CMake + NDK) ..."
export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"

KS_ALIAS="${PLAY_RELEASE_KEY_ALIAS:-marvelua}"
KS_PASS="${PLAY_RELEASE_STORE_PASSWORD:-}"
KEY_PASS="${PLAY_RELEASE_KEY_PASSWORD:-$KS_PASS}"

# keystore.properties is read by Gradle with Properties.load(), which decodes
# the file as ISO-8859-1: any non-ASCII path character would turn into mojibake
# and silently fall back to debug signing. Escape everything outside ASCII.
if [ -f "$KEYSTORE" ] && [ -n "$KS_PASS" ]; then
	STORE_FILE="$KEYSTORE" KS_ALIAS="$KS_ALIAS" KS_PASS="$KS_PASS" KEY_PASS="$KEY_PASS" \
	python3 - "$PSX2_DIR/keystore.properties" <<'PY'
import os, sys
def esc(value):
    return "".join(c if ord(c) < 128 else "\\u%04x" % ord(c) for c in value)
with open(sys.argv[1], "w", encoding="ascii") as out:
    out.write("storeFile=%s\n" % esc(os.environ["STORE_FILE"]))
    out.write("storePassword=%s\n" % esc(os.environ["KS_PASS"]))
    out.write("keyAlias=%s\n" % esc(os.environ["KS_ALIAS"]))
    out.write("keyPassword=%s\n" % esc(os.environ["KEY_PASS"]))
PY
	echo "       release signing configured"
else
	rm -f "$PSX2_DIR/keystore.properties"
	echo "       WARNING: keystore not found at $KEYSTORE (or password unset)" >&2
	echo "                the APK will be signed with the debug key" >&2
fi

GRADLE_ARGS=(
	--no-daemon
	"-Porg.gradle.java.installations.auto-detect=false"
	"-Porg.gradle.java.installations.paths=$JAVA_HOME"
)
(cd "$PSX2_DIR" && ./gradlew assembleRelease "${GRADLE_ARGS[@]}")

# ---- 5. collect ----------------------------------------------------------
echo "[5/5] Collecting the APK ..."
APK_SRC="$(find "$PSX2_DIR/app/build/outputs/apk/release" -name "*.apk" -print -quit)"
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
		echo "WARNING: APK is debug-signed only." >&2
	fi
fi

echo ""
echo "=========================================="
echo " OK: $OUT"
ls -lh "$OUT" | awk '{print " Size:", $5}'
if [ -n "$BT" ]; then
	"$BT/aapt2" dump badging "$OUT" 2>/dev/null | grep -E "^package|application-label:" | sed 's/^/ /'
	"$BT/apksigner" verify --print-certs "$OUT" 2>/dev/null \
		| grep "SHA-256 digest" | sed 's/^/ /'
fi
echo "=========================================="
