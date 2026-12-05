package com.stomo.builder.core

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Imports source files/folders chosen via SAF into the workspace, resolving direct paths when possible. */
object AttachmentManager {

    enum class Slot(val display: String, val forcedName: String?) {
        BASE("STOMO Base zip", null),
        DEVICES("STOMO Devices zip", null),
        PTOOLS("Windows platform-tools zip", null),
        FIRMWARE("Device firmware files", null),
        SCRIPT("build_stomo.sh", "build_stomo.sh")
    }

    fun resolveTreePath(uri: Uri): String? = runCatching {
        if (!DocumentsContract.isTreeUri(uri)) return@runCatching null
        val docId = DocumentsContract.getTreeDocumentId(uri)
        resolveDocId(uri.authority, docId)
    }.getOrNull()

    fun resolveDocumentPath(context: Context, uri: Uri): String? = runCatching {
        if (uri.scheme == "file") return@runCatching uri.path
        if (DocumentsContract.isDocumentUri(context, uri)) {
            val docId = DocumentsContract.getDocumentId(uri)
            return@runCatching resolveDocId(uri.authority, docId)
        }
        // Fallback for document URIs
        val segs = uri.pathSegments
        val docIdx = segs.indexOf("document")
        if (docIdx >= 0 && docIdx + 1 < segs.size) {
            return@runCatching resolveDocId(uri.authority, segs[docIdx + 1])
        }
        null
    }.getOrNull()

    private fun resolveDocId(authority: String?, docId: String): String? {
        if (docId.startsWith("raw:")) return docId.removePrefix("raw:")
        return when (authority) {
            "com.android.externalstorage.documents" -> {
                val idx = docId.indexOf(':')
                if (idx <= 0) return null
                val volume = docId.substring(0, idx)
                val rel = docId.substring(idx + 1)
                if (volume.equals("primary", ignoreCase = true)) {
                    val root = Environment.getExternalStorageDirectory().absolutePath
                    if (rel.isEmpty()) root else "$root/$rel"
                } else {
                    "/storage/$volume/$rel"
                }
            }
            "com.android.providers.downloads.documents" -> {
                if (docId.startsWith("/")) docId else null
            }
            else -> null
        }
    }

