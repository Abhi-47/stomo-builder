#!/data/data/com.termux/files/usr/bin/bash
# Auto-switch to Termux bash if invoked accidentally via sh/mksh
if [ -z "${BASH_VERSION:-}" ] && [ -x /data/data/com.termux/files/usr/bin/bash ]; then
    exec /data/data/com.termux/files/usr/bin/bash "$0" "$@"
fi
# ==============================================================================
# STOMO OS UNIFIED AUTOMATED BUILDER - DYNAMIC MULTI-DEVICE EDITION
# Developer / Builder: Ak-47(Abhi-47)
# Single all-in-one script (Termux Root):
#   1. Auto-detects newest STOMO_BASE, STOMO_DEVICES, and Windows platform-tools
#   2. Dynamically detects device codename from stock folder name (e.g. eqe/,
#      ctwo/, fogos/) or flashfile.xml and pairs with matching STOMO_DEVICES
#   3. Interactive + CLI Stomo Feature Selector (PixelBoard, Wallpapers, Icons,
#      Fonts/Shapes, Pixel Packs, Patches, Debloat, Optimizations)
#   4. Syncs fs_config + SELinux file_contexts, OverlayConfig & OAT caches
#   5. Packages Store-mode ZIP64 with boot/init_boot/vendor_dlkm + #FLASH_STOMO_EN.bat
#
# Usage:
#   bash build_stomo.sh                     # Interactive dynamic build + zip
#   bash build_stomo.sh -y -a 16            # Non-interactive build + zip (Android 16)
#   bash build_stomo.sh -d ctwo -y -a 16    # Build specifically for codename folder
#   bash build_stomo.sh --convert-xml [dir] # Convert Motorola XMLs to .bat/.sh
#   bash build_stomo.sh --zip-only [dir]    # Build flashable ZIP from output dir
#   bash build_stomo.sh --help              # Show help
# ==============================================================================

set -u
set -o pipefail

# Capture original args before option parsing shifts $@ (needed for su re-exec)
ORIG_ARGV=("$@")

# --- Styling & Progress Helpers (Vibrant High-Contrast Termux Portrait Theme) ---
SCRIPT_DEV="Ak-47(Abhi-47)"
if [ -t 1 ] || [ "${FORCE_COLOR:-0}" = "1" ]; then
    C_RST='\033[0m'
    C_BOLD='\033[1m'
    C_CYAN='\033[1;96m'
    C_BLUE='\033[1;94m'
    C_MAG='\033[1;95m'
    C_GREEN='\033[1;92m'
    C_YELLOW='\033[1;93m'
    C_RED='\033[1;91m'
    C_WHITE='\033[1;97m'
    C_DIM='\033[0;37m'
    C_TEAL='\033[0;96m'
else
    C_RST='' C_BOLD='' C_CYAN='' C_BLUE='' C_MAG='' C_GREEN='' C_YELLOW='' C_RED='' C_WHITE='' C_DIM='' C_TEAL=''
fi

BUILD_START_TS=$(date +%s 2>/dev/null || echo 0)
TOTAL_STEPS=11

elapsed_str() {
    local now diff m s
    now=$(date +%s 2>/dev/null || echo "$BUILD_START_TS")
    diff=$((now - BUILD_START_TS))
    [ "$diff" -lt 0 ] && diff=0
    m=$((diff / 60))
    s=$((diff % 60))
    printf "%02d:%02d" "$m" "$s"
}

step_banner() {
    local step="$1" title="$2" pct width=16 filled empty bar_f="" bar_e="" i el
    pct=$((step * 100 / TOTAL_STEPS))
    [ "$pct" -lt 0 ] && pct=0
    [ "$pct" -gt 100 ] && pct=100
    filled=$((pct * width / 100))
    empty=$((width - filled))
    i=0; while [ "$i" -lt "$filled" ]; do bar_f="${bar_f}█"; i=$((i + 1)); done
    i=0; while [ "$i" -lt "$empty" ]; do bar_e="${bar_e}░"; i=$((i + 1)); done
    el=$(elapsed_str)
    echo ""
    printf "${C_BLUE}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${C_RST}\n"
    printf "${C_CYAN}[${C_GREEN}%s${C_DIM}%s${C_CYAN}]${C_RST} ${C_YELLOW}%3d%%${C_RST}  ${C_MAG}STEP %d/%d${C_RST}  ${C_TEAL}⏱ %s${C_RST}\n" "$bar_f" "$bar_e" "$pct" "$step" "$TOTAL_STEPS" "$el"
    printf "  ${C_YELLOW}▶${C_RST} ${C_WHITE}%s${C_RST}\n" "$title"
}

info()  { printf "  ${C_CYAN}›${C_RST} ${C_DIM}%s${C_RST}\n" "$*"; }
ok()    { printf "  ${C_GREEN}✓${C_RST} ${C_WHITE}%s${C_RST}\n" "$*"; }
warn()  { printf "  ${C_YELLOW}! %s${C_RST}\n" "$*"; }
err()   { printf "  ${C_RED}✗ [ERROR] %s${C_RST}\n" "$*" >&2; }
die()   { err "$*"; exit 1; }

DISCOVERY_FILE=""
BASE_SCAN_FILE=""
trap 'rm -f "${DISCOVERY_FILE:-}" "${BASE_SCAN_FILE:-}"' EXIT

# --- CLI Argument Parsing & Stomo Feature Defaults ---
MODE="build"
ARG_DIR=""
CLI_OUT_DIR=""
NON_INTERACTIVE=0
CLI_ANDROID=""
CLI_DEVICE=""
CLI_LOCALE="en-US"
DEBLOAT_GBOARD=1
SKIP_ZIP=0
SKIP_XML=0
UNCOMPRESSED_EROFS=0
DEBUG_ADB=0
COMPRESS_TYPE="zip"
COMPRESS_LEVEL="6"
LAST_ARCHIVE_NAME=""
CLI_DISABLE_LIST=""
CLI_ENABLE_LIST=""

# Feature toggles (1=ON by default, 0=OFF)
FEAT_PATCHES=1       # Core System Patches (services/framework)
FEAT_DEBLOAT=1       # Remove Motorola/Carrier Bloatware
FEAT_OPTS=1          # Blur, Gestures & Performance Tweaks
FEAT_SYS_OVERLAYS=1  # Stomo System Icons & UI Look
FEAT_FONTS_SHAPES=1  # Custom Fonts & Icon Shapes
FEAT_PIXEL_PACKS=1   # Pixel Colors & Material Themes
FEAT_PIXEL_BOARD=1   # Pixel Board App
FEAT_APPS=1          # Stomo Apps & Dialer
FEAT_WALLPAPERS=1    # Stomo Wallpapers & Home Layout
FEAT_SKIP_SETUP=1    # Skip First-Boot Setup Wizard (Direct to Home)

need_val() {
    [ "$2" -ge 2 ] || die "Option $1 requires a value (use --help)"
}

show_help() {
    cat << 'EOF'
STOMO OS Unified Builder - Dynamic Multi-Device Edition
Developer / Builder: Ak-47(Abhi-47)

Usage:
  bash build_stomo.sh [OPTIONS]

Modes:
  (default)                 Dynamic build + feature selector + dated flashable .zip
  --convert-xml [DIR]       Convert flashfile.xml / servicefile.xml in DIR
  --gen-flash-bat [DIR]     Generate fixed #FLASH_STOMO_EN.bat in DIR
  --zip-only [DIR]          Build dated flashable .zip from existing output DIR
  --list-flags              Print machine-readable flags & features and exit
  -h, --help                Show this help message

Target & Build Options:
  -y, --non-interactive     Skip prompts (auto-detect device, Android 16, all features ON)
  -a, --android <15|16|17>  Target Android version (default: 16)
  -d, --device <codename>   Override auto-detected device codename / folder (e.g. eqe, ctwo)
  -l, --locale <tag>        Default UI locale (default: en-US; use 'pt-BR' for Stomo default)
  --keep-gboard             Keep stock Gboard keyboard during bloat removal
  --remove-gboard           Also remove Gboard during bloat removal (default, alias: --debloat-gboard)
  --input <DIR>             Override input directory (auto-detected by default)
  --output <DIR>            Override parent directory for STOMO_OUTPUT_* folder
  --compress-type <type>    Archive format: zip (default), zip-store, zip-lzma, 7z, tar.zst, tar.xz, tar.gz
  --compress-level <0-9>    Compression level: 0 (store), 1 (fast), 6 (balanced), 9 (max)
  --skip-zip                Do not create the final flashable archive
  --skip-xml                Do not run XML -> fastboot script converter
  --uncompressed-erofs      Repack EROFS uncompressed (larger, matches stock/DNA fallback)
  --debug-adb               Enable unauthenticated ADB (ro.adb.secure=0) for boot logcat

Feature Flags (ALL ON by default):
  --all-features            Enable all 10 Stomo features (default)
  --no-system-patches       Skip core services/framework patches (--no-patches)
  --no-bloat-removal        Keep Motorola/carrier apps (--no-debloat)
  --no-performance-tweaks   Skip blur/gestures/performance optimizations (--no-opts)
  --no-system-icons         Skip Stomo system icons & UI overlays (--no-sys-overlays)
  --no-fonts-shapes         Skip custom fonts & icon shapes
  --no-pixel-themes         Skip Pixel colors & Material themes (--no-pixel-packs)
  --no-pixel-board          Exclude Pixel Board app (--no-pixelboard)
  --no-stomo-apps           Skip Stomo Dialer/Personalize/Spoof apps (--no-apps)
  --no-wallpapers           Keep stock wallpapers & launcher layout (--with-wallpapers turns ON)
  --no-skip-setup           Show Setup Wizard on first boot (--skip-setup skips it)
  --disable <num|key>       Disable any built-in or auto-discovered new Base feature flag
  --enable <num|key>        Enable any built-in or auto-discovered new Base feature flag
EOF
}

while [ $# -gt 0 ]; do
    case "$1" in
        --convert-xml)
            MODE="convert_xml"
            if [ $# -gt 1 ] && [ "${2#-}" = "$2" ]; then ARG_DIR="$2"; shift; fi
            ;;
        --gen-flash-bat)
            MODE="gen_flash_bat"
            if [ $# -gt 1 ] && [ "${2#-}" = "$2" ]; then ARG_DIR="$2"; shift; fi
            ;;
        --zip-only)
            MODE="zip_only"
            if [ $# -gt 1 ] && [ "${2#-}" = "$2" ]; then ARG_DIR="$2"; shift; fi
            ;;
        -y|--non-interactive) NON_INTERACTIVE=1 ;;
        -a|--android)         need_val "$1" "$#"; CLI_ANDROID="$2"; shift ;;
        -d|--device)          need_val "$1" "$#"; CLI_DEVICE="$2"; shift ;;
        -l|--locale)          need_val "$1" "$#"; CLI_LOCALE="$2"; shift ;;
        --keep-gboard)        DEBLOAT_GBOARD=0 ;;
        --remove-gboard|--debloat-gboard) DEBLOAT_GBOARD=1 ;;
        --all-features)       FEAT_PATCHES=1; FEAT_DEBLOAT=1; FEAT_OPTS=1; FEAT_SYS_OVERLAYS=1; FEAT_FONTS_SHAPES=1; FEAT_PIXEL_PACKS=1; FEAT_PIXEL_BOARD=1; FEAT_APPS=1; FEAT_WALLPAPERS=1; FEAT_SKIP_SETUP=1 ;;
        --no-system-patches|--no-patches)       FEAT_PATCHES=0 ;;
        --no-bloat-removal|--no-debloat)        FEAT_DEBLOAT=0 ;;
        --no-performance-tweaks|--no-opts)      FEAT_OPTS=0 ;;
        --no-system-icons|--no-sys-overlays)    FEAT_SYS_OVERLAYS=0 ;;
        --no-fonts-shapes)                      FEAT_FONTS_SHAPES=0 ;;
        --no-pixel-themes|--no-pixel-packs)     FEAT_PIXEL_PACKS=0 ;;
        --no-pixel-board|--no-pixelboard)       FEAT_PIXEL_BOARD=0 ;;
        --with-pixel-board|--with-pixelboard)   FEAT_PIXEL_BOARD=1 ;;
        --no-stomo-apps|--no-apps)              FEAT_APPS=0 ;;
        --with-wallpapers)                      FEAT_WALLPAPERS=1 ;;
        --no-wallpapers)                        FEAT_WALLPAPERS=0 ;;
        --skip-setup)                           FEAT_SKIP_SETUP=1 ;;
        --no-skip-setup)                        FEAT_SKIP_SETUP=0 ;;
        --disable)            need_val "$1" "$#"; CLI_DISABLE_LIST="$CLI_DISABLE_LIST $2"; shift ;;
        --enable)             need_val "$1" "$#"; CLI_ENABLE_LIST="$CLI_ENABLE_LIST $2"; shift ;;
        --input)              need_val "$1" "$#"; ARG_DIR="$2"; shift ;;
        --output)             need_val "$1" "$#"; CLI_OUT_DIR="$2"; shift ;;
        --compress-type)      need_val "$1" "$#"; COMPRESS_TYPE="$2"; shift ;;
        --compress-level)     need_val "$1" "$#"; COMPRESS_LEVEL="$2"; shift ;;
        --skip-zip)           SKIP_ZIP=1 ;;
        --skip-xml)           SKIP_XML=1 ;;
        --uncompressed-erofs) UNCOMPRESSED_EROFS=1 ;;
        --debug-adb)          DEBUG_ADB=1 ;;
        --list-flags)
            printf 'FLAG|--keep-gboard|Keep stock Gboard keyboard during bloat removal\n'
            printf 'FLAG|--uncompressed-erofs|Repack EROFS uncompressed\n'
            printf 'FLAG|--debug-adb|Enable unauthenticated ADB (ro.adb.secure=0)\n'
            printf 'FLAG|--skip-xml|Skip Motorola XML to fastboot converter\n'
            printf 'FLAG|--skip-zip|Skip final flashable ZIP (folder only)\n'
            printf 'FEATURE|1|patches|--no-system-patches|Core System Patches|00-patch_stomo_unificado.sh\n'
            printf 'FEATURE|2|debloat|--no-bloat-removal|Remove Bloatware|01-debloater.sh\n'
            printf 'FEATURE|3|opts|--no-performance-tweaks|Blur, Gestures & Performance|02-optimizations.sh\n'
            printf 'FEATURE|4|sys_icons|--no-system-icons|Stomo System Icons & UI|SystemUI/Settings/Files overlays\n'
            printf 'FEATURE|5|fonts|--no-fonts-shapes|Custom Fonts & Icon Shapes|StomoFont* and StomoIconShape*\n'
            printf 'FEATURE|6|pixel_themes|--no-pixel-themes|Pixel Colors & Themes|ColorsPack, DarkPack, ExpressivePack, MaterialPack\n'
            printf 'FEATURE|7|pixel_board|--no-pixel-board|Pixel Board App|product/app/PixelBoard\n'
            printf 'FEATURE|8|stomo_apps|--no-stomo-apps|Stomo Apps & Dialer|Dialer, Personalize, AppsSpoof, TimeWeather\n'
            printf 'FEATURE|9|wallpapers|--no-wallpapers|Stomo Wallpapers & Layout|03-fix_wallpapers.sh\n'
            printf 'FEATURE|10|skip_setup|--no-skip-setup|Skip First-Boot Setup|ro.setupwizard.mode=DISABLED\n'
            exit 0
            ;;
        -h|--help)            show_help; exit 0 ;;
        *)                    die "Unknown option: $1 (use --help)" ;;
    esac
    shift
done

# ==============================================================================
# INTEGRATED MODULE 1: Motorola XML -> Fastboot Scripts (from conversor_EN.sh)
# ==============================================================================
process_motorola_xml() {
    local xml="$1"
    local out_dir="$2"
    local base_name out_sh out_bat

    [ -f "$xml" ] || return 1
    base_name=$(basename "$xml" .xml)
    out_sh="$out_dir/#${base_name}.sh"
    out_bat="$out_dir/#${base_name}.bat"

    info "Converting $(basename "$xml") -> #${base_name}.sh & #${base_name}.bat..."
    mkdir -p "$out_dir"

    if command -v python3 >/dev/null 2>&1; then
        python3 - "$xml" "$out_sh" "$out_bat" << 'PYEOF'
import sys, xml.etree.ElementTree as ET

xml_path, out_sh, out_bat = sys.argv[1], sys.argv[2], sys.argv[3]
xml_name = xml_path.rsplit("/", 1)[-1]
sh_lines = ["#!/bin/bash", f'echo "Starting flash of {xml_name}..."']
bat_lines = ["@echo off", f"echo Starting flash of {xml_name}..."]

tree = ET.parse(xml_path)
for step in tree.getroot().findall(".//step"):
    op = step.attrib.get("operation", "")
    part = step.attrib.get("partition", "")
    fn = step.attrib.get("filename", "")
    var = step.attrib.get("var", "")
    if op == "flash":
        sh_lines.append(f"./fastboot flash {part} {fn}")
        bat_lines.append(f"fastboot flash {part} {fn}")
    elif op == "erase":
        sh_lines.append(f"./fastboot erase {part}")
        bat_lines.append(f"fastboot erase {part}")
    elif op == "oem":
        sh_lines.append(f"./fastboot oem {var}")
        bat_lines.append(f"fastboot oem {var}")
    elif op == "getvar":
        sh_lines.append(f"./fastboot getvar {var}")
        bat_lines.append(f"fastboot getvar {var}")

with open(out_sh, "w", newline="\n", encoding="utf-8") as f:
    f.write("\n".join(sh_lines) + "\n")
with open(out_bat, "w", newline="\r\n", encoding="utf-8") as f:
    f.write("\n".join(bat_lines) + "\n")
PYEOF
    else
        if grep -q '<step[^>]*$' "$xml" 2>/dev/null; then
            die "Multi-line <step> tags in $(basename "$xml") require python3."
        fi
        printf '#!/bin/bash\necho "Starting flash of %s..."\n' "$(basename "$xml")" > "$out_sh"
        printf '@echo off\r\necho Starting flash of %s...\r\n' "$(basename "$xml")" > "$out_bat"
        grep '<step' "$xml" | while IFS= read -r line; do
            op=$(printf '%s' "$line" | sed -n 's/.*operation="\([^"]*\)".*/\1/p')
            part=$(printf '%s' "$line" | sed -n 's/.*partition="\([^"]*\)".*/\1/p')
            arq=$(printf '%s' "$line" | sed -n 's/.*filename="\([^"]*\)".*/\1/p')
            var=$(printf '%s' "$line" | sed -n 's/.*var="\([^"]*\)".*/\1/p')
            case "$op" in
                flash)  cmd_sh="./fastboot flash $part $arq"; cmd_bat="fastboot flash $part $arq" ;;
                erase)  cmd_sh="./fastboot erase $part";      cmd_bat="fastboot erase $part" ;;
                oem)    cmd_sh="./fastboot oem $var";         cmd_bat="fastboot oem $var" ;;
                getvar) cmd_sh="./fastboot getvar $var";      cmd_bat="fastboot getvar $var" ;;
                *)      cmd_sh=""; cmd_bat="" ;;
            esac
            if [ -n "$cmd_sh" ]; then
                printf '%s\n' "$cmd_sh" >> "$out_sh"
                printf '%s\r\n' "$cmd_bat" >> "$out_bat"
            fi
        done
    fi
    chmod 755 "$out_sh" 2>/dev/null || true
    ok "Created $(basename "$out_sh") and $(basename "$out_bat")"
}

convert_xml_in_dir() {
    local src_dir="$1" out_dir="${2:-$1}" found=0
    for xf in flashfile.xml servicefile.xml; do
        if [ -f "$src_dir/$xf" ]; then
            process_motorola_xml "$src_dir/$xf" "$out_dir"
            found=1
        fi
    done
    [ "$found" -eq 0 ] && warn "No flashfile.xml or servicefile.xml found in $src_dir"
}

