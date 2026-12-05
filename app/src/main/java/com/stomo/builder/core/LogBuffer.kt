package com.stomo.builder.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class LogLine(val raw: String, val text: String, val isError: Boolean = false)

class LogBuffer {
    private val _lines = MutableStateFlow<List<LogLine>>(emptyList())
    val lines: StateFlow<List<LogLine>> = _lines.asStateFlow()

    private val lock = Any()
    private val ring = ArrayList<LogLine>(256)
    private var file: File? = null
    val logFile: File? get() = file

    fun openFile(dir: File) {
        synchronized(lock) {
            dir.mkdirs()
            file = File(dir, "stomo_${System.currentTimeMillis()}.log")
        }
    }

    fun closeFile() { /* no-op */ }

    fun clear() {
        synchronized(lock) {
            ring.clear()
            _lines.value = emptyList()
        }
    }

    fun app(msg: String) {
        append("\u001B[1;96m[app]\u001B[0m $msg")
    }

    fun append(rawLine: String, isError: Boolean = false) {
        val clean = LogParser.strip(rawLine).trimEnd('\r')
        val err = isError || clean.contains("[ERROR]") || clean.contains("✗")
        val entry = LogLine(raw = rawLine.trimEnd('\r'), text = clean, isError = err)
        synchronized(lock) {
            ring.add(entry)
            if (ring.size > MAX_IN_MEMORY_LINES) {
                ring.subList(0, ring.size - MAX_IN_MEMORY_LINES).clear()
            }
            _lines.value = ring.toList()
            runCatching { file?.appendText(clean + "\n") }
        }
    }

    fun snapshotText(): String = synchronized(lock) {
        ring.joinToString("\n") { it.text }
    }

    private companion object {
        const val MAX_IN_MEMORY_LINES = 1500
    }
}
