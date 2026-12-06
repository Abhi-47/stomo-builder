package com.stomo.builder.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.stomo.builder.MainActivity
import com.stomo.builder.R
import com.stomo.builder.core.BuildController
import com.stomo.builder.core.BuildEngine
import com.stomo.builder.core.BuildOutcome
import com.stomo.builder.core.BuildProgress
import com.stomo.builder.data.SettingsStore
import com.stomo.builder.model.UtilityMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

class BuildService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); createChannel() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                scope.launch { BuildController.engine?.cancel() }
                return START_NOT_STICKY
            }
            ACTION_START, ACTION_UTILITY -> {
                if (BuildController.state.value.isRunning) return START_NOT_STICKY
                startAsForeground(buildNotification("Starting…", null, true))
                acquireWakeLock()
                val options = SettingsStore(this).load()
                val logDir = File(getExternalFilesDir(null) ?: filesDir, "logs")
                BuildController.log.openFile(logDir)
                BuildController.markStarted(BuildController.log.logFile?.absolutePath)

                val engine = BuildEngine(this, BuildController.log) { p ->
                    BuildController.updateProgress(p)
                    notify(buildNotification(progressTitle(p), p.phase.ifBlank { null }, true, p))
                }
                BuildController.engine = engine

                val utilityMode = intent.getStringExtra(EXTRA_UTILITY_MODE)
                    ?.let { m -> UtilityMode.entries.firstOrNull { it.name == m } }
                val utilityDir = intent.getStringExtra(EXTRA_UTILITY_DIR) ?: options.workDir
                val resultPending = resultPendingIntent()

                scope.launch {
                    val outcome = runCatching {
                        if (utilityMode != null) engine.runUtility(options, utilityMode, utilityDir)
                        else engine.run(options, resultPending)
                    }.getOrElse { BuildOutcome.Failed(-1, it.message ?: "Unexpected error", 0) }

                    BuildController.log.closeFile()
                    BuildController.markFinished(outcome)
                    notify(finalNotification(outcome))
                    releaseWakeLock()
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() { releaseWakeLock(); scope.cancel(); super.onDestroy() }

    private fun resultPendingIntent(): PendingIntent {
        val i = Intent(this, TermuxResultReceiver::class.java)
        return PendingIntent.getBroadcast(
            this, 7, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }

    private fun startAsForeground(n: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NOTIF_ID, n)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StomoBuilder:build").apply {
            acquire(3 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }; wakeLock = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_build_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.channel_build_desc); setShowBadge(false)
            }
        )
    }

    private fun progressTitle(p: BuildProgress): String =
        if (p.step <= 0) "STOMO build running"
        else if (p.step > p.totalSteps) "STOMO build finishing"
        else "STOMO build: step ${p.step} of ${p.totalSteps}"

    private fun buildNotification(title: String, text: String?, ongoing: Boolean, progress: BuildProgress? = null): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getService(this, 1,
            Intent(this, BuildService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentIntent(open)
            .setOngoing(ongoing).setOnlyAlertOnce(true).setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        text?.let { b.setContentText(it).setStyle(NotificationCompat.BigTextStyle().bigText(it)) }
        if (ongoing) {
            b.addAction(0, "Cancel", cancel)
            val f = progress?.fraction
            if (f == null) b.setProgress(0, 0, true) else b.setProgress(100, (f * 100).toInt(), false)
        }
        return b.build()
    }

    private fun finalNotification(outcome: BuildOutcome): Notification = when (outcome) {
        is BuildOutcome.Success -> buildNotification("STOMO OS build finished",
            outcome.zipPath?.let { "ZIP ready: ${File(it).name}" } ?: "Output: ${outcome.outputDir ?: "see log"}", false)
        is BuildOutcome.Failed -> buildNotification("STOMO build failed (exit ${outcome.exitCode})", outcome.reason, false)
        is BuildOutcome.Cancelled -> buildNotification("STOMO build cancelled", null, false)
    }

    private fun notify(n: Notification) {
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n) }
    }

    companion object {
        const val CHANNEL_ID = "stomo_build"; const val NOTIF_ID = 4710
        const val ACTION_START = "com.stomo.builder.action.START"
        const val ACTION_CANCEL = "com.stomo.builder.action.CANCEL"
        const val ACTION_UTILITY = "com.stomo.builder.action.UTILITY"
        const val EXTRA_UTILITY_MODE = "utility_mode"; const val EXTRA_UTILITY_DIR = "utility_dir"

        fun start(context: Context) {
            val i = Intent(context, BuildService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i) else context.startService(i)
        }
        fun startUtility(context: Context, mode: UtilityMode, dir: String) {
            val i = Intent(context, BuildService::class.java).setAction(ACTION_UTILITY)
                .putExtra(EXTRA_UTILITY_MODE, mode.name).putExtra(EXTRA_UTILITY_DIR, dir)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i) else context.startService(i)
        }
        fun cancel(context: Context) {
            context.startService(Intent(context, BuildService::class.java).setAction(ACTION_CANCEL))
        }
    }
}
