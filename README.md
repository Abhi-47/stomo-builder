# STOMO Builder

Android front-end that runs build_stomo.sh through Termux on a rooted device and
hands back the flashable STOMO OS ZIP.

## Build the APK with GitHub Actions
Push this repo. The workflow in .github/workflows/build.yml compiles app-debug.apk
and uploads it as the "stomo-builder-debug" artifact on every push.

## Before you build
- Put your real build_stomo.sh in app/src/main/assets/build_stomo.sh
- Paste all Kotlin files under app/src/main/java/com/stomo/builder/ (see FILEMAP.md)

## Run
Rooted device + Termux (F-Droid build) with:
    pkg install tsu python unzip tar erofs-utils android-tools -y
    echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings
