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

/** Resolves SAF file/folder selections to real paths (zero-copy when on storage, stream-copy fallback otherwise). */
object AttachmentManager {

    enum class Slot(val display: String) {
        BASE("STOMO Base ZIP"),
        DEVICES("STOMO Devices ZIP"),
        PTOOLS("Windows Platform Tools ZIP"),
        FIRMWARE("Stock Firmware"),
        SCRIPT("build_stomo.sh")
    }

    fun resolveTreePath(uri: Uri): String? = runCatching {
        if (!DocumentsContract.isTreeUri(uri)) return@runCatching null
        resolveDocId(uri.authority, DocumentsContract.getTreeDocumentId(uri))
    }.getOrNull()

    fun resolveDocumentPath(context: Context, uri: Uri): String? = runCatching {
        if (uri.scheme == "file") return@runCatching uri.path
        if (DocumentsContract.isDocumentUri(context, uri)) {
            return@runCatching resolveDocId(uri.authority, DocumentsContract.getDocumentId(uri))
        }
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
            "com.android.providers.downloads.documents" -> if (docId.startsWith("/")) docId else null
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
        return name.ifBlank { uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "import.bin" }
    }

    suspend fun selectSingleFile(
        context: Context,
        slot: Slot,
        uri: Uri,
        workDir: String,
        onStatus: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val direct = resolveDocumentPath(context, uri)?.let { File(it) }?.takeIf { it.isFile && it.canRead() }
            if (direct != null) return@runCatching direct.absolutePath

            val importDir = File(workDir, ".stomo_imports")
            if (!importDir.exists() && !importDir.mkdirs()) error("Cannot create ${importDir.absolutePath}")
            val name = if (slot == Slot.SCRIPT) "build_stomo.sh" else displayName(context, uri)
            val target = File(importDir, name)
            val size = querySize(context, uri)
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> copyWithProgress(input, output, size, name, onStatus) }
            } ?: error("Cannot open $name")
            target.absolutePath
        }
    }

    suspend fun selectFirmwareFiles(
        context: Context,
        uris: List<Uri>,
        workDir: String,
        codename: String,
        onStatus: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (uris.isEmpty()) error("No files selected")
            val directFiles = uris.mapNotNull { u ->
                resolveDocumentPath(context, u)?.let { File(it) }?.takeIf { it.isFile && it.canRead() }
            }
            if (directFiles.size == uris.size) {
                if (directFiles.size == 1 && directFiles[0].name.endsWith(".zip", true)) {
                    return@runCatching directFiles[0].absolutePath
                }
                val parents = directFiles.mapNotNull { it.parentFile?.absolutePath }.distinct()
                if (parents.size == 1) {
                    return@runCatching parents[0]
                }
            }

            val cn = codename.trim().lowercase().ifBlank { "stock" }
            val destDir = File(workDir, ".stomo_imports/$cn")
            if (!destDir.exists() && !destDir.mkdirs()) error("Cannot create ${destDir.absolutePath}")
            for (u in uris) {
                val name = displayName(context, u)
                val dst = File(destDir, name)
                val size = querySize(context, u)
                context.contentResolver.openInputStream(u)?.use { input ->
                    dst.outputStream().use { output -> copyWithProgress(input, output, size, name, onStatus) }
                } ?: error("Cannot open $name")
            }
            destDir.absolutePath
        }
    }

    suspend fun selectFirmwareFolder(
        context: Context,
        treeUri: Uri,
        workDir: String,
        codename: String,
        onStatus: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolved = resolveTreePath(treeUri)
            if (resolved != null) {
                val dir = File(resolved)
                if (!dir.isDirectory) error("Folder not accessible: $resolved")
                val hasFiles = dir.listFiles()?.any { it.isFile } == true
                if (!hasFiles) error("Selected folder is empty: ${dir.name}")
                return@runCatching dir.absolutePath
            }

            val treeId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeId)
            val cn = codename.trim().lowercase().ifBlank { "stock" }
            val destDir = File(workDir, ".stomo_imports/$cn")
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
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) continue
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
            destDir.absolutePath
        }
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
