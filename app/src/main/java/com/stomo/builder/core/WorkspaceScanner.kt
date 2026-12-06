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

    fun scanOutputs(workDir: String): List<OutputArtifact> {
        val dir = File(workDir)
        if (!dir.isDirectory) return emptyList()
        val outputs = mutableListOf<OutputArtifact>()
        val files = dir.listFiles() ?: return emptyList()
        for (f in files) {
            val upper = f.name.uppercase()
            if (f.isFile && upper.startsWith("STOMO_OS_") && upper.endsWith(".ZIP")) {
                outputs += OutputArtifact(f.name, f.parent ?: workDir, f.absolutePath, f.length(), f.lastModified())
            } else if (f.isDirectory && upper.startsWith("STOMO_OUTPUT_")) {
                val sub = f.listFiles() ?: emptyArray()
                val zip = sub.firstOrNull { it.isFile && it.name.endsWith(".zip", true) }
                val size = zip?.length() ?: sub.filter { it.isFile }.sumOf { it.length() }
                outputs += OutputArtifact(
                    name = zip?.name ?: f.name,
                    dirPath = f.absolutePath,
                    zipPath = zip?.absolutePath,
                    sizeBytes = size,
                    modifiedMs = zip?.lastModified() ?: f.lastModified()
                )
            }
        }
        return outputs.sortedByDescending { it.modifiedMs }
    }

    fun findNewestZip(workDir: String): File? {
        val dir = File(workDir)
        if (!dir.isDirectory) return null
        return dir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("STOMO_OS_", true) && it.name.endsWith(".zip", true) }
            .maxByOrNull { it.lastModified() }
            ?: dir.walkTopDown()
                .filter {
                    it.isFile && it.name.endsWith(".zip", true) &&
                        it.parentFile?.name?.startsWith("STOMO_OUTPUT_", true) == true
                }
                .maxByOrNull { it.lastModified() }
    }
}