# ==============================================================================
# INTEGRATED MODULE 2: #FLASH_STOMO_EN.bat Generator (with Kernel/All Stock Support)
# ==============================================================================
generate_flash_bat() {
    local out_dir="$1"
    local dev_label="${2:-MOTOROLA DEVICE}"
    local android_label="${3:-Android 15/16/17}"
    local out_bat="$out_dir/#FLASH_STOMO_EN.bat"
    local tmp_bat="$out_dir/.flash_stomo_tmp.bat"

    mkdir -p "$out_dir"
    cat > "$tmp_bat" << EOF
@echo off
setlocal enabledelayedexpansion
title Stomo OS Full Flash - $dev_label ($android_label)
cd /d "%~dp0"

echo ========================================================
echo STOMO OS - $dev_label ($android_label)
echo Developer / Builder: Ak-47(Abhi-47)
echo ========================================================

rem ========================================================
rem 0. INITIAL CHECKS & DETECT AVAILABLE IMAGES
rem ========================================================
set "PHYS_REQUIRED=vbmeta"
set "PHYS_BOOT_OPT=boot init_boot vendor_boot dtbo recovery vbmeta_system vbmeta_vendor"
set "LOGICAL_REQUIRED=product system system_ext vendor"
set "LOGICAL_OPTIONAL=vendor_dlkm system_dlkm odm odm_dlkm"

if exist "%~dp0fastboot.exe" set "PATH=%~dp0;%PATH%"
where fastboot >nul 2>&1
if errorlevel 1 (
    echo [ERROR] fastboot was not found in PATH or in this folder.
    goto :fail
)

set "MISSING="
for %%p in (%PHYS_REQUIRED% %LOGICAL_REQUIRED%) do (
    if not exist "%%p.img" (
        echo [ERROR] File not found: %%p.img
        set "MISSING=1"
    )
)
if defined MISSING goto :fail

set "HAS_KERNEL="
for %%p in (boot init_boot vendor_boot dtbo) do (
    if exist "%%p.img" set "HAS_KERNEL=1"
)
if defined HAS_KERNEL (
    echo [OK] Boot/kernel images detected - boot, init_boot, etc. will be flashed.
) else (
    echo [INFO] No boot/init_boot images in folder; stock kernel will be reused.
)

set "HAS_FW_EXTRA="
for %%f in (radio.img BTFM.bin NON-HLOS.bin dspso.bin fsg.mbn logo.bin) do (
    if exist "%%f" set "HAS_FW_EXTRA=1"
)

set "DEV_COUNT=0"
for /f "delims=" %%i in ('fastboot devices 2^>nul') do set /a DEV_COUNT+=1
if %DEV_COUNT% EQU 0 (
    echo [ERROR] No device detected. Put it in bootloader mode and check the cable and drivers.
    goto :fail
)
if %DEV_COUNT% GTR 1 (
    echo [ERROR] More than one device connected. Leave only one.
    goto :fail
)

rem Check whether the bootloader is unlocked
set "UNLOCKED="
fastboot getvar unlocked 2>&1 | findstr /i /r /c:"unlocked: *yes" >nul
if not errorlevel 1 set "UNLOCKED=1"
fastboot getvar securestate 2>&1 | findstr /i /c:"unlocked" >nul
if not errorlevel 1 set "UNLOCKED=1"
if not defined UNLOCKED (
    echo.
    echo [WARNING] Could not confirm that the bootloader is unlocked.
    echo With a locked bootloader, the flash will fail right at vbmeta.
    choice /c YN /n /m "Continue anyway? Y/N: "
    if errorlevel 2 goto :fail
)

echo.
echo ========================================================
echo 1. USERDATA FORMAT & FIRMWARE OPTIONS
echo ========================================================
echo [1] Format data - clean install, wipe data
echo [2] Keep data - dirty flash, ONLY if already on this ROM
choice /c 12 /n /m "Choose 1 or 2: "
if errorlevel 2 (set "WIPE_CHOICE=2") else (set "WIPE_CHOICE=1")

set "FLASH_FW_EXTRA=N"
if defined HAS_FW_EXTRA (
    echo.
    echo Stock modem/firmware images detected - radio, BTFM, dspso, logo, etc.
    choice /c YN /n /m "Flash stock modem/radio/logo images too? Y/N: "
    if errorlevel 2 (set "FLASH_FW_EXTRA=N") else (set "FLASH_FW_EXTRA=Y")
)

if "%WIPE_CHOICE%"=="1" (
    echo WARNING: all data on the device will be ERASED.
) else (
    echo WARNING: coming from stock or another ROM, keeping data will cause bootloop.
)
choice /c YN /n /m "Start flashing now? Y/N: "
if errorlevel 2 (
    echo Cancelled by the user.
    goto :fail
)

echo.
echo ========================================================
echo 2. FLASHING PHYSICAL PARTITIONS - BOOTLOADER MODE
echo ========================================================
if "%FLASH_FW_EXTRA%"=="Y" (
    if exist "radio.img" (
        fastboot flash radio radio.img
        if errorlevel 1 goto :fail_flash
    )
    if exist "BTFM.bin" (
        fastboot flash bluetooth BTFM.bin
        if errorlevel 1 goto :fail_flash
    )
    if exist "NON-HLOS.bin" (
        fastboot flash modem NON-HLOS.bin
        if errorlevel 1 goto :fail_flash
    )
    if exist "dspso.bin" (
        fastboot flash dsp dspso.bin
        if errorlevel 1 goto :fail_flash
    )
    if exist "fsg.mbn" (
        fastboot flash fsg fsg.mbn
        if errorlevel 1 goto :fail_flash
    )
    if exist "logo.bin" (
        fastboot flash logo logo.bin
        if errorlevel 1 goto :fail_flash
    )
)

for %%p in (%PHYS_REQUIRED%) do (
    fastboot flash %%p %%p.img
    if errorlevel 1 goto :fail_flash
)
for %%p in (%PHYS_BOOT_OPT%) do (
    if exist "%%p.img" (
        fastboot flash %%p %%p.img
        if errorlevel 1 goto :fail_flash
    )
)

echo.
echo ========================================================
echo 3. REBOOTING INTO FASTBOOTD MODE
echo ========================================================
fastboot reboot fastboot
if errorlevel 1 goto :fail_flash

echo Waiting for fastbootd, up to 90 seconds...
set "TRIES=0"
:wait_fastbootd
timeout /t 3 /nobreak >nul
set /a TRIES+=1
if %TRIES% GTR 30 (
    echo [ERROR] fastbootd did not respond. Check the cable and drivers.
    goto :fail_flash
)
set "SEEN="
for /f "delims=" %%i in ('fastboot devices 2^>nul') do set "SEEN=1"
if not defined SEEN goto :wait_fastbootd
fastboot getvar is-userspace 2>&1 | findstr /i /r /c:"is-userspace: *yes" >nul
if errorlevel 1 goto :wait_fastbootd

echo Fastbootd detected.

rem ========================================================
rem Detects the active slot - accepts "a" or "_a" - aborts on failure
rem ========================================================
set "ACTIVE_SLOT="
fastboot getvar current-slot 2>&1 | findstr /i /r /c:"current-slot: *_*a" >nul
if not errorlevel 1 set "ACTIVE_SLOT=a"
fastboot getvar current-slot 2>&1 | findstr /i /r /c:"current-slot: *_*b" >nul
if not errorlevel 1 set "ACTIVE_SLOT=b"

if not defined ACTIVE_SLOT (
    echo [ERROR] Could not detect the active slot.
    goto :fail_flash
)

set "SLOT_SUFFIX=_%ACTIVE_SLOT%"
if "%ACTIVE_SLOT%"=="a" (set "INACTIVE_SUFFIX=_b") else (set "INACTIVE_SUFFIX=_a")
echo Active slot detected: %ACTIVE_SLOT%

set "LOGICAL_ALL="
for %%p in (%LOGICAL_REQUIRED% %LOGICAL_OPTIONAL%) do (
    if exist "%%p.img" set "LOGICAL_ALL=!LOGICAL_ALL! %%p"
)

echo.
echo ========================================================
echo 4. FREEING SPACE AND PREPARING LOGICAL PARTITIONS
echo ========================================================
echo Note: the inactive slot's partitions will be removed to free up space.
for %%p in (%LOGICAL_ALL%) do (
    fastboot delete-logical-partition %%p%SLOT_SUFFIX%-cow >nul 2>&1
    fastboot delete-logical-partition %%p%INACTIVE_SUFFIX%-cow >nul 2>&1
    fastboot delete-logical-partition %%p%INACTIVE_SUFFIX% >nul 2>&1

    fastboot getvar is-logical:%%p%SLOT_SUFFIX% 2>&1 | findstr /i /r /c:"is-logical:.*: *yes" >nul
    if errorlevel 1 (
        echo [CREATING] %%p%SLOT_SUFFIX% does not exist. Creating...
        fastboot create-logical-partition %%p%SLOT_SUFFIX% 0
        if errorlevel 1 goto :fail_flash
    ) else (
        echo [OK] %%p%SLOT_SUFFIX% exists. Resizing to zero...
        fastboot resize-logical-partition %%p%SLOT_SUFFIX% 0
        if errorlevel 1 goto :fail_flash
    )
)

echo.
echo ========================================================
echo 5. FLASHING DYNAMIC PARTITIONS - FASTBOOTD MODE
echo ========================================================
for %%p in (%LOGICAL_ALL%) do (
    fastboot flash %%p %%p.img
    if errorlevel 1 goto :fail_flash
)

if not "%WIPE_CHOICE%"=="1" goto :skip_wipe
echo.
echo ========================================================
echo 6. FORMATTING USER DATA - WIPE DATA
echo ========================================================
fastboot -w
if errorlevel 1 goto :fail_flash
:skip_wipe

echo.
echo ========================================================
echo PROCESS COMPLETED SUCCESSFULLY!
echo ========================================================
choice /c YN /n /m "Reboot the device into the system now? Y/N: "
if errorlevel 2 goto :end
fastboot reboot
goto :end

:fail_flash
echo.
echo [ERROR] A command failed. Do NOT reboot into the system.
echo The device may be left without a system for now, but bootloader and fastbootd are still accessible.
echo Fix the cause and run the script again.

:fail
echo.
echo PROCESS ABORTED.
pause
endlocal
exit /b 1

:end
pause
endlocal
exit /b 0
EOF

    if command -v python3 >/dev/null 2>&1; then
        python3 - "$tmp_bat" "$out_bat" << 'PYEOF'
import sys
with open(sys.argv[1], "r", encoding="utf-8") as f:
    txt = f.read()
with open(sys.argv[2], "w", newline="\r\n", encoding="utf-8") as f:
    f.write(txt)
PYEOF
        rm -f "$tmp_bat"
    else
        sed 's/$/\r/' "$tmp_bat" > "$out_bat" && rm -f "$tmp_bat"
    fi
    ok "Generated #FLASH_STOMO_EN.bat ($dev_label / $android_label)"
}

# ==============================================================================
# INTEGRATED MODULE 3: ZIP Extraction & Working Flashable ZIP64 Builder
# ==============================================================================
unzip_progress() {
    local zip_file="$1" dest_dir="$2" label="$3"
    shift 3
    local patterns="$*"

    mkdir -p "$dest_dir"
    if command -v python3 >/dev/null 2>&1; then
        python3 - "$zip_file" "$dest_dir" "$label" "$patterns" << 'PYEOF'
import sys, os, fnmatch, zipfile, shutil

zip_path, dest_dir, label, pat_str = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
patterns = [p for p in pat_str.split() if p]
flat_mode = False
if "--flat" in patterns:
    flat_mode = True
    patterns.remove("--flat")

with zipfile.ZipFile(zip_path, "r") as zf:
    infos = zf.infolist()
    if patterns:
        selected = [
            info for info in infos
            if any(fnmatch.fnmatch(info.filename, p) or fnmatch.fnmatch(os.path.basename(info.filename), p) for p in patterns)
        ]
    else:
        selected = infos

    total_bytes = sum(max(i.file_size, 1) for i in selected if not i.is_dir()) or 1
    done_bytes = 0
    total_cnt = len(selected)
    dest_real = os.path.realpath(dest_dir)
    is_tty = sys.stdout.isatty()
    cols = max(40, shutil.get_terminal_size((64, 24)).columns - 1)

    for idx, info in enumerate(selected, 1):
        if info.is_dir():
            if not flat_mode:
                target = os.path.realpath(os.path.join(dest_dir, info.filename))
                if target.startswith(dest_real):
                    os.makedirs(target, exist_ok=True)
            continue

        rel_name = os.path.basename(info.filename) if flat_mode else info.filename
        if not rel_name:
            continue
        target = os.path.realpath(os.path.join(dest_dir, rel_name))
        if not (target == dest_real or target.startswith(dest_real + os.sep)):
            continue
        os.makedirs(os.path.dirname(target), exist_ok=True)

        is_symlink = (info.external_attr >> 16) & 0o170000 == 0o120000
        if is_symlink:
            link_target = zf.read(info).decode("utf-8", errors="surrogateescape")
            if os.path.lexists(target):
                os.unlink(target)
            os.symlink(link_target, target)
        else:
            with zf.open(info, "r") as src, open(target, "wb") as dst:
                shutil.copyfileobj(src, dst, 1024 * 1024)
            unix_mode = (info.external_attr >> 16) & 0o777
            if unix_mode:
                try:
                    os.chmod(target, unix_mode)
                except OSError:
                    pass

        done_bytes += max(info.file_size, 1)
        pct = min(100, int(done_bytes * 100 / total_bytes))
        filled = int(pct * 16 / 100)
        bar = "█" * filled + "░" * (16 - filled)
        head = f"  › {label}: "
        tail = f" {pct:3d}% ({idx}/{total_cnt})"
        plain = f"{head}[{bar}]{tail}"
        if is_tty:
            if len(plain) > cols:
                head = head[:max(6, cols - len(tail) - len(bar) - 2)]
            bar_c = f"\033[1;92m{'█' * filled}\033[0;37m{'░' * (16 - filled)}\033[1;96m"
            sys.stdout.write(f"\033[2K\r\033[1;96m{head}[{bar_c}] \033[1;93m{pct:3d}% \033[0;37m({idx}/{total_cnt})\033[0m")
        else:
            sys.stdout.write(f"\r{plain[:cols]}")
        sys.stdout.flush()

    if is_tty:
        sys.stdout.write(f"\033[2K\r\033[1;92m  ✓ {label}: [\033[1;92m████████████████\033[1;92m] \033[1;93m100% \033[0;97m({total_cnt}/{total_cnt})\033[0m\n")
    else:
        sys.stdout.write(f"\r  ✓ {label}: [████████████████] 100% ({total_cnt}/{total_cnt})\n")
    sys.stdout.flush()
PYEOF
    else
        info "Extracting $label..."
        if [ -n "$patterns" ]; then
            local flat_flag="" clean_pats=()
            for p in $patterns; do
                if [ "$p" = "--flat" ]; then flat_flag="-j"; else clean_pats+=("$p"); fi
            done
            if [ "${#clean_pats[@]}" -gt 0 ]; then
                unzip -q -o $flat_flag "$zip_file" "${clean_pats[@]}" -d "$dest_dir"
            else
                unzip -q -o $flat_flag "$zip_file" -d "$dest_dir"
            fi
        else
            unzip -q -o "$zip_file" -d "$dest_dir"
        fi
        ok "Extracted $label"
    fi
}

normalize_compress_opts() {
    local t
    t=$(printf '%s' "${COMPRESS_TYPE:-zip}" | tr '[:upper:]' '[:lower:]')
    case "$t" in
        zip|deflate|zip-deflate) COMPRESS_TYPE="zip" ;;
        zip-store|store|none|raw) COMPRESS_TYPE="zip-store" ;;
        zip-lzma|lzma) COMPRESS_TYPE="zip-lzma" ;;
        7z|7zip|lzma2) COMPRESS_TYPE="7z" ;;
        tar.zst|zstd|zst|tzst) COMPRESS_TYPE="tar.zst" ;;
        tar.xz|xz|txz) COMPRESS_TYPE="tar.xz" ;;
        tar.gz|gzip|gz|tgz) COMPRESS_TYPE="tar.gz" ;;
        *) die "Unknown --compress-type: $COMPRESS_TYPE (use: zip, zip-store, zip-lzma, 7z, tar.zst, tar.xz, tar.gz)" ;;
    esac

    local lvl
    lvl=$(printf '%s' "${COMPRESS_LEVEL:-6}" | tr '[:upper:]' '[:lower:]')
    case "$lvl" in
        store|none|off) COMPRESS_LEVEL=0 ;;
        fast|low) COMPRESS_LEVEL=1 ;;
        balanced|medium|med|default) COMPRESS_LEVEL=6 ;;
        max|best|ultra|high) COMPRESS_LEVEL=9 ;;
        [0-9]) COMPRESS_LEVEL="$lvl" ;;
        *) die "Invalid --compress-level: $COMPRESS_LEVEL (use 0-9 or store/fast/balanced/max)" ;;
    esac

    if [ "$COMPRESS_TYPE" = "zip-store" ]; then
        COMPRESS_LEVEL=0
    elif [ "$COMPRESS_TYPE" = "zip" ] && [ "$COMPRESS_LEVEL" -eq 0 ]; then
        COMPRESS_TYPE="zip-store"
    fi
}

archive_ext_for_type() {
    case "$1" in
        zip|zip-store|zip-lzma) echo "zip" ;;
        7z) echo "7z" ;;
        tar.zst) echo "tar.zst" ;;
        tar.xz) echo "tar.xz" ;;
        tar.gz) echo "tar.gz" ;;
        *) echo "zip" ;;
    esac
}

build_working_zip() {
    local out_dir="$1"
    local req_name="$2"

    [ -d "$out_dir" ] || die "Output directory not found: $out_dir"
    normalize_compress_opts

    local base_name="$req_name"
    base_name="${base_name%.tar.zst}"
    base_name="${base_name%.tar.xz}"
    base_name="${base_name%.tar.gz}"
    base_name="${base_name%.zip}"
    base_name="${base_name%.7z}"

    local ext
    ext=$(archive_ext_for_type "$COMPRESS_TYPE")
    local final_name="${base_name}.${ext}"
    local out_archive="$out_dir/$final_name"
    LAST_ARCHIVE_NAME="$final_name"

    rm -f "$out_archive"

    local list_file
    list_file=$(mktemp "${TMPDIR:-/tmp}/stomo_pkg_XXXXXX") || die "mktemp failed"

    local raw_bytes=0
    local file_count=0
    if command -v python3 >/dev/null 2>&1; then
        local stats
        stats=$(python3 - "$out_dir" "$list_file" << 'PYEOF'
import sys, os

out_dir, list_path = sys.argv[1], sys.argv[2]
SKIP_EXTS = (".zip", ".7z", ".tar.gz", ".tar.xz", ".tar.zst", ".tgz", ".txz")

files = []
total = 0
for root, _, fnames in sorted(os.walk(out_dir)):
    for entry in sorted(fnames):
        full = os.path.join(root, entry)
        rel = os.path.relpath(full, out_dir).replace("\\", "/")
        low = entry.lower()
        if entry.startswith(".") or "/." in rel or low.endswith(SKIP_EXTS):
            continue
        files.append(rel)
        total += os.path.getsize(full)

with open(list_path, "w", encoding="utf-8") as lf:
    for rel in files:
        lf.write(rel + "\n")

print(f"{len(files)}|{total}")
PYEOF
        )
        file_count="${stats%%|*}"
        raw_bytes="${stats##*|}"
    else
        (
            cd "$out_dir" || exit 1
            find . -type f ! -name '.*' ! -path '*/.*' \
                ! -name '*.zip' ! -name '*.7z' ! -name '*.tar.gz' \
                ! -name '*.tar.xz' ! -name '*.tar.zst' ! -name '*.tgz' ! -name '*.txz' \
                | sed 's|^\./||' | sort > "$list_file"
        )
        file_count=$(wc -l < "$list_file" | awk '{print $1}')
    fi

    if [ "${file_count:-0}" -le 0 ]; then
        rm -f "$list_file"
        die "No flashing files found to package in $out_dir."
    fi

    local sevenz_bin=""
    if command -v 7zz >/dev/null 2>&1; then sevenz_bin=$(command -v 7zz)
    elif command -v 7z >/dev/null 2>&1; then sevenz_bin=$(command -v 7z)
    fi

    info "Packaging $file_count files into $final_name (type: $COMPRESS_TYPE, level: $COMPRESS_LEVEL)..."

    if [ "$COMPRESS_TYPE" = "7z" ]; then
        [ -n "$sevenz_bin" ] || { rm -f "$list_file"; die "7z compression requires 7zz/7z (tap 'Setup Termux & Deps' or select ZIP / TAR)."; }
        (
            cd "$out_dir" || exit 1
            "$sevenz_bin" a -t7z -m0=lzma2 "-mx=$COMPRESS_LEVEL" -mmt=on -y -bd -scsUTF-8 "$out_archive" "@$list_file"
        ) || { rm -f "$list_file"; die "7z compression failed for $final_name"; }
        info "Verifying 7z archive integrity..."
        "$sevenz_bin" t -bd "$out_archive" >/dev/null || { rm -f "$list_file"; die "7z CRC integrity check failed on $final_name"; }

    elif [ "$COMPRESS_TYPE" = "zip" ] || [ "$COMPRESS_TYPE" = "zip-lzma" ] || [ "$COMPRESS_TYPE" = "zip-store" ]; then
        local used_tool=""
        if [ "$COMPRESS_TYPE" != "zip-store" ] && [ "$COMPRESS_LEVEL" -gt 0 ] && [ -n "$sevenz_bin" ]; then
            local mm="Deflate"
            [ "$COMPRESS_TYPE" = "zip-lzma" ] && mm="LZMA"
            (
                cd "$out_dir" || exit 1
                "$sevenz_bin" a -tzip "-mm=$mm" "-mx=$COMPRESS_LEVEL" -mmt=on -y -bd -scsUTF-8 "$out_archive" "@$list_file"
            ) || { rm -f "$list_file"; die "7zz ZIP packaging failed for $final_name"; }
            info "Verifying ZIP64 CRC integrity..."
            "$sevenz_bin" t -bd "$out_archive" >/dev/null || { rm -f "$list_file"; die "ZIP CRC integrity check failed on $final_name"; }
            used_tool="7zz"
        fi

        if [ -z "$used_tool" ] && command -v python3 >/dev/null 2>&1; then
            python3 - "$out_dir" "$out_archive" "$list_file" "$COMPRESS_TYPE" "$COMPRESS_LEVEL" << 'PYEOF'
import sys, os, zipfile, shutil

out_dir, out_zip, list_path, ctype, clvl = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], int(sys.argv[5])
with open(list_path, "r", encoding="utf-8") as lf:
    rels = [line.rstrip("\n") for line in lf if line.strip()]

files = [(r, os.path.join(out_dir, r), os.path.getsize(os.path.join(out_dir, r))) for r in rels]
if not files:
    sys.stderr.write("No files found to package!\n")
    sys.exit(1)

if ctype == "zip-store" or clvl == 0:
    method, lvl = zipfile.ZIP_STORED, None
elif ctype == "zip-lzma":
    method, lvl = zipfile.ZIP_LZMA, None
else:
    method, lvl = zipfile.ZIP_DEFLATED, clvl

total_bytes = sum(sz for _, _, sz in files) or 1
written_bytes = 0
chunk_size = 4 * 1024 * 1024
is_tty = sys.stdout.isatty()
cols = max(44, shutil.get_terminal_size((68, 24)).columns - 1)

zf_kwargs = {"compression": method, "allowZip64": True}
if lvl is not None:
    zf_kwargs["compresslevel"] = lvl

