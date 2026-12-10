package com.stomo.builder.core

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class EnvStatus(
    val checked: Boolean = false,
    val allFilesAccess: Boolean = false,
    val notificationsAllowed: Boolean = false,
    val termuxAppInstalled: Boolean = false,
    val termuxRunPermission: Boolean = false,
    val rooted: Boolean = false,
    val suImpl: String = "unknown",
    val termuxBash: Boolean = false,
    val python3: Boolean = false,
    val unzip: Boolean = false,
    val sevenZip: Boolean = false,
    val erofsTools: Boolean = false,
    val pythonVersion: String = "",
    val dataFreeBytes: Long = 0L,
    val workDirFreeBytes: Long = 0L
) {
    val runtimeReady: Boolean get() = termuxBash && python3 && unzip && sevenZip
    val blockers: List<String>
        get() = buildList {
            if (!allFilesAccess) add("All files access is not granted.")
            if (!rooted) add("Root (su) is not available or was denied.")
            if (rooted && !termuxBash)
                add("Built-in Termux runtime not installed yet — tap 'Setup Termux & Deps'.")
            if (rooted && termuxBash && !python3)
                add("python3 missing — tap 'Setup Termux & Deps'.")
            if (dataFreeBytes in 1 until MIN_DATA_FREE_BLOCK)
                add("Only ${human(dataFreeBytes)} free on /data; need at least 8 GB.")
        }

    val warnings: List<String>
        get() = buildList {
            if (!notificationsAllowed) add("Notifications are off: no background build notification.")
            if (rooted && termuxBash && !unzip) add("unzip missing — tap 'Setup Termux & Deps'.")
            if (rooted && termuxBash && !sevenZip) add("7zz archiver missing — tap 'Setup Termux & Deps' for .7z / fast ZIP.")
            if (dataFreeBytes in MIN_DATA_FREE_BLOCK until MIN_DATA_FREE_WARN)
                add("Free /data space is ${human(dataFreeBytes)} (30+ GB recommended).")
            if (workDirFreeBytes in 1 until MIN_WORKDIR_FREE)
                add("Only ${human(workDirFreeBytes)} free on workspace storage.")
        }

    val ready: Boolean get() = checked && blockers.isEmpty()

    companion object {
        const val MIN_DATA_FREE_BLOCK = 8L * 1024 * 1024 * 1024
        const val MIN_DATA_FREE_WARN = 30L * 1024 * 1024 * 1024
        const val MIN_WORKDIR_FREE = 10L * 1024 * 1024 * 1024
        fun human(bytes: Long): String {
            if (bytes <= 0) return "unknown"
            val u = listOf("B", "KB", "MB", "GB", "TB"); var v = bytes.toDouble(); var i = 0
            while (v >= 1024 && i < u.lastIndex) { v /= 1024; i++ }
            return String.format("%.1f %s", v, u[i])
        }
    }
}

object EnvironmentProbe {

    suspend fun probe(context: Context, workDir: String, shell: RootShell): EnvStatus =
        withContext(Dispatchers.IO) {
            val allFiles = hasAllFilesAccess()
            val notifications = hasNotificationPermission(context)
            val termuxPkg = TermuxRunner.isInstalled(context)
            val termuxPerm = TermuxRunner.hasRunPermission(context)
            val rooted = shell.rootAvailable()

            if (!rooted) {
                return@withContext EnvStatus(
                    checked = true, allFilesAccess = allFiles, notificationsAllowed = notifications,
                    termuxAppInstalled = termuxPkg, termuxRunPermission = termuxPerm, rooted = false,
                    dataFreeBytes = freeBytes("/data"), workDirFreeBytes = freeBytes(workDir)
                )
            }

            // Ensure symlink exists if standalone runtime was previously installed at /data/local/stomo_termux
            val probe = shell.exec(
                "if [ ! -e ${RootShell.TERMUX_PREFIX} ] && [ -d ${RootShell.STANDALONE_PREFIX} ]; then " +
                    "mkdir -p /data/data/com.termux/files && " +
                    "ln -sfn ${RootShell.STANDALONE_PREFIX} ${RootShell.TERMUX_PREFIX} && " +
                    "ln -sfn ${RootShell.STANDALONE_HOME} ${RootShell.TERMUX_HOME}; " +
                "fi; " +
                RootShell.termuxEnvPrefix() +
                    "[ -x ${RootShell.TERMUX_BASH} ] && echo BASH; " +
                    "PYV=\$(python3 -c 'import sys; print(f\"{sys.version_info[0]}.{sys.version_info[1]}\")' 2>/dev/null) && [ -n \"\$PYV\" ] && echo \"PY:\$PYV\"; " +
                    "command -v unzip >/dev/null 2>&1 && echo UNZIP; " +
                    "command -v 7zz >/dev/null 2>&1 && echo SEVENZ; " +
                    "command -v mkfs.erofs >/dev/null 2>&1 && echo EROFS; true",
                20_000
            ).output

            val pyVer = Regex("PY:([0-9.]+)").find(probe)?.groupValues?.get(1).orEmpty()

            EnvStatus(
                checked = true,
                allFilesAccess = allFiles,
                notificationsAllowed = notifications,
                termuxAppInstalled = termuxPkg,
                termuxRunPermission = termuxPerm,
                rooted = true,
                suImpl = shell.suVersion(),
                termuxBash = probe.contains("BASH"),
                python3 = pyVer.isNotEmpty(),
                unzip = probe.contains("UNZIP"),
                sevenZip = probe.contains("SEVENZ"),
                erofsTools = probe.contains("EROFS"),
                pythonVersion = pyVer,
                dataFreeBytes = freeBytes("/data"),
                workDirFreeBytes = freeBytes(workDir)
            )
        }

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else File("/sdcard").canRead()

    fun hasNotificationPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        else true

    private fun freeBytes(path: String): Long = runCatching {
        val t = generateSequence(File(path)) { it.parentFile }.firstOrNull { it.exists() } ?: return 0L
        StatFs(t.absolutePath).availableBytes
    }.getOrDefault(0L)
}
