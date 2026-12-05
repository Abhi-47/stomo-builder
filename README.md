# STOMO OS Builder

**Creator / Developer:** Ak-47 (Abhi-47)

Android front-end that builds flashable STOMO OS ROM ZIPs directly on a rooted device using an integrated offline Termux runtime (`bash`, `python3`, `unzip`, `zip` bundled inside the APK — no external Termux app required).

## Features
- **Single-page Material 3 UI** with automatic + manual Light / Dark / System theme toggle
- **Built-in offline Termux root shell** with live ANSI color output, interactive command bar, and fullscreen terminal mode
- **Simple 3-step file selection** (STOMO Base ZIP, STOMO Devices ZIP, Stock Firmware folder or files) with zero auto-picking
- **Full `build_stomo.sh` integration** (Android 15/16/17 target, locale, 10 feature toggles, advanced flags, XML converter, flash script generator, and output ZIP manager)

## Screenshots

| Dark Mode | Light Mode |
|---|---|
| ![Dark Mode](screenshots/dark_mode.jpg) | ![Light Mode](screenshots/light_mode.jpg) |

## Build APKs with GitHub Actions
Push to `main` or `master`. The workflow in `.github/workflows/build.yml` bundles the offline Termux `aarch64` runtime (`termux_aarch64.tgz`), compiles both `app-release.apk` and `app-debug.apk`, and uploads them as `stomo-builder-release` and `stomo-builder-debug` artifacts.

## Requirements on Device
- Rooted ARM64 Android device (KernelSU / Magisk `su`)
- Grant **All files access** when prompted on first launch
