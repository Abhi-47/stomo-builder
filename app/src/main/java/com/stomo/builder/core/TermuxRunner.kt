package com.stomo.builder.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/**
 * Fires build_stomo.sh through Termux's RunCommandService instead of a private
 * su shell. Termux runs the launcher wrapper with bash; the script self-elevates
 * with su from inside Termux as it already does.
 *
 * The user must enable external apps once:
 *   echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings
 */
object TermuxRunner {

    const val PACKAGE = "com.termux"
    const val RUN_SERVICE = "com.termux.app.RunCommandService"
    const val ACTION_RUN = "com.termux.RUN_COMMAND"
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"

    private const val EXTRA_PATH = "com.termux.RUN_COMMAND_PATH"
    private const val EXTRA_ARGS = "com.termux.RUN_COMMAND_ARGUMENTS"
    private const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    private const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
    private const val EXTRA_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
    private const val EXTRA_DESCRIPTION = "com.termux.RUN_COMMAND_COMMAND_DESCRIPTION"
    private const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"

    fun isInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(PACKAGE, 0); true
    }.getOrDefault(false)

    fun hasRunPermission(context: Context): Boolean =
        context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * @param background true = headless (result via pendingIntent); false = shown in a Termux session.
     * @return null on success, or a human message if Termux could not be reached.
     */
    fun run(
        context: Context,
        launcherPath: String,
        workDir: String,
        background: Boolean,
        resultPendingIntent: PendingIntent? = null
    ): String? {
        if (!isInstalled(context)) return "Termux is not installed."
        val intent = Intent().apply {
            setClassName(PACKAGE, RUN_SERVICE)
            action = ACTION_RUN
            putExtra(EXTRA_PATH, RootShell.TERMUX_BASH)
            putExtra(EXTRA_ARGS, arrayOf(launcherPath))
            putExtra(EXTRA_WORKDIR, workDir)
            putExtra(EXTRA_BACKGROUND, background)
            putExtra(EXTRA_SESSION_ACTION, "0") // new/recreate session, bring to front
            putExtra(EXTRA_LABEL, "STOMO OS build")
            putExtra(EXTRA_DESCRIPTION, "Running build_stomo.sh")
            if (resultPendingIntent != null) putExtra(EXTRA_PENDING_INTENT, resultPendingIntent)
        }
        return try {
            ContextCompat.startForegroundService(context, intent)
            null
        } catch (t: Throwable) {
            "Could not start Termux RunCommandService: ${t.message}. " +
                "Grant the RUN_COMMAND permission and set allow-external-apps=true."
        }
    }

    const val RESULT_BUNDLE = "result"
    const val RESULT_EXIT = "exitCode"
    const val RESULT_ERR = "err"
    const val RESULT_ERRMSG = "errmsg"
    const val RESULT_STDERR = "stderr"
}
