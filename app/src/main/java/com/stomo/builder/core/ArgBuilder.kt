package com.stomo.builder.core

import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.UtilityMode
import java.io.File

/** Turns BuildOptions into arguments and stages explicit selections for build_stomo.sh. */
object ArgBuilder {

    const val STAGED_INPUT_DIR = "/data/local/stomo_workspace"

    data class Launch(val launcherPath: String, val liveLog: String, val exitFile: String)

    fun args(o: BuildOptions, inputDir: String = STAGED_INPUT_DIR): List<String> {
        val a = mutableListOf("-y", "--input", inputDir, "--output", o.workDir)
        if (o.androidVersion > 0) { a += "-a"; a += o.androidVersion.toString() }
        if (o.deviceCodename.isNotBlank()) { a += "-d"; a += o.deviceCodename.trim().lowercase() }
        if (o.locale.isNotBlank()) { a += "-l"; a += o.locale.trim() }
        if (!o.skipZip && "--skip-zip" !in o.enabledFlags) {
            a += "--compress-type"; a += o.effectiveCompressType.id
            a += "--compress-level"; a += o.effectiveCompressLevel.toString()
        }
        if ("--keep-gboard" !in o.enabledFlags && !o.keepGboard) a += "--remove-gboard"
        o.enabledFlags.sorted().forEach { a += it }
        o.disabledFeatureTokens.sorted().forEach { tok ->
            if (tok.startsWith("--")) a += tok
            else { a += "--disable"; a += tok }
        }
        o.disabledExtraKeys.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
            .forEach { a += "--disable"; a += it }
        a += tokenize(o.extraArgs)
        return a
    }

    fun previewCommand(scriptPath: String, o: BuildOptions): String =
        "bash ${quote(scriptPath)} " + args(o).joinToString(" ") { quote(it) }

    /**
     * Stages symlinks to ONLY the user's selected files in /data/local/stomo_workspace
     * so build_stomo.sh never touches unrelated folders/files in /sdcard.
     */
    fun stageWorkspaceCommand(o: BuildOptions): String {
        val sb = StringBuilder()
        sb.append("rm -rf ${quote(STAGED_INPUT_DIR)} && mkdir -p ${quote(STAGED_INPUT_DIR)}\n")
        if (o.selectedBaseZip.isNotBlank()) {
            sb.append("ln -sfn ${quote(o.selectedBaseZip)} ${quote("$STAGED_INPUT_DIR/STOMO_BASE.zip")}\n")
        }
        if (o.selectedDevicesZip.isNotBlank()) {
            sb.append("ln -sfn ${quote(o.selectedDevicesZip)} ${quote("$STAGED_INPUT_DIR/STOMO_DEVICES.zip")}\n")
        }
        if (o.selectedPtoolsZip.isNotBlank()) {
            sb.append("ln -sfn ${quote(o.selectedPtoolsZip)} ${quote("$STAGED_INPUT_DIR/platform-tools.zip")}\n")
        }
        if (o.selectedFirmwarePath.isNotBlank()) {
            val fw = File(o.selectedFirmwarePath)
            if (fw.isFile && fw.name.endsWith(".zip", true)) {
                sb.append("ln -sfn ${quote(fw.absolutePath)} ${quote("$STAGED_INPUT_DIR/${fw.name}")}\n")
            } else {
                // Keep folder symlink named 'stock' unless user explicitly entered a codename,
                // so folders like 'ROMFlow' never override flashfile.xml device detection.
                val folderName = o.deviceCodename.trim().lowercase().ifBlank { "stock" }
                sb.append("ln -sfn ${quote(fw.absolutePath)} ${quote("$STAGED_INPUT_DIR/$folderName")}\n")
            }
        }
        return sb.toString()
    }

