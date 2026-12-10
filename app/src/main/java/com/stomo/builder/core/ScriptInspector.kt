package com.stomo.builder.core

import com.stomo.builder.model.DeviceEntry
import com.stomo.builder.model.DynamicFeature
import com.stomo.builder.model.DynamicFlag
import com.stomo.builder.model.Feature
import com.stomo.builder.model.FlagCatalog
import com.stomo.builder.model.ScriptCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

/**
 * Dynamically inspects build_stomo.sh (bundled or user-selected) plus selected
 * STOMO_BASE / STOMO_DEVICES ZIPs so the flag and feature checklists automatically
 * adapt whenever the script or packages change.
 */
object ScriptInspector {

    private val NON_BOOL_FLAGS = setOf(
        "--help", "--non-interactive", "--android", "--device", "--locale",
        "--input", "--output", "--compress-type", "--compress-level",
        "--disable", "--enable", "--convert-xml", "--gen-flash-bat",
        "--zip-only", "--list-flags", "--all-features", "--remove-gboard",
        "--debloat-gboard", "--skip-setup"
    )

    private val KNOWN_SCRIPTS = setOf(
        "00-patch_stomo_unificado.sh",
        "01-debloater.sh",
        "02-optimizations.sh",
        "03-fix_wallpapers.sh"
    )
    private val KNOWN_APPS = setOf(
        "ColorsPackv4", "DarkPackv4", "ExpressivePackv4", "MaterialPackv4",
        "PixelBoard", "AndroidDeveloperVerifier", "AndroidDeviceConfiguration",
        "AndroidSafetyCore", "AppsSpoof", "PdfPrebuilt", "TimeWeather", "Dialer",
        "MotoAppUIRefresh", "Personalize", "LauncherConfig", "MotoLiveWallpaper3",
        "GoogleWallpapers", "PreciousStones"
    )
    private val KNOWN_OVERLAYS = setOf(
        "NavigationBarModeGestural",
        "StomoConfigOverlayCommon.apk",
        "StomoSettingsOverlay.apk",
        "StomoSystemUioverlay.apk",
        "com.moto.launcher.stomo.apk",
        "StomoFilesoverlay.apk"
    )
    private val KNOWN_OV_PREFIXES = listOf(
        "StomoDisplay", "StomoComponent", "MotoCoreSettingsExt", "StomoFont", "StomoIconShape"
    )