with zipfile.ZipFile(out_zip, "w", **zf_kwargs) as zf:
    for name, full, _ in files:
        zi = zipfile.ZipInfo.from_file(full, arcname=name)
        zi.compress_type = method
        with open(full, "rb") as src, zf.open(zi, "w", force_zip64=True) as dst:
            while True:
                buf = src.read(chunk_size)
                if not buf:
                    break
                dst.write(buf)
                written_bytes += len(buf)
                pct = min(100, int(written_bytes * 100 / total_bytes))
                filled = int(pct * 16 / 100)
                bar = "█" * filled + "░" * (16 - filled)
                mb_done = written_bytes / (1024 * 1024)
                mb_tot = total_bytes / (1024 * 1024)
                prefix_s = "  › Zip "
                mid_s = f" {pct:3d}% | {mb_done:,.0f}/{mb_tot:,.0f}MB | "
                max_nm = max(4, cols - len(prefix_s) - 18 - len(mid_s))
                nm_s = name[:min(18, max_nm)]
                plain = f"{prefix_s}[{bar}]{mid_s}{nm_s}"
                if is_tty:
                    bar_c = f"\033[1;92m{'█' * filled}\033[0;37m{'░' * (16 - filled)}\033[1;96m"
                    sys.stdout.write(f"\033[2K\r\033[1;96m{prefix_s}[{bar_c}] \033[1;93m{pct:3d}% \033[0;37m| {mb_done:,.0f}/{mb_tot:,.0f}MB | \033[0;96m{nm_s}\033[0m")
                else:
                    sys.stdout.write(f"\r{plain[:cols]}")
                sys.stdout.flush()

if is_tty:
    sys.stdout.write(f"\033[2K\r\033[1;92m  ✓ Zip [████████████████] \033[1;93m100% \033[0;97m| {total_bytes/(1024*1024):,.0f} MB | {len(files)} files\033[0m\n")
else:
    sys.stdout.write(f"\r  ✓ Zip [████████████████] 100% | {total_bytes/(1024*1024):,.0f} MB | {len(files)} files\n")
sys.stdout.flush()

with zipfile.ZipFile(out_zip, "r") as zf:
    names = zf.namelist()
    if len(names) != len(files):
        sys.stderr.write(f"ZIP verification failed: expected {len(files)} entries, got {len(names)}\n")
        sys.exit(1)
    bad = zf.testzip()
    if bad is not None:
        sys.stderr.write(f"ZIP CRC verification failed on: {bad}\n")
        sys.exit(1)
PYEOF
            used_tool="python3"
        elif [ -z "$used_tool" ]; then
            local zip_bin=""
            if [ -n "${ZIP_CMD:-}" ] && [ -x "${ZIP_CMD:-}" ]; then zip_bin="$ZIP_CMD"
            elif command -v zip >/dev/null 2>&1; then zip_bin=$(command -v zip)
            fi
            [ -n "$zip_bin" ] || { rm -f "$list_file"; die "Neither 7zz, python3, nor zip binary available to create $final_name."; }
            (
                cd "$out_dir" || exit 1
                "$zip_bin" "-$COMPRESS_LEVEL" -r -@ "$out_archive" < "$list_file"
            ) || { rm -f "$list_file"; die "zip failed for $final_name"; }
        fi

    elif [ "$COMPRESS_TYPE" = "tar.zst" ] || [ "$COMPRESS_TYPE" = "tar.xz" ] || [ "$COMPRESS_TYPE" = "tar.gz" ]; then
        if command -v python3 >/dev/null 2>&1; then
            python3 - "$out_dir" "$out_archive" "$list_file" "$COMPRESS_TYPE" "$COMPRESS_LEVEL" << 'PYEOF'
import sys, os, tarfile, shutil, subprocess

out_dir, out_arch, list_path, ctype, clvl = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], int(sys.argv[5])
with open(list_path, "r", encoding="utf-8") as lf:
    rels = [line.rstrip("\n") for line in lf if line.strip()]

files = [(r, os.path.join(out_dir, r), os.path.getsize(os.path.join(out_dir, r))) for r in rels]
total_bytes = sum(sz for _, _, sz in files) or 1
is_tty = sys.stdout.isatty()
cols = max(44, shutil.get_terminal_size((68, 24)).columns - 1)

def show_prog(done, name):
    pct = min(100, int(done * 100 / total_bytes))
    filled = int(pct * 16 / 100)
    bar = "█" * filled + "░" * (16 - filled)
    mb_d = done / (1024 * 1024)
    mb_t = total_bytes / (1024 * 1024)
    prefix_s = "  › Pack "
    mid_s = f" {pct:3d}% | {mb_d:,.0f}/{mb_t:,.0f}MB | "
    nm_s = name[:min(18, max(4, cols - len(prefix_s) - 18 - len(mid_s)))]
    if is_tty:
        bar_c = f"\033[1;92m{'█' * filled}\033[0;37m{'░' * (16 - filled)}\033[1;96m"
        sys.stdout.write(f"\033[2K\r\033[1;96m{prefix_s}[{bar_c}] \033[1;93m{pct:3d}% \033[0;37m| {mb_d:,.0f}/{mb_t:,.0f}MB | \033[0;96m{nm_s}\033[0m")
    else:
        sys.stdout.write(f"\r{prefix_s}[{bar}]{mid_s}{nm_s}"[:cols])
    sys.stdout.flush()

def finish_prog():
    if is_tty:
        sys.stdout.write(f"\033[2K\r\033[1;92m  ✓ Pack [████████████████] \033[1;93m100% \033[0;97m| {total_bytes/(1024*1024):,.0f} MB | {len(files)} files\033[0m\n")
    else:
        sys.stdout.write(f"\r  ✓ Pack [████████████████] 100% | {total_bytes/(1024*1024):,.0f} MB | {len(files)} files\n")
    sys.stdout.flush()

def write_tar_stream(tf):
    done = 0
    for rel, full, sz in files:
        ti = tf.gettarinfo(full, arcname=rel)
        if ti.isreg():
            with open(full, "rb") as src:
                tf.addfile(ti, src)
        else:
            tf.addfile(ti)
        done += sz
        show_prog(done, rel)

cli_cmd = None
verify_cmd = None
if ctype == "tar.zst":
    zstd_lvl = {0: 1, 1: 1, 2: 2, 3: 3, 4: 4, 5: 6, 6: 6, 7: 9, 8: 12, 9: 15}.get(clvl, 6)
    zbin = shutil.which("zstd")
    if zbin:
        cli_cmd = [zbin, "-T0", f"-{zstd_lvl}", "-f", "-o", out_arch]
        verify_cmd = [zbin, "-t", out_arch]
elif ctype == "tar.xz":
    xbin = shutil.which("xz")
    if xbin:
        cli_cmd = [xbin, "-T0", f"-{clvl}", "-c"]
        verify_cmd = [xbin, "-t", out_arch]
elif ctype == "tar.gz":
    gz_lvl = max(1, clvl)
    gbin = shutil.which("gzip")
    if gbin:
        cli_cmd = [gbin, f"-{gz_lvl}", "-c"]
        verify_cmd = [gbin, "-t", out_arch]

if cli_cmd:
    if ctype == "tar.zst":
        proc = subprocess.Popen(cli_cmd, stdin=subprocess.PIPE)
        with tarfile.open(fileobj=proc.stdin, mode="w|", format=tarfile.PAX_FORMAT) as tf:
            write_tar_stream(tf)
        proc.stdin.close()
        rc = proc.wait()
        if rc != 0:
            raise SystemExit(f"{ctype} compression exited with {rc}")
    else:
        with open(out_arch, "wb") as fout:
            proc = subprocess.Popen(cli_cmd, stdin=subprocess.PIPE, stdout=fout)
            with tarfile.open(fileobj=proc.stdin, mode="w|", format=tarfile.PAX_FORMAT) as tf:
                write_tar_stream(tf)
            proc.stdin.close()
            rc = proc.wait()
            if rc != 0:
                raise SystemExit(f"{ctype} compression exited with {rc}")
    finish_prog()
    if verify_cmd:
        subprocess.run(verify_cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
else:
    if ctype == "tar.zst":
        try:
            from compression import zstd as py_zstd
        except ImportError:
            raise SystemExit("zstd binary not found and Python compression.zstd unavailable")
        with py_zstd.open(out_arch, "wb", level=max(1, clvl)) as zf:
            with tarfile.open(fileobj=zf, mode="w|", format=tarfile.PAX_FORMAT) as tf:
                write_tar_stream(tf)
        finish_prog()
        with py_zstd.open(out_arch, "rb") as zf:
            with tarfile.open(fileobj=zf, mode="r|*") as tf:
                cnt = sum(1 for _ in tf)
    elif ctype == "tar.xz":
        with tarfile.open(out_arch, "w:xz", preset=clvl, format=tarfile.PAX_FORMAT) as tf:
            write_tar_stream(tf)
        finish_prog()
        with tarfile.open(out_arch, "r:xz") as tf:
            cnt = len(tf.getmembers())
    else:
        with tarfile.open(out_arch, "w:gz", compresslevel=max(1, clvl), format=tarfile.PAX_FORMAT) as tf:
            write_tar_stream(tf)
        finish_prog()
        with tarfile.open(out_arch, "r:gz") as tf:
            cnt = len(tf.getmembers())
    if cnt != len(files):
        raise SystemExit(f"TAR verification failed: expected {len(files)} entries, got {cnt}")
PYEOF
        else
            rm -f "$list_file"
            die "python3 is required to create verified $COMPRESS_TYPE archives."
        fi
    fi

    rm -f "$list_file"
    [ -s "$out_archive" ] || die "Created archive is empty: $out_archive"

    local out_bytes
    out_bytes=$(wc -c < "$out_archive" 2>/dev/null || echo 0)
    if command -v python3 >/dev/null 2>&1 && [ "${raw_bytes:-0}" -gt 0 ] 2>/dev/null; then
        python3 - "$out_archive" "$file_count" "$raw_bytes" "$out_bytes" << 'PYEOF'
import sys
arch, cnt, raw_b, out_b = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
pct = max(0.0, (1.0 - (out_b / raw_b)) * 100.0) if raw_b > 0 else 0.0
def fmt(b):
    for u in ("B", "KB", "MB", "GB"):
        if b < 1024 or u == "GB":
            return f"{b:.2f} {u}" if u == "GB" else f"{b:.1f} {u}"
        b /= 1024.0
print(f"  [OK] Verified archive: {arch} ({cnt} files | {fmt(raw_b)} -> {fmt(out_b)}, {pct:.1f}% saved)")
PYEOF
    else
        ok "Created verified archive: $out_archive ($file_count files)"
    fi

    if [ "$MODE" = "zip_only" ]; then
        printf "  ${C_GREEN}Flash ZIP  :${C_RST} ${C_WHITE}%s${C_RST}\n" "$out_archive"
    fi
}

# ==============================================================================
# Handle Standalone Utility Modes Early (No Root Required)
# ==============================================================================
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

if [ "$MODE" = "convert_xml" ]; then
    TARGET_XML_DIR="${ARG_DIR:-$SCRIPT_DIR}"
    convert_xml_in_dir "$TARGET_XML_DIR" "$TARGET_XML_DIR"
    exit 0
elif [ "$MODE" = "gen_flash_bat" ]; then
    TARGET_BAT_DIR="${ARG_DIR:-$SCRIPT_DIR}"
    generate_flash_bat "$TARGET_BAT_DIR" "Motorola (${CLI_DEVICE:-auto})" "Android ${CLI_ANDROID:-15/16/17}"
    exit 0
elif [ "$MODE" = "zip_only" ]; then
    TARGET_ZIP_DIR="${ARG_DIR:-$SCRIPT_DIR}"
    _DIR_BASE=$(basename "$TARGET_ZIP_DIR")
    SLUG_ZIP="${CLI_DEVICE:-}"
    _Z_AND="${CLI_ANDROID#\#android_}"
    if [ -z "$SLUG_ZIP" ] && printf '%s' "$_DIR_BASE" | grep -qE '^STOMO_OUTPUT_.+_A[0-9]+$'; then
        SLUG_ZIP=$(printf '%s' "$_DIR_BASE" | sed -E 's/^STOMO_OUTPUT_(.+)_A[0-9]+$/\1/')
        [ -z "$_Z_AND" ] && _Z_AND=$(printf '%s' "$_DIR_BASE" | sed -E 's/^STOMO_OUTPUT_.+_A([0-9]+)$/\1/')
    fi
    SLUG_ZIP="${SLUG_ZIP:-device}"
    BUILD_DATE=$(date +%Y%m%d 2>/dev/null || echo "build")
    ZIP_OUT_NAME="STOMO_OS_${SLUG_ZIP}_A${_Z_AND:-16}_${BUILD_DATE}"
    build_working_zip "$TARGET_ZIP_DIR" "$ZIP_OUT_NAME"
    exit 0
fi

# ==============================================================================
# FULL BUILD MODE: Ensure Termux deps & self-elevate to root if not already root
# ==============================================================================
if [ "$(id -u)" -ne 0 ]; then
    if ! command -v python3 >/dev/null 2>&1 || ! command -v unzip >/dev/null 2>&1; then
        echo "[*] Installing required Termux packages (python, unzip)..."
        if command -v pkg >/dev/null 2>&1; then
            pkg update -y >/dev/null 2>&1 || true
            pkg install -y python unzip || true
        fi
    fi
    echo "[*] Requesting Superuser / Root permission (su)..."
    ORIG_ARGS=""
    if [ "${#ORIG_ARGV[@]}" -gt 0 ]; then
        for a in "${ORIG_ARGV[@]}"; do
            esc=$(printf "%s" "$a" | sed "s/'/'\\\\''/g")
            ORIG_ARGS="$ORIG_ARGS '$esc'"
        done
    fi
    TERMUX_BIN="/data/data/com.termux/files/usr/bin"
    TERMUX_LIB="/data/data/com.termux/files/usr/lib"
    BASH_BIN="$TERMUX_BIN/bash"
    [ -x "$BASH_BIN" ] || BASH_BIN=$(command -v bash || echo bash)
    SCRIPT_ESC=$(printf "%s" "$0" | sed "s/'/'\\\\''/g")
    BASH_ESC=$(printf "%s" "$BASH_BIN" | sed "s/'/'\\\\''/g")
    exec su -c "PATH=\"$PATH:$TERMUX_BIN\" LD_LIBRARY_PATH=\"$TERMUX_LIB\${LD_LIBRARY_PATH:+:\$LD_LIBRARY_PATH}\" '$BASH_ESC' '$SCRIPT_ESC'$ORIG_ARGS"
fi

export PATH="$PATH:/data/data/com.termux/files/usr/bin"
if [ -d /data/data/com.termux/files/usr/lib ]; then
    export LD_LIBRARY_PATH="/data/data/com.termux/files/usr/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
fi
if ! command -v python3 >/dev/null 2>&1; then
    die "python3 not found! Exit root ('exit'), run 'pkg install -y python unzip', then re-run 'bash $0'."
fi

printf "${C_CYAN}╔══════════════════════════════════════════════════════╗${C_RST}\n"
printf "${C_CYAN}║${C_RST}  ${C_YELLOW}⚡${C_RST} ${C_WHITE}STOMO OS${C_RST} ${C_MAG}•${C_RST} ${C_GREEN}%-38s${C_RST} ${C_CYAN}║${C_RST}\n" "DYNAMIC ROM & FLASHABLE ZIP BUILDER"
printf "${C_CYAN}║${C_RST}  ${C_TEAL}%-50s${C_RST}  ${C_CYAN}║${C_RST}\n" "Auto-Detect Base/Device/Firmware • Termux Root"
printf "${C_CYAN}║${C_RST}  ${C_MAG}Dev / Builder :${C_RST} ${C_YELLOW}%-34s${C_RST}  ${C_CYAN}║${C_RST}\n" "$SCRIPT_DEV"
printf "${C_CYAN}╚══════════════════════════════════════════════════════╝${C_RST}\n"

# --- Step 1: Auto-Detect Input Files, Latest Zips, Device Codename & Firmware ---
step_banner 1 "Auto-detecting Stomo packages, device codename & firmware..."

INPUT_DIR=""
if [ -n "$ARG_DIR" ]; then
    INPUT_DIR="$ARG_DIR"
else
    for cand in "$SCRIPT_DIR" "/sdcard/Movies" "/sdcard/Documents" "/sdcard/Download"; do
        [ -d "$cand" ] || continue
        if python3 - "$cand" << 'PYEOF'
import sys, os, re
d = sys.argv[1]
found = any(re.search(r'stomo.*base.*\.zip$', f, re.I) for f in os.listdir(d) if os.path.isfile(os.path.join(d, f)))
sys.exit(0 if found else 1)
PYEOF
        then
            INPUT_DIR="$cand"
            break
        fi
    done
fi
[ -n "$INPUT_DIR" ] && [ -d "$INPUT_DIR" ] || die "Could not find Stomo Base zip (*STOMO*BASE*.zip) in $SCRIPT_DIR, /sdcard/Movies, /sdcard/Documents, or /sdcard/Download."
info "Input directory: $INPUT_DIR"

# Pick newest Base ZIP, Devices ZIP, and Platform-Tools ZIP (supports renamed/updated versions)
eval "$(python3 - "$INPUT_DIR" << 'PYEOF'
import sys, os, re, shlex

d = sys.argv[1]
def ver_key(path):
    bn = os.path.basename(path)
    nums = tuple(int(x) for x in re.findall(r'\d+', bn))
    return (os.path.getmtime(path), nums, bn.lower())

files = [os.path.join(d, f) for f in os.listdir(d) if os.path.isfile(os.path.join(d, f)) and f.lower().endswith(".zip")]
bases = sorted([f for f in files if re.search(r'stomo.*base', os.path.basename(f), re.I)], key=ver_key)
devs  = sorted([f for f in files if re.search(r'stomo.*device', os.path.basename(f), re.I)], key=ver_key)
ptools = sorted([f for f in files if re.search(r'plat.*form-tools', os.path.basename(f), re.I)], key=ver_key)

print(f"BASE_ZIP={shlex.quote(bases[-1] if bases else '')}")
print(f"DEVICES_ZIP={shlex.quote(devs[-1] if devs else '')}")
print(f"PTOOLS_ZIP={shlex.quote(ptools[-1] if ptools else '')}")
PYEOF
)"

[ -n "$BASE_ZIP" ] && [ -f "$BASE_ZIP" ] || die "Stomo Base zip (*STOMO*BASE*.zip) not found in $INPUT_DIR."
[ -n "$DEVICES_ZIP" ] && [ -f "$DEVICES_ZIP" ] || die "Stomo Devices zip (*STOMO*DEVICES*.zip) not found in $INPUT_DIR."

ok "Auto-detected Base   : $(basename "$BASE_ZIP")"
ok "Auto-detected Devices: $(basename "$DEVICES_ZIP")"
if [ -n "$PTOOLS_ZIP" ] && [ -f "$PTOOLS_ZIP" ]; then
    ok "Auto-detected Tools  : $(basename "$PTOOLS_ZIP")"
else
    warn "Windows platform-tools zip (*plat*form-tools*.zip) not found; zip will exclude adb/fastboot."
fi

# Discover available devices inside STOMO_DEVICES zip + stock firmware folders/zips in INPUT_DIR
DISCOVERY_FILE=$(mktemp /data/local/tmp/stomo_disc.XXXXXX)
python3 - "$INPUT_DIR" "$DEVICES_ZIP" "$DISCOVERY_FILE" << 'PYEOF'
import sys, os, re, zipfile, xml.etree.ElementTree as ET

in_dir, dev_zip, out_file = sys.argv[1], sys.argv[2], sys.argv[3]

dev_dirs = set()
with zipfile.ZipFile(dev_zip, "r") as zf:
    for n in zf.namelist():
        parts = n.strip("/").split("/")
        if len(parts) >= 2 and parts[0] == "devices" and (n.endswith("/") or len(parts) >= 3) and not parts[1].startswith("."):
            dev_dirs.add(parts[1])

dev_list = sorted(dev_dirs)
codename_to_dev = {}
for dd in dev_list:
    toks = dd.lstrip("-").split("-")
    codename_to_dev[toks[-1].lower()] = dd
    codename_to_dev[dd.lower()] = dd
    codename_to_dev[dd.lstrip("-").lower()] = dd

def model_to_codename(model_str):
    if not model_str:
        return ""
    parts = [p for p in re.split(r'[_\-\s]+', model_str.strip().lower()) if p]
    for p in parts:
        if p in codename_to_dev:
            return p
    return parts[0] if parts else model_str.strip().lower()

def inspect_xml_model(xml_bytes):
    try:
        pm = ET.fromstring(xml_bytes).find(".//phone_model")
        if pm is not None:
            return pm.attrib.get("model", "")
    except Exception:
        pass
    return ""

def read_dir_xml_model(folder):
    for xf in ("flashfile.xml", "servicefile.xml"):
        xp = os.path.join(folder, xf)
        if os.path.isfile(xp):
            with open(xp, "rb") as f:
                m = inspect_xml_model(f.read())
            if m:
                return m
    return ""

def inspect_fw_zip(zp):
    has_fw = False
    xml_model = ""
    try:
        with zipfile.ZipFile(zp, "r") as fz:
            names = fz.namelist()
            has_fw = any(os.path.basename(n) in ("vbmeta.img", "flashfile.xml", "servicefile.xml") or "sparsechunk" in n for n in names)
            if has_fw:
                for n in names:
                    if os.path.basename(n) in ("flashfile.xml", "servicefile.xml"):
                        xml_model = inspect_xml_model(fz.read(n))
                        if xml_model:
                            break
    except Exception:
        pass
    return has_fw, xml_model

def match_device(hint, xml_model):
    code = ""
    if hint and hint in codename_to_dev:
        code = codename_to_dev[hint].lstrip("-").split("-")[-1].lower()
    elif xml_model:
        code = model_to_codename(xml_model)
    elif hint:
        code = hint
    matched_dev = codename_to_dev.get(code, "")
    if not matched_dev and code:
        for d in dev_list:
            if code in d.lower():
                matched_dev = d
                break
    return code, matched_dev

def is_ignored_zip(fn):
    return bool(re.search(r'(stomo.*base|stomo.*device|plat.*form-tools|stomo_os|stomo_output)', fn, re.I))

def clean_field(val):
    return str(val).replace("|", "_").replace("\n", " ").replace("\r", "")

candidates = []

