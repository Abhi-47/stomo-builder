# STOMO OS Builder

**Creator / Developer:** Ak-47 (Abhi-47)

Android front-end that builds flashable STOMO OS ROM ZIPs directly on a rooted device using an integrated offline Termux runtime (`bash`, `python3`, `unzip`, `zip` bundled inside the APK — no external Termux app required).

## Features
- **Integrated Offline Termux Runtime:** Bundles `bash`, `python3`, `unzip`, and `zip` inside the APK for ARM64 devices — runs locally via root (`su`) with zero external Termux app or internet setup required.
- **Built-in Terminal + Fullscreen Mode:** Live ANSI-colored build logs, interactive shell input (`$ ...`), quick diagnostic commands, and a one-tap fullscreen terminal dialog.
- **Dynamic Flags & Features Checklist:** Automatically parses `build_stomo.sh` (`--list-flags`, `show_help()`, `case`, `feat_name()`) and inspects selected `STOMO_BASE` / `STOMO_DEVICES` ZIPs so newly added script flags or Base/Device features appear automatically.
- **Simple 3-Step File Selection:** Explicit selection for `STOMO Base ZIP`, `STOMO Devices ZIP`, and `Stock Firmware` (folder or `.zip`/`.img` files) with zero auto-picking of unrelated folders and instant symlink staging.
- **Adaptive Light / Dark UI:** Single-page Material 3 interface following device Light/Dark mode with a manual `System Auto → Dark → Light` header toggle.
- **ROM Output & Flash Utilities:** View built `STOMO_OS_*.zip` outputs, save to `/sdcard/Download`, share, delete, convert Motorola XMLs, generate `#FLASH_STOMO_EN.bat`, or repack output folders.

## Build APKs with GitHub Actions
Push to `main` or `master`. The workflow in `.github/workflows/build.yml` bundles `termux_aarch64.tgz`, runs unit tests, builds both `app-release.apk` and `app-debug.apk`, and uploads them as workflow artifacts.

## Device Requirements
- Rooted ARM64 Android device (KernelSU / Magisk `su`)
- Grant **All files access** when prompted on first launch
