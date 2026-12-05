package com.stomo.builder.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Imports source files chosen via the Storage Access Framework into the workspace. */
object AttachmentManager {

    enum class Slot(val display: String, val forcedName: String?) {
        BASE("STOMO Base zip", null),
        DEVICES("STOMO Devices zip", null),
        PTOOLS("Windows platform-tools zip", null),
        FIRMWARE("Device firmware files", null),
        SCRIPT("build_stomo.sh", "build_stomo.sh")
    }

    private fun displayName(context: Context, uri: Uri): String {
        var name = "import.bin"
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) c.getString(i)?.let { name = it }
                }
            }
        }
        return name
    }

    suspend fun importToWorkDir(context: Context, slot: Slot, uris: List<Uri>, workDir: String): Result<List<String>> =
        copyAll(context, uris, File(workDir), slot.forcedName)

    suspend fun importFirmware(context: Context, uris: List<Uri>, workDir: String, codename: String): Result<List<String>> {
        val cn = codename.trim().lowercase().ifBlank { "stock" }
        return copyAll(context, uris, File(workDir, cn), null)
    }

    private suspend fun copyAll(context: Context, uris: List<Uri>, destDir: File, forcedName: String?): Result<List<String>> =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty()) return@withContext Result.failure(IllegalStateException("Nothing selected"))
            if (!destDir.exists() && !destDir.mkdirs())
                return@withContext Result.failure(IllegalStateException("Cannot create ${destDir.absolutePath}"))
            val written = mutableListOf<String>()
            for ((idx, uri) in uris.withIndex()) {
                val name = forcedName?.let { if (uris.size > 1) "${idx}_$it" else it } ?: displayName(context, uri)
                val target = File(destDir, name)
                val ok = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output, 1 shl 20) }
                    } ?: throw IllegalStateException("Cannot open $name")
                    true
                }.getOrElse { return@withContext Result.failure(it) }
                if (ok) written += target.absolutePath
            }
            Result.success(written)
        }
}