# 1) Check subdirectories (e.g. eqe/, ctwo/, manaus/, stock/, etc.)
for entry in sorted(os.listdir(in_dir)):
    full = os.path.join(in_dir, entry)
    if not os.path.isdir(full):
        continue
    if entry.startswith(".") or re.match(r'^(STOMO_OUTPUT|stock_flash_scripts|platform-tools)', entry, re.I):
        continue
    files = sorted(os.listdir(full))
    has_fw = any(
        f in ("vbmeta.img", "super.img", "flashfile.xml", "servicefile.xml")
        or f.startswith(("super.img_sparsechunk.", "sparsechunk."))
        for f in files
    )
    fw_zips = []
    zip_xml_model = ""
    for f in files:
        if f.lower().endswith(".zip") and not is_ignored_zip(f):
            zp = os.path.join(full, f)
            if os.path.isfile(zp):
                z_ok, z_mod = inspect_fw_zip(zp)
                if z_ok:
                    fw_zips.append(zp)
                    if not zip_xml_model and z_mod:
                        zip_xml_model = z_mod
    if not has_fw and not fw_zips:
        continue

    hint = ""
    if entry.lower() != "stock":
        hint = entry.strip("-").split("-")[-1].lower()
        if entry.lower() in codename_to_dev:
            hint = entry.lower()
    xml_model = read_dir_xml_model(full) or zip_xml_model
    code, matched_dev = match_device(hint, xml_model)
    zip_path = fw_zips[0] if fw_zips else ""
    candidates.append(("DIR", full, entry, code or "unknown", matched_dev, zip_path, xml_model))

# 2) Loose stock files directly in INPUT_DIR
in_files = sorted(os.listdir(in_dir))
if any(f == "vbmeta.img" or f.startswith("super.img_sparsechunk.") for f in in_files):
    xml_model = read_dir_xml_model(in_dir)
    code, matched_dev = match_device("", xml_model)
    candidates.append(("DIR", in_dir, os.path.basename(in_dir), code or "unknown", matched_dev, "", xml_model))

# 3) Firmware .zip directly inside INPUT_DIR
for fn in in_files:
    if not fn.lower().endswith(".zip") or is_ignored_zip(fn):
        continue
    zp = os.path.join(in_dir, fn)
    if not os.path.isfile(zp):
        continue
    has_fw_zip, xml_model = inspect_fw_zip(zp)
    if has_fw_zip:
        code = model_to_codename(xml_model)
        if not code:
            for c_tok in re.split(r'[_\-\s.]+', os.path.splitext(fn)[0].lower()):
                if c_tok in codename_to_dev:
                    code = c_tok
                    break
        _, matched_dev = match_device(code, xml_model)
        target_dir = os.path.join(in_dir, code if code else "stock")
        candidates.append(("ZIP", target_dir, os.path.basename(target_dir), code or "unknown", matched_dev, zp, xml_model))

with open(out_file, "w", encoding="utf-8") as out:
    out.write("DEVS|" + ",".join(clean_field(d) for d in dev_list) + "\n")
    for c in candidates:
        out.write("CAND|" + "|".join(clean_field(x) for x in c) + "\n")
PYEOF

ALL_STOMO_DEVS=$(grep '^DEVS|' "$DISCOVERY_FILE" | cut -d'|' -f2)
CAND_COUNT=$(grep -c '^CAND|' "$DISCOVERY_FILE" || true)
[ "$CAND_COUNT" -gt 0 ] || die "No stock firmware folder (e.g. eqe/, stock/) or firmware .zip found in $INPUT_DIR."

SELECTED_CAND_LINE=""
if [ -n "$CLI_DEVICE" ]; then
    # Match candidate folder/codename/device against -d <pattern>
    SELECTED_CAND_LINE=$(python3 - "$DISCOVERY_FILE" "$CLI_DEVICE" << 'PYEOF'
import sys
disc, pat = sys.argv[1], sys.argv[2].lower().lstrip("-")
cands = [l.rstrip("\n") for l in open(disc, encoding="utf-8") if l.startswith("CAND|")]
for line in cands:
    _, kind, full, bname, code, mdev, zp, xmod = line.split("|")
    if pat in (bname.lower(), code.lower(), mdev.lower().lstrip("-")) or pat in bname.lower() or pat in mdev.lower():
        print(line)
        sys.exit(0)
if len(cands) == 1:
    print(cands[0])
PYEOF
)
fi

if [ -z "$SELECTED_CAND_LINE" ]; then
    if [ "$CAND_COUNT" -eq 1 ] || [ "$NON_INTERACTIVE" -eq 1 ]; then
        SELECTED_CAND_LINE=$(grep '^CAND|' "$DISCOVERY_FILE" | head -n 1)
    else
        echo "  Detected firmware packages in $INPUT_DIR:"
        idx=0
        while IFS='|' read -r tag kind full bname code mdev zp xmod; do
            [ "$tag" = "CAND" ] || continue
            idx=$((idx + 1))
            printf "    [%d] Folder: %-14s | Codename: %-8s | STOMO Overlay: %s\n" "$idx" "$bname" "$code" "${mdev:-auto/none}"
        done < "$DISCOVERY_FILE"
        read -t 60 -p "  Select firmware [1-$CAND_COUNT] (Default 1): " FW_CHOICE || FW_CHOICE="1"
        FW_CHOICE=${FW_CHOICE:-1}
        SELECTED_CAND_LINE=$(grep '^CAND|' "$DISCOVERY_FILE" | sed -n "${FW_CHOICE}p")
        [ -n "$SELECTED_CAND_LINE" ] || SELECTED_CAND_LINE=$(grep '^CAND|' "$DISCOVERY_FILE" | head -n 1)
    fi
fi

IFS='|' read -r _C_TAG C_KIND STOCK_DIR STOCK_BNAME DEV_CODENAME SELECTED_DEVICE FW_ZIP_PATH XML_MODEL <<< "$SELECTED_CAND_LINE"

# If CLI -d specified a device overlay explicitly, resolve it against STOMO_DEVICES
if [ -n "$CLI_DEVICE" ]; then
    OVERRIDE_DEV=$(python3 - "$ALL_STOMO_DEVS" "$CLI_DEVICE" << 'PYEOF'
import sys
devs = [d for d in sys.argv[1].split(",") if d]
pat = sys.argv[2].lower()
for d in devs:
    if d.lower() == pat or d.lstrip("-").split("-")[-1].lower() == pat.lstrip("-"):
        print(d); sys.exit(0)
for d in devs:
    if pat in d.lower():
        print(d); sys.exit(0)
PYEOF
)
    [ -n "$OVERRIDE_DEV" ] && SELECTED_DEVICE="$OVERRIDE_DEV"
    if [ "$DEV_CODENAME" = "unknown" ] || [ -z "$DEV_CODENAME" ]; then
        DEV_CODENAME=$(printf '%s' "${CLI_DEVICE#-}" | awk -F'-' '{print tolower($NF)}')
    fi
fi

# Extract stock firmware zip if not yet extracted
STOCK_EXTRACT_PATS="--flat super.img_sparsechunk.* sparsechunk.* super.img boot.img init_boot.img vendor_boot.img dtbo.img recovery.img vbmeta.img vbmeta_system.img vbmeta_vendor.img vendor_dlkm.img system_dlkm.img odm.img odm_dlkm.img bootloader.img radio.img BTFM.bin NON-HLOS.bin dspso.bin fsg.mbn gpt.bin logo.bin flashfile.xml servicefile.xml"
mkdir -p "$STOCK_DIR"
if [ -n "$FW_ZIP_PATH" ] && [ -f "$FW_ZIP_PATH" ]; then
    if [ ! -f "$STOCK_DIR/vbmeta.img" ] || { [ ! -f "$STOCK_DIR/boot.img" ] && [ ! -f "$STOCK_DIR/init_boot.img" ] && [ ! -f "$STOCK_DIR/super.img" ] && ! compgen -G "$STOCK_DIR/*sparsechunk.*" >/dev/null; }; then
        info "Extracting firmware from $(basename "$FW_ZIP_PATH") into $STOCK_DIR..."
        unzip_progress "$FW_ZIP_PATH" "$STOCK_DIR" "Stock ROM" "$STOCK_EXTRACT_PATS"
    fi
fi

# Re-check flashfile.xml codename after extraction if still unknown
if [ "$DEV_CODENAME" = "unknown" ] || [ -z "$SELECTED_DEVICE" ]; then
    read -r POST_CODE POST_DEV <<< "$(python3 - "$STOCK_DIR" "$ALL_STOMO_DEVS" << 'PYEOF'
import sys, os, re, xml.etree.ElementTree as ET
sdir, devs_csv = sys.argv[1], sys.argv[2]
devs = [d for d in devs_csv.split(",") if d]
cmap = {}
for d in devs:
    cmap[d.lstrip("-").split("-")[-1].lower()] = d
    cmap[d.lower()] = d

code = ""
bn = os.path.basename(sdir).lower()
if bn != "stock":
    tok = bn.lstrip("-").split("-")[-1]
    if tok in cmap: code = tok
if not code:
    for xf in ("flashfile.xml", "servicefile.xml"):
        xp = os.path.join(sdir, xf)
        if os.path.isfile(xp):
            try:
                pm = ET.parse(xp).getroot().find(".//phone_model")
                if pm is not None:
                    for tok in re.split(r'[_\-\s]+', pm.attrib.get("model", "").lower()):
                        if tok in cmap:
                            code = tok; break
                    if not code and pm.attrib.get("model"):
                        code = re.split(r'[_\-\s]+', pm.attrib.get("model", "").lower())[0]
            except Exception:
                pass
        if code: break
mdev = cmap.get(code, "")
if not mdev and code:
    for d in devs:
        if code in d.lower(): mdev = d; break
print(code or "unknown", mdev or "NONE")
PYEOF
)"
    [ "$POST_CODE" != "unknown" ] && DEV_CODENAME="$POST_CODE"
    [ "$POST_DEV" != "NONE" ] && SELECTED_DEVICE="$POST_DEV"
fi

# Show auto-detected device & codename summary and let user continue or select manually
if [ "$NON_INTERACTIVE" -eq 0 ]; then
    NEED_MANUAL=0
    [ -z "$SELECTED_DEVICE" ] && NEED_MANUAL=1

    echo ""
    printf "  ${C_CYAN}┌─ Auto-Detected Device & Codename ─────────────────┐${C_RST}\n"
    printf "  ${C_CYAN}│${C_RST} Firmware  : ${C_WHITE}%s${C_RST} (%s)\n" "$STOCK_BNAME" "$STOCK_DIR"
    [ -n "${XML_MODEL:-}" ] && printf "  ${C_CYAN}│${C_RST} XML Model : ${C_WHITE}%s${C_RST}\n" "$XML_MODEL"
    printf "  ${C_CYAN}│${C_RST} Codename  : ${C_YELLOW}%s${C_RST}\n" "${DEV_CODENAME:-unknown}"
    if [ -n "$SELECTED_DEVICE" ]; then
        _PNAME=$(printf '%s' "${SELECTED_DEVICE#-}" | tr '-' ' ' | tr '[:lower:]' '[:upper:]')
        printf "  ${C_CYAN}│${C_RST} Device    : ${C_GREEN}%s${C_RST} (%s)\n" "$_PNAME" "$SELECTED_DEVICE"
    else
        printf "  ${C_CYAN}│${C_RST} Device    : ${C_RED}Not auto-matched in STOMO_DEVICES${C_RST}\n"
    fi
    printf "  ${C_CYAN}└───────────────────────────────────────────────────┘${C_RST}\n"

    if [ "$NEED_MANUAL" -eq 0 ]; then
        printf "  ${C_WHITE}[1 / Enter]${C_RST} Continue with auto-detected device\n"
        printf "  ${C_WHITE}[2 / M]    ${C_RST} Select device & codename manually\n"
        read -t 120 -p "  » Choice [1/2] (Default 1): " DEV_ACT || DEV_ACT="1"
        case "$DEV_ACT" in
            2|m|M|manual|MANUAL) NEED_MANUAL=1 ;;
        esac
    else
        warn "Could not auto-match codename '${DEV_CODENAME:-$STOCK_BNAME}' in $(basename "$DEVICES_ZIP")."
    fi

    if [ "$NEED_MANUAL" -eq 1 ]; then
        echo ""
        if [ "$CAND_COUNT" -gt 1 ]; then
            echo "  Available firmware folders/zips in $INPUT_DIR:"
            idx=0
            while IFS='|' read -r tag kind full bname code mdev zp xmod; do
                [ "$tag" = "CAND" ] || continue
                idx=$((idx + 1))
                printf "    [%d] %-14s (code: %-8s overlay: %s)\n" "$idx" "$bname" "$code" "${mdev:-none}"
            done < "$DISCOVERY_FILE"
            read -t 120 -p "  » Firmware [1-$CAND_COUNT] (Enter keeps '$STOCK_BNAME'): " FW_MCHOICE || FW_MCHOICE=""
            if [ -n "$FW_MCHOICE" ] && [ "$FW_MCHOICE" -ge 1 ] 2>/dev/null && [ "$FW_MCHOICE" -le "$CAND_COUNT" ] 2>/dev/null; then
                _NEW_CAND=$(grep '^CAND|' "$DISCOVERY_FILE" | sed -n "${FW_MCHOICE}p")
                if [ -n "$_NEW_CAND" ]; then
                    IFS='|' read -r _C_TAG C_KIND STOCK_DIR STOCK_BNAME DEV_CODENAME SELECTED_DEVICE FW_ZIP_PATH XML_MODEL <<< "$_NEW_CAND"
                    mkdir -p "$STOCK_DIR"
                    if [ -n "$FW_ZIP_PATH" ] && [ -f "$FW_ZIP_PATH" ]; then
                        if [ ! -f "$STOCK_DIR/vbmeta.img" ] || { [ ! -f "$STOCK_DIR/boot.img" ] && [ ! -f "$STOCK_DIR/init_boot.img" ] && [ ! -f "$STOCK_DIR/super.img" ] && ! compgen -G "$STOCK_DIR/*sparsechunk.*" >/dev/null; }; then
                            info "Extracting firmware from $(basename "$FW_ZIP_PATH") into $STOCK_DIR..."
                            unzip_progress "$FW_ZIP_PATH" "$STOCK_DIR" "Stock ROM" "$STOCK_EXTRACT_PATS"
                        fi
                    fi
                fi
            fi
        fi

        if [ -n "$ALL_STOMO_DEVS" ]; then
            echo "  Available devices in $(basename "$DEVICES_ZIP"):"
            IFS=',' read -ra DEV_ARR <<< "$ALL_STOMO_DEVS"
            for i in "${!DEV_ARR[@]}"; do
                _DCODE=$(printf '%s' "${DEV_ARR[$i]#-}" | awk -F'-' '{print tolower($NF)}')
                printf "    [%2d] %-24s (code: %s)\n" "$((i + 1))" "${DEV_ARR[$i]}" "$_DCODE"
            done
            echo "    [ 0] None / Generic base only"
            read -t 120 -p "  » Choose STOMO device [0-${#DEV_ARR[@]}] (Enter keeps current): " DSEL || DSEL=""
            if [ -n "$DSEL" ]; then
                if [ "$DSEL" -eq 0 ] 2>/dev/null; then
                    SELECTED_DEVICE=""
                elif [ "$DSEL" -gt 0 ] 2>/dev/null && [ "$DSEL" -le "${#DEV_ARR[@]}" ] 2>/dev/null; then
                    SELECTED_DEVICE="${DEV_ARR[$((DSEL - 1))]}"
                    _SUGG_CODE=$(printf '%s' "${SELECTED_DEVICE#-}" | awk -F'-' '{print tolower($NF)}')
                    [ -n "$_SUGG_CODE" ] && DEV_CODENAME="$_SUGG_CODE"
                else
                    warn "Invalid selection '$DSEL'; keeping '${SELECTED_DEVICE:-none}'."
                fi
            fi
        fi

        read -t 120 -p "  » Device codename [${DEV_CODENAME:-custom}] (Enter keeps it): " MAN_CODE || MAN_CODE=""
        if [ -n "$MAN_CODE" ]; then
            DEV_CODENAME=$(printf '%s' "$MAN_CODE" | tr '[:upper:]' '[:lower:]' | sed 's/[^a-z0-9._-]//g')
        fi
    fi
fi

rm -f "$DISCOVERY_FILE"
DISCOVERY_FILE=""

[ -f "$STOCK_DIR/vbmeta.img" ] || die "vbmeta.img not found in $STOCK_DIR."
shopt -s nullglob
_raw_chunks=("$STOCK_DIR"/super.img_sparsechunk.* "$STOCK_DIR"/sparsechunk.*)
shopt -u nullglob
SPARSE_CHUNKS_ARR=()
if [ "${#_raw_chunks[@]}" -gt 0 ]; then
    mapfile -t SPARSE_CHUNKS_ARR < <(printf '%s\n' "${_raw_chunks[@]}" | sort -V)
fi
if [ "${#SPARSE_CHUNKS_ARR[@]}" -eq 0 ] && [ ! -f "$STOCK_DIR/super.img" ]; then
    die "No super.img_sparsechunk.* or super.img found in $STOCK_DIR."
fi

if [ "$DEV_CODENAME" = "unknown" ] || [ -z "$DEV_CODENAME" ]; then
    DEV_CODENAME=$(printf '%s' "${SELECTED_DEVICE:-$STOCK_BNAME}" | awk -F'-' '{print tolower($NF)}' | sed 's/[^a-z0-9._-]//g')
    [ -z "$DEV_CODENAME" ] && DEV_CODENAME="custom"
fi
DEV_SLUG="$DEV_CODENAME"
if [ -n "$SELECTED_DEVICE" ]; then
    PRETTY_NAME=$(printf '%s' "${SELECTED_DEVICE#-}" | tr '-' ' ' | tr '[:lower:]' '[:upper:]')
    DEV_LABEL="MOTOROLA ${PRETTY_NAME} (${DEV_SLUG^^})"
else
    DEV_LABEL="MOTOROLA ${DEV_SLUG^^}"
fi

ok "Firmware Folder : $STOCK_DIR"
ok "Device Codename : $DEV_CODENAME"
ok "STOMO Device    : ${SELECTED_DEVICE:-Generic (none matched)}"

# --- Step 2: Target Android Version & Stomo Feature Selection ---
step_banner 2 "Configuring Android target & Stomo features ($DEV_LABEL)..."

# Dynamically discover supported #android_XX targets in STOMO_BASE
BASE_ANDROIDS=$(python3 - "$BASE_ZIP" << 'PYEOF'
import sys, re, zipfile
vers = set()
prefix = "data/local/STOMO_BASE/#Copia-e-cola-no-sistema-644-755/"
with zipfile.ZipFile(sys.argv[1], "r") as zf:
    for n in zf.namelist():
        if not n.startswith(prefix):
            continue
        top = n[len(prefix):].split("/", 1)[0]
        m = re.match(r"^#android_(\d+)$", top)
        if m:
            vers.add(int(m.group(1)))
if not vers:
    vers = {15, 16, 17}
print(" ".join(str(v) for v in sorted(vers)))
PYEOF
)
read -ra AVAIL_A_ARR <<< "${BASE_ANDROIDS:-15 16 17}"

# Pick default Android version: prefer 16, otherwise highest available
DEFAULT_A_IDX=1
for _ai in "${!AVAIL_A_ARR[@]}"; do
    if [ "${AVAIL_A_ARR[$_ai]}" = "16" ]; then
        DEFAULT_A_IDX=$((_ai + 1))
        break
    fi
    DEFAULT_A_IDX=$((_ai + 1))
done

ANDROID_NUM=""
if [ -n "$CLI_ANDROID" ]; then
    _REQ_A=$(printf '%s' "$CLI_ANDROID" | sed 's/^#android_//')
    case "$_REQ_A" in
        ''|*[!0-9]*) die "Invalid --android value: $CLI_ANDROID (use e.g. ${AVAIL_A_ARR[*]})" ;;
    esac
    _FOUND_A=0
    for _av in "${AVAIL_A_ARR[@]}"; do
        [ "$_av" = "$_REQ_A" ] && _FOUND_A=1
    done
    [ "$_FOUND_A" -eq 0 ] && warn "Android $_REQ_A folder (#android_${_REQ_A}) not found in Base ZIP; available: ${AVAIL_A_ARR[*]}"
    ANDROID_NUM="$_REQ_A"
elif [ "$NON_INTERACTIVE" -eq 1 ]; then
    ANDROID_NUM="${AVAIL_A_ARR[$((DEFAULT_A_IDX - 1))]}"
else
    echo "  Select Target Android Version for $DEV_LABEL:"
    for _ai in "${!AVAIL_A_ARR[@]}"; do
        _av="${AVAIL_A_ARR[$_ai]}"
        if [ "$((_ai + 1))" -eq "$DEFAULT_A_IDX" ]; then
            echo "    [$((_ai + 1))] Android $_av (Default)"
        else
            echo "    [$((_ai + 1))] Android $_av"
        fi
    done
    read -t 60 -p "  Choose [1-${#AVAIL_A_ARR[@]}] (Default $DEFAULT_A_IDX): " ANDROID_CHOICE || ANDROID_CHOICE="$DEFAULT_A_IDX"
    ANDROID_CHOICE=${ANDROID_CHOICE:-$DEFAULT_A_IDX}
    if [ "$ANDROID_CHOICE" -ge 1 ] 2>/dev/null && [ "$ANDROID_CHOICE" -le "${#AVAIL_A_ARR[@]}" ] 2>/dev/null; then
        ANDROID_NUM="${AVAIL_A_ARR[$((ANDROID_CHOICE - 1))]}"
    else
        ANDROID_NUM="${AVAIL_A_ARR[$((DEFAULT_A_IDX - 1))]}"
    fi
fi

ANDROID_VER="#android_${ANDROID_NUM}"
ok "Target Android: $ANDROID_VER"

# Inspect STOMO_BASE and STOMO_DEVICES for any NEW stage scripts or apps/overlays beyond [1]-[10]
BASE_SCAN_FILE=$(mktemp /data/local/tmp/stomo_feat.XXXXXX)
python3 - "$BASE_ZIP" "$ANDROID_VER" "$BASE_SCAN_FILE" "$DEVICES_ZIP" "${SELECTED_DEVICE:-}" << 'PYEOF'
import sys, os, re, zipfile

bpath, aver, out_file, dpath, sel_dev = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5]
exec_prefix = "data/local/STOMO_BASE/#Executaveis-755/"
copia_prefix = "data/local/STOMO_BASE/#Copia-e-cola-no-sistema-644-755/"

