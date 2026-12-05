package com.stomo.builder.core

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
 * using Termux's bash, binaries, and libraries.
 */
class IntegratedTermux(private val log: LogBuffer) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var process: Process? = null
    private var writer: BufferedWriter? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun ensureStarted(workDir: String) {
        synchronized(lock) {
            if (process?.isAlive == true) return
        }
        scope.launch { startShell(workDir) }
    }

    fun restart(workDir: String) {
        stop()
        scope.launch { startShell(workDir) }
    }

    fun stop() {
        synchronized(lock) {
            runCatching { writer?.close() }
            runCatching { process?.destroyForcibly() }
            writer = null
            process = null
            _connected.value = false
            _busy.value = false
        }
    }

    private fun startShell(workDir: String) {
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

            val pb = ProcessBuilder("su", "-c", initCmd).redirectErrorStream(true)
            val proc = pb.start()
            val bw = BufferedWriter(OutputStreamWriter(proc.outputStream))

            synchronized(lock) {
                process = proc
                writer = bw
                _connected.value = true
            }

            log.append("\u001B[1;96m[termux]\u001B[0m Integrated Termux shell ready (${workDir})")

            val reader = proc.inputStream.bufferedReader()
            while (true) {
                val line = reader.readLine() ?: break
                log.append(line)
            }
        } catch (t: Throwable) {
            log.append("\u001B[1;91m[termux]\u001B[0m Shell error: ${t.message}", isError = true)
        } finally {
            synchronized(lock) {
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
                startShellAsync(workDir)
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

    fun installTermuxDeps(workDir: String, onDone: () -> Unit) {
        scope.launch {
            _busy.value = true
            log.append("\u001B[1;93m[termux]\u001B[0m Installing Termux packages (python, unzip, erofs-utils)...")
            // Termux pkg refuses to run as uid 0, so run as Termux's own uid via su.
            val cmd = """
                TUID=${'$'}(stat -c %u ${RootShell.TERMUX_PREFIX} 2>/dev/null)
                if [ -z "${'$'}TUID" ]; then
                    echo "[ERROR] Termux directory not found at ${RootShell.TERMUX_PREFIX}"
                else
                    su "${'$'}TUID" -s ${RootShell.TERMUX_BASH} -c "export PREFIX=${RootShell.TERMUX_PREFIX} HOME=${RootShell.TERMUX_HOME} PATH=${RootShell.TERMUX_BIN}:${'$'}PATH LD_LIBRARY_PATH=${RootShell.TERMUX_LIB} TMPDIR=${RootShell.TERMUX_PREFIX}/tmp; pkg update -y && pkg install -y python unzip" 2>&1
                fi
            """.trimIndent()
            runOneShot(cmd, workDir)
            _busy.value = false
            onDone()
        }
    }

    private fun runOneShot(script: String, workDir: String) {
        runCatching {
            val pb = ProcessBuilder("su", "-c", "cd ${ArgBuilder.quote(workDir)} 2>/dev/null; $script")
                .redirectErrorStream(true)
            val p = pb.start()
            p.outputStream.close()
            p.inputStream.bufferedReader().forEachLine { log.append(it) }
            val code = p.waitFor()
            log.append("\u001B[1;96m[termux]\u001B[0m Finished (exit $code)")
        }.onFailure {
            log.append("\u001B[1;91m[termux]\u001B[0m Failed: ${it.message}", isError = true)
        }
    }

    private fun startShellAsync(workDir: String) {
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
