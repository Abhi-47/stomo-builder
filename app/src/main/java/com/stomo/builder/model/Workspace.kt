package com.stomo.builder.model

import java.io.File

data class DeviceFolder(val name: String, val path: String, val files: List<String>, val sizeBytes: Long) {
    val isBuildable: Boolean get() = files.isNotEmpty()
    val summary: String get() = "${files.size} files"
}

data class Workspace(
    val workDir: String = "",
    val baseZip: String? = null,
    val devicesZip: String? = null,
    val platformToolsZip: String? = null,
    val scriptInFolder: Boolean = false,
    val deviceFolders: List<DeviceFolder> = emptyList()
) {
    val isReady: Boolean get() = baseZip != null && devicesZip != null && deviceFolders.any { it.isBuildable }
}
