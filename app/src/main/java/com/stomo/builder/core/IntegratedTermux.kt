package com.stomo.builder.core

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedWriter
import java.io.OutputStreamWriter

/**
 * Persistent interactive Termux shell hosted directly inside the app via root (su),
 * using Termux's bash, binaries, and libraries (with standalone auto-bootstrap).
 */
class IntegratedTermux(private val log: LogBuffer) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    @Volatile private var starting = false

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun ensureStarted(workDir: String) {
        synchronized(lock) {
            if (process?.isAlive == true || starting) return
            starting = true
        }
        scope.launch { startShell(workDir, announce = log.lines.value.isEmpty()) }
    }

    fun restart(workDir: String) {
        stop()
        synchronized(lock) { starting = true }
        scope.launch { startShell(workDir, announce = true) }
    }

    fun stop() {
        synchronized(lock) {
            starting = false
            runCatching { writer?.close() }
            runCatching { process?.destroyForcibly() }
            writer = null
            process = null
            _connected.value = false
            _busy.value = false
        }
    }

    private fun startShell(workDir: String, announce: Boolean) {
        try {
            val initCmd =
                "if [ -x ${RootShell.TERMUX_BASH} ]; then " +
                    RootShell.termuxEnvPrefix() +
                    "export TERM=xterm-256color; export FORCE_COLOR=1; " +
                    "cd ${ArgBuilder.quote(workDir)} 2>/dev/null || cd /sdcard; " +
                    "exec ${RootShell.TERMUX_BASH} --norc --noprofile -i; " +
                "else " +
                    "cd ${ArgBuilder.quote(workDir)} 2>/dev/null || cd /sdcard; " +
                    "exec /system/bin/sh; " +
                "fi"

            val proc = ProcessBuilder("su", "-c", initCmd).redirectErrorStream(true).start()
            val bw = BufferedWriter(OutputStreamWriter(proc.outputStream))

            synchronized(lock) {
                process = proc
                writer = bw
                starting = false
                _connected.value = true
            }

            if (announce) {
                log.append("\u001B[1;96m[termux]\u001B[0m Shell ready ($workDir)")
            }

            val reader = proc.inputStream.bufferedReader()
            while (true) {
                val line = reader.readLine() ?: break
                log.append(line)
            }
        } catch (t: Throwable) {
            log.append("\u001B[1;91m[termux]\u001B[0m Shell error: ${t.message}", isError = true)
        } finally {
            synchronized(lock) {
                starting = false
                _connected.value = false
                process = null
                writer = null
            }
        }
    }

    fun runCommand(cmd: String, workDir: String) {
        val trimmed = cmd.trim()
        if (trimmed.isEmpty()) return
        scope.launch {
            if (process?.isAlive != true) {
                ensureStartedBlocking(workDir)
            }
            log.append("\u001B[1;92mtermux#\u001B[0m $trimmed")
            synchronized(lock) {
                val w = writer
                if (w == null) {
                    log.append("\u001B[1;91m[termux]\u001B[0m Shell not connected (is device rooted?).", isError = true)
                    return@launch
                }
                runCatching {
                    w.write(trimmed)
                    w.newLine()
                    w.flush()
                }.onFailure {
                    log.append("\u001B[1;91m[termux]\u001B[0m Write failed: ${it.message}", isError = true)
                }
            }
        }
    }

    fun setupStandaloneAndDeps(
        context: Context,
        shell: RootShell,
        workDir: String,
        onDone: (Result<Unit>) -> Unit
    ) {
        synchronized(lock) {
            if (_busy.value) return
            _busy.value = true
        }
        scope.launch {
            val res = TermuxBootstrap.ensureRuntimeAndPackages(context, shell, log)
            _busy.value = false
            if (res.isSuccess) {
                restart(workDir)
            } else {
                log.append("\u001B[1;91m[setup]\u001B[0m Failed: ${res.exceptionOrNull()?.message}", isError = true)
            }
            onDone(res)
        }
    }

    private fun ensureStartedBlocking(workDir: String) {
        val initCmd =
            "if [ -x ${RootShell.TERMUX_BASH} ]; then " +
                RootShell.termuxEnvPrefix() +
                "export TERM=xterm-256color; export FORCE_COLOR=1; " +
                "cd ${ArgBuilder.quote(workDir)} 2>/dev/null || cd /sdcard; " +
                "exec ${RootShell.TERMUX_BASH} --norc --noprofile -i; " +
            "else " +
                "cd ${ArgBuilder.quote(workDir)} 2>/dev/null || cd /sdcard; " +
                "exec /system/bin/sh; " +
            "fi"
        runCatching {
            val proc = ProcessBuilder("su", "-c", initCmd).redirectErrorStream(true).start()
            val bw = BufferedWriter(OutputStreamWriter(proc.outputStream))
            synchronized(lock) {
                process = proc
                writer = bw
                _connected.value = true
            }
            scope.launch {
                runCatching {
                    val reader = proc.inputStream.bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        log.append(line)
                    }
                }
                synchronized(lock) {
                    _connected.value = false
                    process = null
                    writer = null
                }
            }
        }
    }
}