known_scripts = {
    "00-patch_stomo_unificado.sh",
    "01-debloater.sh",
    "02-optimizations.sh",
    "03-fix_wallpapers.sh",
}
known_apps = {
    "ColorsPackv4", "DarkPackv4", "ExpressivePackv4", "MaterialPackv4",
    "PixelBoard", "AndroidDeveloperVerifier", "AndroidDeviceConfiguration",
    "AndroidSafetyCore", "AppsSpoof", "PdfPrebuilt", "TimeWeather", "Dialer",
    "MotoAppUIRefresh", "Personalize", "LauncherConfig", "MotoLiveWallpaper3",
    "GoogleWallpapers", "PreciousStones",
}
known_overlays = {
    "NavigationBarModeGestural",
    "StomoConfigOverlayCommon.apk",
    "StomoSettingsOverlay.apk",
    "StomoSystemUioverlay.apk",
    "com.moto.launcher.stomo.apk",
    "StomoFilesoverlay.apk",
}
known_ov_prefixes = (
    "StomoDisplay", "StomoComponent", "MotoCoreSettingsExt", "StomoFont", "StomoIconShape"
)

def make_key(s):
    return re.sub(r"[^a-z0-9]+", "_", s.lower()).strip("_") or "item"

def trim_label(prefix_txt, raw_name):
    clean = re.sub(r"\.apk$|\.sh$", "", raw_name)
    lbl = f"{prefix_txt}: {clean}".replace("|", "_")
    return lbl[:36] + "…" if len(lbl) > 37 else lbl

new_scripts = []
dev_scripts = []
new_pkgs = {}

def classify_tree_entry(parts, source_tag):
    if not parts:
        return
    if parts[0].startswith("#android_"):
        if parts[0] != aver:
            return
        parts = parts[1:]
    if not parts:
        return
    part = parts[0]
    if part not in ("product", "system", "system_ext", "vendor"):
        return
    sub = parts[1:]
    if part == "system" and sub and sub[0] == "system":
        sub = sub[1:]
        base_prefix = "system/system"
    else:
        base_prefix = part
    if len(sub) < 2:
        return
    bucket, item = sub[0], sub[1]
    if not item:
        return
    if bucket in ("app", "priv-app"):
        if item in known_apps or item.startswith("PixelThemesStub"):
            return
        target = f"{base_prefix}/{bucket}/{item}"
        new_pkgs.setdefault(target, (source_tag, "App", item))
    elif bucket == "overlay":
        if item in known_overlays or item.startswith(known_ov_prefixes):
            return
        target = f"{base_prefix}/overlay/{item}"
        new_pkgs.setdefault(target, (source_tag, "Overlay", item))

with zipfile.ZipFile(bpath, "r") as zf:
    for n in zf.namelist():
        if n.startswith(exec_prefix):
            rel = n[len(exec_prefix):].strip("/")
            if rel and "/" not in rel and rel.endswith(".sh") and not rel.endswith(".bak") and rel not in known_scripts:
                new_scripts.append(rel)
        elif n.startswith(copia_prefix):
            rel = n[len(copia_prefix):].strip("/")
            if rel:
                classify_tree_entry(rel.split("/"), "New")

if sel_dev and dpath and os.path.isfile(dpath):
    dev_prefix = f"devices/{sel_dev}/"
    with zipfile.ZipFile(dpath, "r") as dzf:
        for n in dzf.namelist():
            if not n.startswith(dev_prefix):
                continue
            rel = n[len(dev_prefix):].strip("/")
            if not rel:
                continue
            if rel.endswith(".sh") and not rel.endswith(".bak"):
                dev_scripts.append(rel)
            else:
                classify_tree_entry(rel.split("/"), "Dev")

with open(out_file, "w", encoding="utf-8", newline="\n") as out:
    for sc in sorted(set(new_scripts)):
        out.write(f"SCRIPT|{make_key(sc)}|{trim_label('New Script', sc)}|{sc}\n")
    for dsc in sorted(set(dev_scripts)):
        out.write(f"DEV_SCRIPT|{make_key(os.path.basename(dsc))}|{trim_label('Dev Script', os.path.basename(dsc))}|{dsc}\n")
    for target in sorted(new_pkgs):
        src_tag, kind_lbl, item = new_pkgs[target]
        out.write(f"PKG|{make_key(item)}|{trim_label(src_tag + ' ' + kind_lbl, item)}|{target}\n")
PYEOF

EXTRA_FEAT_KIND=()
EXTRA_FEAT_KEY=()
EXTRA_FEAT_NAME=()
EXTRA_FEAT_TARGET=()
EXTRA_FEAT_VAL=()

if [ -s "$BASE_SCAN_FILE" ]; then
    while IFS='|' read -r _fk _fkey _fname _ftarget; do
        [ -n "$_fk" ] || continue
        EXTRA_FEAT_KIND+=("$_fk")
        EXTRA_FEAT_KEY+=("$_fkey")
        EXTRA_FEAT_NAME+=("$_fname")
        EXTRA_FEAT_TARGET+=("$_ftarget")
        EXTRA_FEAT_VAL+=(1)
    done < "$BASE_SCAN_FILE"
fi
rm -f "$BASE_SCAN_FILE"
BASE_SCAN_FILE=""
EXTRA_COUNT=${#EXTRA_FEAT_NAME[@]}
TOTAL_FEATS=$((10 + EXTRA_COUNT))

if [ "$EXTRA_COUNT" -gt 0 ]; then
    ok "Discovered $EXTRA_COUNT NEW Base/Device feature(s) -> added as [11-$TOTAL_FEATS] (Default: ON)"
fi

on_off() {
    if [ "$1" -eq 1 ]; then
        printf "${C_GREEN}[ON ]${C_RST}"
    else
        printf "${C_RED}[OFF]${C_RST}"
    fi
}
yes_no() {
    if [ "$1" -eq 1 ]; then echo "ON"; else echo "OFF"; fi
}
is_feat_num() {
    case "$1" in
        ''|*[!0-9]*) return 1 ;;
    esac
    [ "$1" -ge 1 ] 2>/dev/null && [ "$1" -le "$TOTAL_FEATS" ] 2>/dev/null
}
feat_name() {
    case "$1" in
        1) echo "Core System Patches" ;;
        2) echo "Remove Bloatware (+Gboard)" ;;
        3) echo "Blur, Gestures & Performance" ;;
        4) echo "Stomo System Icons & UI Look" ;;
        5) echo "Custom Fonts & Icon Shapes" ;;
        6) echo "Pixel Colors & Material Themes" ;;
        7) echo "Pixel Board App" ;;
        8) echo "Stomo Apps & Dialer" ;;
        9) echo "Stomo Wallpapers & Home Layout" ;;
        10) echo "Skip First-Boot Setup Wizard" ;;
        *)
            if is_feat_num "$1" && [ "$1" -gt 10 ]; then
                echo "${EXTRA_FEAT_NAME[$(( $1 - 11 ))]}"
            fi
            ;;
    esac
}
get_feat() {
    case "$1" in
        1) echo "$FEAT_PATCHES" ;;
        2) echo "$FEAT_DEBLOAT" ;;
        3) echo "$FEAT_OPTS" ;;
        4) echo "$FEAT_SYS_OVERLAYS" ;;
        5) echo "$FEAT_FONTS_SHAPES" ;;
        6) echo "$FEAT_PIXEL_PACKS" ;;
        7) echo "$FEAT_PIXEL_BOARD" ;;
        8) echo "$FEAT_APPS" ;;
        9) echo "$FEAT_WALLPAPERS" ;;
        10) echo "$FEAT_SKIP_SETUP" ;;
        *)
            if is_feat_num "$1" && [ "$1" -gt 10 ]; then
                echo "${EXTRA_FEAT_VAL[$(( $1 - 11 ))]}"
            fi
            ;;
    esac
}
set_feat() {
    case "$1" in
        1) FEAT_PATCHES="$2" ;;
        2) FEAT_DEBLOAT="$2" ;;
        3) FEAT_OPTS="$2" ;;
        4) FEAT_SYS_OVERLAYS="$2" ;;
        5) FEAT_FONTS_SHAPES="$2" ;;
        6) FEAT_PIXEL_PACKS="$2" ;;
        7) FEAT_PIXEL_BOARD="$2" ;;
        8) FEAT_APPS="$2" ;;
        9) FEAT_WALLPAPERS="$2" ;;
        10) FEAT_SKIP_SETUP="$2" ;;
        *)
            if is_feat_num "$1" && [ "$1" -gt 10 ]; then
                EXTRA_FEAT_VAL[$(( $1 - 11 ))]="$2"
            fi
            ;;
    esac
}
toggle_feat() {
    local cur
    cur=$(get_feat "$1")
    [ -n "$cur" ] && set_feat "$1" "$((1 - cur))"
}
feat_row() {
    local num="$1" st label
    st=$(get_feat "$num")
    label=$(feat_name "$num")
    printf "  ${C_CYAN}│${C_RST} ${C_WHITE}%-4s${C_RST} %s %-37s ${C_CYAN}│${C_RST}\n" "[$num]" "$(on_off "$st")" "$label"
}

# Apply CLI --disable / --enable against built-in or auto-discovered features
set_feat_by_cli() {
    local spec="$1" val="$2" idx
    if is_feat_num "$spec"; then
        set_feat "$spec" "$val"
        return 0
    fi
    local spec_lc
    spec_lc=$(printf '%s' "$spec" | tr '[:upper:]' '[:lower:]')
    idx=0
    while [ "$idx" -lt "$EXTRA_COUNT" ]; do
        if [ "${EXTRA_FEAT_KEY[$idx]}" = "$spec_lc" ] || [ "${EXTRA_FEAT_TARGET[$idx],,}" = "$spec_lc" ]; then
            EXTRA_FEAT_VAL[$idx]="$val"
            return 0
        fi
        idx=$((idx + 1))
    done
    warn "Unknown --disable/--enable feature '$spec' (available extra indices: 11-$TOTAL_FEATS)"
}
for _cspec in $CLI_DISABLE_LIST; do set_feat_by_cli "$_cspec" 0; done
for _cspec in $CLI_ENABLE_LIST; do set_feat_by_cli "$_cspec" 1; done

if [ "$NON_INTERACTIVE" -eq 0 ]; then
    while true; do
        echo ""
        _FS_HDR="─ Stomo Features (${DEV_SLUG} / A${ANDROID_NUM}) "
        _FS_DASH=""
        _FS_PAD=$((50 - ${#_FS_HDR}))
        [ "$_FS_PAD" -lt 1 ] && _FS_PAD=1
        _fi=0; while [ "$_fi" -lt "$_FS_PAD" ]; do _FS_DASH="${_FS_DASH}─"; _fi=$((_fi + 1)); done
        printf "  ${C_CYAN}┌%s%s┐${C_RST}\n" "$_FS_HDR" "$_FS_DASH"
        _fn=1
        while [ "$_fn" -le "$TOTAL_FEATS" ]; do
            feat_row "$_fn"
            _fn=$((_fn + 1))
        done
        printf "  ${C_CYAN}└──────────────────────────────────────────────────┘${C_RST}\n"
        printf "  ${C_YELLOW}Tips:${C_RST} ${C_CYAN}9${C_RST} Y/N prompt | ${C_CYAN}9 n${C_RST} quick OFF | ${C_CYAN}1,2,3,10${C_RST} multi\n"
        printf "  ${C_MAG}[S]${C_RST} Step Y/N  ${C_GREEN}[A]${C_RST} All ON  ${C_RED}[N]${C_RST} All OFF  ${C_YELLOW}[Enter]${C_RST} Go\n"
        read -t 120 -p "  » Selection: " FEAT_INPUT || FEAT_INPUT=""
        [ -z "$FEAT_INPUT" ] && break

        FEAT_INPUT_NORM=$(printf '%s' "$FEAT_INPUT" | tr ',' ' ')
        read -ra _FEAT_TOKS <<< "$FEAT_INPUT_NORM"
        [ "${#_FEAT_TOKS[@]}" -eq 0 ] && break

        if [ "${#_FEAT_TOKS[@]}" -eq 1 ]; then
            case "${_FEAT_TOKS[0]}" in
                c|C|go|GO) break ;;
                a|A|all|ALL|d|D|def|DEF)
                    _i=1; while [ "$_i" -le "$TOTAL_FEATS" ]; do set_feat "$_i" 1; _i=$((_i + 1)); done
                    ok "All $TOTAL_FEATS features set to ON (default)."
                    continue
                    ;;
                n|N|none|NONE)
                    _i=1; while [ "$_i" -le "$TOTAL_FEATS" ]; do set_feat "$_i" 0; _i=$((_i + 1)); done
                    ok "All $TOTAL_FEATS features set to OFF."
                    continue
                    ;;
                s|S|single|SINGLE|yn|YN)
                    echo ""
                    info "Step-by-Step Feature Selection (Y=ON, N=OFF, Enter=keep current):"
                    _i=1
                    while [ "$_i" -le "$TOTAL_FEATS" ]; do
                        _cur=$(get_feat "$_i")
                        _yn_cur=$(yes_no "$_cur")
                        _fname=$(feat_name "$_i")
                        read -t 120 -p "  [$_i/$TOTAL_FEATS] $_fname (now $_yn_cur) [Y/n/Enter=keep]: " _YN_ANS || _YN_ANS=""
                        case "$_YN_ANS" in
                            y|Y|yes|YES|on|ON|1) set_feat "$_i" 1 ;;
                            n|N|no|NO|off|OFF|0) set_feat "$_i" 0 ;;
                        esac
                        _i=$((_i + 1))
                    done
                    ok "Step-by-step selection updated. Review above & press [Enter] to Go."
                    continue
                    ;;
            esac
        fi

        # Support direct '<num> y/n' (e.g. '9 n', '11 n', '9y', '11n')
        if [ "${#_FEAT_TOKS[@]}" -eq 2 ] && is_feat_num "${_FEAT_TOKS[0]}"; then
            case "${_FEAT_TOKS[1]}" in
                y|Y|yes|YES|on|ON)
                    set_feat "${_FEAT_TOKS[0]}" 1
                    ok "[${_FEAT_TOKS[0]}] $(feat_name "${_FEAT_TOKS[0]}") -> ON"
                    continue
                    ;;
                n|N|no|NO|off|OFF)
                    set_feat "${_FEAT_TOKS[0]}" 0
                    ok "[${_FEAT_TOKS[0]}] $(feat_name "${_FEAT_TOKS[0]}") -> OFF"
                    continue
                    ;;
            esac
        elif [ "${#_FEAT_TOKS[@]}" -eq 1 ]; then
            case "${_FEAT_TOKS[0]}" in
                *[yY])
                    _n="${_FEAT_TOKS[0]%[yY]}"
                    if is_feat_num "$_n"; then
                        set_feat "$_n" 1
                        ok "[$_n] $(feat_name "$_n") -> ON"
                        continue
                    fi
                    ;;
                *[nN])
                    _n="${_FEAT_TOKS[0]%[nN]}"
                    if is_feat_num "$_n"; then
                        set_feat "$_n" 0
                        ok "[$_n] $(feat_name "$_n") -> OFF"
                        continue
                    fi
                    ;;
            esac
        fi

        _MODE="auto"
        _START_IDX=0
        case "${_FEAT_TOKS[0]}" in
            t|T|toggle|TOGGLE) _MODE="toggle"; _START_IDX=1 ;;
        esac

        _PLAIN_NUMS=()
        _MOD_OPS=()
        _BAD_TOKS=()
        _ti=$_START_IDX
        while [ "$_ti" -lt "${#_FEAT_TOKS[@]}" ]; do
            tok="${_FEAT_TOKS[$_ti]}"
            _ti=$((_ti + 1))
            if is_feat_num "$tok"; then
                _PLAIN_NUMS+=("$tok")
            else
                case "$tok" in
                    +*)
                        _n="${tok#+}"
                        if is_feat_num "$_n"; then _MOD_OPS+=("+$_n"); else _BAD_TOKS+=("$tok"); fi
                        ;;
                    -*)
                        _n="${tok#-}"
                        if is_feat_num "$_n"; then _MOD_OPS+=("-$_n"); else _BAD_TOKS+=("$tok"); fi
                        ;;
                    *-*)
                        _s="${tok%-*}"
                        _e="${tok#*-}"
                        if is_feat_num "$_s" && is_feat_num "$_e" && [ "$_s" -le "$_e" ]; then
                            _k="$_s"
                            while [ "$_k" -le "$_e" ]; do
                                _PLAIN_NUMS+=("$_k")
                                _k=$((_k + 1))
                            done
                        else
                            _BAD_TOKS+=("$tok")
                        fi
                        ;;
                    *)
                        _BAD_TOKS+=("$tok")
                        ;;
                esac
            fi
        done

        if [ "${#_BAD_TOKS[@]}" -gt 0 ]; then
            for _b in "${_BAD_TOKS[@]}"; do
                warn "Unknown option: $_b (use 1-$TOTAL_FEATS, 9 n, 1,2,3,10, 1-$TOTAL_FEATS, S, A, N, Enter)"
            done
        else
            if [ "${#_MOD_OPS[@]}" -gt 0 ]; then
                for _m in "${_MOD_OPS[@]}"; do
                    case "$_m" in
                        +*) set_feat "${_m#+}" 1 ;;
                        -*) set_feat "${_m#-}" 0 ;;
                    esac
                done
            fi

            if [ "${#_PLAIN_NUMS[@]}" -eq 1 ] && [ "${#_MOD_OPS[@]}" -eq 0 ] && [ "$_MODE" != "toggle" ]; then
                _sn="${_PLAIN_NUMS[0]}"
                _sn_name=$(feat_name "$_sn")
                _sn_cur=$(yes_no "$(get_feat "$_sn")")
                read -t 120 -p "  » [$_sn] $_sn_name (now $_sn_cur) -> Enable? [Y=ON / N=OFF / Enter=Toggle]: " _YN_ONE || _YN_ONE=""
                case "$_YN_ONE" in
                    y|Y|yes|YES|on|ON|1) set_feat "$_sn" 1 ;;
                    n|N|no|NO|off|OFF|0) set_feat "$_sn" 0 ;;
                    *) toggle_feat "$_sn" ;;
                esac
            elif [ "$_MODE" = "toggle" ] && [ "${#_PLAIN_NUMS[@]}" -gt 0 ]; then
                for _n in "${_PLAIN_NUMS[@]}"; do
                    toggle_feat "$_n"
                done
            elif [ "${#_PLAIN_NUMS[@]}" -gt 1 ] || { [ "${#_PLAIN_NUMS[@]}" -ge 1 ] && [ "${#_MOD_OPS[@]}" -gt 0 ]; }; then
                if [ "${#_PLAIN_NUMS[@]}" -gt 1 ]; then
                    _i=1; while [ "$_i" -le "$TOTAL_FEATS" ]; do set_feat "$_i" 0; _i=$((_i + 1)); done
                fi
                for _n in "${_PLAIN_NUMS[@]}"; do
                    set_feat "$_n" 1
                done
                ok "Selected ON: ${_PLAIN_NUMS[*]} (press [Enter] to start or edit)"
            fi
        fi
    done
fi

_EXTRA_SUMMARY=""
_ei=0
while [ "$_ei" -lt "$EXTRA_COUNT" ]; do
    _EXTRA_SUMMARY="${_EXTRA_SUMMARY} ${EXTRA_FEAT_KEY[$_ei]}=$(yes_no "${EXTRA_FEAT_VAL[$_ei]}")"
    _ei=$((_ei + 1))
done
info "Selected Features: system_patches=$(yes_no "$FEAT_PATCHES") remove_bloat=$(yes_no "$FEAT_DEBLOAT") performance_blur=$(yes_no "$FEAT_OPTS") system_icons=$(yes_no "$FEAT_SYS_OVERLAYS") fonts_shapes=$(yes_no "$FEAT_FONTS_SHAPES") pixel_themes=$(yes_no "$FEAT_PIXEL_PACKS") pixel_board=$(yes_no "$FEAT_PIXEL_BOARD") stomo_apps=$(yes_no "$FEAT_APPS") wallpapers=$(yes_no "$FEAT_WALLPAPERS") skip_setup=$(yes_no "$FEAT_SKIP_SETUP")${_EXTRA_SUMMARY}"

PROJECT_NAME="DNA_${DEV_SLUG}"
DNA_WORK_ROOT="/data/DNA"
WORK_DATA="$DNA_WORK_ROOT/$PROJECT_NAME"
OUTPUT_DIR="${CLI_OUT_DIR:-$INPUT_DIR}/STOMO_OUTPUT_${DEV_SLUG}_A${ANDROID_NUM}"

mkdir -p "$DNA_WORK_ROOT"
OTHER_DNA=$(find "$DNA_WORK_ROOT" -mindepth 1 -maxdepth 1 -type d ! -name "$PROJECT_NAME" 2>/dev/null || true)
if [ -n "$OTHER_DNA" ]; then
    warn "Other folders exist in $DNA_WORK_ROOT:"
    printf '%s\n' "$OTHER_DNA" | sed 's/^/      /'
    warn "Note: #Executaveis-755 scripts scan all of $DNA_WORK_ROOT. Remove unrelated folders if unintended."
fi

rm -rf "$WORK_DATA" "$OUTPUT_DIR"
mkdir -p "$WORK_DATA/extracted_imgs" "$WORK_DATA/config" "$OUTPUT_DIR"

# --- Step 3: Setup Toolchain from DNA APK inside STOMO_BASE ---
step_banner 3 "Setting up native build toolchain..."

TOOL_DIR="/data/local/tmp/stomo_tools"
mkdir -p "$TOOL_DIR"
BASE_STAMP=$(python3 - "$BASE_ZIP" << 'PYEOF'
import os, sys
st = os.stat(sys.argv[1])
print(f"{os.path.basename(sys.argv[1])}:{int(st.st_mtime)}:{st.st_size}")
PYEOF
)
NEED_TOOLS=0
for req_bin in simg2img img2simg extract.erofs mkfs.erofs mke2fs e2fsdroid resize2fs extract.f2fs; do
    [ -x "$TOOL_DIR/$req_bin" ] || { NEED_TOOLS=1; break; }