    fun parseScript(scriptText: String): ScriptCapabilities {
        val features = mutableListOf<DynamicFeature>()
        val flags = mutableListOf<DynamicFlag>()
        val seenFlags = mutableSetOf<String>()
        val seenFeatureFlags = mutableSetOf<String>()

        // 1. Parse machine-readable --list-flags declarations if embedded in the script
        val listFlagRegex = Regex("""printf\s+['"]FLAG\|([^|]+)\|([^'"]+)""")
        val listFeatRegex = Regex("""printf\s+['"]FEATURE\|(\d+)\|([^|]+)\|([^|]+)\|([^|]+)\|([^'"]+)""")
        for (line in scriptText.lineSequence()) {
            listFeatRegex.find(line)?.let { m ->
                val num = m.groupValues[1].toIntOrNull() ?: (features.size + 1)
                val key = m.groupValues[2].trim()
                val flag = m.groupValues[3].trim()
                val label = m.groupValues[4].trim()
                val desc = m.groupValues[5].trim()
                if (seenFeatureFlags.add(flag)) {
                    features += DynamicFeature(num, key, label, desc, flag, isExtra = false)
                }
            }
            listFlagRegex.find(line)?.let { m ->
                val flag = m.groupValues[1].trim()
                val label = m.groupValues[2].trim()
                if (seenFlags.add(flag)) {
                    flags += DynamicFlag(flag, label)
                }
            }
        }

        // 2. Also parse show_help() & case "$1" dynamically so ANY modified or older/newer
        //    build_stomo.sh automatically surfaces new flags and --no-* features.
        val featNames = mutableMapOf<Int, String>()
        val featNameRegex = Regex("""^\s*(\d+)\)\s*echo\s+"([^"]+)"""")
        for (line in scriptText.lineSequence()) {
            featNameRegex.find(line)?.let { m ->
                val num = m.groupValues[1].toIntOrNull() ?: return@let
                featNames[num] = m.groupValues[2].trim()
            }
        }

        val helpRegex = Regex("""^\s*(--[a-z0-9-]+)(\s+<[^>]+>|\s+\[[^\]]+\])?\s{2,}(.+)$""")
        var inHelp = false
        for (line in scriptText.lineSequence()) {
            if (line.contains("show_help()")) inHelp = true
            else if (inHelp && line.trim() == "EOF") break
            if (!inHelp) continue
            helpRegex.find(line)?.let { m ->
                val flag = m.groupValues[1].trim()
                val takesVal = m.groupValues[2].isNotBlank()
                val desc = m.groupValues[3].trim()
                when {
                    takesVal || flag in NON_BOOL_FLAGS || flag.startsWith("--with-") -> Unit
                    flag.startsWith("--no-") -> {
                        if (seenFeatureFlags.add(flag)) {
                            val num = features.size + 1
                            val key = flag.removePrefix("--no-").replace('-', '_')
                            val label = featNames[num] ?: prettyLabel(flag.removePrefix("--no-"))
                            features += DynamicFeature(num, key, label, desc, flag, isExtra = false)
                        }
                    }
                    else -> {
                        if (seenFlags.add(flag)) {
                            flags += DynamicFlag(flag, desc)
                        }
                    }
                }
            }
        }

        // 3. Catch any newly added boolean flags in `case "$1"` even if missing from show_help()
        val caseFlagRegex = Regex("""^\s*(--[a-z0-9-]+)(?:\|--[a-z0-9-]+)*\)\s*(.+)$""")
        var inCase = false
        for (line in scriptText.lineSequence()) {
            if (line.contains("while [ \$# -gt 0 ]")) inCase = true
            else if (inCase && line.trim() == "done") break
            if (!inCase) continue
            caseFlagRegex.find(line)?.let { m ->
                val flag = m.groupValues[1].trim()
                val body = m.groupValues[2]
                if (body.contains("need_val") || body.contains("MODE=")) return@let
                when {
                    flag in NON_BOOL_FLAGS || flag.startsWith("--with-") -> Unit
                    flag.startsWith("--no-") -> {
                        if (seenFeatureFlags.add(flag)) {
                            val num = features.size + 1
                            val key = flag.removePrefix("--no-").replace('-', '_')
                            val label = featNames[num] ?: prettyLabel(flag.removePrefix("--no-"))
                            features += DynamicFeature(num, key, label, "Disable $label", flag, isExtra = false)
                        }
                    }
                    else -> {
                        if (seenFlags.add(flag)) {
                            flags += DynamicFlag(flag, prettyLabel(flag.removePrefix("--")))
                        }
                    }
                }
            }
        }

        if (features.isEmpty()) {
            features += Feature.entries.map {
                DynamicFeature(it.number, it.key, it.label, it.description, it.disableFlag, isExtra = false)
            }
        }
        if (flags.isEmpty()) {
            flags += FlagCatalog.advanced.map { DynamicFlag(it.flagWhenChecked, it.label) }
        }
        return ScriptCapabilities(features = features.sortedBy { it.number }, flags = flags)
    }

    suspend fun inspect(
        scriptText: String,
        baseZipPath: String?,
        devicesZipPath: String?,
        androidVersion: Int,
        codename: String
    ): ScriptCapabilities = withContext(Dispatchers.IO) {
        val baseCaps = parseScript(scriptText)
        val devices = discoverDevices(devicesZipPath)
        val extras = discoverZipExtras(
            baseZipPath = baseZipPath,
            devicesZipPath = devicesZipPath,
            androidVersion = androidVersion,
            codename = codename,
            startNumber = (baseCaps.features.maxOfOrNull { it.number } ?: 10) + 1
        )
        baseCaps.copy(features = baseCaps.features + extras, devices = devices)
    }

    fun discoverDevices(devicesZipPath: String?): List<DeviceEntry> {
        val devFile = devicesZipPath?.let { File(it) }?.takeIf { it.isFile } ?: return emptyList()
        val folders = linkedSetOf<String>()
        runCatching {
            ZipFile(devFile).use { dzf ->
                val entries = dzf.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    val parts = e.name.trim('/').split('/')
                    val isDeviceSubdir = parts[0] == "devices" &&
                        ((e.isDirectory && parts.size >= 2) || parts.size >= 3)
                    if (isDeviceSubdir && parts[1].isNotBlank() && !parts[1].startsWith(".")) {
                        folders += parts[1]
                    }
                }
            }
        }
        return folders.map { folder ->
            val trimmed = folder.trim('-')
            val parts = trimmed.split('-').filter { it.isNotBlank() }
            val codename = (parts.lastOrNull() ?: trimmed).lowercase()
            val model = if (parts.size > 1) {
                parts.dropLast(1).joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } } + " ($codename)"
            } else {
                codename
            }
            DeviceEntry(folderName = folder, codename = codename, displayName = model)
        }.sortedWith(compareBy({ it.codename }, { it.folderName }))
    }

    private fun discoverZipExtras(
        baseZipPath: String?,
        devicesZipPath: String?,
        androidVersion: Int,
        codename: String,
        startNumber: Int
    ): List<DynamicFeature> {
        val baseFile = baseZipPath?.let { File(it) }?.takeIf { it.isFile } ?: return emptyList()
        val aver = "#android_$androidVersion"
        val execPrefix = "data/local/STOMO_BASE/#Executaveis-755/"
        val copiaPrefix = "data/local/STOMO_BASE/#Copia-e-cola-no-sistema-644-755/"

        val newScripts = sortedSetOf<String>()
        val devScripts = sortedSetOf<String>()
        val newPkgs = sortedMapOf<String, Triple<String, String, String>>()

        fun classify(parts: List<String>, sourceTag: String) {
            var p = parts
            if (p.isEmpty()) return
            if (p[0].startsWith("#android_")) {
                if (p[0] != aver) return
                p = p.drop(1)
            }
            if (p.isEmpty()) return
            val part = p[0]
            if (part !in setOf("product", "system", "system_ext", "vendor")) return
            var sub = p.drop(1)
            val basePrefix = if (part == "system" && sub.firstOrNull() == "system") {
                sub = sub.drop(1)
                "system/system"
            } else part
            if (sub.size < 2) return
            val bucket = sub[0]
            val item = sub[1]
            if (item.isEmpty()) return
            if (bucket == "app" || bucket == "priv-app") {
                if (item in KNOWN_APPS || item.startsWith("PixelThemesStub")) return
                newPkgs.putIfAbsent("$basePrefix/$bucket/$item", Triple(sourceTag, "App", item))
            } else if (bucket == "overlay") {
                if (item in KNOWN_OVERLAYS || KNOWN_OV_PREFIXES.any { item.startsWith(it) }) return
                newPkgs.putIfAbsent("$basePrefix/overlay/$item", Triple(sourceTag, "Overlay", item))
            }
        }

        runCatching {
            ZipFile(baseFile).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.startsWith(execPrefix)) {
                        val rel = name.removePrefix(execPrefix).trim('/')
                        if (rel.isNotEmpty() && !rel.contains('/') && rel.endsWith(".sh") && !rel.endsWith(".bak") && rel !in KNOWN_SCRIPTS) {
                            newScripts += rel
                        }
                    } else if (name.startsWith(copiaPrefix)) {
                        val rel = name.removePrefix(copiaPrefix).trim('/')
                        if (rel.isNotEmpty()) classify(rel.split('/'), "New")
                    }
                }
            }
        }

        val devFile = devicesZipPath?.let { File(it) }?.takeIf { it.isFile }
        if (devFile != null && codename.isNotBlank()) {
            runCatching {
                ZipFile(devFile).use { dzf ->
                    val cn = codename.trim().lowercase().trim('-')
                    var devPrefix: String? = null
                    val entries = dzf.entries().toList()
                    for (e in entries) {
                        val parts = e.name.trim('/').split('/')
                        val isDeviceSubdir = parts[0] == "devices" &&
                            ((e.isDirectory && parts.size >= 2) || parts.size >= 3)
                        if (isDeviceSubdir) {
                            val dirName = parts[1].lowercase()
                            if (dirName.endsWith("-$cn") || dirName == cn || dirName == "-$cn" || dirName.trim('-') == cn) {
                                devPrefix = "devices/${parts[1]}/"
                                break
                            }
                        }
                    }
                    if (devPrefix != null) {
                        for (e in entries) {
                            if (!e.name.startsWith(devPrefix)) continue
                            val rel = e.name.removePrefix(devPrefix).trim('/')
                            if (rel.isEmpty()) continue
                            if (rel.endsWith(".sh") && !rel.endsWith(".bak")) devScripts += rel
                            else classify(rel.split('/'), "Dev")
                        }
                    }
                }
            }
        }

        val out = mutableListOf<DynamicFeature>()
        var num = startNumber
        for (sc in newScripts) {
            val clean = sc.removeSuffix(".sh")
            out += DynamicFeature(num++, makeKey(sc), "New Script: $clean", sc, makeKey(sc), isExtra = true)
        }
        for (dsc in devScripts) {
            val base = dsc.substringAfterLast('/').removeSuffix(".sh")
            out += DynamicFeature(num++, makeKey(dsc.substringAfterLast('/')), "Dev Script: $base", dsc, makeKey(dsc.substringAfterLast('/')), isExtra = true)
        }
        for ((target, meta) in newPkgs) {
            val (srcTag, kind, item) = meta
            val clean = item.removeSuffix(".apk")
            out += DynamicFeature(num++, makeKey(item), "$srcTag $kind: $clean", target, makeKey(item), isExtra = true)
        }
        return out
    }

    private fun makeKey(s: String): String =
        Regex("[^a-z0-9]+").replace(s.lowercase(), "_").trim('_').ifEmpty { "item" }

    private fun prettyLabel(slug: String): String =
        slug.split('-').filter { it.isNotBlank() }
            .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}
