package com.stomo.builder.core

import android.content.Context
import java.io.File

object ScriptInstaller {
    fun bundledAvailable(ctx: Context): Boolean = runCatching {
        ctx.assets.open("build_stomo.sh").close(); true
    }.getOrDefault(false)

    fun bundledSha256(ctx: Context): String = runCatching {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        ctx.assets.open("build_stomo.sh").use { input ->
            val buf = ByteArray(8192); var n: Int
            while (input.read(buf).also { n = it } > 0) md.update(buf, 0, n)
        }
        md.digest().joinToString("") { "%02x".format(it) }.take(12)
    }.getOrDefault("n/a")

    fun install(ctx: Context, workDir: String, useBundled: Boolean, shell: RootShell): Result<String> = runCatching {
        val target = File(workDir, "build_stomo.sh")
        if (useBundled) {
            ctx.assets.open("build_stomo.sh").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
        if (!target.isFile) throw IllegalStateException("build_stomo.sh not found in $workDir")
        // strip CRLF
        val text = target.readText().replace("\r\n", "\n")
        target.writeText(text)
        shell.exec("chmod 755 ${ArgBuilder.quote(target.absolutePath)}", 10_000)
        target.absolutePath
    }
}