done
if [ ! -f "$TOOL_DIR/.base_stamp" ] || [ "$(cat "$TOOL_DIR/.base_stamp" 2>/dev/null || true)" != "$BASE_STAMP" ]; then
    NEED_TOOLS=1
fi

if [ "$NEED_TOOLS" -eq 1 ]; then
    info "Extracting native ARM64 tools into $TOOL_DIR..."
    rm -f "$TOOL_DIR"/*.apk
    unzip_progress "$BASE_ZIP" "$TOOL_DIR" "DNA APK" "--flat *DNA*.apk"
    DNA_APK=$(ls -1 "$TOOL_DIR"/*DNA*.apk 2>/dev/null | head -n 1 || true)
    [ -n "$DNA_APK" ] && [ -f "$DNA_APK" ] || die "Could not find DNA APK inside $(basename "$BASE_ZIP")."
    unzip_progress "$DNA_APK" "$TOOL_DIR" "Native Tools" "--flat assets/tools/simg2img assets/tools/img2simg assets/tools/extract.erofs assets/tools/mkfs.erofs assets/tools/extract.f2fs assets/tools/mkfs.f2fs assets/tools/sload_f2fs assets/tools/mke2fs assets/tools/e2fsdroid assets/tools/resize2fs assets/tools/patch_vbmeta assets/tools/lpmake"
    rm -f "$DNA_APK"
    chmod -R 755 "$TOOL_DIR" 2>/dev/null || true
    printf '%s\n' "$BASE_STAMP" > "$TOOL_DIR/.base_stamp"
fi

export PATH="$TOOL_DIR:/apex/com.android.art/bin:/system/bin:/system/xbin:$PATH"
ZIP_CMD=""
ok "Toolchain ready in $TOOL_DIR"

# --- Step 4: Deploy STOMO_BASE & Selected Device Overlay (Dynamic Extract) ---
step_banner 4 "Deploying STOMO_BASE & ${SELECTED_DEVICE:-generic} overlay to /data/local/..."

BASE_DATA="/data/local/STOMO_BASE"
BASE_STAGE="/data/local/tmp/stomo_base_stage"
rm -rf "$BASE_DATA" "$BASE_STAGE"
mkdir -p "$BASE_DATA" "$BASE_STAGE"

# Dynamically detect all top-level partitions/folders in STOMO_BASE (excluding unselected #android_XX versions)
BASE_EXTRACT_PATS=$(python3 - "$BASE_ZIP" "$ANDROID_VER" << 'PYEOF'
import sys, zipfile
zpath, aver = sys.argv[1], sys.argv[2]
prefix = "data/local/STOMO_BASE/#Copia-e-cola-no-sistema-644-755/"
pats = {"data/local/STOMO_BASE/#Executaveis-755/*"}
with zipfile.ZipFile(zpath, "r") as zf:
    for n in zf.namelist():
        if not n.startswith(prefix):
            continue
        rest = n[len(prefix):]
        top = rest.split("/", 1)[0]
        if not top:
            continue
        if top.startswith("#android_") and top != aver:
            continue
        pats.add(f"{prefix}{top}/*")
print(" ".join(sorted(pats)))
PYEOF
)

unzip_progress "$BASE_ZIP" "$BASE_STAGE" "STOMO_BASE" "$BASE_EXTRACT_PATS"

if [ -d "$BASE_STAGE/data/local/STOMO_BASE" ]; then
    mv "$BASE_STAGE/data/local/STOMO_BASE/"* "$BASE_DATA/"
    rm -rf "$BASE_STAGE"
else
    rm -rf "$BASE_STAGE"
    die "Unexpected structure inside $(basename "$BASE_ZIP"): data/local/STOMO_BASE not found."
fi

COPIA_DIR="$BASE_DATA/#Copia-e-cola-no-sistema-644-755"
EXEC_DIR="$BASE_DATA/#Executaveis-755"
[ -d "$COPIA_DIR" ] || die "Missing $COPIA_DIR after extracting STOMO_BASE."
[ -d "$EXEC_DIR" ] || die "Missing $EXEC_DIR after extracting STOMO_BASE."

DEVICES_ROOT="$COPIA_DIR/devices"
if [ -n "$SELECTED_DEVICE" ]; then
    # Extract ONLY the selected device instead of all 4+ GB of other devices
    unzip_progress "$DEVICES_ZIP" "$COPIA_DIR" "Device ($SELECTED_DEVICE)" "devices/${SELECTED_DEVICE}/*"
fi

# Apply exact permissions required by Stomo Base (#Copia-e-cola-no-sistema-644-755 / #Executaveis-755)
info "Applying ownership (root:root) and permissions (644 overlays / 755 dirs & executables)..."
chown -R root:root "$BASE_DATA"
find "$BASE_DATA" -type d -exec chmod 755 {} +
find "$COPIA_DIR" -type f -exec chmod 644 {} +
chmod 755 "$EXEC_DIR"/* 2>/dev/null || true
[ -x "$EXEC_DIR/zip" ] && ZIP_CMD="$EXEC_DIR/zip"
rm -rf "$EXEC_DIR/BACKUP_ORIGINAL"

ok "STOMO_BASE and ${SELECTED_DEVICE:-generic} overlay deployed cleanly."

# --- Step 5: Merge Sparsechunks & Unpack Super Partition ---
step_banner 5 "Merging sparsechunks & unpacking super partition..."

SUPER_RAW="$WORK_DATA/extracted_imgs/super.raw"
if [ -f "$STOCK_DIR/super.img" ]; then
    info "Checking existing super.img..."
    SUPER_MAGIC=$(dd if="$STOCK_DIR/super.img" bs=4 count=1 2>/dev/null | od -An -tx1 | tr -d ' \n')
    if [ "$SUPER_MAGIC" = "3aff26ed" ]; then
        info "Stock super.img is sparse; converting to super.raw..."
        simg2img "$STOCK_DIR/super.img" "$SUPER_RAW"
    else
        cp -f "$STOCK_DIR/super.img" "$SUPER_RAW"
    fi
else
    info "Merging sparsechunks (numerical order) into super.raw..."
    simg2img "${SPARSE_CHUNKS_ARR[@]}" "$SUPER_RAW"
fi

[ -s "$SUPER_RAW" ] || die "Failed to create super.raw! Check storage space and stock sparsechunks."
SUPER_RAW_MB=$(du -m "$SUPER_RAW" | awk '{print $1}')
ok "Merged super.raw (${SUPER_RAW_MB} MB)"

PARTITIONS="product system system_ext vendor"
EXTRA_DYNAMIC_PARTS="vendor_dlkm system_dlkm odm odm_dlkm"
LPUNPACK_BIN=""
if command -v lpunpack >/dev/null 2>&1; then
    LPUNPACK_BIN="lpunpack"
elif [ -x "/system/bin/lpunpack" ]; then
    LPUNPACK_BIN="/system/bin/lpunpack"
elif [ -x "$TOOL_DIR/lpunpack" ]; then
    LPUNPACK_BIN="$TOOL_DIR/lpunpack"
fi

info "Unpacking dynamic partitions (product, system, system_ext, vendor + stock *_dlkm/odm)..."
if [ -n "$LPUNPACK_BIN" ]; then
    "$LPUNPACK_BIN" "$SUPER_RAW" "$WORK_DATA/extracted_imgs"
else
    # Built-in pure-Python AOSP liblp super unpacker (no external lpunpack or DNA DRM binary needed)
    python3 - "$SUPER_RAW" "$WORK_DATA/extracted_imgs" << 'PYEOF'
import sys, os, struct, shutil

super_path, out_dir = sys.argv[1], sys.argv[2]
os.makedirs(out_dir, exist_ok=True)
wanted = {"product", "system", "system_ext", "vendor", "vendor_dlkm", "system_dlkm", "odm", "odm_dlkm"}
SECTOR_SIZE = 512
LP_HEADER_MAGIC = 0x414C5030  # '0PLA' little-endian

with open(super_path, "rb") as f:
    # Locate primary LpMetadataHeader (normally at 8192 = 4096 reserved + 4096 geometry)
    hdr_off = None
    for cand in (8192, 4096, 12288, 16384):
        f.seek(cand)
        buf = f.read(4)
        if len(buf) == 4 and struct.unpack("<I", buf)[0] == LP_HEADER_MAGIC:
            hdr_off = cand
            break
    if hdr_off is None:
        raise SystemExit("LpMetadataHeader magic (0x414C5030) not found in super.raw!")

    f.seek(hdr_off)
    hdr = f.read(128)
    magic, maj, minv, hdr_size = struct.unpack_from("<IHHI", hdr, 0)
    tables_size = struct.unpack_from("<I", hdr, 44)[0]
    p_off, p_num, p_esz = struct.unpack_from("<III", hdr, 80)
    e_off, e_num, e_esz = struct.unpack_from("<III", hdr, 92)

    f.seek(hdr_off + hdr_size)
    tables = f.read(tables_size)

    partitions = []
    for i in range(p_num):
        base = p_off + i * p_esz
        raw_name, attrs, first_ext, num_ext, grp_idx = struct.unpack_from("<36sIIII", tables, base)
        name = raw_name.split(b"\x00", 1)[0].decode("ascii", errors="ignore")
        if num_ext == 0:
            continue
        base_name = name[:-2] if name.endswith(("_a", "_b")) else name
        if base_name in wanted:
            partitions.append((name, base_name, first_ext, num_ext))

    if not partitions:
        raise SystemExit("No product/system/system_ext/vendor partitions with data found in super.raw!")

    # Prefer unsuffixed or _a slot first when both _a and _b contain extents
    partitions.sort(key=lambda x: (0 if not x[0].endswith("_b") else 1, x[0]))
    seen_base = {}
    selected = []
    for name, base_name, first_ext, num_ext in partitions:
        if base_name in seen_base:
            continue
        seen_base[base_name] = name
        selected.append((name, base_name, first_ext, num_ext))

    total_bytes = 0
    part_extents = []
    for name, base_name, first_ext, num_ext in selected:
        exts = []
        p_bytes = 0
        for ei in range(first_ext, first_ext + num_ext):
            eb = e_off + ei * e_esz
            num_sec, ttype, tdata, tsrc = struct.unpack_from("<QIQI", tables, eb)
            exts.append((num_sec, ttype, tdata))
            p_bytes += num_sec * SECTOR_SIZE
        total_bytes += p_bytes
        part_extents.append((name, base_name, exts, p_bytes))

    done_bytes = 0
    chunk = 4 * 1024 * 1024
    zero_buf = b"\x00" * chunk
    total_bytes = total_bytes or 1
    is_tty = sys.stdout.isatty()
    cols = max(44, shutil.get_terminal_size((68, 24)).columns - 1)

    for name, base_name, exts, _ in part_extents:
        out_img = os.path.join(out_dir, f"{base_name}.img")
        with open(out_img, "wb") as out:
            for num_sec, ttype, tdata in exts:
                rem = num_sec * SECTOR_SIZE
                if ttype == 0:  # LP_TARGET_TYPE_LINEAR
                    f.seek(tdata * SECTOR_SIZE)
                    while rem > 0:
                        data = f.read(min(chunk, rem))
                        if not data:
                            raise SystemExit(f"Unexpected EOF reading {name} from super.raw")
                        out.write(data)
                        rem -= len(data)
                        done_bytes += len(data)
                        pct = min(100, int(done_bytes * 100 / total_bytes))
                        filled = int(pct * 16 / 100)
                        bar = "█" * filled + "░" * (16 - filled)
                        prefix_s = "  › Super "
                        mid_s = f" {pct:3d}% | {done_bytes/(1024*1024):,.0f}/{total_bytes/(1024*1024):,.0f}MB | "
                        nm_s = f"{base_name}.img"[:max(4, cols - len(prefix_s) - 18 - len(mid_s))]
                        plain = f"{prefix_s}[{bar}]{mid_s}{nm_s}"
                        if is_tty:
                            bar_c = f"\033[1;92m{'█' * filled}\033[0;37m{'░' * (16 - filled)}\033[1;96m"
                            sys.stdout.write(f"\033[2K\r\033[1;96m{prefix_s}[{bar_c}] \033[1;93m{pct:3d}% \033[0;37m| {done_bytes/(1024*1024):,.0f}/{total_bytes/(1024*1024):,.0f}MB | \033[0;96m{nm_s}\033[0m")
                        else:
                            sys.stdout.write(f"\r{plain[:cols]}")
                        sys.stdout.flush()
                elif ttype == 1:  # LP_TARGET_TYPE_ZERO
                    while rem > 0:
                        w = min(chunk, rem)
                        out.write(zero_buf[:w])
                        rem -= w
                        done_bytes += w
                else:
                    raise SystemExit(f"Unsupported extent target_type={ttype} for {name}")
    if is_tty:
        sys.stdout.write(f"\033[2K\r\033[1;92m  ✓ Super [████████████████] \033[1;93m100% \033[0;97m| {total_bytes/(1024*1024):,.0f} MB | {len(part_extents)} partitions\033[0m\n")
    else:
        sys.stdout.write(f"\r  ✓ Super [████████████████] 100% | {total_bytes/(1024*1024):,.0f} MB | {len(part_extents)} partitions\n")
    sys.stdout.flush()
PYEOF
fi

for part in $PARTITIONS; do
    if [ -f "$WORK_DATA/extracted_imgs/${part}_a.img" ] && [ ! -f "$WORK_DATA/extracted_imgs/${part}.img" ]; then
        mv -f "$WORK_DATA/extracted_imgs/${part}_a.img" "$WORK_DATA/extracted_imgs/${part}.img"
    elif [ -f "$WORK_DATA/extracted_imgs/${part}_b.img" ] && [ ! -f "$WORK_DATA/extracted_imgs/${part}.img" ]; then
        mv -f "$WORK_DATA/extracted_imgs/${part}_b.img" "$WORK_DATA/extracted_imgs/${part}.img"
    fi
    [ -f "$WORK_DATA/extracted_imgs/${part}.img" ] || die "Partition ${part}.img was not found in super!"
    sz_mb=$(du -m "$WORK_DATA/extracted_imgs/${part}.img" | awk '{print $1}')
    ok "Extracted ${part}.img (${sz_mb} MB)"
done

# Preserve extra stock dynamic partitions (e.g. vendor_dlkm, system_dlkm, odm) as sparse .img in OUTPUT_DIR
for extra in $EXTRA_DYNAMIC_PARTS; do
    if [ -f "$WORK_DATA/extracted_imgs/${extra}_a.img" ] && [ ! -f "$WORK_DATA/extracted_imgs/${extra}.img" ]; then
        mv -f "$WORK_DATA/extracted_imgs/${extra}_a.img" "$WORK_DATA/extracted_imgs/${extra}.img"
    elif [ -f "$WORK_DATA/extracted_imgs/${extra}_b.img" ] && [ ! -f "$WORK_DATA/extracted_imgs/${extra}.img" ]; then
        mv -f "$WORK_DATA/extracted_imgs/${extra}_b.img" "$WORK_DATA/extracted_imgs/${extra}.img"
    fi
    extra_src="$WORK_DATA/extracted_imgs/${extra}.img"
    if [ -s "$extra_src" ]; then
        extra_magic=$(dd if="$extra_src" bs=4 count=1 2>/dev/null | od -An -tx1 | tr -d ' \n')
        if [ "$extra_magic" = "3aff26ed" ]; then
            mv -f "$extra_src" "$OUTPUT_DIR/${extra}.img"
        elif [ -x "$TOOL_DIR/img2simg" ] && "$TOOL_DIR/img2simg" "$extra_src" "$OUTPUT_DIR/${extra}.img" 2>/dev/null; then
            rm -f "$extra_src"
        else
            mv -f "$extra_src" "$OUTPUT_DIR/${extra}.img"
        fi
        ex_mb=$(du -m "$OUTPUT_DIR/${extra}.img" | awk '{print $1}')
        ok "Included stock dynamic ${extra}.img (${ex_mb} MB)"
    fi
done

# Free raw super and any leftover non-working images to save space
rm -f "$SUPER_RAW"
for f in "$WORK_DATA/extracted_imgs"/*.img; do
    [ -e "$f" ] || continue
    bn=$(basename "$f" .img)
    case " $PARTITIONS " in
        *" $bn "*) ;;
        *) rm -f "$f" ;;
    esac
done

# --- Step 6: Detect Filesystem & Unpack Partitions (Preserving SELinux Contexts & Configs) ---
step_banner 6 "Unpacking partition filesystems (EROFS / EXT4 / F2FS)..."

detect_fs_type() {
    local img="$1" magic_erofs magic_ext4
    magic_erofs=$(dd if="$img" bs=1 skip=1024 count=4 2>/dev/null | od -An -tx1 | tr -d ' \n')
    if [ "$magic_erofs" = "e2e1f5e0" ]; then
        echo "erofs"; return
    elif [ "$magic_erofs" = "1020f5f2" ]; then
        echo "f2fs"; return
    fi
    magic_ext4=$(dd if="$img" bs=1 skip=1080 count=2 2>/dev/null | od -An -tx1 | tr -d ' \n')
    if [ "$magic_ext4" = "53ef" ]; then
        echo "ext4"; return
    fi
    echo "unknown"
}

capture_mounted_metadata() {
    local mnt_dir="$1" part="$2" cfg_dir="$3"
    python3 - "$mnt_dir" "$part" "$cfg_dir" << 'PYEOF'
import sys, os, stat, re

mnt, part, cfg_dir = sys.argv[1], sys.argv[2], sys.argv[3]
os.makedirs(cfg_dir, exist_ok=True)
fs_cfg = os.path.join(cfg_dir, f"{part}_fs_config")
fc_file = os.path.join(cfg_dir, f"{part}_file_contexts")

fc_lines = []
fs_lines = ["/ 0 0 0755"]
is_sar = (part == "system" and os.path.isdir(os.path.join(mnt, "system")))
for root, dirs, files in os.walk(mnt, topdown=True):
    for name in dirs + files:
        full = os.path.join(root, name)
        rel = os.path.relpath(full, mnt).replace("\\", "/")
        st = os.lstat(full)
        mode = stat.S_IMODE(st.st_mode)
        fs_path = rel if is_sar else f"{part}/{rel}"
        fs_lines.append(f"{fs_path} {st.st_uid} {st.st_gid} {mode:04o}")
        try:
            ctx = os.getxattr(full, b"security.selinux").rstrip(b"\x00").decode("utf-8", errors="ignore")
            if ctx:
                fc_lines.append(f"{re.escape('/' + fs_path)} {ctx}")
        except OSError:
            pass

with open(fs_cfg, "w", newline="\n") as f:
    f.write("\n".join(fs_lines) + "\n")
with open(fc_file, "w", newline="\n") as f:
    f.write("\n".join(fc_lines) + "\n")
PYEOF
}

declare -A PART_FS
declare -A ORIG_RAW_MB

idx=0
for part in $PARTITIONS; do
    idx=$((idx + 1))
    img="$WORK_DATA/extracted_imgs/${part}.img"
    ORIG_RAW_MB[$part]=$(du -m "$img" | awk '{print $1}')
    fs_type=$(detect_fs_type "$img")
    [ "$fs_type" = "unknown" ] && fs_type="erofs"
    PART_FS[$part]="$fs_type"

    info "[$idx/4] Unpacking ${part}.img (detected: ${fs_type}, ${ORIG_RAW_MB[$part]} MB)..."

    if [ "$fs_type" = "erofs" ]; then
        tmp_u="$WORK_DATA/_unpack_tmp"
        rm -rf "$tmp_u"
        mkdir -p "$tmp_u"
        if [ -x "$TOOL_DIR/extract.erofs" ]; then
            "$TOOL_DIR/extract.erofs" -i "$img" -x -o "$tmp_u" >/dev/null
        elif command -v fsck.erofs >/dev/null 2>&1; then
            fsck.erofs --extract="$tmp_u/$part" "$img" >/dev/null
        else
            die "No extract.erofs or fsck.erofs available to unpack $part.img"
        fi

        # Normalize extracted directory (avoid nested $part/$part)
        if [ -d "$tmp_u/$part" ]; then
            mv -f "$tmp_u/$part" "$WORK_DATA/$part"
        else
            mkdir -p "$WORK_DATA/$part"
            mv -f "$tmp_u"/* "$WORK_DATA/$part/" 2>/dev/null || true
        fi
        if [ -d "$tmp_u/config" ]; then
            cp -af "$tmp_u/config/." "$WORK_DATA/config/"
        elif [ -d "$WORK_DATA/$part/config" ]; then
            cp -af "$WORK_DATA/$part/config/." "$WORK_DATA/config/"
            rm -rf "$WORK_DATA/$part/config"
        fi
        rm -rf "$tmp_u"
    elif [ "$fs_type" = "ext4" ]; then
        mnt_dir="$WORK_DATA/_mnt_$part"
        mkdir -p "$mnt_dir" "$WORK_DATA/$part"
        mount -o loop,ro "$img" "$mnt_dir" || die "Failed to loop-mount ext4 $part.img"
        capture_mounted_metadata "$mnt_dir" "$part" "$WORK_DATA/config" || true
        cp -a "$mnt_dir/." "$WORK_DATA/$part/"
        umount "$mnt_dir"
        rmdir "$mnt_dir" 2>/dev/null || true
    elif [ "$fs_type" = "f2fs" ]; then
        mkdir -p "$WORK_DATA/$part"
        if [ -x "$TOOL_DIR/extract.f2fs" ]; then
            "$TOOL_DIR/extract.f2fs" "$img" -o "$WORK_DATA/$part" >/dev/null
        else
            mnt_dir="$WORK_DATA/_mnt_$part"
            mkdir -p "$mnt_dir"
            mount -o loop,ro "$img" "$mnt_dir" || die "Failed to unpack f2fs $part.img"
            capture_mounted_metadata "$mnt_dir" "$part" "$WORK_DATA/config" || true
            cp -a "$mnt_dir/." "$WORK_DATA/$part/"
            umount "$mnt_dir"
            rmdir "$mnt_dir" 2>/dev/null || true
        fi
    fi

    rm -f "$img"
    ok "Unpacked $part ($fs_type)"
done
rm -rf "$WORK_DATA/extracted_imgs"

# --- Step 7: Run Base Modifications (Stages 1 to 3) ---
step_banner 7 "Running Stomo patch scripts (Stages 1-3)..."

# Ensure patched services.jar/framework.jar clear stale prebuilt .odex/.vdex/.art caches,
# honor Gboard preservation & stock wallpapers preservation, and set requested UI locale.
if [ -f "$EXEC_DIR/00-patch_stomo_unificado.sh" ]; then
    sed -i 's/^LIMPAR_CACHE_COMPILADA=0/LIMPAR_CACHE_COMPILADA=1/' "$EXEC_DIR/00-patch_stomo_unificado.sh" 2>/dev/null || true
fi
if [ -f "$EXEC_DIR/01-debloater.sh" ]; then
    if [ "$DEBLOAT_GBOARD" -eq 0 ]; then
        sed -i 's/^LatinImeGoogle$/#LatinImeGoogle/' "$EXEC_DIR/01-debloater.sh" 2>/dev/null || true
    fi
    if [ "$FEAT_WALLPAPERS" -eq 0 ]; then
        sed -i 's/^\(MotoLiveWallpaper3Prebuilt-.*\)/#\1/' "$EXEC_DIR/01-debloater.sh" 2>/dev/null || true
    fi
fi
if [ -f "$EXEC_DIR/02-optimizations.sh" ]; then
    if [ -n "${CLI_LOCALE:-}" ]; then
        sed -i "s/^ro\\.product\\.locale=.*/ro.product.locale=${CLI_LOCALE}/" "$EXEC_DIR/02-optimizations.sh" 2>/dev/null || true
    fi
    if [ "$FEAT_SKIP_SETUP" -eq 1 ]; then
        sed -i 's/^ro\.setupwizard\.mode=.*/ro.setupwizard.mode=DISABLED/' "$EXEC_DIR/02-optimizations.sh" 2>/dev/null || true
    fi
