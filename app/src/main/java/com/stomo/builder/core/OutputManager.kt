package com.stomo.builder.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object OutputManager {
    fun share(ctx: Context, path: String, mime: String = "application/zip"): Boolean {
        val f = File(path)
        if (!f.isFile) return false
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, "Share"))
        return true
    }

    fun shareText(ctx: Context, text: String, title: String): Boolean {
        val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
        ctx.startActivity(Intent.createChooser(i, title))
        return true
    }

    fun openFolder(ctx: Context, dir: String): Boolean = runCatching {
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(dir), "resource/folder")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(i); true
    }.getOrDefault(false)

    fun copyToDownloads(path: String, shell: RootShell): Result<String> = runCatching {
        val src = File(path)
        val dest = File("/sdcard/Download", src.name)
        val direct = runCatching { src.copyTo(dest, overwrite = true); true }.getOrDefault(false)
        if (!direct) {
            val res = shell.exec("cp -f ${ArgBuilder.quote(src.absolutePath)} ${ArgBuilder.quote(dest.absolutePath)}", 120_000)
            if (res.exitCode != 0) throw IllegalStateException(res.output.ifBlank { "cp failed (${res.exitCode})" })
        }
        dest.absolutePath
    }

    fun deleteOutput(dir: String, shell: RootShell): Boolean = runCatching {
        val f = File(dir)
        if (f.deleteRecursively()) true
        else shell.exec("rm -rf ${ArgBuilder.quote(dir)}", 60_000).exitCode == 0 && !File(dir).exists()
    }.getOrDefault(false)

    fun cleanWorkTree(shell: RootShell): String {
        val res = shell.exec("rm -rf /data/DNA /data/local/STOMO_BASE /data/local/tmp/stomo_* && echo OK", 60_000)
        return if (res.output.contains("OK")) "cleaned" else "exit ${res.exitCode}"
    }
}
