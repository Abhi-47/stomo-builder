package com.stomo.builder.core

import android.app.PendingIntent
import android.content.Context
import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.UtilityMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class BuildOutcome {
    data class Success(val zipPath: String?, val outputDir: String?, val elapsedMs: Long) : BuildOutcome()
    data class Failed(val exitCode: Int, val reason: String, val elapsedMs: Long) : BuildOutcome()
    data class Cancelled(val elapsedMs: Long) : BuildOutcome()
}

data class BuildProgress(
    val step: Int = 0,
    val totalSteps: Int = LogParser.TOTAL_STEPS,
    val phase: String = "",
    val zipPath: String? = null,
    val outputDir: String? = null
) {
    val fraction: Float? get() = if (step <= 0) null else (step - 1).toFloat() / totalSteps
}

/** One build, executed through Termux and followed via the live log. */
class BuildEngine(
    private val context: Context,
    private val log: LogBuffer,
    private val onProgress: (BuildProgress) -> Unit
) {
    private val shell = RootShell()       // only for pre-flight, permissions, kill
    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
        runCatching { shell.exec(ArgBuilder.killCommand(), 15_000) }
    }

    suspend fun run(options: BuildOptions, resultPending: PendingIntent? = null): BuildOutcome =
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            var progress = BuildProgress()
            fun elapsed() = System.currentTimeMillis() - started

            if (!TermuxRunner.isInstalled(context))
                return@withContext BuildOutcome.Failed(-4, "Termux is not installed.", elapsed())

            log.app("Preparing script in ${options.workDir}…")
            val scriptPath = ScriptInstaller.install(context, options.workDir, options.useBundledScript, shell)
                .getOrElse { return@withContext BuildOutcome.Failed(-3, it.message ?: "Script install failed", elapsed()) }

            val launch = ArgBuilder.writeLauncher(options.workDir, scriptPath, options)
                .getOrElse { return@withContext BuildOutcome.Failed(-5, it.message ?: "Launcher write failed", elapsed()) }

            log.app("Command: " + ArgBuilder.previewCommand(scriptPath, options))
            log.app("Launching through Termux (${if (options.termuxBackground) "background" else "visible terminal"})…")

            val fireErr = TermuxRunner.run(
                context, launch.launcherPath, options.workDir, options.termuxBackground, resultPending
            )
            if (fireErr != null) return@withContext BuildOutcome.Failed(-6, fireErr, elapsed())

            log.app("Build started. Approve the su prompt in Termux. Keep the phone plugged in; this takes 20-60 minutes.")

            val tailer = LogTailer(File(launch.liveLog), File(launch.exitFile)) { raw ->
                val line = LogParser.strip(raw)
                log.append(line)
                LogParser.parseStep(line)?.let { (cur, total) ->
                    if (cur >= progress.step) {
                        progress = progress.copy(step = cur, totalSteps = total,
                            phase = LogParser.parsePhase(line) ?: progress.phase)
                        onProgress(progress)
                    }
                }
                LogParser.parseZipPath(line)?.let { progress = progress.copy(zipPath = it); onProgress(progress) }
                LogParser.parseOutputDir(line)?.let { progress = progress.copy(outputDir = it); onProgress(progress) }
            }

            val exit = tailer.follow(isCancelled = { cancelled })

            when (exit) {
                LogTailer.CANCELLED -> {
                    log.app("Build cancelled by user.")
                    return@withContext BuildOutcome.Cancelled(elapsed())
                }
                LogTailer.TIMEOUT -> {
                    log.app("No completion after 3 hours; giving up on the log watcher.")
                    return@withContext BuildOutcome.Failed(-7, "Timed out waiting for the build to finish.", elapsed())
                }
            }

            if (exit != 0) {
                val reason = when (exit) {
                    90 -> "Could not cd into ${options.workDir}."
                    126, 127 -> "Termux bash or python3 not found on PATH."
                    else -> "build_stomo.sh exited with code $exit. Read the log for the [ERROR] line."
                }
                log.app("FAILED: $reason")
                return@withContext BuildOutcome.Failed(exit, reason, elapsed())
            }

            var zip = progress.zipPath?.let { File(it) }?.takeIf { it.isFile }
            if (zip == null && !options.skipZip) {
                zip = WorkspaceScanner.findNewestZip(options.workDir)?.takeIf { it.lastModified() >= started - 60_000 }
            }
            val outDir = progress.outputDir ?: zip?.parentFile?.absolutePath
            if (outDir != null) shell.exec(ArgBuilder.fixPermissionsCommand(outDir), 60_000)

            when {
                zip != null -> log.app("ZIP ready: ${zip.absolutePath} (${EnvStatus.human(zip.length())})")
                options.skipZip -> log.app("Finished without ZIP (--skip-zip). Output: ${outDir ?: "unknown"}")
                else -> log.app("Finished but no ZIP found in ${options.workDir}/STOMO_OUTPUT_*.")
            }
            progress = progress.copy(step = progress.totalSteps + 1, zipPath = zip?.absolutePath, outputDir = outDir)
            onProgress(progress)
            BuildOutcome.Success(zip?.absolutePath, outDir, elapsed())
        }

    suspend fun runUtility(options: BuildOptions, mode: UtilityMode, targetDir: String): BuildOutcome =
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            if (!TermuxRunner.isInstalled(context))
                return@withContext BuildOutcome.Failed(-4, "Termux is not installed.", 0)

            val scriptPath = ScriptInstaller.install(context, options.workDir, options.useBundledScript, shell)
                .getOrElse { return@withContext BuildOutcome.Failed(-3, it.message ?: "Script install failed", 0) }

            // Utility modes need no root; wrap them the same way for a live log.
            val utilOptions = options
            val launch = ArgBuilder.writeLauncher(options.workDir, scriptPath, utilOptions).getOrNull()
            val live = File(options.workDir, ".stomo_live.log")
            val exitF = File(options.workDir, ".stomo_exit")
            // Build a dedicated launcher for the utility flag line.
            val launcher = File(options.workDir, ".stomo_util.sh")
            launcher.writeText(
                "#!${RootShell.TERMUX_BASH}\n" +
                    "export PATH=\"${RootShell.TERMUX_BIN}:\$PATH\"\nexport FORCE_COLOR=0\nexport TERM=dumb\n" +
                    "cd ${ArgBuilder.quote(options.workDir)} || exit 90\n" +
                    "rm -f ${ArgBuilder.quote(live.absolutePath)} ${ArgBuilder.quote(exitF.absolutePath)}\n" +
                    "${RootShell.TERMUX_BASH} ${ArgBuilder.quote(scriptPath)} ${mode.flag} ${ArgBuilder.quote(targetDir)} " +
                    "2>&1 | tee ${ArgBuilder.quote(live.absolutePath)}\n" +
                    "code=\${PIPESTATUS[0]}\n" +
                    "echo \"${LogTailer.EXIT_MARKER}\$code\" >> ${ArgBuilder.quote(live.absolutePath)}\n" +
                    "echo \"\$code\" > ${ArgBuilder.quote(exitF.absolutePath)}\nexit \$code\n"
            )
            launcher.setExecutable(true)

            log.app("Running ${mode.label} on $targetDir via Termux…")
            val err = TermuxRunner.run(context, launcher.absolutePath, options.workDir, options.termuxBackground)
            if (err != null) return@withContext BuildOutcome.Failed(-6, err, 0)

            var zipPath: String? = null
            val tailer = LogTailer(live, exitF) { raw ->
                val line = LogParser.strip(raw); log.append(line)
                LogParser.parseZipPath(line)?.let { zipPath = it }
            }
            val exit = tailer.follow(isCancelled = { cancelled }, timeoutMs = 30 * 60_000)
            val elapsed = System.currentTimeMillis() - started
            if (exit == LogTailer.CANCELLED) return@withContext BuildOutcome.Cancelled(elapsed)
            if (exit != 0) return@withContext BuildOutcome.Failed(exit, "${mode.label} exited with $exit", elapsed)
            shell.exec(ArgBuilder.fixPermissionsCommand(targetDir), 60_000)
            BuildOutcome.Success(zipPath, targetDir, elapsed)
        }
}