fi

run_exec_stage() {
    local script_name="$1"
    local log_file="${2:-}"
    local stage_path="$EXEC_DIR/$script_name"
    [ -f "$stage_path" ] || die "Missing Stomo stage script: $stage_path"
    info "Executing $script_name..."
    (
        cd "$EXEC_DIR" || exit 1
        # Run in clean Android system-like environment so Termux LD_LIBRARY_PATH never breaks dalvikvm
        unset LD_LIBRARY_PATH LD_PRELOAD
        export PATH="/apex/com.android.art/bin:/system/bin:/system/xbin:$TOOL_DIR:$PATH"
        export ANDROID_ROOT="${ANDROID_ROOT:-/system}"
        export ANDROID_DATA="${ANDROID_DATA:-/data}"
        if [ -n "$log_file" ]; then
            sh "./$script_name" 2>&1 | tee "$log_file"
            exit "${PIPESTATUS[0]}"
        else
            sh "./$script_name"
        fi
    ) || die "$script_name failed! Aborting build."
    ok "Finished $script_name"
}

if [ "$FEAT_PATCHES" -eq 1 ]; then
    PATCH_LOG="$WORK_DATA/_patch_unificado.log"
    run_exec_stage "00-patch_stomo_unificado.sh" "$PATCH_LOG"
    if [ -f "$PATCH_LOG" ] && grep -q "Concluido: 0 ok" "$PATCH_LOG"; then
        warn "00-patch_stomo_unificado.sh did not patch services.jar/framework.jar (stock jars may be odexed)."
        warn "Overlay/UI/theme features will still be applied in Step 8."
    fi
    # Clear boot-framework*.art/.oat/.vdex only if framework.jar itself was actually patched (backup exists)
    if [ -d "$EXEC_DIR/BACKUP_ORIGINAL" ] && [ -n "$(find "$EXEC_DIR/BACKUP_ORIGINAL" -maxdepth 2 -type f -name '*framework.jar*' 2>/dev/null | head -n 1)" ]; then
        FW_CLEANED=0
        while IFS= read -r _fc; do
            rm -f "$_fc" 2>/dev/null || true
            FW_CLEANED=$((FW_CLEANED + 1))
        done < <(find "$WORK_DATA" \( -name "framework.jar.fsv_meta" -o -name "framework.odex*" -o -name "framework.vdex*" -o -name "framework.art*" -o -name "boot-framework.*" -o -name "boot-framework-*" \) 2>/dev/null)
        [ "$FW_CLEANED" -gt 0 ] && ok "Cleared $FW_CLEANED stale boot-framework cache file(s) matching patched framework.jar"
    fi
    rm -f "$PATCH_LOG"
else
    warn "Skipping 00-patch_stomo_unificado.sh (feature disabled)."
fi

if [ "$FEAT_DEBLOAT" -eq 1 ]; then
    run_exec_stage "01-debloater.sh"
else
    warn "Skipping 01-debloater.sh (feature disabled)."
fi

if [ "$FEAT_OPTS" -eq 1 ]; then
    run_exec_stage "02-optimizations.sh"
else
    warn "Skipping 02-optimizations.sh (feature disabled)."
fi

if [ "$FEAT_SKIP_SETUP" -eq 1 ]; then
    # Only set ro.setupwizard.mode=DISABLED in system/system_ext/product (never vendor/odm build.prop due to vendor_init sepolicy)
    SUW_PATCHED=0
    while IFS= read -r bp; do
        [ -f "$bp" ] || continue
        case "$bp" in
            "$WORK_DATA/vendor/"*|"$WORK_DATA/odm/"*) continue ;;
        esac
        sed -i '/^ro\.setupwizard\.mode=/d' "$bp" 2>/dev/null || true
        [ -n "$(tail -c 1 "$bp" 2>/dev/null || true)" ] && echo "" >> "$bp"
        echo "ro.setupwizard.mode=DISABLED" >> "$bp"
        chmod 644 "$bp" 2>/dev/null || true
        SUW_PATCHED=$((SUW_PATCHED + 1))
    done < <(find "$WORK_DATA" -type f -name "build.prop" 2>/dev/null)
    ok "Setup Wizard disabled (ro.setupwizard.mode=DISABLED applied to $SUW_PATCHED build.prop file(s) -> boots directly to Home Screen)"
fi

if [ "$DEBUG_ADB" -eq 1 ]; then
    for _dbp in "$WORK_DATA/system/system/build.prop" "$WORK_DATA/system/build.prop" "$WORK_DATA/product/etc/build.prop"; do
        [ -f "$_dbp" ] || continue
        sed -i '/^ro\.adb\.secure=/d;/^persist\.sys\.usb\.config=/d' "$_dbp" 2>/dev/null || true
        printf '\nro.adb.secure=0\npersist.sys.usb.config=adb\n' >> "$_dbp"
    done
    ok "Debug ADB enabled (ro.adb.secure=0 in build.prop)"
fi
rm -rf "$EXEC_DIR/BACKUP_ORIGINAL" "$WORK_DATA/TMP_PATCH" 2>/dev/null || true

# --- Step 8: Filter Selected Features, Apply Overlays & Register Configs ---
step_banner 8 "Filtering selected Stomo features, applying overlays & registering configs..."

prune_unselected_features() {
    local tree
    for tree in "$COPIA_DIR" "$COPIA_DIR/$ANDROID_VER" "$COPIA_DIR/devices/${SELECTED_DEVICE:-__none__}" "$COPIA_DIR/devices/${SELECTED_DEVICE:-__none__}/$ANDROID_VER"; do
        [ -d "$tree" ] || continue

        if [ "$FEAT_SYS_OVERLAYS" -eq 0 ]; then
            info "Excluding Stomo system/icon overlays from $(basename "$tree")..."
            rm -rf "$tree/product/overlay/NavigationBarModeGestural" 2>/dev/null || true
            rm -f "$tree/product/overlay/StomoConfigOverlayCommon.apk" \
                  "$tree/product/overlay/StomoSettingsOverlay.apk" \
                  "$tree/product/overlay/StomoSystemUioverlay.apk" \
                  "$tree/product/overlay/com.moto.launcher.stomo.apk" \
                  "$tree/product/overlay/StomoFilesoverlay.apk" \
                  "$tree/product/overlay/StomoDisplay"*.apk \
                  "$tree/product/overlay/StomoComponent"*.apk \
                  "$tree/product/overlay/MotoCoreSettingsExt"*.apk 2>/dev/null || true
        fi

        if [ "$FEAT_FONTS_SHAPES" -eq 0 ]; then
            info "Excluding Stomo fonts & icon shapes from $(basename "$tree")..."
            rm -rf "$tree/product/fonts" "$tree/product/etc/fonts_customization.xml" 2>/dev/null || true
            rm -f "$tree/product/overlay/StomoFont"*.apk "$tree/product/overlay/StomoIconShape"*.apk 2>/dev/null || true
        fi

        if [ "$FEAT_PIXEL_PACKS" -eq 0 ]; then
            info "Excluding Pixel & Material packs from $(basename "$tree")..."
            rm -rf "$tree/product/app/ColorsPackv4" \
                   "$tree/product/app/DarkPackv4" \
                   "$tree/product/app/ExpressivePackv4" \
                   "$tree/product/app/MaterialPackv4" \
                   "$tree/product/app/PixelThemesStub2025_and_newer" \
                   "$tree/product/etc/sysconfig/#pixel_experience_sysconfig.xml" \
                   "$tree/product/etc/permissions/#pixel_experience_permissions.xml" 2>/dev/null || true
        fi

        if [ "$FEAT_PIXEL_BOARD" -eq 0 ]; then
            info "Excluding PixelBoard from $(basename "$tree")..."
            rm -rf "$tree/product/app/PixelBoard" \
                   "$tree/product/etc/nondisable/nondisable-com.akshaykadam.pixelboard.xml" 2>/dev/null || true
        fi

        if [ "$FEAT_APPS" -eq 0 ]; then
            info "Excluding Stomo apps & assets from $(basename "$tree")..."
            rm -rf "$tree/product/app/AppsSpoof" \
                   "$tree/product/app/PdfPrebuilt" \
                   "$tree/product/app/TimeWeather" \
                   "$tree/product/app/AndroidDeveloperVerifier" \
                   "$tree/product/app/AndroidDeviceConfiguration" \
                   "$tree/product/app/AndroidSafetyCore" \
                   "$tree/product/priv-app/Dialer" \
                   "$tree/product/priv-app/MotoAppUIRefresh" \
                   "$tree/system_ext/priv-app/Personalize" \
                   "$tree/product/etc/default-permissions/default-permissions-axion-dialer.xml" \
                   "$tree/product/etc/permissions/com.google.android.dialer.supports.xml" \
                   "$tree/product/etc/permissions/privapp_whitelist_com.android.dialer-ext.xml" \
                   "$tree/product/etc/assets/apks" \
                   "$tree/product/media/audio" 2>/dev/null || true
            if [ "$FEAT_PATCHES" -eq 0 ]; then
                rm -rf "$tree/product/etc/assets" 2>/dev/null || true
            fi
        fi

        if [ "$FEAT_WALLPAPERS" -eq 0 ]; then
            info "Keeping stock wallpapers (excluding Stomo wallpapers / LauncherConfig from $(basename "$tree"))..."
            rm -rf "$tree/product/media/wallpapers" \
                   "$tree/product/app/LauncherConfig" \
                   "$tree/system_ext/priv-app/MotoLiveWallpaper3" \
                   "$tree/system_ext/priv-app/GoogleWallpapers" \
                   "$tree/product/app/PreciousStones" 2>/dev/null || true
        fi

        # Prune any newly discovered Base packages toggled OFF by the user ([11+])
        _ei=0
        while [ "$_ei" -lt "$EXTRA_COUNT" ]; do
            if [ "${EXTRA_FEAT_KIND[$_ei]}" = "PKG" ] && [ "${EXTRA_FEAT_VAL[$_ei]}" -eq 0 ]; then
                _rel="${EXTRA_FEAT_TARGET[$_ei]}"
                if [ -e "$tree/$_rel" ]; then
                    info "Excluding extra Base feature '${EXTRA_FEAT_NAME[$_ei]}' from $(basename "$tree")..."
                    rm -rf "$tree/$_rel" 2>/dev/null || true
                fi
            fi
            _ei=$((_ei + 1))
        done
    done
}
prune_unselected_features

