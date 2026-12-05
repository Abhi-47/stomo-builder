package com.stomo.builder.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class LogLine(val text: String, val isError: Boolean = false)

class LogBuffer {
    private val _lines = MutableStateFlow<List<LogLine>>(emptyList())
    val lines: StateFlow<List<LogLine>> = _lines.asStateFlow()

    private var file: File? = null
    val logFile: File? get() = file

    fun openFile(dir: File) {
        dir.mkdirs()
        file = File(dir, "stomo_${System.currentTimeMillis()}.log")
    }

    fun closeFile() { /* no-op */ }

    fun app(msg: String) { append(msg) }
    fun append(line: String) {
        _lines.value = _lines.value + LogLine(line)
        file?.appendText(line + "\n")
    }

    fun snapshotText(): String = _lines.value.joinToString("\n") { it.text }
}
