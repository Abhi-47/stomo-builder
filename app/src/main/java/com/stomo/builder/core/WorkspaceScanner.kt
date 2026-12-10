package com.stomo.builder.core

import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.OutputArtifact
import com.stomo.builder.model.Workspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object WorkspaceScanner {

    suspend fun buildFromSelections(options: BuildOptions): Workspace = withContext(Dispatchers.IO) {
        val base = options.selectedBaseZip.takeIf { it.isNotBlank() && File(it).isFile }
        val devices = options.selectedDevicesZip.takeIf { it.isNotBlank() && File(it).isFile }
        val ptools = options.selectedPtoolsZip.takeIf { it.isNotBlank() && File(it).isFile }
        val script = options.selectedScriptPath.takeIf { it.isNotBlank() && File(it).isFile }

        val fwFile = options.selectedFirmwarePath.takeIf { it.isNotBlank() }?.let { File(it) }
        val (fwPath, fwSummary) = when {
            fwFile == null || !fwFile.exists() -> null to null
            fwFile.isFile -> fwFile.absolutePath to "${fwFile.name} (${EnvStatus.human(fwFile.length())})"
            fwFile.isDirectory -> {
                val sub = fwFile.listFiles()?.filter { it.isFile }.orEmpty()
                if (sub.isEmpty()) null to null
                else fwFile.absolutePath to "${fwFile.name}/ (${sub.size} files · ${EnvStatus.human(sub.sumOf { it.length() })})"
            }
            else -> null to null
        }

        val combinedOutputs = (scanOutputs(options.workDir) + scanOutputs(ArgBuilder.STAGED_INPUT_DIR))
            .distinctBy { it.dirPath + "|" + (it.zipPath ?: "") }
            .sortedByDescending { it.modifiedMs }

        Workspace(
            workDir = options.workDir,
            baseZip = base,
            devicesZip = devices,
            platformToolsZip = ptools,
            firmwarePath = fwPath,
            firmwareSummary = fwSummary,
            scriptPath = script,
            outputs = combinedOutputs
        )
    }

    private val ARCHIVE_EXTS = listOf(".zip", ".7z", ".tar.zst", ".tar.xz", ".tar.gz")

    fun isArchiveName(name: String): Boolean {
        val lower = name.lowercase()
        return ARCHIVE_EXTS.any { lower.endsWith(it) }
    }

    fun scanOutputs(workDir: String): List<OutputArtifact> {
        val dir = File(workDir)
        if (!dir.isDirectory) return emptyList()
        val outputs = mutableListOf<OutputArtifact>()
        val files = dir.listFiles() ?: return emptyList()
        for (f in files) {
            val upper = f.name.uppercase()
            if (f.isFile && upper.startsWith("STOMO_OS_") && isArchiveName(f.name)) {
                outputs += OutputArtifact(f.name, f.parent ?: workDir, f.absolutePath, f.length(), f.lastModified())
            } else if (f.isDirectory && upper.startsWith("STOMO_OUTPUT_")) {
                val sub = f.listFiles() ?: emptyArray()
                val archive = sub.filter { it.isFile && isArchiveName(it.name) }
                    .maxByOrNull { it.lastModified() }
                val size = archive?.length() ?: sub.filter { it.isFile }.sumOf { it.length() }
                outputs += OutputArtifact(
                    name = archive?.name ?: f.name,
                    dirPath = f.absolutePath,
                    zipPath = archive?.absolutePath,
                    sizeBytes = size,
                    modifiedMs = archive?.lastModified() ?: f.lastModified()
                )
            }
        }
        return outputs.sortedByDescending { it.modifiedMs }
    }

    fun findNewestZip(workDir: String): File? {
        val dir = File(workDir)
        if (!dir.isDirectory) return null
        return dir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("STOMO_OS_", true) && isArchiveName(it.name) }
            .maxByOrNull { it.lastModified() }
            ?: dir.walkTopDown()
                .filter {
                    it.isFile && isArchiveName(it.name) &&
                        it.parentFile?.name?.startsWith("STOMO_OUTPUT_", true) == true
                }
                .maxByOrNull { it.lastModified() }
    }
}
