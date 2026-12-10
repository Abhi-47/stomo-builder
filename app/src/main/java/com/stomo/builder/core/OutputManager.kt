package com.stomo.builder.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object OutputManager {
    fun mimeFor(path: String): String {
        val lower = path.lowercase()
        return when {
            lower.endsWith(".7z") -> "application/x-7z-compressed"
            lower.endsWith(".tar.zst") -> "application/zstd"
            lower.endsWith(".tar.xz") -> "application/x-xz"
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> "application/gzip"
            lower.endsWith(".log") || lower.endsWith(".txt") -> "text/plain"
            else -> "application/zip"
        }
    }

    fun share(ctx: Context, path: String, mime: String? = null): Result<Unit> = runCatching {
        val f = File(path)
        if (!f.isFile) error("File not found: $path")
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime ?: mimeFor(path)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Share ${f.name}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(chooser)
    }

    fun shareText(ctx: Context, text: String, title: String): Result<Unit> = runCatching {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text.takeLast(100_000))
        }
        val chooser = Intent.createChooser(send, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(chooser)
    }

    fun openFolder(ctx: Context, dir: String): Boolean = runCatching {
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(dir), "resource/folder")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(i); true
    }.getOrDefault(false)

    suspend fun copyToDownloads(path: String, shell: RootShell): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(path)
            if (!src.isFile) error("File not found: $path")
            val dest = File("/sdcard/Download", src.name)
            if (src.absolutePath == dest.absolutePath) return@runCatching dest.absolutePath
            val direct = runCatching {
                src.inputStream().use { input ->
                    dest.outputStream().use { output -> input.copyTo(output, 2 shl 20) }
                }
                true
            }.getOrDefault(false)
            if (!direct) {
                val res = shell.exec("cp -f ${ArgBuilder.quote(src.absolutePath)} ${ArgBuilder.quote(dest.absolutePath)}", 600_000)
                if (res.exitCode != 0) throw IllegalStateException(res.output.ifBlank { "cp failed (${res.exitCode})" })
            }
            dest.absolutePath
        }
    }

    suspend fun deleteOutput(dir: String, shell: RootShell): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val f = File(dir)
            if (f.deleteRecursively()) true
            else shell.exec("rm -rf ${ArgBuilder.quote(dir)}", 120_000).exitCode == 0 && !File(dir).exists()
        }.getOrDefault(false)
    }

    suspend fun cleanWorkTree(shell: RootShell): String = withContext(Dispatchers.IO) {
        val res = shell.exec("rm -rf /data/DNA /data/local/STOMO_BASE /data/local/stomo_workspace /data/local/tmp/stomo_* && echo OK", 120_000)
        if (res.output.contains("OK")) "cleaned" else "exit ${res.exitCode}"
    }
}