    fun writeLauncher(
        workDir: String,
        scriptPath: String,
        o: BuildOptions,
        forceColor: Boolean = true
    ): Result<Launch> {
        val dir = File(workDir)
        if (!dir.exists()) dir.mkdirs()
        val live = File(dir, ".stomo_live.log")
        val exit = File(dir, ".stomo_exit")
        val launcher = File(dir, ".stomo_launch.sh")
        val argLine = args(o, STAGED_INPUT_DIR).joinToString(" ") { quote(it) }

        val body = buildString {
            append("#!").append(RootShell.TERMUX_BASH).append('\n')
            append(RootShell.termuxEnvPrefix()).append('\n')
            append("mkdir -p /data/local/tmp 2>/dev/null || true\n")
            append("export FORCE_COLOR=").append(if (forceColor) "1" else "0").append('\n')
            append("export TERM=").append(if (forceColor) "xterm-256color" else "dumb").append('\n')
            append(stageWorkspaceCommand(o))
            append("cd ").append(quote(STAGED_INPUT_DIR)).append(" || exit 90\n")
            append("rm -f ").append(quote(live.absolutePath)).append(' ').append(quote(exit.absolutePath)).append('\n')
            append(RootShell.TERMUX_BASH).append(' ').append(quote(scriptPath)).append(' ').append(argLine)
            append(" 2>&1 | tee ").append(quote(live.absolutePath)).append('\n')
            append("code=\${PIPESTATUS[0]}\n")
            append("echo \"").append(LogTailer.EXIT_MARKER).append("\$code\" >> ").append(quote(live.absolutePath)).append('\n')
            append("echo \"\$code\" > ").append(quote(exit.absolutePath)).append('\n')
            append("exit \$code\n")
        }
        return runCatching {
            launcher.writeText(body)
            launcher.setExecutable(true)
            Launch(launcher.absolutePath, live.absolutePath, exit.absolutePath)
        }
    }

    fun writeUtilityLauncher(
        workDir: String,
        scriptPath: String,
        mode: UtilityMode,
        targetDir: String,
        options: BuildOptions = BuildOptions()
    ): Result<Launch> {
        val dir = File(workDir)
        if (!dir.exists()) dir.mkdirs()
        val live = File(dir, ".stomo_live.log")
        val exit = File(dir, ".stomo_exit")
        val launcher = File(dir, ".stomo_util.sh")
        val extraUtilArgs = if (mode == UtilityMode.ZIP_ONLY) buildString {
            if (options.deviceCodename.isNotBlank()) {
                append(" -d ").append(quote(options.deviceCodename.trim().lowercase()))
            }
            if (options.androidVersion > 0) {
                append(" -a ").append(options.androidVersion)
            }
            append(" --compress-type ").append(quote(options.effectiveCompressType.id))
            append(" --compress-level ").append(quote(options.effectiveCompressLevel.toString()))
        } else ""
        val body = buildString {
            append("#!").append(RootShell.TERMUX_BASH).append('\n')
            append(RootShell.termuxEnvPrefix()).append('\n')
            append("export FORCE_COLOR=1\nexport TERM=xterm-256color\n")
            append("cd ").append(quote(workDir)).append(" || exit 90\n")
            append("rm -f ").append(quote(live.absolutePath)).append(' ').append(quote(exit.absolutePath)).append('\n')
            append(RootShell.TERMUX_BASH).append(' ').append(quote(scriptPath))
                .append(' ').append(mode.flag).append(' ').append(quote(targetDir))
                .append(extraUtilArgs)
                .append(" 2>&1 | tee ").append(quote(live.absolutePath)).append('\n')
            append("code=\${PIPESTATUS[0]}\n")
            append("echo \"").append(LogTailer.EXIT_MARKER).append("\$code\" >> ").append(quote(live.absolutePath)).append('\n')
            append("echo \"\$code\" > ").append(quote(exit.absolutePath)).append('\n')
            append("exit \$code\n")
        }
        return runCatching {
            launcher.writeText(body)
            launcher.setExecutable(true)
            Launch(launcher.absolutePath, live.absolutePath, exit.absolutePath)
        }
    }

    fun fixPermissionsCommand(outputDir: String): String =
        "chmod -R a+rX ${quote(outputDir)} 2>/dev/null; " +
            "chown -R media_rw:media_rw ${quote(outputDir)} 2>/dev/null; true"

    fun killCommand(): String =
        "pkill -9 -f build_stomo.sh 2>/dev/null; pkill -9 -f '.stomo_launch.sh' 2>/dev/null; " +
            "pkill -9 -f mkfs.erofs 2>/dev/null; pkill -9 -f extract.erofs 2>/dev/null; " +
            "pkill -9 -f simg2img 2>/dev/null; pkill -9 -f img2simg 2>/dev/null; true"

    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    fun tokenize(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val out = mutableListOf<String>(); val sb = StringBuilder(); var q: Char? = null
        for (c in raw.trim()) when {
            q != null && c == q -> q = null
            q != null -> sb.append(c)
            c == '"' || c == '\'' -> q = c
            c.isWhitespace() -> { if (sb.isNotEmpty()) { out += sb.toString(); sb.clear() } }
            else -> sb.append(c)
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }
}
