package com.stomo.builder.core

import com.stomo.builder.model.DeviceFolder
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
        for (f in files) {
            val name = f.name.uppercase()
            if (f.isFile) {
                when {
                    name.contains("STOMO") && name.contains("BASE") -> base = f.absolutePath
                    name.contains("STOMO") && name.contains("DEVICE") -> devices = f.absolutePath
                    name.contains("PLATFORM") && name.contains("TOOLS") -> ptools = f.absolutePath
                    name == "BUILD_STOMO.SH" -> script = true
                }
            } else if (f.isDirectory) {
                val sub = f.listFiles()?.filter { it.isFile } ?: emptyList()
                if (sub.isNotEmpty()) {
                    deviceFolders += DeviceFolder(f.name, f.absolutePath, sub.map { it.name }, sub.sumOf { it.length() })
                }
            }
        }
        return Workspace(workDir, base, devices, ptools, script, deviceFolders)
    }

    fun findNewestZip(workDir: String): java.io.File? {
        val dir = File(workDir)
        if (!dir.isDirectory) return null
        return dir.walkTopDown().filter { it.isFile && it.name.endsWith(".zip", true) }
            .maxByOrNull { it.lastModified() }
    }
}
