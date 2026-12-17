# Marvel Ultimate Alliance — Android 🎮

Launcher **APK** to run *Marvel: Ultimate Alliance* (PS2) on Android.

> **Fan project, no affiliation with Marvel, Sony, Activision or Raven Software.**
> **The game ROM is NOT included** (copyright + GitHub's 2 GB per-file limit).
> Only use a ROM of a game you own.

## How it works

This app is a **launcher** (it does not emulate the game itself). It manages
your ROM and hands it over to a **PS2 emulator installed on the device**
(Play!, NetherSX2 or similar):

1. **Import the ROM** (`.iso`) through the app — or drop the file in a folder
2. The app shares the file with the emulator via `content://`
3. Tap **PLAY** and pick your emulator

## Features

| Button | What it does |
|---|---|
| **Import ROM (file)** | Opens the Android file picker and copies the `.iso` into app storage |
| **Search device** | Scans known folders (Download, PS2, Games...) — requests *All files access* |
| **▶ PLAY** | Launches the emulator with the game |
| **Remove ROM** | Deletes the copy/reference |

You can also place the file manually at:
`Android/data/com.moonskull.mua/files/` (via computer/USB cable)
— the app detects it automatically.

Other features:

- Cover-art banner on the home screen and cover-based launcher icon
- On-screen PS2 button layout reference
- Fallback dialog with a Play Store search when no emulator is found

## Requirements

- Android 5.0+ (API 21)
- A PS2 emulator installed on the device (e.g. Play!, NetherSX2)
- The game ROM (provided by you)

## Building the APK (no Gradle)

Requirements: **Java 21**, Android SDK at `~/Android/Sdk`
(build-tools 36.0.0, platform android-37.0) and `ecj.jar`
(at `~/.cache/abelha-skull-build/ecj.jar`).

```bash
cd android-apk
./build.sh
# output: dist/marvel-ultimate-alliance-1.0.0.apk
```

The build uses the same no-Gradle pipeline as the **Abelha Skull** project
(same author): `aapt2 + d8 + ECJ` directly.

### Local assets (not versioned)

`build.sh` looks for assets in `../marvel ultimate aliance android/`:

- `c40cd53bed3144618ed550c7206edd2e.jpg` → `assets/buttons.jpg` (PS2 button layout)
- `cover.webp` → `assets/cover.webp` (home-screen banner) + launcher icon
  (center-cropped square; converted to PNG because Java cannot read WebP)

If missing, the app builds without them (warning only); without a cover, the
icon falls back to the default design (red circle with "M").
Icons are generated programmatically — none of these assets are committed.

## Structure

```
marvel-ultimate-alliance-android/
├── README.md
├── .gitignore            # ignores builds, keystore and ROMs
└── android-apk/
    ├── build.sh          # no-Gradle build (aapt2 + d8 + ECJ)
    ├── AndroidManifest.xml
    ├── tools/GenIcon.java      # generates the launcher icons
    └── src/com/moonskull/mua/
        ├── MainActivity.java       # UI + import + launch
        └── GameFileProvider.java   # serves the ROM via content://
```

## Credits

- **MoonSkulleu** — idea, testing and publishing
- Created with **OpenCode** using the **MiMo** model (mimo-v2.6-flash)
- Build system based on the **Abelha Skull** project (same author)
- Button layout sprite: PS2 control reference (project asset)

## Legal

This is a personal fan project for private use. *Marvel: Ultimate Alliance*
and all related trademarks belong to their respective owners. This repository
**does not distribute** the game, ROMs, or any other copyrighted material —
only the launcher code.
