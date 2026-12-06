<div align="center">

# ⚡ STOMO OS Builder

**On-device Android ROM builder for STOMO OS — powered by an integrated offline Termux runtime.**

*Created by **Ak-47 (Abhi-47)***

[![Latest Release](https://img.shields.io/github/v/release/Abhi-47/stomo-builder?style=for-the-badge&color=0284C7)](https://github.com/Abhi-47/stomo-builder/releases/latest)
[![Build Status](https://img.shields.io/github/actions/workflow/status/Abhi-47/stomo-builder/build.yml?branch=main&style=for-the-badge)](https://github.com/Abhi-47/stomo-builder/actions)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(ARM64)-34D399?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Abhi-47/stomo-builder/releases/latest)
[![Root](https://img.shields.io/badge/Root-KernelSU%20%2F%20Magisk-F59E0B?style=for-the-badge)](#requirements)

[Download APK (Releases)](https://github.com/Abhi-47/stomo-builder/releases/latest) · [Report Issue](https://github.com/Abhi-47/stomo-builder/issues)

</div>

---

## ✨ Features

- **Integrated Offline Termux Runtime** — Bundles `bash`, `python3`, `unzip`, and `zip` (`aarch64`) directly inside the APK. Works out of the box without installing the external Termux app or downloading packages.
- **Built-in Terminal + Fullscreen Mode** — Live ANSI-colored build stream, interactive root shell (`$ ...`), quick diagnostic commands, log sharing, and a one-tap fullscreen terminal view.
- **Dynamic Flags & Features Checklist** — Automatically parses `build_stomo.sh` (`--list-flags`, `show_help()`, `case`, `feat_name()`) and inspects selected `STOMO_BASE` / `STOMO_DEVICES` ZIPs so any new flags or `[11+]` Base/Device features appear automatically.
- **Simple 3-Step Input Picker** — Explicitly select **STOMO Base ZIP**, **STOMO Devices ZIP**, and **Stock Firmware** (folder or `.zip`/`.img` files) with instant symlink staging and zero unwanted auto-picking.
- **Adaptive Light / Dark UI** — Clean single-page Material 3 interface following system Light/Dark mode with a manual `System Auto → Dark → Light` header toggle.
- **ROM Output & Flash Tools** — Manage built `STOMO_OS_*.zip` outputs (save to `/sdcard/Download`, share, delete), convert Motorola XMLs (`--convert-xml`), generate `#FLASH_STOMO_EN.bat` (`--gen-flash-bat`), or repack folders (`--zip-only`).

---

## 🚀 Quick Start

1. Install the latest **`STOMO-Builder-*-release.apk`** from [Releases](https://github.com/Abhi-47/stomo-builder/releases/latest).
2. Grant **Root (`su`)** (KernelSU / Magisk) and **All files access** when prompted — the built-in Termux runtime unpacks automatically.
3. Select your 3 inputs under **ROM Files**:
   - `1. STOMO Base ZIP`
   - `2. STOMO Devices ZIP`
   - `3. Stock Firmware` *(Folder or Files)*
4. Pick your Android target (`15` / `16` / `17`), toggle any flags/features, and tap **BUILD STOMO OS ROM**.

---

## 📋 Requirements

- **Rooted ARM64 Android device** (Android 8.0+, KernelSU or Magisk)
- **Storage space:** ~30 GB+ free on `/data` recommended for unpacking/repacking partitions
- **External Termux app:** *Not required* (optional external-Termux fallback remains available under *Target & Build Flags*)

---

## 🗂️ Project Structure

```text
app/src/main/
├── assets/
│   └── build_stomo.sh              # Unified STOMO OS builder script (--list-flags, XML/ZIP tools)
└── java/com/stomo/builder/
    ├── MainActivity.kt             # Edge-to-edge host, SAF file/folder pickers, theme state
    ├── core/
    │   ├── TermuxBootstrap.kt      # Offline bundled runtime installer (bash, python3, unzip, zip)
    │   ├── IntegratedTermux.kt     # Persistent in-app Termux root shell
    │   ├── BuildEngine.kt          # Direct root build execution, progress tracking & output move
    │   ├── ScriptInspector.kt      # Dynamic parser for build_stomo.sh & Base/Devices ZIP extras
    │   ├── ArgBuilder.kt           # Symlink workspace staging & CLI flag builder
    │   ├── AttachmentManager.kt    # Direct storage path resolution & SAF copy fallback
    │   ├── EnvironmentProbe.kt     # Root, storage, and runtime health probe
    │   ├── OutputManager.kt        # Async Download copy, FileProvider share, and cleanup
    │   └── AnsiParser.kt           # ANSI escape code renderer for the terminal view
    ├── service/
    │   └── BuildService.kt         # Foreground service + WakeLock for long builds
    └── ui/
        ├── BuildScreen.kt          # Single-page UI + fullscreen terminal dialog
        ├── MainViewModel.kt        # App state, SAF handling, dynamic capability refresh
        └── theme/Theme.kt          # Light & Dark Material 3 color schemes
```

---

## 🛠️ Build from Source (GitHub Actions)

The workflow in [`.github/workflows/build.yml`](.github/workflows/build.yml) automatically:
1. Bundles the offline ARM64 Termux runtime (`termux_aarch64.tgz` with `bash`, `python3`, `unzip`, `zip`)
2. Runs unit tests (`./gradlew testDebugUnitTest`)
3. Compiles both `app-release.apk` and `app-debug.apk`