clean_replaced_app_oats() {
    local src_part="$1" dst_part="$2"
    [ -d "$src_part" ] && [ -d "$dst_part" ] || return 0
    for bucket in app priv-app; do
        [ -d "$src_part/$bucket" ] && [ -d "$dst_part/$bucket" ] || continue
        for pkg_dir in "$src_part/$bucket"/*; do
            [ -d "$pkg_dir" ] || continue
            local pkg_name
            pkg_name=$(basename "$pkg_dir")
            if [ -d "$dst_part/$bucket/$pkg_name/oat" ]; then
                rm -rf "$dst_part/$bucket/$pkg_name/oat"
            fi
        done
    done
}

apply_overlay_tree() {
    local src_root="$1" tag="$2"
    [ -d "$src_root" ] || return 0
    info "Applying $tag overlays..."
    for folder in product system_ext vendor; do
        if [ -d "$src_root/$folder" ] && [ -d "$WORK_DATA/$folder" ]; then
            clean_replaced_app_oats "$src_root/$folder" "$WORK_DATA/$folder"
            if [ -d "$src_root/$folder/priv-app/Personalize" ] && [ -d "$WORK_DATA/product/priv-app/Personalize" ]; then
                rm -rf "$WORK_DATA/product/priv-app/Personalize"
            fi
            if [ -d "$src_root/$folder/priv-app/MotoAppUIRefresh" ] && [ -d "$WORK_DATA/system_ext/priv-app/MotoAppUIRefresh" ]; then
                rm -rf "$WORK_DATA/system_ext/priv-app/MotoAppUIRefresh"
            fi
            if [ -d "$src_root/$folder/priv-app/Dialer" ]; then
                rm -rf "$WORK_DATA/$folder/priv-app"/GoogleDialer* 2>/dev/null || true
            fi
            cp -af "$src_root/$folder/." "$WORK_DATA/$folder/"
        fi
    done
    # Resolve source and destination SAR (system/system) vs non-SAR (system) independently
    if [ -d "$src_root/system" ] && [ -d "$WORK_DATA/system" ]; then
        local src_sys="$src_root/system" dst_sys="$WORK_DATA/system"
        [ -d "$src_root/system/system" ] && src_sys="$src_root/system/system"
        [ -d "$WORK_DATA/system/system" ] && dst_sys="$WORK_DATA/system/system"
        clean_replaced_app_oats "$src_sys" "$dst_sys"
        cp -af "$src_sys/." "$dst_sys/"
    fi
}

# Exact tutorial order: (1) common -> (2) #android_XX -> (3) device -> (4) 03-fix_wallpapers.sh
apply_overlay_tree "$COPIA_DIR" "base common"
apply_overlay_tree "$COPIA_DIR/$ANDROID_VER" "$ANDROID_VER"

DEV_PATH=""
if [ -n "$SELECTED_DEVICE" ]; then
    if [ -d "$DEVICES_ROOT/$SELECTED_DEVICE" ]; then
        DEV_PATH="$DEVICES_ROOT/$SELECTED_DEVICE"
    else
        DEV_PATH=$(find "$DEVICES_ROOT" -type d -name "$SELECTED_DEVICE" 2>/dev/null | head -n 1 || true)
    fi
    if [ -n "$DEV_PATH" ] && [ -d "$DEV_PATH" ]; then
        apply_overlay_tree "$DEV_PATH" "$SELECTED_DEVICE"
        [ -d "$DEV_PATH/$ANDROID_VER" ] && apply_overlay_tree "$DEV_PATH/$ANDROID_VER" "$SELECTED_DEVICE ($ANDROID_VER)"
    fi
fi

# Ensure Android 11+ OverlayConfig (overlay/config/config.xml, if present on stock) enables Stomo overlays
register_overlay_configs() {
    python3 - "$WORK_DATA" << 'PYEOF'
import sys, os, struct, zipfile, re

work = sys.argv[1]

def parse_axml_overlay(data):
    if len(data) < 8:
        return None, False
    pos = 8
    strings = []
    pkg = None
    is_static = False
    while pos + 8 <= len(data):
        ctype, chdr, csize = struct.unpack_from("<HHI", data, pos)
        if csize < 8 or pos + csize > len(data):
            break
        if ctype == 0x0001:  # StringPool
            scount, _, flags, sstart, _ = struct.unpack_from("<IIIII", data, pos + 8)
            is_utf8 = (flags & 0x100) != 0
            offsets = struct.unpack_from(f"<{scount}I", data, pos + 28)
            base = pos + sstart
            for off in offsets:
                p = base + off
                if is_utf8:
                    if p < len(data) and (data[p] & 0x80): p += 2
                    else: p += 1
                    ln = data[p] if p < len(data) else 0
                    if ln & 0x80:
                        ln = ((ln & 0x7f) << 8) | data[p + 1]
                        p += 2
                    else:
                        p += 1
                    strings.append(data[p:p + ln].decode("utf-8", errors="ignore"))
                else:
                    ln = struct.unpack_from("<H", data, p)[0]
                    p += 2
                    if ln & 0x8000:
                        ln = ((ln & 0x7fff) << 16) | struct.unpack_from("<H", data, p)[0]
                        p += 2
                    strings.append(data[p:p + ln * 2].decode("utf-16le", errors="ignore"))
        elif ctype == 0x0102:  # START_TAG
            _, _, _, name_idx, _, _, attr_cnt, _, _, _ = struct.unpack_from("<IIiiHHHHHH", data, pos + 8)
            tag = strings[name_idx] if 0 <= name_idx < len(strings) else ""
            apos = pos + 36
            for _ in range(attr_cnt):
                if apos + 20 > pos + csize:
                    break
                _, aname, _, _, _, vtype, vdata = struct.unpack_from("<iiiHBBI", data, apos)
                apos += 20
                an = strings[aname] if 0 <= aname < len(strings) else ""
                if tag == "manifest" and an == "package" and vtype == 0x03 and 0 <= vdata < len(strings):
                    pkg = strings[vdata]
                elif tag == "overlay" and an == "isStatic" and vtype == 0x12:
                    is_static = (vdata != 0)
        pos += csize
    return pkg, is_static

# Collect already-configured overlays across ALL partitions (including <merge> XMLs) to avoid duplicates
existing_all = set()
for _p in ("product", "system_ext", "system", "vendor"):
    for _cfg_dir in (os.path.join(work, _p, "overlay", "config"), os.path.join(work, _p, _p, "overlay", "config")):
        if not os.path.isdir(_cfg_dir):
            continue
        for _fn in os.listdir(_cfg_dir):
            if _fn.endswith(".xml"):
                try:
                    with open(os.path.join(_cfg_dir, _fn), "r", encoding="utf-8", errors="ignore") as _f:
                        existing_all.update(re.findall(r'package="([^"]+)"', _f.read()))
                except Exception:
                    pass

for part in ("product", "system_ext", "system", "vendor"):
    cfg_xml = os.path.join(work, part, "overlay", "config", "config.xml")
    if not os.path.isfile(cfg_xml):
        continue
    ov_dir = os.path.join(work, part, "overlay")
    with open(cfg_xml, "r", encoding="utf-8", errors="ignore") as f:
        txt = f.read()
    additions = []
    for root, _, fnames in sorted(os.walk(ov_dir)):
        for fn in sorted(fnames):
            if not fn.endswith(".apk"):
                continue
            if not (fn.startswith(("Stomo", "com.moto.launcher.stomo", "MotoCoreSettingsExt", "NavigationBarModeGestural"))):
                continue
            apk = os.path.join(root, fn)
            try:
                with zipfile.ZipFile(apk, "r") as zf:
                    pkg, is_static = parse_axml_overlay(zf.read("AndroidManifest.xml"))
            except Exception:
                continue
            if not pkg or pkg in existing_all:
                continue
            existing_all.add(pkg)
            if is_static:
                additions.append(f'    <overlay package="{pkg}" enabled="true" mutable="false" />')
            elif fn.startswith("NavigationBarModeGestural"):
                additions.append(f'    <overlay package="{pkg}" enabled="true" mutable="true" />')
            else:
                additions.append(f'    <overlay package="{pkg}" enabled="false" mutable="true" />')
    if additions and "</config>" in txt:
        block = "\n    <!-- Stomo OS Overlays -->\n" + "\n".join(additions) + "\n</config>"
        txt = txt.replace("</config>", block, 1)
        with open(cfg_xml, "w", newline="\n", encoding="utf-8") as f:
            f.write(txt)
        print(f"  [OK] Registered {len(additions)} Stomo overlays in {part}/overlay/config/config.xml")
PYEOF
}
register_overlay_configs || true

# Verify Stomo feature footprint before repacking
OV_CNT=$(find "$WORK_DATA/product/overlay" -maxdepth 2 -type f \( -name "Stomo*.apk" -o -name "com.moto.launcher.stomo.apk" -o -name "MotoCoreSettingsExt*.apk" \) 2>/dev/null | wc -l | tr -d ' ')
FONT_CNT=$(find "$WORK_DATA/product/fonts" -maxdepth 1 -type f -name "*.ttf" 2>/dev/null | wc -l | tr -d ' ')
PB_FLAG="no"; [ -f "$WORK_DATA/product/app/PixelBoard/PixelBoard.apk" ] && PB_FLAG="yes"
ok "Applied features: $OV_CNT overlays, $FONT_CNT fonts, PixelBoard=$PB_FLAG, StomoWallpapers=$FEAT_WALLPAPERS"

chown -R root:root "$WORK_DATA" 2>/dev/null || true

if [ "$FEAT_WALLPAPERS" -eq 1 ]; then
    run_exec_stage "03-fix_wallpapers.sh"
else
    info "Skipping 03-fix_wallpapers.sh (keeping stock wallpapers)."
fi

# Run any newly discovered Base or Device stage scripts ([11+]) that are enabled
_ei=0
while [ "$_ei" -lt "$EXTRA_COUNT" ]; do
    _ek="${EXTRA_FEAT_KIND[$_ei]}"
    _sc="${EXTRA_FEAT_TARGET[$_ei]}"
    if [ "$_ek" = "SCRIPT" ]; then
        if [ "${EXTRA_FEAT_VAL[$_ei]}" -eq 1 ] && [ -f "$EXEC_DIR/$_sc" ]; then
            run_exec_stage "$_sc"
        else
            info "Skipping extra Base script $_sc (feature disabled)."
        fi
    elif [ "$_ek" = "DEV_SCRIPT" ] && [ -n "${DEV_PATH:-}" ]; then
        _dsc="$DEV_PATH/$_sc"
        if [ "${EXTRA_FEAT_VAL[$_ei]}" -eq 1 ] && [ -f "$_dsc" ]; then
            info "Executing device script $(basename "$_sc")..."
            chmod 755 "$_dsc" 2>/dev/null || true
            (
                cd "$(dirname "$_dsc")" || exit 1
                unset LD_LIBRARY_PATH LD_PRELOAD
                export PATH="/apex/com.android.art/bin:/system/bin:/system/xbin:$TOOL_DIR:$PATH"
                export ANDROID_ROOT="${ANDROID_ROOT:-/system}"
                export ANDROID_DATA="${ANDROID_DATA:-/data}"
                sh "./$(basename "$_sc")"
            ) || die "Device script $_sc failed! Aborting build."
            ok "Finished device script $(basename "$_sc")"
        else
            info "Skipping device script $_sc (feature disabled)."
        fi
    fi
    _ei=$((_ei + 1))
done

# --- Step 9: Repack Partitions (Preserving FS Format, fs_config & file_contexts) & Sparse Convert ---
step_banner 9 "Repacking partitions & converting to Android Sparse..."

sync_fs_metadata() {
    local part_dir="$1" part="$2" fs_cfg="$3" fc_file="$4" mnt_pt="$5"
    python3 - "$part_dir" "$part" "$fs_cfg" "$fc_file" "$mnt_pt" << 'PYEOF'
import sys, os, re

part_dir, part, fs_cfg, fc_file, mnt_pt = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5]
prefix = "" if mnt_pt == "/" else mnt_pt.strip("/") + "/"

# 1) Sync fs_config (UID/GID/mode) for every file, directory & symlink
if os.path.isfile(fs_cfg):
    entries = {}
    with open(fs_cfg, "r", encoding="utf-8", errors="ignore") as f:
        for line in f:
            s = line.strip()
            if not s:
                continue
            entries[s.split()[0]] = s

    root_key = mnt_pt.strip("/") or "/"
    if "/" not in entries:
        entries["/"] = "/ 0 0 0755"
    if root_key not in entries:
        entries[root_key] = f"{root_key} 0 0 0755"

    added = 0
    for root, dirs, files in os.walk(part_dir, followlinks=False):
        for name in dirs + files:
            full = os.path.join(root, name)
            rel = os.path.relpath(full, part_dir).replace("\\", "/")
            if rel == ".":
                continue
            key = prefix + rel
            if key not in entries:
                if os.path.islink(full):
                    mode = "0777"
                elif os.path.isdir(full):
                    mode = "0755"
                else:
                    st = os.lstat(full)
                    mode = "0755" if (st.st_mode & 0o111) else "0644"
                entries[key] = f"{key} 0 0 {mode}"
                added += 1

    with open(fs_cfg, "w", newline="\n", encoding="utf-8") as f:
        if "/" in entries:
            f.write(entries["/"] + "\n")
        for k in sorted(k for k in entries if k != "/"):
            f.write(entries[k] + "\n")
    print(f"  -> Synced {os.path.basename(fs_cfg)} (+{added} new entries, total {len(entries)})")

# 2) Sync file_contexts (SELinux labels) so added Stomo overlays/apps/fonts/sysconfigs are never unlabeled
#    WITHOUT ever overriding stock literal or regex SELinux rules (e.g. init_exec, toolbox_exec, HALs).
if os.path.isfile(fc_file):
    exact_paths = set()
    regex_rules = []
    dir_ctx_counts = {}
    default_ctx = "u:object_r:vendor_file:s0" if part == "vendor" else "u:object_r:system_file:s0"

    with open(fc_file, "r", encoding="utf-8", errors="ignore") as f:
        for raw in f:
            s = raw.strip()
            if not s or s.startswith("#"):
                continue
            parts = s.split()
            if len(parts) < 2:
                continue
            pat, ctx = parts[0], parts[-1]
            if not any(tok in pat for tok in (".*", "(.+", "[")):
                lit = pat.replace("\\", "")
                exact_paths.add(lit)
                cur = os.path.dirname(lit)
                while cur and cur != "/":
                    d = dir_ctx_counts.setdefault(cur, {})
                    d[ctx] = d.get(ctx, 0) + 1
                    cur = os.path.dirname(cur)
            else:
                try:
                    regex_rules.append(re.compile(f"^(?:{pat})$"))
                except re.error:
                    pass

    dir_ctx = {d: max(counts.items(), key=lambda kv: kv[1])[0] for d, counts in dir_ctx_counts.items()}

    def is_labeled(slash_path):
        if slash_path in exact_paths:
            return True
        for rx in regex_rules:
            if rx.match(slash_path):
                return True
        return False

    def pick_ctx(slash_path):
        cur = slash_path
        while cur and cur != "/":
            if cur in dir_ctx:
                return dir_ctx[cur]
            cur = os.path.dirname(cur)
        return default_ctx

    def escape_selabel_path(p):
        return re.sub(r'([\.+*?^$(){}|\[\]])', r'\\\1', p)

    added_fc = 0
    new_fc = []
    if mnt_pt != "/":
        mp_slash = "/" + mnt_pt.strip("/")
        if not is_labeled(mp_slash):
            new_fc.append(f"{escape_selabel_path(mp_slash)} {default_ctx}")
            exact_paths.add(mp_slash)
            added_fc += 1

    for root, dirs, files in os.walk(part_dir, followlinks=False):
        for name in dirs + files:
            full = os.path.join(root, name)
            rel = os.path.relpath(full, part_dir).replace("\\", "/")
            if rel == ".":
                continue
            slash_p = "/" + prefix + rel
            if not is_labeled(slash_p):
                ctx = pick_ctx(os.path.dirname(slash_p))
                new_fc.append(f"{escape_selabel_path(slash_p)} {ctx}")
                exact_paths.add(slash_p)
                added_fc += 1

    if added_fc > 0:
        with open(fc_file, "a", newline="\n", encoding="utf-8") as f:
            for line in new_fc:
                f.write(line + "\n")
    print(f"  -> Synced {os.path.basename(fc_file)} (+{added_fc} new SELinux entries)")
PYEOF
}

detect_partition_mount_point() {
    local part_dir="$1" part="$2" fs_cfg="$3" fs_opt="$4"
    python3 - "$part_dir" "$part" "$fs_cfg" "$fs_opt" << 'PYEOF'
import sys, os, re

part_dir, part, fs_cfg, fs_opt = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]

opt_mnt = ""
if os.path.isfile(fs_opt):
    with open(fs_opt, "r", encoding="utf-8", errors="ignore") as f:
        m = re.search(r'--mount-point=([^\s]+)', f.read())
        if m:
            raw_m = m.group(1).strip()
            opt_mnt = "/" if raw_m == "/" else "/" + raw_m.strip("/")

sample_rels = []
for root, dirs, files in os.walk(part_dir, followlinks=False):
    for name in dirs + files:
        rel = os.path.relpath(os.path.join(root, name), part_dir).replace("\\", "/")
        if rel != ".":
            sample_rels.append(rel)
            if len(sample_rels) >= 600:
                break
    if len(sample_rels) >= 600:
        break

if os.path.isfile(fs_cfg) and sample_rels:
    keys = set()
    with open(fs_cfg, "r", encoding="utf-8", errors="ignore") as f:
        for line in f:
            s = line.strip()
            if s:
                keys.add(s.split()[0])
    hits_root = sum(1 for r in sample_rels if r in keys)
    hits_part = sum(1 for r in sample_rels if f"{part}/{r}" in keys)
    if opt_mnt == "/" and hits_root >= hits_part:
        print("/")
        sys.exit(0)
    if opt_mnt == f"/{part}" and hits_part >= hits_root:
        print(f"/{part}")
        sys.exit(0)
    if hits_root > hits_part:
        print("/")
        sys.exit(0)
    if hits_part > hits_root:
        print(f"/{part}")
        sys.exit(0)

if opt_mnt:
    print(opt_mnt)
elif part == "system" and os.path.isdir(os.path.join(part_dir, "system")):
    print("/")
else:
    print(f"/{part}")
PYEOF
}

idx=0
for part in $PARTITIONS; do
    idx=$((idx + 1))
    fs_type="${PART_FS[$part]:-erofs}"
    RAW_IMG="$WORK_DATA/${part}_raw.img"
    SPARSE_IMG="$OUTPUT_DIR/${part}.img"
    FS_CFG="$WORK_DATA/config/${part}_fs_config"
    FC_FILE="$WORK_DATA/config/${part}_file_contexts"
    FS_OPT="$WORK_DATA/config/${part}_fs_options"

    info "[$idx/4] Repacking $part ($fs_type)..."

    if [ "$fs_type" = "erofs" ]; then
        EROFS_ARGS=()
        if [ "$UNCOMPRESSED_EROFS" -eq 0 ]; then
            OPT_Z=""
            [ -f "$FS_OPT" ] && OPT_Z=$(grep -oE -- '-z[^ ]+' "$FS_OPT" 2>/dev/null | head -n 1 || true)
            if [ -n "$OPT_Z" ]; then
                EROFS_ARGS=("$OPT_Z")
            elif "$TOOL_DIR/mkfs.erofs" --help 2>&1 | grep -q 'lz4hc'; then
                EROFS_ARGS=("-zlz4hc,9")
            else
                EROFS_ARGS=("-zlz4")
            fi
        fi

        # Determine exact mount point matching extracted fs_config / fs_options (critical for SAR / vs /system)
        MNT_PT=$(detect_partition_mount_point "$WORK_DATA/$part" "$part" "$FS_CFG" "$FS_OPT")
        info "  -> Partition mount-point for $part: $MNT_PT"

        sync_fs_metadata "$WORK_DATA/$part" "$part" "$FS_CFG" "$FC_FILE" "$MNT_PT"

        MKFS_CMD=("$TOOL_DIR/mkfs.erofs")
        [ "${#EROFS_ARGS[@]}" -gt 0 ] && MKFS_CMD+=("${EROFS_ARGS[@]}")
        MKFS_CMD+=("--mount-point=$MNT_PT")
        [ -f "$FS_CFG" ] && MKFS_CMD+=("--fs-config-file=$FS_CFG")
        [ -f "$FC_FILE" ] && MKFS_CMD+=("--file-contexts=$FC_FILE")

        if [ -f "$FS_OPT" ]; then
            OPT_UUID=$(grep -oE '\-U [^ ]+' "$FS_OPT" 2>/dev/null | head -n 1 | awk '{print $2}' || true)
            OPT_TS=$(grep -oE '\-T [^ ]+' "$FS_OPT" 2>/dev/null | head -n 1 | awk '{print $2}' || true)
            [ -n "$OPT_UUID" ] && MKFS_CMD+=("-U" "$OPT_UUID")
            [ -n "$OPT_TS" ] && MKFS_CMD+=("-T" "$OPT_TS")
        fi

        MKFS_CMD+=("$RAW_IMG" "$WORK_DATA/$part")
        if ! "${MKFS_CMD[@]}" >/dev/null 2>&1; then
            # Retry with basic -zlz4hc if level syntax was rejected, then fallback to uncompressed if -z failed
            _RETRY_CMD=()
            _HAD_Z_LVL=0
            for _arg in "${MKFS_CMD[@]}"; do
                case "$_arg" in
                    -zlz4hc,*) _RETRY_CMD+=("-zlz4hc"); _HAD_Z_LVL=1 ;;
                    *) _RETRY_CMD+=("$_arg") ;;
                esac
            done
            if [ "$_HAD_Z_LVL" -eq 1 ] && "${_RETRY_CMD[@]}" >/dev/null 2>&1; then
                :
            else
                _NOZ_CMD=()
                for _arg in "${MKFS_CMD[@]}"; do
                    case "$_arg" in
                        -z*) ;;
                        *) _NOZ_CMD+=("$_arg") ;;
                    esac
                done
                "${_NOZ_CMD[@]}" || die "mkfs.erofs failed for $part"
            fi
        fi
    elif [ "$fs_type" = "ext4" ]; then
        MNT_EXT4=$(detect_partition_mount_point "$WORK_DATA/$part" "$part" "$FS_CFG" "$FS_OPT")
        info "  -> Partition mount-point for $part: $MNT_EXT4"
        sync_fs_metadata "$WORK_DATA/$part" "$part" "$FS_CFG" "$FC_FILE" "$MNT_EXT4"
        DIR_MB=$(du -sm "$WORK_DATA/$part" | awk '{print $1}')
        IMG_MB=$((DIR_MB + DIR_MB / 10 + 96))
        truncate -s "${IMG_MB}M" "$RAW_IMG" 2>/dev/null || dd if=/dev/zero of="$RAW_IMG" bs=1M count="$IMG_MB" status=none
        "$TOOL_DIR/mke2fs" -t ext4 -b 4096 -L "$part" "$RAW_IMG" >/dev/null
        E2_CMD=("$TOOL_DIR/e2fsdroid" -e -a "$MNT_EXT4" -f "$WORK_DATA/$part")
        [ -f "$FC_FILE" ] && E2_CMD+=(-S "$FC_FILE")
        [ -f "$FS_CFG" ] && E2_CMD+=(-C "$FS_CFG")
        E2_CMD+=("$RAW_IMG")
        "${E2_CMD[@]}" >/dev/null || die "e2fsdroid failed for $part"
        "$TOOL_DIR/resize2fs" -M "$RAW_IMG" >/dev/null 2>&1 || true
    elif [ "$fs_type" = "f2fs" ]; then
        sync_fs_metadata "$WORK_DATA/$part" "$part" "$FS_CFG" "$FC_FILE" "/$part"
        DIR_MB=$(du -sm "$WORK_DATA/$part" | awk '{print $1}')
        IMG_MB=$((DIR_MB + 128))
        dd if=/dev/zero of="$RAW_IMG" bs=1M count="$IMG_MB" status=none
        "$TOOL_DIR/mkfs.f2fs" -l "$part" "$RAW_IMG" >/dev/null
        SL_CMD=("$TOOL_DIR/sload_f2fs" -f "$WORK_DATA/$part" -t "/$part")
        [ -f "$FC_FILE" ] && SL_CMD+=(-C "$FC_FILE")
        [ -f "$FS_CFG" ] && SL_CMD+=(-c "$FS_CFG")
        SL_CMD+=("$RAW_IMG")
        "${SL_CMD[@]}" >/dev/null || die "sload_f2fs failed for $part"
    fi

    RAW_MB=$(du -m "$RAW_IMG" | awk '{print $1}')
    info "[$idx/4] Converting $part (${RAW_MB} MB raw) to Android Sparse..."
    "$TOOL_DIR/img2simg" "$RAW_IMG" "$SPARSE_IMG" || die "img2simg failed for $part"
    rm -f "$RAW_IMG"

    SPARSE_MB=$(du -m "$SPARSE_IMG" | awk '{print $1}')
    ok "$part.img ready (${ORIG_RAW_MB[$part]} MB stock -> ${RAW_MB} MB raw -> ${SPARSE_MB} MB sparse)"
done

# Free unpacked tree to reclaim storage before building final ZIP
rm -rf "$WORK_DATA"

# --- Step 10: Patch VBMeta, Include Stock Kernel/Boot/Firmware Images & Windows Tools ---
step_banner 10 "Patching vbmeta, copying boot/init_boot/stock images & assembling package..."

cp -f "$STOCK_DIR/vbmeta.img" "$OUTPUT_DIR/vbmeta.img"
[ -f "$STOCK_DIR/vbmeta_system.img" ] && cp -f "$STOCK_DIR/vbmeta_system.img" "$OUTPUT_DIR/vbmeta_system.img"
[ -f "$STOCK_DIR/vbmeta_vendor.img" ] && cp -f "$STOCK_DIR/vbmeta_vendor.img" "$OUTPUT_DIR/vbmeta_vendor.img"

for vb in "$OUTPUT_DIR/vbmeta.img" "$OUTPUT_DIR/vbmeta_system.img" "$OUTPUT_DIR/vbmeta_vendor.img"; do
    [ -f "$vb" ] || continue
    chmod 644 "$vb" 2>/dev/null || true
    if command -v python3 >/dev/null 2>&1; then
        python3 - "$vb" << 'PYEOF'
import sys
p = sys.argv[1]
with open(p, "r+b") as f:
    magic = f.read(4)
    if magic != b"AVB0":
        raise SystemExit(f"Invalid AVB0 header in {p}: {magic!r}")
    f.seek(123)
    f.write(bytes([3]))  # 0x03 = disable dm-verity (0x01) + dm-verification (0x02)
    f.seek(123)
    val = f.read(1)[0]
assert val == 3, f"Expected flags byte 3, got {val}"
print(f"  [OK] Patched {p.rsplit('/', 1)[-1]} (AVB0 flags=0x03: verity + verification disabled)")
PYEOF
    elif [ -x "$TOOL_DIR/patch_vbmeta" ]; then
        (
            cd "$OUTPUT_DIR" || exit 1
            export PATCH_TYPE="both" IMG="$(basename "$vb")" DNA_PRO="$OUTPUT_DIR"
            "$TOOL_DIR/patch_vbmeta"
        ) || die "patch_vbmeta failed on $(basename "$vb")"
    else
        printf '\x03' | dd of="$vb" bs=1 seek=123 count=1 conv=notrunc 2>/dev/null || die "Failed to patch $vb"
        ok "Patched $(basename "$vb") (flags=0x03)"
    fi
done

# Copy boot, init_boot, vendor_boot, dtbo, recovery, radio, BTFM, logo, etc. from stock folder
STOCK_EXTRA_COPIED=0
for sf in "$STOCK_DIR"/*; do
    [ -f "$sf" ] || continue
    sbn=$(basename "$sf")
    case "$sbn" in
        super*|sparsechunk*|userdata*|cache*|metadata*|misc*|vbmeta.img|vbmeta_system.img|vbmeta_vendor.img|product.img|system.img|system_ext.img|vendor.img|*.zip|*.xml|*.bat|*.sh|.*)
            continue
            ;;
        *.img|*.bin|*.mbn|*.elf|*.raw)
            if [ ! -f "$OUTPUT_DIR/$sbn" ]; then
                cp -f "$sf" "$OUTPUT_DIR/$sbn"
                STOCK_EXTRA_COPIED=$((STOCK_EXTRA_COPIED + 1))
                ok "Included stock image: $sbn"
            fi
            ;;
    esac
done
[ "$STOCK_EXTRA_COPIED" -eq 0 ] && info "No extra standalone boot/firmware images found in $STOCK_DIR (dynamic images already included)."

# Generate fixed #FLASH_STOMO_EN.bat tailored to detected device & Android version
generate_flash_bat "$OUTPUT_DIR" "${DEV_LABEL:-MOTOROLA (${DEV_SLUG^^})}" "Android $ANDROID_NUM"

# Extract Windows platform-tools flat into OUTPUT_DIR
if [ -n "$PTOOLS_ZIP" ] && [ -f "$PTOOLS_ZIP" ]; then
    unzip_progress "$PTOOLS_ZIP" "$OUTPUT_DIR" "Windows Platform Tools" "--flat"
fi

# Run integrated Motorola XML converter if XMLs exist (into stock_flash_scripts/ subfolder)
if [ "$SKIP_XML" -eq 0 ]; then
    if [ -f "$STOCK_DIR/flashfile.xml" ] || [ -f "$STOCK_DIR/servicefile.xml" ]; then
        convert_xml_in_dir "$STOCK_DIR" "$OUTPUT_DIR/stock_flash_scripts"
    fi
fi

# --- Step 11: Build Working Flashable Archive ---
step_banner 11 "Building verified flashable archive with all files..."

BUILD_DATE=$(date +%Y%m%d 2>/dev/null || echo "build")
FINAL_ZIP_NAME="STOMO_OS_${DEV_SLUG}_A${ANDROID_NUM}_${BUILD_DATE}"
if [ "$SKIP_ZIP" -eq 0 ]; then
    build_working_zip "$OUTPUT_DIR" "$FINAL_ZIP_NAME"
    FINAL_ZIP_NAME="$LAST_ARCHIVE_NAME"
else
    warn "Skipping final archive creation (--skip-zip set)."
fi

TOTAL_TIME=$(elapsed_str)
echo ""
printf "${C_GREEN}╔══════════════════════════════════════════════════════╗${C_RST}\n"
printf "${C_GREEN}║${C_RST}  ${C_YELLOW}★${C_RST} ${C_WHITE}%-48s${C_RST}  ${C_GREEN}║${C_RST}\n" "✓ STOMO OS BUILD COMPLETED SUCCESSFULLY!"
printf "${C_GREEN}╚══════════════════════════════════════════════════════╝${C_RST}\n"
printf "  ${C_MAG}Dev/Builder:${C_RST} ${C_YELLOW}%s${C_RST}\n" "$SCRIPT_DEV"
printf "  ${C_CYAN}Codename   :${C_RST} ${C_WHITE}%s${C_RST} (%s)\n" "$DEV_CODENAME" "${SELECTED_DEVICE:-generic}"
printf "  ${C_CYAN}Android    :${C_RST} ${C_GREEN}Android %s${C_RST} (%s)\n" "$ANDROID_NUM" "$ANDROID_VER"
printf "  ${C_CYAN}Elapsed    :${C_RST} ${C_YELLOW}%s${C_RST}\n" "$TOTAL_TIME"
printf "  ${C_CYAN}Output Dir :${C_RST} %s\n" "$OUTPUT_DIR"
if [ "$SKIP_ZIP" -eq 0 ]; then
    printf "  ${C_CYAN}Archive    :${C_RST} %s (level %s)\n" "$COMPRESS_TYPE" "$COMPRESS_LEVEL"
    printf "  ${C_GREEN}Flash ZIP  :${C_RST} ${C_WHITE}%s${C_RST}\n" "$OUTPUT_DIR/$FINAL_ZIP_NAME"
fi
printf "${C_BLUE}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${C_RST}\n"
ls -lh "$OUTPUT_DIR"
printf "${C_DIM}────────────────────────────────────────────────────────${C_RST}\n"