    private fun displayName(context: Context, uri: Uri): String {
        resolveDocumentPath(context, uri)?.let { p ->
            val f = File(p)
            if (f.name.isNotBlank()) return f.name
        }
        var name = ""
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) name = c.getString(i).orEmpty()
                }
            }
        }
        if (name.isBlank()) {
            name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "import.bin"
        }
        return name
    }

    private fun normalizeSlotName(slot: Slot, rawName: String, idx: Int, total: Int): String {
        slot.forcedName?.let { return if (total > 1) "${idx}_$it" else it }
        val clean = rawName.substringAfterLast('/').ifBlank { "package.zip" }
        val upper = clean.uppercase()
        return when (slot) {
            Slot.BASE -> when {
                upper.contains("STOMO") && upper.contains("BASE") && upper.endsWith(".ZIP") -> clean
                upper.endsWith(".ZIP") -> "STOMO_BASE_$clean"
                else -> "STOMO_BASE_$clean.zip"
            }
            Slot.DEVICES -> when {
                upper.contains("STOMO") && upper.contains("DEVICE") && upper.endsWith(".ZIP") -> clean
                upper.endsWith(".ZIP") -> "STOMO_DEVICES_$clean"
                else -> "STOMO_DEVICES_$clean.zip"
            }
            Slot.PTOOLS -> when {
                upper.contains("PLATFORM") && upper.contains("TOOLS") && upper.endsWith(".ZIP") -> clean
                upper.endsWith(".ZIP") -> "platform-tools-$clean"
                else -> "platform-tools-$clean.zip"
            }
            Slot.FIRMWARE, Slot.SCRIPT -> clean
        }
    }

    suspend fun importToWorkDir(
        context: Context,
        slot: Slot,
        uris: List<Uri>,
        workDir: String,
        onStatus: (String) -> Unit = {}
    ): Result<List<String>> = copyAll(context, slot, uris, File(workDir), onStatus)

    suspend fun importFirmware(
        context: Context,
        uris: List<Uri>,
        workDir: String,
        codename: String,
        onStatus: (String) -> Unit = {}
    ): Result<List<String>> {
        val cn = codename.trim().lowercase().ifBlank { "stock" }
        return copyAll(context, Slot.FIRMWARE, uris, File(workDir, cn), onStatus)
    }

    suspend fun importFirmwareFolder(
        context: Context,
        treeUri: Uri,
        workDir: String,
        codename: String,
        onStatus: (String) -> Unit = {}
    ): Result<Pair<String, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val resolved = resolveTreePath(treeUri)
            val work = File(workDir)
            if (resolved != null) {
                val srcDir = File(resolved)
                if (!srcDir.isDirectory) error("Folder not accessible: $resolved")
                val files = srcDir.listFiles()?.filter { it.isFile } ?: emptyList()
                if (files.isEmpty()) error("No files inside ${srcDir.name}")
                if (srcDir.parentFile?.absolutePath == work.absolutePath) {
                    return@runCatching srcDir.name to files.size
                }
                val targetName = codename.trim().lowercase().ifBlank { srcDir.name.lowercase() }
                val destDir = File(work, targetName)
                if (!destDir.exists() && !destDir.mkdirs()) error("Cannot create ${destDir.absolutePath}")
                files.forEachIndexed { idx, src ->
                    onStatus("Copying ${src.name} (${idx + 1}/${files.size})…")
                    val dst = File(destDir, src.name)
                    if (src.absolutePath != dst.absolutePath) {
                        src.inputStream().use { input ->
                            dst.outputStream().use { output -> copyWithProgress(input, output, src.length(), src.name, onStatus) }
                        }
                    }
                }
                return@runCatching targetName to files.size
            }

            // Fallback via DocumentFile/DocumentsContract child query
            val treeId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeId)
            val targetName = codename.trim().lowercase().ifBlank { "stock" }
            val destDir = File(work, targetName)
            if (!destDir.exists() && !destDir.mkdirs()) error("Cannot create ${destDir.absolutePath}")
            var count = 0
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                ),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val mime = c.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val id = c.getString(0)
                    val name = c.getString(1) ?: "file_$count"
                    val size = c.getLong(3)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    val dst = File(destDir, name)
                    context.contentResolver.openInputStream(docUri)?.use { input ->
                        dst.outputStream().use { output -> copyWithProgress(input, output, size, name, onStatus) }
                    }
                    count++
                }
            }
            if (count == 0) error("No files found in selected folder")
            targetName to count
        }
    }

    private suspend fun copyAll(
        context: Context,
        slot: Slot,
        uris: List<Uri>,
        destDir: File,
        onStatus: (String) -> Unit
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext Result.failure(IllegalStateException("Nothing selected"))
        if (!destDir.exists() && !destDir.mkdirs())
            return@withContext Result.failure(IllegalStateException("Cannot create ${destDir.absolutePath}"))

        val written = mutableListOf<String>()
        for ((idx, uri) in uris.withIndex()) {
            val rawName = displayName(context, uri)
            val finalName = normalizeSlotName(slot, rawName, idx, uris.size)
            val target = File(destDir, finalName)

            val resolvedPath = resolveDocumentPath(context, uri)
            val directFile = resolvedPath?.let { File(it) }?.takeIf { it.isFile && it.canRead() }

            // Already in destination with matching name -> instant no-op
            if (directFile != null && directFile.absolutePath == target.absolutePath) {
                written += target.absolutePath
                continue
            }

            val ok = runCatching {
                if (directFile != null) {
                    directFile.inputStream().use { input ->
                        target.outputStream().use { output ->
                            copyWithProgress(input, output, directFile.length(), finalName, onStatus)
                        }
                    }
                } else {
                    val size = querySize(context, uri)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output ->
                            copyWithProgress(input, output, size, finalName, onStatus)
                        }
                    } ?: throw IllegalStateException("Cannot open $rawName")
                }
                true
            }.getOrElse { return@withContext Result.failure(it) }
            if (ok) written += target.absolutePath
        }
        Result.success(written)
    }

    private fun querySize(context: Context, uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else -1L
        } ?: -1L
    }.getOrDefault(-1L)

    private fun copyWithProgress(
        input: InputStream,
        output: OutputStream,
        totalBytes: Long,
        name: String,
        onStatus: (String) -> Unit
    ) {
        val buf = ByteArray(2 shl 20)
        var copied = 0L
        var lastPct = -10
        var n: Int
        while (input.read(buf).also { n = it } > 0) {
            output.write(buf, 0, n)
            copied += n
            if (totalBytes > 0) {
                val pct = ((copied * 100) / totalBytes).toInt()
                if (pct >= lastPct + 10) {
                    lastPct = pct
                    onStatus("$name ($pct%)")
                }
            } else {
                onStatus("$name (${EnvStatus.human(copied)})")
            }
        }
    }
}
