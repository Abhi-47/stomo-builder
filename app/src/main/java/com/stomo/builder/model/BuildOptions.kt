package com.stomo.builder.model

enum class Feature(
    val key: String, val number: Int, val label: String, val description: String, val disableFlag: String
) {
    PATCHES("patches", 1, "Core System Patches", "00-patch_stomo_unificado.sh: patches services.jar / framework.jar", "--no-system-patches"),
    DEBLOAT("debloat", 2, "Remove Bloatware", "01-debloater.sh: strips Motorola and carrier apps", "--no-bloat-removal"),
    OPTS("opts", 3, "Blur, Gestures & Performance", "02-optimizations.sh: blur, gesture nav, performance props", "--no-performance-tweaks"),
    SYS_ICONS("sys_icons", 4, "Stomo System Icons & UI", "SystemUI / Settings / Files overlays", "--no-system-icons"),
    FONTS("fonts", 5, "Custom Fonts & Icon Shapes", "StomoFont* and StomoIconShape* overlays", "--no-fonts-shapes"),
    PIXEL_THEMES("pixel_themes", 6, "Pixel Colors & Themes", "ColorsPack, DarkPack, ExpressivePack, MaterialPack", "--no-pixel-themes"),
    PIXEL_BOARD("pixel_board", 7, "Pixel Board App", "product/app/PixelBoard", "--no-pixel-board"),
    STOMO_APPS("stomo_apps", 8, "Stomo Apps & Dialer", "Dialer, Personalize, AppsSpoof, TimeWeather", "--no-stomo-apps"),
    WALLPAPERS("wallpapers", 9, "Stomo Wallpapers & Layout", "03-fix_wallpapers.sh and launcher layout", "--no-wallpapers"),
    SKIP_SETUP("skip_setup", 10, "Skip First-Boot Setup", "ro.setupwizard.mode=DISABLED, boots straight to home", "--no-skip-setup");

    companion object { fun byKey(key: String): Feature? = entries.firstOrNull { it.key == key } }
}

data class BuildOptions(
    val workDir: String = DEFAULT_WORK_DIR,
    val androidVersion: Int = 16,
    val deviceCodename: String = "",
    val locale: String = "en-US",
    val keepGboard: Boolean = false,
    val skipZip: Boolean = false,
    val skipXml: Boolean = false,
    val uncompressedErofs: Boolean = false,
    val debugAdb: Boolean = false,
    val disabledFeatures: Set<String> = emptySet(),
    val disabledExtraKeys: String = "",
    val extraArgs: String = "",
    val useBundledScript: Boolean = true,
    val externalTermux: Boolean = false,
    val termuxBackground: Boolean = false,
    val themeMode: String = "system",
    // Explicit user-selected paths (no auto-selecting random folders/files)
    val selectedBaseZip: String = "",
    val selectedDevicesZip: String = "",
    val selectedFirmwarePath: String = "",
    val selectedPtoolsZip: String = "",
    val selectedScriptPath: String = ""
) {
    fun isEnabled(f: Feature): Boolean = f.key !in disabledFeatures
    fun toggle(f: Feature, enabled: Boolean): BuildOptions =
        copy(disabledFeatures = if (enabled) disabledFeatures - f.key else disabledFeatures + f.key)

    companion object {
        const val DEFAULT_WORK_DIR = "/sdcard/Documents"
        val WORK_DIR_PRESETS = listOf("/sdcard/Documents", "/sdcard/Movies", "/sdcard/Download", "/sdcard/STOMO")
        val ANDROID_TARGETS = listOf(15, 16, 17)
        val LOCALES = listOf("en-US", "pt-BR", "en-GB", "hi-IN", "es-ES", "de-DE")
    }
}

enum class UtilityMode(val label: String, val flag: String) {
    CONVERT_XML("Convert XML", "--convert-xml"),
    GEN_FLASH_BAT("Gen Flash .bat", "--gen-flash-bat"),
    ZIP_ONLY("Repack ZIP", "--zip-only")
}

data class FlagSpec(
    val id: String,
    val label: String,
    val flagWhenChecked: String,
    val defaultOff: Boolean,
    val group: String,
    val get: (BuildOptions) -> Boolean,
    val set: (BuildOptions, Boolean) -> BuildOptions
)

object FlagCatalog {
    val advanced: List<FlagSpec> = listOf(
        FlagSpec("keep_gboard", "Keep stock Gboard keyboard", "--keep-gboard", true, "Bloat",
            { it.keepGboard }, { o, v -> o.copy(keepGboard = v) }),
        FlagSpec("uncompressed_erofs", "Repack EROFS uncompressed", "--uncompressed-erofs", true, "Advanced",
            { it.uncompressedErofs }, { o, v -> o.copy(uncompressedErofs = v) }),
        FlagSpec("debug_adb", "Enable unauthenticated ADB (ro.adb.secure=0)", "--debug-adb", true, "Advanced",
            { it.debugAdb }, { o, v -> o.copy(debugAdb = v) }),
        FlagSpec("skip_xml", "Skip Motorola XML to fastboot converter", "--skip-xml", true, "Advanced",
            { it.skipXml }, { o, v -> o.copy(skipXml = v) }),
        FlagSpec("skip_zip", "Skip final flashable ZIP (folder only)", "--skip-zip", true, "Advanced",
            { it.skipZip }, { o, v -> o.copy(skipZip = v) })
    )
}
