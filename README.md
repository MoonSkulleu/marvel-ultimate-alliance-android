# Marvel Ultimate Alliance — Android 🎮

A **complete APK** that runs *Marvel: Ultimate Alliance* (PS2) on Android.
The emulator is built **into the app**: install it, import your BIOS and ROM
and play. Nothing else to download.

> **Emulator:** the app now embeds **[PSX2](https://github.com/izzy2lost/PSX2)**,
> an Android port of **PCSX2** — much faster than the **Play!** core used by
> the first releases (v1.0.x). See *Emulator change* below.
>
> **⚠️ A PS2 BIOS file is required** with the PSX2 build (see
> [Requirements](#requirements)). It is **not included** — proprietary Sony
> code — and must come from a PlayStation 2 you own.

> **Fan project, no affiliation with Marvel, Sony, Activision or Raven Software.**
> **The game ROM is NOT included** (copyright + GitHub's 2 GB per-file limit).
> **The PS2 BIOS is NOT included** either.
> Only use dumps of hardware you own.

## How it works

1. Open the app → a **custom setup screen** opens by itself (first run)
2. Tap **Import** and pick your **PS2 BIOS** — `.bin` files **or a `.zip`
   containing them**
3. Tap **Import** and pick your ROM — a `.iso`, **or a `.zip` that contains it**
4. The app **verifies the SHA-1** against the original disc dump
5. Tap **Play** — the game **boots straight away**, there is no menu

From the second time on, opening the app **starts the game automatically**.
The **settings drawer stays available in-game** (the ⚙ button on the left
edge), exactly like the upstream PSX2 app.

### Original-ROM verification

Only **unmodified dumps of the original discs** are accepted — both the
USA and Europe releases (Redump):

| Region | Serial | Size (bytes) | SHA-1 |
|---|---|---|---|
| USA | SLUS-21374 | 2948825088 | `627f726a19c651f12217aec3fa8c6ebca7427a7f` |
| Europe (En,It) | SLES-54123 | 2939748352 | `718480e19328d7597a1adbfea349c5eb827594b5` |

MD5 (for cross-checking your dump): USA
`0fb65e2c3118026d76ab290cc05bc6a4`, Europe
`e7df46fb47b5dc8626306702957d1f3f`.

The hash is computed **before every boot** (the result is cached per file, so
it is only hashed once). Corrupt, trimmed, patched or wrong-revision images
are **rejected** with the expected and actual hash on screen.

A `.zip` is opened first and only the image inside it is extracted — the
archive itself is never kept. A plain `.iso` is used **directly from where it
is**, through the Storage Access Framework, so it is **not copied** and takes
no extra space.

### Emulator change: Play! → PSX2

The first releases (v1.0.x) embedded **[Play!](https://github.com/jpd002/Play-)**.
It got the game running, but on weak hardware it was slow — and its Android
audio path had a real bug: all five queue slots shared a single buffer, so
once the queue held more than one chunk the emulation thread overwrote audio
that was still playing, leaving the sound corrupted for the whole session.
v1.0.1 fixed that (one buffer per slot, an atomic slot counter, a 16-slot
queue and ~200 ms → ~100 ms of audio latency), but Play!'s performance
ceiling stayed low.

The project therefore switched to **PSX2** — a maintained Android port of
**[PCSX2](https://github.com/PCSX2/pcsx2)** with a real ARM64 recompiler,
**much faster on the same phone**.

**The trade-off:** unlike Play!, PCSX2 **cannot run without a BIOS** — no
open-source replacement exists, because the BIOS is proprietary Sony
software. Every player must import **their own** BIOS dump (a one-time step,
see [Requirements](#requirements)); the app never ships, uploads or shares
one.

## Requirements

- **A PS2 BIOS file** (provided by you) — **required by the PSX2 build**;
  see [Why a BIOS?](#why-a-bios)
- **The game ROM** (provided by you)
- Android 8.0+ (API 26) and a **64-bit** (ARM64) device — for the PSX2
  build; the older Play!-based v1.0.x ran on Android 5.0+ with any CPU

### Why a BIOS?

PCSX2 — and with it the PSX2 build of this app — boots every game through
the console's BIOS. That code is **proprietary Sony software**: it cannot be
redistributed here (or anywhere else legally) and **no open-source
replacement exists**. So:

- import a BIOS dump from a **PlayStation 2 you own** — a one-time step;
  the official process is documented by PCSX2
  [here](https://pcsx2.net/docs/setup/bios/)
- the file stays on your device — the app only reads it locally
- without it the emulator cannot start any game

The **Play!**-based releases (v1.0.x) emulated the BIOS internally and
needed no such file.

## Building the APK

### PSX2 build (v2.x — current)

```bash
cd emulator
./build-psx2.sh
# output: dist/marvel-ultimate-alliance-<version>.apk
```

`build-psx2.sh` clones [PSX2](https://github.com/izzy2lost/PSX2) at a pinned
commit, applies the overlay in `emulator/psx2-overlay/` (SHA-1 ROM gate,
`.zip` ROM and BIOS import, custom first-run screen, auto-boot, our name and
icon), generates the launcher icon from `cover.webp` and builds it with
Gradle.

Requirements:

- **JDK 21** (a full JDK — `javac` must exist, a JRE is not enough)
- **Android SDK** with `ndk;30.0.15729638` (r30-beta2), `cmake;3.22.1`,
  `build-tools;36.1.0` and `platforms;android-37`
- Network on the first run (Gradle + dependencies)

### Play! build (v1.x — legacy)

```bash
cd emulator
./build.sh
# output: dist/marvel-ultimate-alliance-<version>.apk
```

`build.sh` clones [Play!](https://github.com/jpd002/Play-) at a pinned
commit, applies the overlay in `emulator/overlay/` (our UI, ROM verification,
import, audio fix) and builds it with Gradle. It reproduces the released
**v1.0.x** APKs.

Requirements:

- **JDK 21** (a full JDK — `javac` must exist, a JRE is not enough)
- **Android SDK** with `ndk;29.0.14206865`, `cmake;3.31.1`,
  `platforms;android-35` and `build-tools;35.0.0`
- Network on the first run (Gradle + dependencies)

### Signing (optional)

Without a keystore the build still works and produces a **debug-signed** APK.
To sign it, point the scripts at your own keystore — secrets are read from
the environment and are **never** stored in this repository. Both
`build.sh` (v1.x) and `build-psx2.sh` (v2.x) use the same variable names:

```bash
export PLAY_RELEASE_STORE_FILE=/path/to/your.keystore
export PLAY_RELEASE_STORE_PASSWORD=...
export PLAY_RELEASE_KEY_ALIAS=...
export PLAY_RELEASE_KEY_PASSWORD=...
./build-psx2.sh   # or ./build.sh for the v1.x pipeline
```

### Local assets (not versioned)

Both scripts look for `cover.webp` in `../marvel ultimate aliance android/`
and turn it into the launcher icon. If it is missing, the app still builds
and keeps the default icon.

## Repository layout

```
marvel-ultimate-alliance-android/
├── README.md
├── LICENSE                 # GPL-3.0 (the PSX2-based build and our changes)
├── .gitignore              # builds, keystore and ROMs are never committed
├── android-apk/            # v1 launcher (superseded by emulator/)
└── emulator/
    ├── build-psx2.sh       # clone PSX2 + apply overlay + Gradle build (v2.x)
    ├── psx2-overlay/       # everything that makes the PSX2 build ours
    │   ├── app/build.gradle.kts          # application id, version 2.0.3
    │   ├── app/src/main/AndroidManifest.xml
    │   ├── app/src/main/res/values/strings.xml   # app name
    │   ├── app/src/main/res/values/themes.xml    # black launch window (native feel)
    │   ├── app/src/main/res/layout/
    │   │   ├── dialog_first_run.xml      # first-run screen: Import BIOS / Import ROM
    │   │   ├── dialog_rom_progress.xml   # hashing/extraction progress
    │   │   ├── dialog_quick_actions.xml  # in-game Quick Actions dialog (no Games)
    │   │   └── drawer_right_quick_actions.xml  # right drawer (Exit Game quits the app)
    │   └── app/src/main/java/com/izzy2lost/psx2/
    │       ├── MainActivity.java             # import, SHA-1 gate, auto-boot
    │       ├── RomVerifier.java              # SHA-1 check against the original discs
    │       ├── FirstRunDialogFragment.java   # the custom setup screen
    │       ├── SettingsDrawer.kt             # left settings drawer (no Games button)
    │       └── QuickActionsDialogFragment.java  # Quick Actions dialog
    ├── build.sh            # clone Play! + apply overlay + Gradle build (v1.x)
    └── overlay/            # everything that makes the v1 app ours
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

- **[PSX2](https://github.com/izzy2lost/PSX2)** — PlayStation 2 emulator for
  Android, the core used by this app — *GPL-3.0*
- **[PCSX2](https://github.com/PCSX2/pcsx2)** — the emulator PSX2 ports, by
  the **PCSX2 team** — *GPL-3.0*
- **[PCSX2_ARM64](https://github.com/pontos2024/PCSX2_ARM64)** — ARM64
  optimization work PSX2 builds on — *GPL-3.0*
- **[Play!](https://github.com/jpd002/Play-)** — PlayStation 2 emulator,
  by **Jean-Philip Desjardins** — the core used by releases v1.0.x — *BSD 2-Clause*
- **[Play--Framework](https://github.com/jpd002/Play--Framework)**,
  **[Play--CodeGen](https://github.com/jpd002/Play--CodeGen)**,
  **[Nuanceur](https://github.com/jpd002/Nuanceur)**,
  **[AltKit](https://github.com/jpd002/AltKit)** — same author — *BSD 2-Clause*

### Native libraries shipped inside the v1.0.x APK (Play!)

(The PSX2-based v2.x build ships the libraries bundled with PSX2/PCSX2 —
see the [PSX2 repository](https://github.com/izzy2lost/PSX2) and its
`3rdparty/` tree for the full list and their licenses.)

| Library | License |
|---|---|
| [libchdr](https://github.com/lukeibell/libchdr) — Romain Tisserand | BSD 2-Clause |
| [nlohmann/json](https://github.com/nlohmann/json) | MIT |
| [zstd](https://github.com/facebook/zstd) — Meta | BSD 3-Clause / GPL-2.0 |
| [xxHash](https://github.com/Cyan4973/xxHash) — Yann Collet | BSD 2-Clause / Unlicense |
| [bzip2](https://sourceware.org/bzip2/) — Julian Seward | BSD-like |
| [zlib](https://zlib.net) — Jean-loup Gailly & Mark Adler | zlib |

### Java libraries shipped inside the v1.0.x APK (Play!)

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
  (disc dumps of *Marvel: Ultimate Alliance*, USA SLUS-21374 and
  Europe SLES-54123)

## Version history

| Version | Status | Emulator | Notes |
|---|---|---|---|
| **v2.0.3** | released | **PSX2 (PCSX2)** | **feels like a native game**: every "PSX2" label is gone (About, exit dialogs, BIOS prompt); the upstream **games library, setup wizard and texture-pack/cover downloaders are removed**, so no emulator screen can ever appear; the **"Boot PS2 menu" switch is gone** (the app only boots the game); launch window is pure black, so start → game reads as one continuous screen |
| **v2.0.2** | released | **PSX2 (PCSX2)** | single-game port hardening: the **Games** button is gone from both in-game menus (settings drawer + Quick Actions) and **Exit Game now closes the whole app** |
| **v2.0.1** | released | **PSX2 (PCSX2)** | fixes `.zip` ROM import when the file picker hides the file name (Downloads/Drive-style URIs); a rejected file now always states the reason |
| **v2.0.0** | released | **PSX2 (PCSX2)** | much faster; **requires a BIOS**; custom first-run screen (Import BIOS / Import ROM); BIOS `.zip` support; keeps SHA-1 ROM verification (USA + Europe), `.zip` import and auto-boot |
| **v1.0.2** | released | Play! | European disc accepted (SLES-54123) |
| **v1.0.1** | released | Play! | fixed the corrupted audio, halved audio latency |
| **v1.0.0** | released | Play! | first release: embedded emulator, ROM verification, auto-boot |

## Legal

This is a personal fan project for private use. *Marvel: Ultimate Alliance*
and all related trademarks belong to their respective owners. This repository
**does not distribute** the game, ROMs, the PS2 BIOS, or any other
copyrighted material — only the launcher code and our own modifications to
the emulator.

The PSX2-based build and our changes to it are distributed under the
**GNU General Public License v3** — see [LICENSE](LICENSE).
