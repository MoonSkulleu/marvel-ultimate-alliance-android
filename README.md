# Marvel Ultimate Alliance — Android 🎮

A **complete APK** that runs *Marvel: Ultimate Alliance* (PS2) on Android.
The emulator is built **into the app**: install it, import your ROM and play.
Nothing else to download.

> **Fan project, no affiliation with Marvel, Sony, Activision or Raven Software.**
> **The game ROM is NOT included** (copyright + GitHub's 2 GB per-file limit).
> Only use a dump of a disc you own.

## How it works

1. Open the app → the **file picker opens by itself** (first run)
2. Choose your ROM — a `.iso`, **or a `.zip` that contains it**
3. The app **verifies the SHA-1** against the original disc dump
4. The game **boots straight away** — there is no menu to go through

From the second time on, opening the app **starts the game automatically**.

### Original-ROM verification

Only an **unmodified dump of the original disc** is accepted
(SLUS-21374, 2948825088 bytes, Redump):

| | Value |
|---|---|
| SHA-1 | `627f726a19c651f12217aec3fa8c6ebca7427a7f` |
| MD5 | `0fb65e2c3118026d76ab290cc05bc6a4` |

The hash is computed **before every boot** (the result is cached per file, so
it is only hashed once). Corrupt, trimmed, patched or wrong-revision images
are **rejected** with the expected and actual hash on screen.

A `.zip` is opened first and only the image inside it is extracted — the
archive itself is never kept. A plain `.iso` is used **directly from where it
is**, through the Storage Access Framework, so it is **not copied** and takes
no extra space.

### Audio and performance

Play!'s Android sound path enqueued **one shared buffer** for all five queue
slots. As soon as the queue held more than one chunk — which happens within
the first second, while the audio device opens — the emulation thread was
overwriting audio that was still playing, so the output stayed corrupted for
the whole session. Every slot now owns its own copy of the chunk, and the
slot counter is atomic (it was being incremented and decremented from two
threads without synchronisation, so updates were being lost).

On top of that:

- audio chunks are half the stock size, so sound no longer lags the picture
  by ~200 ms, and the queue holds up to 16 chunks instead of 5, so a slow
  device can ride out stalls without dropping sound
- the audio chunk size is applied once, the first time the app runs — the
  settings screen still lets you override it
- defaults are chosen for weak hardware: **OpenGL** renderer (not the
  experimental Vulkan one), **1×** internal resolution, frame rate limited
- shipped for `arm64-v8a`, `armeabi-v7a`, `x86` and `x86_64`, with the
  native libraries aligned for 16 KB page devices

## Requirements

- Android 5.0+ (API 21), OpenGL ES 3.0 — any ARM, ARM64 or x86 device
- The game ROM (provided by you) — **that's all**

## Building the APK

```bash
cd emulator
./build.sh
# output: dist/marvel-ultimate-alliance-<version>.apk
```

`build.sh` clones [Play!](https://github.com/jpd002/Play-) at a pinned
commit, applies the overlay in `emulator/overlay/` (our UI, ROM verification,
import, audio fix) and builds it with Gradle.

Requirements:

- **JDK 21** (a full JDK — `javac` must exist, a JRE is not enough)
- **Android SDK** with `ndk;29.0.14206865`, `cmake;3.31.1`,
  `platforms;android-35` and `build-tools;35.0.0`
- Network on the first run (Gradle + dependencies)

### Signing (optional)

Without a keystore the build still works and produces an **unsigned** APK.
To sign it, point the script at your own keystore — secrets are read from
the environment and are **never** stored in this repository:

```bash
export PLAY_RELEASE_STORE_FILE=/path/to/your.keystore
export PLAY_RELEASE_STORE_PASSWORD=...
export PLAY_RELEASE_KEY_ALIAS=...
export PLAY_RELEASE_KEY_PASSWORD=...
./build.sh
```

### Local assets (not versioned)

`build.sh` looks for `cover.webp` in `../marvel ultimate aliance android/`
and turns it into the launcher icon. If it is missing, the app still builds
and keeps the default icon.

## Repository layout

```
marvel-ultimate-alliance-android/
├── README.md
├── .gitignore              # builds, keystore and ROMs are never committed
├── android-apk/            # v1 launcher (superseded by emulator/)
└── emulator/
    ├── build.sh            # clone Play! + apply overlay + Gradle build
    └── overlay/            # everything that makes this app ours
        ├── build.gradle            # application id, version, signing
        ├── res/values/donottranslate.xml  # app name and messages
        ├── native/Source/ui_android/
        │   └── SH_OpenSL.h/.cpp    # audio output: one buffer per queue slot
        └── java/com/virtualapplications/play/
            ├── MainActivity.java        # import ROM + boot straight into the game
            ├── VirtualMachineManager.java  # verification hook before boot
            ├── RomVerifier.java         # SHA-1 check against the original disc
            └── RomImporter.java         # pulls the image out of a .zip
```

## Credits

This project stands on the shoulders of others. Everything below is **not
ours** and is used under its own license.

### Emulator

- **[Play!](https://github.com/jpd002/Play-)** — PlayStation 2 emulator,
  by **Jean-Philip Desjardins** — *BSD 2-Clause*
- **[Play--Framework](https://github.com/jpd002/Play--Framework)**,
  **[Play--CodeGen](https://github.com/jpd002/Play--CodeGen)**,
  **[Nuanceur](https://github.com/jpd002/Nuanceur)**,
  **[AltKit](https://github.com/jpd002/AltKit)** — same author — *BSD 2-Clause*

### Native libraries shipped inside the APK

| Library | License |
|---|---|
| [libchdr](https://github.com/lukeibell/libchdr) — Romain Tisserand | BSD 2-Clause |
| [nlohmann/json](https://github.com/nlohmann/json) | MIT |
| [zstd](https://github.com/facebook/zstd) — Meta | BSD 3-Clause / GPL-2.0 |
| [xxHash](https://github.com/Cyan4973/xxHash) — Yann Collet | BSD 2-Clause / Unlicense |
| [bzip2](https://sourceware.org/bzip2/) — Julian Seward | BSD-like |
| [zlib](https://zlib.net) — Jean-loup Gailly & Mark Adler | zlib |

### Java libraries shipped inside the APK

| Library | License |
|---|---|
| [AndroidX](https://developer.android.com/jetpack/androidx) (appcompat, preference, documentfile) | Apache-2.0 |
| [Apache Commons Lang3](https://commons.apache.org/proper/commons-lang/) | Apache-2.0 |
| [Commons IO](https://commons.apache.org/proper/commons-io/) | Apache-2.0 |

### Build tooling

- [Gradle](https://gradle.org) & [Android Gradle Plugin](https://developer.android.com/build) — Apache-2.0
- [Android SDK / NDK](https://developer.android.com) — Android SDK License
- Build pipeline originally based on the **Abelha Skull** project (same author)

### This project

- **MoonSkulleu** — idea, ROM, cover art, testing and publishing
- Created with **[OpenCode](https://opencode.ai)** using the **MiMo** model
- ROM hash verified against the [Redump](https://redump.org) database
  (disc dump of *Marvel: Ultimate Alliance*, USA, SLUS-21374)

## Legal

This is a personal fan project for private use. *Marvel: Ultimate Alliance*
and all related trademarks belong to their respective owners. This repository
**does not distribute** the game, ROMs, or any other copyrighted material —
only the launcher code and our own modifications to the emulator.
