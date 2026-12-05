package com.stomo.builder.core

import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.Feature
import com.stomo.builder.model.UtilityMode
import java.io.File

/** Turns BuildOptions into the exact argument line, and writes the Termux launcher wrapper. */
object ArgBuilder {

    data class Launch(val launcherPath: String, val liveLog: String, val exitFile: String)

    fun args(o: BuildOptions): List<String> {
        val a = mutableListOf("-y", "-a", o.androidVersion.toString())
        if (o.deviceCodename.isNotBlank()) { a += "-d"; a += o.deviceCodename.trim().lowercase() }
        if (o.locale.isNotBlank()) { a += "-l"; a += o.locale.trim() }
        a += if (o.keepGboard) "--keep-gboard" else "--remove-gboard"
        if (o.skipZip) a += "--skip-zip"
        if (o.skipXml) a += "--skip-xml"
        if (o.uncompressedErofs) a += "--uncompressed-erofs"
        if (o.debugAdb) a += "--debug-adb"
        Feature.entries.filter { !o.isEnabled(it) }.forEach { a += it.disableFlag }
        o.disabledExtraKeys.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
            .forEach { a += "--disable"; a += it }
        a += tokenize(o.extraArgs)
        return a
    }

    fun previewCommand(scriptPath: String, o: BuildOptions): String =
        "bash ${quote(scriptPath)} " + args(o).joinToString(" ") { quote(it) }

    /**
     * Writes .stomo_launch.sh into the workspace. It sets the Termux env, cds into
     * the workspace, runs build_stomo.sh, tees everything to a live log, and records
     * the exit code. build_stomo.sh then self-elevates with su as usual.
     */
    fun writeLauncher(workDir: String, scriptPath: String, o: BuildOptions): Result<Launch> {
        val dir = File(workDir)
        if (!dir.isDirectory) return Result.failure(IllegalStateException("Workspace missing: $workDir"))
        val live = File(dir, ".stomo_live.log")
        val exit = File(dir, ".stomo_exit")
        val launcher = File(dir, ".stomo_launch.sh")
        val argLine = args(o).joinToString(" ") { quote(it) }

        val body = buildString {
            append("#!").append(RootShell.TERMUX_BASH).append('\n')
            append("export PATH=\"").append(RootShell.TERMUX_BIN).append(":\$PATH\"\n")
            append("export LD_LIBRARY_PATH=\"").append(RootShell.TERMUX_LIB).append("\"\n")
            append("export FORCE_COLOR=0\n")
            append("export TERM=dumb\n")
            append("cd ").append(quote(workDir)).append(" || exit 90\n")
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

    fun utilityCommand(scriptPath: String, workDir: String, mode: UtilityMode, targetDir: String): String =
        envPrefix(workDir) + "${RootShell.TERMUX_BASH} ${quote(scriptPath)} ${mode.flag} ${quote(targetDir)}"

    fun fixPermissionsCommand(outputDir: String): String =
        "chmod -R a+rX ${quote(outputDir)} 2>/dev/null; " +
            "chown -R media_rw:media_rw ${quote(outputDir)} 2>/dev/null; true"

    fun killCommand(): String =
        "pkill -9 -f build_stomo.sh 2>/dev/null; pkill -9 -f mkfs.erofs 2>/dev/null; " +
            "pkill -9 -f simg2img 2>/dev/null; pkill -9 -f img2simg 2>/dev/null; true"

    private fun envPrefix(workDir: String): String = buildString {
        append("export PATH=\"${RootShell.TERMUX_BIN}:/apex/com.android.art/bin:/system/bin:/system/xbin:\$PATH\"; ")
        append("export LD_LIBRARY_PATH=\"${RootShell.TERMUX_LIB}\"; ")
        append("export HOME=/data/local/tmp; export TMPDIR=/data/local/tmp; ")
        append("export FORCE_COLOR=0; export TERM=dumb; ")
        append("cd ${quote(workDir)} || exit 90; ")
    }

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
