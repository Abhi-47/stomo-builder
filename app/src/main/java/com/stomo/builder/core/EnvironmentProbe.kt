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
    val termuxInstalled: Boolean = false,
    val termuxRunPermission: Boolean = false,
    val rooted: Boolean = false,
    val suImpl: String = "unknown",
    val termuxBash: Boolean = false,
    val python3: Boolean = false,
    val unzip: Boolean = false,
    val erofsTools: Boolean = false,
    val dataFreeBytes: Long = 0L,
    val workDirFreeBytes: Long = 0L
) {
    val blockers: List<String>
        get() = buildList {
            if (!allFilesAccess) add("All files access is not granted.")
            if (!termuxInstalled) add("Termux is not installed.")
            if (termuxInstalled && !termuxRunPermission) add("RUN_COMMAND permission for Termux not granted.")
            if (!rooted) add("Root (su) is not available or was denied.")
            if (!termuxBash) add("Termux bash not found at ${RootShell.TERMUX_BASH}.")
            if (!python3) add("python3 missing in Termux: run `pkg install python unzip`.")
            if (dataFreeBytes in 1 until MIN_DATA_FREE)
                add("Only ${human(dataFreeBytes)} free on /data; the build needs about 40 GB.")
        }

    val warnings: List<String>
        get() = buildList {
            if (!notificationsAllowed) add("Notifications are off: no background build progress.")
            if (!unzip) add("unzip not found in Termux; the script will try to install it.")
            if (!erofsTools) add("erofs-utils not detected; the script falls back to its DNA tools.")
            if (workDirFreeBytes in 1 until MIN_WORKDIR_FREE)
                add("Only ${human(workDirFreeBytes)} free on the workspace volume.")
        }

    val ready: Boolean get() = checked && blockers.isEmpty()

    companion object {
        const val MIN_DATA_FREE = 40L * 1024 * 1024 * 1024
        const val MIN_WORKDIR_FREE = 12L * 1024 * 1024 * 1024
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
            val termuxInstalled = TermuxRunner.isInstalled(context)
            val termuxPerm = TermuxRunner.hasRunPermission(context)
            val rooted = shell.rootAvailable()

            if (!rooted) {
                return@withContext EnvStatus(
                    checked = true, allFilesAccess = allFiles, notificationsAllowed = notifications,
                    termuxInstalled = termuxInstalled, termuxRunPermission = termuxPerm, rooted = false,
                    dataFreeBytes = freeBytes("/data"), workDirFreeBytes = freeBytes(workDir)
                )
            }
            val bash = shell.isExecutable(RootShell.TERMUX_BASH)
            val probe = shell.exec(
                "export PATH=${RootShell.TERMUX_BIN}:\$PATH; " +
                    "command -v python3 >/dev/null 2>&1 && echo PY; " +
                    "command -v unzip >/dev/null 2>&1 && echo UNZIP; " +
                    "command -v mkfs.erofs >/dev/null 2>&1 && echo EROFS; true", 20_000
            ).output

            EnvStatus(
                checked = true, allFilesAccess = allFiles, notificationsAllowed = notifications,
                termuxInstalled = termuxInstalled, termuxRunPermission = termuxPerm,
                rooted = true, suImpl = shell.suVersion(), termuxBash = bash,
                python3 = probe.contains("PY"), unzip = probe.contains("UNZIP"),
                erofsTools = probe.contains("EROFS"),
                dataFreeBytes = freeBytes("/data"), workDirFreeBytes = freeBytes(workDir)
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
