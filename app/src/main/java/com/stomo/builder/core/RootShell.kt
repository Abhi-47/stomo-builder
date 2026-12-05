package com.stomo.builder.core

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

class RootShell {

    companion object {
        const val TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash"
        const val TERMUX_BIN = "/data/data/com.termux/files/usr/bin"
        const val TERMUX_LIB = "/data/data/com.termux/files/usr/lib"
    }

    fun rootAvailable(): Boolean = runCatching {
        val p = ProcessBuilder("su", "-c", "id -u").start()
        p.waitFor(10, TimeUnit.SECONDS)
        p.inputStream.bufferedReader().readText().trim() == "0"
    }.getOrDefault(false)

    fun suVersion(): String = runCatching {
        val p = ProcessBuilder("su", "-c", "su --version 2>&1; echo ---; which su").start()
        p.waitFor(10, TimeUnit.SECONDS)
        p.inputStream.bufferedReader().readText().trim().ifBlank { "su" }
    }.getOrDefault("unknown")

    fun isExecutable(path: String): Boolean = File(path).canExecute()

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
