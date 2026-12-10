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

/** Runs build_stomo.sh inside the integrated in-app Termux shell (or optional external Termux). */
class BuildEngine(
    private val context: Context,
    private val log: LogBuffer,
    private val onProgress: (BuildProgress) -> Unit
) {
    private val shell = RootShell()
    @Volatile private var cancelled = false
    @Volatile private var activeProcess: Process? = null

    fun cancel() {
        cancelled = true
        runCatching { activeProcess?.destroyForcibly() }
        runCatching { shell.exec(ArgBuilder.killCommand(), 15_000) }
    }

    suspend fun run(options: BuildOptions, resultPending: PendingIntent? = null): BuildOutcome =
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            var progress = BuildProgress()
            fun elapsed() = System.currentTimeMillis() - started

            fun processLine(raw: String) {
                log.append(raw)
                val clean = LogParser.strip(raw)
                LogParser.parseStep(clean)?.let { (cur, total) ->
                    if (cur >= progress.step) {
                        progress = progress.copy(
                            step = cur,
                            totalSteps = total,
                            phase = LogParser.parsePhase(clean) ?: progress.phase
                        )
                        onProgress(progress)
                    }
                }
                LogParser.parsePhase(clean)?.let { phaseTitle ->
                    progress = progress.copy(phase = phaseTitle)
                    onProgress(progress)
                }
                LogParser.parseZipPath(clean)?.let { progress = progress.copy(zipPath = it); onProgress(progress) }
                LogParser.parseOutputDir(clean)?.let { progress = progress.copy(outputDir = it); onProgress(progress) }
            }

            if (!shell.rootAvailable()) {
                return@withContext BuildOutcome.Failed(-2, "Root (su) permission was denied or unavailable.", elapsed())
            }

            // Pre-flight check on selected firmware so missing boot/vbmeta/xml is surfaced clearly.
            val fwFile = File(options.selectedFirmwarePath)
            if (fwFile.isDirectory) {
                val names = fwFile.listFiles()?.map { it.name }.orEmpty().toSet()
                log.app("Firmware folder: ${fwFile.name}/ (${names.size} files)")
                if ("vbmeta.img" !in names && names.none { it.endsWith(".zip", true) }) {
                    return@withContext BuildOutcome.Failed(-8, "Selected firmware folder is missing vbmeta.img (and has no firmware .zip).", elapsed())
                }
                if ("flashfile.xml" !in names && "servicefile.xml" !in names && options.deviceCodename.isBlank()) {
                    log.append("\u001B[1;93m[warn]\u001B[0m flashfile.xml not found; set Device codename if auto-detect fails.")
                }
                if ("vbmeta_system.img" !in names && names.none { it.endsWith(".zip", true) }) {
                    log.append("\u001B[1;93m[warn]\u001B[0m vbmeta_system.img missing from folder — AVB may block boot if device uses vbmeta_system.")
                }
            }

            log.app("Preparing script in ${options.workDir}…")
            val scriptPath = resolveScriptPath(options)
                .getOrElse { return@withContext BuildOutcome.Failed(-3, it.message ?: "Script install failed", elapsed()) }

            val launch = ArgBuilder.writeLauncher(
                options.workDir, scriptPath, options, forceColor = !options.externalTermux || !options.termuxBackground
            ).getOrElse { return@withContext BuildOutcome.Failed(-5, it.message ?: "Launcher write failed", elapsed()) }

            log.app("Command: " + ArgBuilder.previewCommand(scriptPath, options))

            val exit: Int = if (options.externalTermux) {
                if (!TermuxRunner.isInstalled(context))
                    return@withContext BuildOutcome.Failed(-4, "Termux is not installed.", elapsed())
                log.app("Launching through external Termux (${if (options.termuxBackground) "background" else "visible terminal"})…")
                val fireErr = TermuxRunner.run(
                    context, launch.launcherPath, options.workDir, options.termuxBackground, resultPending
                )
                if (fireErr != null) return@withContext BuildOutcome.Failed(-6, fireErr, elapsed())
                val tailer = LogTailer(File(launch.liveLog), File(launch.exitFile)) { raw -> processLine(raw) }
                tailer.follow(isCancelled = { cancelled })
            } else {
                log.app("Starting build inside built-in Termux root shell…")
                runDirectInApp(launch.launcherPath) { raw -> processLine(raw) }
            }

            when (exit) {
                LogTailer.CANCELLED -> {
                    log.app("Build cancelled by user.")
                    return@withContext BuildOutcome.Cancelled(elapsed())
                }
                LogTailer.TIMEOUT -> {
                    log.app("No completion after 3 hours; giving up.")
                    return@withContext BuildOutcome.Failed(-7, "Timed out waiting for the build to finish.", elapsed())
                }
            }

            if (exit != 0) {
                val reason = when (exit) {
                    90 -> "Could not cd into ${ArgBuilder.STAGED_INPUT_DIR}."
                    126, 127 -> "Termux bash or python3 missing — tap 'Auto-Setup Termux & Deps'."
                    else -> "build_stomo.sh exited with code $exit. Check the [ERROR] line in the terminal."
                }
                log.app("FAILED: $reason")
                return@withContext BuildOutcome.Failed(exit, reason, elapsed())
            }

            // Move STOMO_OUTPUT_* from staged workspace on /data into the user's selected workDir on /sdcard
            var outDir = progress.outputDir
            var zipPath = progress.zipPath
            if (outDir != null && outDir.startsWith(ArgBuilder.STAGED_INPUT_DIR)) {
                val folderName = File(outDir).name
                val destDir = File(options.workDir, folderName).absolutePath
                log.app("Moving output to $destDir…")
                val mvRes = shell.exec(
                    "rm -rf ${ArgBuilder.quote(destDir)} && mv ${ArgBuilder.quote(outDir)} ${ArgBuilder.quote(destDir)} && echo OK",
                    600_000
                )
                if (mvRes.output.contains("OK")) {
                    if (zipPath != null) zipPath = zipPath.replaceFirst(outDir, destDir)
                    outDir = destDir
                }
            }

            var zip = zipPath?.let { File(it) }?.takeIf { it.isFile }
            if (zip == null && !options.skipZip) {
                zip = WorkspaceScanner.findNewestZip(options.workDir)?.takeIf { it.lastModified() >= started - 60_000 }
            }
            val finalOutDir = outDir ?: zip?.parentFile?.absolutePath
            if (finalOutDir != null) shell.exec(ArgBuilder.fixPermissionsCommand(finalOutDir), 60_000)

            when {
                zip != null -> log.app("ZIP ready: ${zip.absolutePath} (${EnvStatus.human(zip.length())})")
                options.skipZip -> log.app("Finished without ZIP (--skip-zip). Output: ${finalOutDir ?: "unknown"}")
                else -> log.app("Finished but no ZIP found in ${options.workDir}/STOMO_OUTPUT_*.")
            }
            progress = progress.copy(step = progress.totalSteps + 1, zipPath = zip?.absolutePath, outputDir = finalOutDir)
            onProgress(progress)
            BuildOutcome.Success(zip?.absolutePath, finalOutDir, elapsed())
        }

    private fun runDirectInApp(launcherPath: String, onLine: (String) -> Unit): Int {
        val bashBin = if (shell.isExecutable(RootShell.TERMUX_BASH)) RootShell.TERMUX_BASH else "bash"
        val cmd = "${RootShell.termuxEnvPrefix()} $bashBin ${ArgBuilder.quote(launcherPath)}"
        return try {
            val pb = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true)
            val proc = pb.start()
            activeProcess = proc
            proc.outputStream.close()
            proc.inputStream.bufferedReader().forEachLine { raw ->
                if (!raw.contains(LogTailer.EXIT_MARKER)) {
                    onLine(raw)
                }
            }
            val code = proc.waitFor()
            activeProcess = null
            if (cancelled) LogTailer.CANCELLED else code
        } catch (t: Throwable) {
            activeProcess = null
            if (cancelled) LogTailer.CANCELLED else {
                onLine("\u001B[1;91m[ERROR] Failed to launch root build: ${t.message}\u001B[0m")
                -1
            }
        }
    }

    suspend fun runUtility(options: BuildOptions, mode: UtilityMode, targetDir: String): BuildOutcome =
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            if (!shell.rootAvailable())
                return@withContext BuildOutcome.Failed(-2, "Root (su) is not available.", 0)

            val scriptPath = resolveScriptPath(options)
                .getOrElse { return@withContext BuildOutcome.Failed(-3, it.message ?: "Script install failed", 0) }

            val launch = ArgBuilder.writeUtilityLauncher(options.workDir, scriptPath, mode, targetDir, options)
                .getOrElse { return@withContext BuildOutcome.Failed(-5, it.message ?: "Utility launcher failed", 0) }

            log.app("Running ${mode.label} on $targetDir…")
            var zipPath: String? = null
            val exit = runDirectInApp(launch.launcherPath) { raw ->
                log.append(raw)
                LogParser.parseZipPath(LogParser.strip(raw))?.let { zipPath = it }
            }
            val elapsed = System.currentTimeMillis() - started
            if (exit == LogTailer.CANCELLED) return@withContext BuildOutcome.Cancelled(elapsed)
            if (exit != 0) return@withContext BuildOutcome.Failed(exit, "${mode.label} exited with $exit", elapsed)
            shell.exec(ArgBuilder.fixPermissionsCommand(targetDir), 60_000)
            BuildOutcome.Success(zipPath, targetDir, elapsed)
        }

    private fun resolveScriptPath(options: BuildOptions): Result<String> {
        if (!options.useBundledScript && options.selectedScriptPath.isNotBlank() && File(options.selectedScriptPath).isFile) {
            return runCatching {
                val dir = File(options.workDir)
                if (!dir.exists()) dir.mkdirs()
                val dst = File(dir, "build_stomo.sh")
                val txt = File(options.selectedScriptPath).readText().replace("\r\n", "\n")
                dst.writeText(txt)
                shell.exec("chmod 755 ${ArgBuilder.quote(dst.absolutePath)}", 10_000)
                dst.absolutePath
            }
        }
        return ScriptInstaller.install(context, options.workDir, options.useBundledScript, shell)
    }
}
