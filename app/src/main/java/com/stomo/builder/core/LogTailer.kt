package com.stomo.builder.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * Follows the live log the launcher wrapper tees to. Because the real build is a
 * root process owned by su, we cannot read its pipe directly; we read the file.
 */
class LogTailer(
    private val liveLog: File,
    private val exitFile: File,
    private val onLine: (String) -> Unit
) {
    companion object {
        const val EXIT_MARKER = "__STOMO_EXIT__:"
        const val CANCELLED = -999
        const val TIMEOUT = -998
    }

    /** Streams new lines until the exit marker appears. Returns the script exit code. */
    suspend fun follow(
        isCancelled: () -> Boolean,
        timeoutMs: Long = 3L * 60 * 60 * 1000
    ): Int = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        var pos = 0L
        var carry = ""

        fun drain() {
            if (!liveLog.exists()) return
            RandomAccessFile(liveLog, "r").use { raf ->
                if (raf.length() < pos) { pos = 0; carry = "" } // file was truncated/recreated
                raf.seek(pos)
                val remaining = raf.length() - pos
                if (remaining <= 0) return
                val buf = ByteArray(remaining.coerceAtMost(2L shl 20).toInt())
                val n = raf.read(buf)
                if (n <= 0) return
                pos += n
                carry += String(buf, 0, n, StandardCharsets.UTF_8)
                val parts = carry.split('\n')
                carry = parts.last()
                for (i in 0 until parts.size - 1) emit(parts[i])
            }
        }

        fun emit(line: String) {
            val idx = line.indexOf(EXIT_MARKER)
            if (idx >= 0) return // marker line is not shown as output
            onLine(line)
        }

        while (true) {
            drain()
            if (exitFile.exists()) {
                drain()
                if (carry.isNotBlank() && !carry.contains(EXIT_MARKER)) emit(carry)
                val code = runCatching { exitFile.readText().trim().toInt() }.getOrDefault(-1)
                return@withContext code
            }
            if (isCancelled()) return@withContext CANCELLED
            if (System.currentTimeMillis() - started > timeoutMs) return@withContext TIMEOUT
            delay(400)
        }
        @Suppress("UNREACHABLE_CODE")
        -1
    }
}
