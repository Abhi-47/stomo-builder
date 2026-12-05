package com.stomo.builder.model

data class DeviceFolder(val name: String, val path: String, val files: List<String>, val sizeBytes: Long) {
    val isBuildable: Boolean get() = files.isNotEmpty()
    val summary: String get() = "${files.size} files"
}

data class OutputArtifact(
    val name: String,
    val dirPath: String,
    val zipPath: String?,
    val sizeBytes: Long,
    val modifiedMs: Long
)

data class Workspace(
    val workDir: String = "",
    val baseZip: String? = null,
    val devicesZip: String? = null,
    val platformToolsZip: String? = null,
    val scriptInFolder: Boolean = false,
    val deviceFolders: List<DeviceFolder> = emptyList(),
    val firmwareZips: List<String> = emptyList(),
    val outputs: List<OutputArtifact> = emptyList()
) {
    val hasFirmware: Boolean get() = deviceFolders.any { it.isBuildable } || firmwareZips.isNotEmpty()
    val isReady: Boolean get() = baseZip != null && devicesZip != null && hasFirmware
}
