package com.stomo.builder.core

import java.io.File
import java.util.concurrent.TimeUnit

class RootShell {

    companion object {
        const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"
        const val TERMUX_HOME = "/data/data/com.termux/files/home"
        const val STANDALONE_ROOT = "/data/local/stomo_termux"
        const val STANDALONE_PREFIX = "$STANDALONE_ROOT/usr"
        const val STANDALONE_HOME = "$STANDALONE_ROOT/home"
        const val TERMUX_BASH = "$TERMUX_PREFIX/bin/bash"
        const val TERMUX_BIN = "$TERMUX_PREFIX/bin"
        const val TERMUX_LIB = "$TERMUX_PREFIX/lib"

        fun termuxEnvPrefix(): String =
            "export PREFIX=\"$TERMUX_PREFIX\"; " +
                "export HOME=\"$TERMUX_HOME\"; " +
                "export TMPDIR=\"$TERMUX_PREFIX/tmp\"; " +
                "export PATH=\"$TERMUX_BIN:/apex/com.android.art/bin:/system/bin:/system/xbin:\$PATH\"; " +
                "export LD_LIBRARY_PATH=\"$TERMUX_LIB\${LD_LIBRARY_PATH:+:\$LD_LIBRARY_PATH}\"; "
    }

    fun rootAvailable(): Boolean = runCatching {
        val p = ProcessBuilder("su", "-c", "id -u").start()
        p.waitFor(10, TimeUnit.SECONDS)
        p.inputStream.bufferedReader().readText().trim() == "0"
    }.getOrDefault(false)

    fun suVersion(): String = runCatching {
        val p = ProcessBuilder("su", "-c", "su --version 2>&1").start()
        p.waitFor(10, TimeUnit.SECONDS)
        p.inputStream.bufferedReader().readText().trim().lines().firstOrNull()?.ifBlank { "su" } ?: "su"
    }.getOrDefault("unknown")

    fun isExecutable(path: String): Boolean =
        File(path).canExecute() || exec("[ -x ${ArgBuilder.quote(path)} ] && echo OK", 5_000).output.contains("OK")

    data class ExecResult(val exitCode: Int, val output: String)

    fun exec(cmd: String, timeoutMs: Long = 30_000): ExecResult = runCatching {
        val p = ProcessBuilder("su", "-c", cmd).start()
        val out = StringBuilder()
        val err = StringBuilder()
        val t = Thread { p.inputStream.bufferedReader().forEachLine { out.append(it).append('\n') } }
        val e = Thread { p.errorStream.bufferedReader().forEachLine { err.append(it).append('\n') } }
        t.start(); e.start()
        val done = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!done) { p.destroyForcibly(); return@runCatching ExecResult(-998, out.toString() + err.toString()) }
        t.join(1000); e.join(1000)
        ExecResult(p.exitValue(), out.toString() + err.toString())
    }.getOrDefault(ExecResult(-1, ""))
}
