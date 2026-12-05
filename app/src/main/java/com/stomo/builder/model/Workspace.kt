package com.stomo.builder.model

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
    val firmwarePath: String? = null,
    val firmwareSummary: String? = null,
    val scriptPath: String? = null,
    val outputs: List<OutputArtifact> = emptyList()
) {
    val hasFirmware: Boolean get() = firmwarePath != null
    val isReady: Boolean get() = baseZip != null && devicesZip != null && hasFirmware
}
