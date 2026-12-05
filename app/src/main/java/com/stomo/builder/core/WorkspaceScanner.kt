package com.stomo.builder.core

import com.stomo.builder.model.DeviceFolder
import com.stomo.builder.model.OutputArtifact
import com.stomo.builder.model.Workspace
import java.io.File

object WorkspaceScanner {
    fun scan(workDir: String): Workspace {
        val dir = File(workDir)
        if (!dir.isDirectory) return Workspace(workDir = workDir)
        val files = dir.listFiles() ?: emptyArray()
        var base: String? = null
        var devices: String? = null
        var ptools: String? = null
        var script = false
        val deviceFolders = mutableListOf<DeviceFolder>()
        val firmwareZips = mutableListOf<String>()
        val outputs = mutableListOf<OutputArtifact>()

        for (f in files.sortedBy { it.name.lowercase() }) {
            val upper = f.name.uppercase()
            if (f.isFile) {
                when {
                    upper.contains("STOMO") && upper.contains("BASE") && upper.endsWith(".ZIP") -> base = f.absolutePath
                    upper.contains("STOMO") && upper.contains("DEVICE") && upper.endsWith(".ZIP") -> devices = f.absolutePath
                    upper.contains("PLATFORM") && upper.contains("TOOLS") && upper.endsWith(".ZIP") -> ptools = f.absolutePath
                    upper == "BUILD_STOMO.SH" -> script = true
                    upper.startsWith("STOMO_OS_") && upper.endsWith(".ZIP") -> {
                        outputs += OutputArtifact(
                            name = f.name,
                            dirPath = f.parent ?: workDir,
                            zipPath = f.absolutePath,
                            sizeBytes = f.length(),
                            modifiedMs = f.lastModified()
                        )
                    }
                    upper.endsWith(".ZIP") && !upper.startsWith("STOMO") -> {
                        firmwareZips += f.absolutePath
                    }
                }
            } else if (f.isDirectory && !f.name.startsWith(".")) {
                if (upper.startsWith("STOMO_OUTPUT_")) {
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
                } else if (!upper.equals("STOCK_FLASH_SCRIPTS") && !upper.equals("LOST.FOUND")) {
                    val sub = f.listFiles()?.filter { it.isFile } ?: emptyList()
                    if (sub.isNotEmpty()) {
                        deviceFolders += DeviceFolder(f.name, f.absolutePath, sub.map { it.name }, sub.sumOf { it.length() })
                    }
                }
            }
        }
        return Workspace(
            workDir = workDir,
            baseZip = base,
            devicesZip = devices,
            platformToolsZip = ptools,
            scriptInFolder = script,
            deviceFolders = deviceFolders,
            firmwareZips = firmwareZips,
            outputs = outputs.sortedByDescending { it.modifiedMs }
        )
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
