package com.stomo.builder.data

import android.content.Context
import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.Feature

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("stomo_builder", Context.MODE_PRIVATE)

    fun load(): BuildOptions {
        val keepGboard = prefs.getBoolean(K_KEEP_GBOARD, false)
        val skipZip = prefs.getBoolean(K_SKIP_ZIP, false)
        val skipXml = prefs.getBoolean(K_SKIP_XML, false)
        val uncompressed = prefs.getBoolean(K_UNCOMPRESSED, false)
        val debugAdb = prefs.getBoolean(K_DEBUG_ADB, false)

        val storedFlags = prefs.getStringSet(K_ENABLED_FLAGS, null)?.toMutableSet() ?: mutableSetOf<String>().apply {
            if (keepGboard) add("--keep-gboard")
            if (skipZip) add("--skip-zip")
            if (skipXml) add("--skip-xml")
            if (uncompressed) add("--uncompressed-erofs")
            if (debugAdb) add("--debug-adb")
        }

        val disabledLegacy = prefs.getStringSet(K_DISABLED, emptySet())?.toSet() ?: emptySet()
        val storedFeatTokens = prefs.getStringSet(K_DISABLED_FEAT_TOKENS, null)?.toMutableSet() ?: mutableSetOf<String>().apply {
            disabledLegacy.mapNotNull { Feature.byKey(it)?.disableFlag }.forEach { add(it) }
        }

        return BuildOptions(
            workDir = prefs.getString(K_WORK_DIR, BuildOptions.DEFAULT_WORK_DIR) ?: BuildOptions.DEFAULT_WORK_DIR,
            androidVersion = prefs.getInt(K_ANDROID, 0),
            deviceCodename = prefs.getString(K_DEVICE, "") ?: "",
            locale = prefs.getString(K_LOCALE, "en-US") ?: "en-US",
            keepGboard = keepGboard || "--keep-gboard" in storedFlags,
            skipZip = skipZip || "--skip-zip" in storedFlags,
            skipXml = skipXml || "--skip-xml" in storedFlags,
            uncompressedErofs = uncompressed || "--uncompressed-erofs" in storedFlags,
            debugAdb = debugAdb || "--debug-adb" in storedFlags,
            disabledFeatures = disabledLegacy,
            disabledExtraKeys = prefs.getString(K_DISABLED_EXTRA, "") ?: "",
            enabledFlags = storedFlags,
            disabledFeatureTokens = storedFeatTokens,
            extraArgs = prefs.getString(K_EXTRA_ARGS, "") ?: "",
            useBundledScript = prefs.getBoolean(K_USE_BUNDLED, true),
            externalTermux = prefs.getBoolean(K_EXTERNAL_TERMUX, false),
            termuxBackground = prefs.getBoolean(K_TERMUX_BG, false),
            themeMode = prefs.getString(K_THEME_MODE, "system") ?: "system",
            compressType = prefs.getString(K_COMPRESS_TYPE, "zip") ?: "zip",
            compressLevel = prefs.getInt(K_COMPRESS_LEVEL, 6),
            selectedBaseZip = prefs.getString(K_SEL_BASE, "") ?: "",
            selectedDevicesZip = prefs.getString(K_SEL_DEVICES, "") ?: "",
            selectedFirmwarePath = prefs.getString(K_SEL_FW, "") ?: "",
            selectedPtoolsZip = prefs.getString(K_SEL_PTOOLS, "") ?: "",
            selectedScriptPath = prefs.getString(K_SEL_SCRIPT, "") ?: ""
        )
    }

    fun save(o: BuildOptions) {
        prefs.edit()
            .putString(K_WORK_DIR, o.workDir)
            .putInt(K_ANDROID, o.androidVersion)
            .putString(K_DEVICE, o.deviceCodename)
            .putString(K_LOCALE, o.locale)
            .putBoolean(K_KEEP_GBOARD, o.keepGboard)
            .putBoolean(K_SKIP_ZIP, o.skipZip)
            .putBoolean(K_SKIP_XML, o.skipXml)
            .putBoolean(K_UNCOMPRESSED, o.uncompressedErofs)
            .putBoolean(K_DEBUG_ADB, o.debugAdb)
            .putStringSet(K_DISABLED, o.disabledFeatures)
            .putString(K_DISABLED_EXTRA, o.disabledExtraKeys)
            .putStringSet(K_ENABLED_FLAGS, o.enabledFlags)
            .putStringSet(K_DISABLED_FEAT_TOKENS, o.disabledFeatureTokens)
            .putString(K_EXTRA_ARGS, o.extraArgs)
            .putBoolean(K_USE_BUNDLED, o.useBundledScript)
            .putBoolean(K_EXTERNAL_TERMUX, o.externalTermux)
            .putBoolean(K_TERMUX_BG, o.termuxBackground)
            .putString(K_THEME_MODE, o.themeMode)
            .putString(K_COMPRESS_TYPE, o.compressType)
            .putInt(K_COMPRESS_LEVEL, o.compressLevel)
            .putString(K_SEL_BASE, o.selectedBaseZip)
            .putString(K_SEL_DEVICES, o.selectedDevicesZip)
            .putString(K_SEL_FW, o.selectedFirmwarePath)
            .putString(K_SEL_PTOOLS, o.selectedPtoolsZip)
            .putString(K_SEL_SCRIPT, o.selectedScriptPath)
            .apply()
    }

    private companion object {
        const val K_WORK_DIR = "work_dir"; const val K_ANDROID = "android"; const val K_DEVICE = "device"
        const val K_LOCALE = "locale"; const val K_KEEP_GBOARD = "keep_gboard"; const val K_SKIP_ZIP = "skip_zip"
        const val K_SKIP_XML = "skip_xml"; const val K_UNCOMPRESSED = "uncompressed_erofs"; const val K_DEBUG_ADB = "debug_adb"
        const val K_DISABLED = "disabled_features"; const val K_DISABLED_EXTRA = "disabled_extra"
        const val K_ENABLED_FLAGS = "enabled_flags"; const val K_DISABLED_FEAT_TOKENS = "disabled_feat_tokens"
        const val K_EXTRA_ARGS = "extra_args"; const val K_USE_BUNDLED = "use_bundled"
        const val K_EXTERNAL_TERMUX = "external_termux"; const val K_TERMUX_BG = "termux_bg"; const val K_THEME_MODE = "theme_mode"
        const val K_COMPRESS_TYPE = "compress_type"; const val K_COMPRESS_LEVEL = "compress_level"
        const val K_SEL_BASE = "sel_base"; const val K_SEL_DEVICES = "sel_devices"
        const val K_SEL_FW = "sel_fw"; const val K_SEL_PTOOLS = "sel_ptools"; const val K_SEL_SCRIPT = "sel_script"
    }
}
