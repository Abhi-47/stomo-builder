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

data class DynamicFeature(
    val number: Int,
    val key: String,
    val label: String,
    val description: String,
    val disableFlag: String,
    val isExtra: Boolean = false
)

data class DynamicFlag(
    val flag: String,
    val label: String
)

data class DeviceEntry(
    val folderName: String,
    val codename: String,
    val displayName: String
)

data class ScriptCapabilities(
    val features: List<DynamicFeature> = Feature.entries.map {
        DynamicFeature(it.number, it.key, it.label, it.description, it.disableFlag, isExtra = false)
    },
    val flags: List<DynamicFlag> = FlagCatalog.advanced.map {
        DynamicFlag(it.flagWhenChecked, it.label)
    },
    val devices: List<DeviceEntry> = emptyList()
)

data class BuildOptions(
    val workDir: String = DEFAULT_WORK_DIR,
    val androidVersion: Int = 0,
    val deviceCodename: String = "",
    val locale: String = "en-US",
    val keepGboard: Boolean = false,
    val skipZip: Boolean = false,
    val skipXml: Boolean = false,
    val uncompressedErofs: Boolean = false,
    val debugAdb: Boolean = false,
    val disabledFeatures: Set<String> = emptySet(),
    val disabledExtraKeys: String = "",
    val enabledFlags: Set<String> = emptySet(),
    val disabledFeatureTokens: Set<String> = emptySet(),
    val extraArgs: String = "",
    val useBundledScript: Boolean = true,
    val externalTermux: Boolean = false,
    val termuxBackground: Boolean = false,
    val themeMode: String = "system",
    val compressType: String = CompressType.ZIP.id,
    val compressLevel: Int = 6,
    val selectedBaseZip: String = "",
    val selectedDevicesZip: String = "",
    val selectedFirmwarePath: String = "",
    val selectedPtoolsZip: String = "",
    val selectedScriptPath: String = ""
) {
    val effectiveCompressType: CompressType get() = CompressType.byId(compressType)
    val effectiveCompressLevel: Int get() =
        if (effectiveCompressType == CompressType.ZIP_STORE) 0 else compressLevel.coerceIn(0, 9)
    fun isFlagEnabled(flag: String): Boolean = flag in enabledFlags

    fun setFlag(flag: String, enabled: Boolean): BuildOptions {
        val next = if (enabled) enabledFlags + flag else enabledFlags - flag
        return when (flag) {
            "--keep-gboard" -> copy(enabledFlags = next, keepGboard = enabled)
            "--skip-zip" -> copy(enabledFlags = next, skipZip = enabled)
            "--skip-xml" -> copy(enabledFlags = next, skipXml = enabled)
            "--uncompressed-erofs" -> copy(enabledFlags = next, uncompressedErofs = enabled)
            "--debug-adb" -> copy(enabledFlags = next, debugAdb = enabled)
            else -> copy(enabledFlags = next)
        }
    }

    fun isDynamicFeatureEnabled(f: DynamicFeature): Boolean =
        f.disableFlag !in disabledFeatureTokens && f.key !in disabledFeatures

    fun toggleDynamicFeature(f: DynamicFeature, enabled: Boolean): BuildOptions {
        val nextTokens = if (enabled) disabledFeatureTokens - f.disableFlag else disabledFeatureTokens + f.disableFlag
        val nextLegacy = if (enabled) disabledFeatures - f.key else if (!f.isExtra) disabledFeatures + f.key else disabledFeatures
        return copy(disabledFeatureTokens = nextTokens, disabledFeatures = nextLegacy)
    }

    companion object {
        const val DEFAULT_WORK_DIR = "/sdcard/Documents"
        val WORK_DIR_PRESETS = listOf("/sdcard/Documents", "/sdcard/Movies", "/sdcard/Download", "/sdcard/STOMO")
        val ANDROID_TARGETS = listOf(0, 15, 16, 17)
        val LOCALES = listOf("en-US", "pt-BR", "en-GB", "hi-IN", "es-ES", "de-DE")
    }
}

enum class CompressType(
    val id: String,
    val label: String,
    val ext: String,
    val hint: String
) {
    ZIP("zip", "ZIP · Deflate", ".zip", "Universal PC & Android flashable archive"),
    ZIP_STORE("zip-store", "ZIP · Store", ".zip", "Fastest, uncompressed ZIP64"),
    ZIP_LZMA("zip-lzma", "ZIP · LZMA", ".zip", "Smaller .zip (7-Zip / WinRAR / ZArchiver)"),
    SEVEN_Z("7z", "7-Zip (.7z)", ".7z", "Smallest size, multi-threaded LZMA2"),
    TAR_ZST("tar.zst", "TAR + Zstd", ".tar.zst", "Very fast + high compression"),
    TAR_XZ("tar.xz", "TAR + XZ", ".tar.xz", "Maximum XZ compression"),
    TAR_GZ("tar.gz", "TAR + GZip", ".tar.gz", "Classic compressed tarball");

    companion object {
        fun byId(id: String): CompressType = entries.firstOrNull { it.id.equals(id, true) } ?: ZIP
    }
}

data class CompressLevelSpec(val level: Int, val label: String)

val COMPRESS_LEVEL_PRESETS = listOf(
    CompressLevelSpec(0, "Store (0)"),
    CompressLevelSpec(1, "Fast (1)"),
    CompressLevelSpec(6, "Balanced (6)"),
    CompressLevelSpec(9, "Max (9)")
)

enum class UtilityMode(val label: String, val flag: String) {
    CONVERT_XML("Convert XML", "--convert-xml"),
    GEN_FLASH_BAT("Gen Flash .bat", "--gen-flash-bat"),
    ZIP_ONLY("Repack Archive", "--zip-only")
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
