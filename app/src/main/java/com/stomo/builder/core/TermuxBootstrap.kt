package com.stomo.builder.core

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Installs the offline bundled Termux runtime (bash, python3, unzip, zip) directly into
 * /data/local/stomo_termux/usr and symlinks /data/data/com.termux/files/usr — zero network needed.
 */
object TermuxBootstrap {

    private const val BUNDLED_AARCH64_ASSET = "termux_aarch64.tgz"

    private fun abiToTermuxArch(): String = when (Build.SUPPORTED_ABIS.firstOrNull()) {
        "arm64-v8a" -> "aarch64"
        "armeabi-v7a" -> "arm"
        "x86_64" -> "x86_64"
        "x86" -> "i686"
        else -> "aarch64"
    }

    private fun hasBundledAsset(context: Context): Boolean = runCatching {
        context.assets.open(BUNDLED_AARCH64_ASSET).close(); true
    }.getOrDefault(false)

    suspend fun ensureRuntimeAndPackages(
        context: Context,
        shell: RootShell,
        log: LogBuffer
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!shell.rootAvailable()) error("Root (su) is required to set up built-in Termux.")

            val needBundleRefresh = abiToTermuxArch() == "aarch64" && hasBundledAsset(context)
            val bundleCheck = if (needBundleRefresh) {
                "[ -f ${RootShell.STANDALONE_ROOT}/.stomo_bundle_v2 ] && command -v 7zz >/dev/null 2>&1"
            } else "true"
            val check = shell.exec(
                RootShell.termuxEnvPrefix() +
                    "[ -x ${RootShell.TERMUX_BASH} ] && " +
                    "python3 -c 'import sys' >/dev/null 2>&1 && " +
                    "command -v unzip >/dev/null 2>&1 && " +
                    "$bundleCheck && echo READY",
                10_000
            )
            if (check.output.contains("READY")) {
                log.append("\u001B[1;92m[setup]\u001B[0m Built-in Termux + python3 + archive tools ready.")
                return@runCatching
            }

            if (abiToTermuxArch() == "aarch64" && hasBundledAsset(context)) {
                installFromBundledAsset(context, shell, log)
            } else {
                installFromNetwork(context, shell, log)
            }
        }
    }

    private fun installFromBundledAsset(context: Context, shell: RootShell, log: LogBuffer) {
        val stagedTar = File(context.cacheDir, BUNDLED_AARCH64_ASSET)
        log.append("\u001B[1;96m[setup]\u001B[0m Unpacking integrated Termux runtime (bash, python3, unzip)…")

        context.assets.open(BUNDLED_AARCH64_ASSET).use { input ->
            FileOutputStream(stagedTar).use { output -> input.copyTo(output, 1 shl 18) }
        }

        val script = File(context.cacheDir, "install_bundled_termux.sh")
        script.writeText(
            """
            #!/system/bin/sh
            set -e
            DST=${ArgBuilder.quote(RootShell.STANDALONE_PREFIX)}
            HOME_DST=${ArgBuilder.quote(RootShell.STANDALONE_HOME)}
            rm -rf "${'$'}DST" && mkdir -p "${'$'}DST" "${'$'}HOME_DST" "${'$'}DST/tmp"
            tar -xzf ${ArgBuilder.quote(stagedTar.absolutePath)} -C "${'$'}DST"
            chmod -R 755 "${'$'}DST/bin" "${'$'}DST/libexec" "${'$'}DST/lib" 2>/dev/null || true
            chmod 1777 "${'$'}DST/tmp" 2>/dev/null || true
            mkdir -p /data/data/com.termux/files
            touch ${RootShell.STANDALONE_ROOT}/.stomo_bundle_v2
            if [ ! -e ${RootShell.TERMUX_PREFIX} ] || [ -L ${RootShell.TERMUX_PREFIX} ]; then
                ln -sfn "${'$'}DST" ${RootShell.TERMUX_PREFIX}
                ln -sfn "${'$'}HOME_DST" ${RootShell.TERMUX_HOME}
            fi
            """.trimIndent() + "\n"
        )

        val res = shell.exec("sh ${ArgBuilder.quote(script.absolutePath)} 2>&1", 120_000)
        stagedTar.delete()
        script.delete()
        if (res.exitCode != 0) {
            error("Bundled runtime install failed (${res.exitCode}): ${res.output.takeLast(400)}")
        }

        val verify = shell.exec(
            RootShell.termuxEnvPrefix() + "python3 --version && unzip -v | head -n 1",
            15_000
        )
        if (verify.exitCode != 0) {
            error("Runtime verification failed: ${verify.output.takeLast(300)}")
        }
        log.append("\u001B[1;92m[setup]\u001B[0m Offline Termux ready (${verify.output.lines().firstOrNull().orEmpty().trim()}).")
    }

    private fun installFromNetwork(context: Context, shell: RootShell, log: LogBuffer) {
        val arch = abiToTermuxArch()
        val urlStr = "https://github.com/termux/termux-packages/releases/latest/download/bootstrap-$arch.zip"
        val zipFile = File(context.cacheDir, "bootstrap-$arch.zip")
        val stageDir = File(context.cacheDir, "termux_stage")

        log.append("\u001B[1;96m[setup]\u001B[0m Downloading Termux bootstrap ($arch)…")
        downloadFile(urlStr, zipFile)
        if (stageDir.exists()) stageDir.deleteRecursively()
        stageDir.mkdirs()

        val symlinks = mutableListOf<Pair<String, String>>()
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            val buf = ByteArray(32 * 1024)
            while (entry != null) {
                if (entry.name == "SYMLINKS.txt") {
                    zis.readBytes().toString(Charsets.UTF_8).lineSequence().forEach { line ->
                        val parts = line.split('←')
                        if (parts.size == 2) symlinks += parts[0] to parts[1]
                    }
                } else {
                    val out = File(stageDir, entry.name)
                    if (entry.isDirectory) out.mkdirs()
                    else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { fos ->
                            var n: Int; while (zis.read(buf).also { n = it } > 0) fos.write(buf, 0, n)
                        }
                    }
                }
                zis.closeEntry(); entry = zis.nextEntry
            }
        }
        zipFile.delete()

        val symlinkScript = File(context.cacheDir, "apply_symlinks.sh")
        symlinkScript.writeText(buildString {
            append("#!/system/bin/sh\nset -e\n")
            append("DST=${ArgBuilder.quote(RootShell.STANDALONE_PREFIX)}\n")
            append("HOME_DST=${ArgBuilder.quote(RootShell.STANDALONE_HOME)}\n")
            append("rm -rf \"\$DST\" && mkdir -p \"\$DST\" \"\$HOME_DST\" \"\$DST/tmp\"\n")
            append("cp -a ${ArgBuilder.quote(stageDir.absolutePath)}/. \"\$DST/\"\n")
            append("cd \"\$DST\"\n")
            for ((target, link) in symlinks) {
                val cleanLink = link.removePrefix("./")
                append("mkdir -p \"\$(dirname ${ArgBuilder.quote(cleanLink)})\" 2>/dev/null || true\n")
                append("ln -sf ${ArgBuilder.quote(target)} ${ArgBuilder.quote(cleanLink)}\n")
            }
            append("chmod -R 755 \"\$DST/bin\" \"\$DST/libexec\" \"\$DST/lib\" 2>/dev/null || true\n")
            append("chmod 1777 \"\$DST/tmp\" 2>/dev/null || true\n")
            append("mkdir -p /data/data/com.termux/files\n")
            append("ln -sfn \"\$DST\" ${RootShell.TERMUX_PREFIX}\n")
            append("ln -sfn \"\$HOME_DST\" ${RootShell.TERMUX_HOME}\n")
        })
        val res = shell.exec("sh ${ArgBuilder.quote(symlinkScript.absolutePath)} 2>&1", 120_000)
        stageDir.deleteRecursively(); symlinkScript.delete()
        if (res.exitCode != 0) error("Bootstrap failed: ${res.output.takeLast(300)}")

        val pkgScript = """
            ${RootShell.termuxEnvPrefix()}
            export SSL_CERT_FILE="${RootShell.TERMUX_PREFIX}/etc/tls/cert.pem"
            export DEBIAN_FRONTEND=noninteractive
            mkdir -p "${RootShell.TERMUX_PREFIX}/var/lib/apt/lists/partial" "${RootShell.TERMUX_PREFIX}/var/cache/apt/archives/partial"
            apt-get -o APT::Sandbox::User=root update -y && \
            apt-get -o APT::Sandbox::User=root install -y python unzip
        """.trimIndent()
        val pkgRes = shell.exec(pkgScript, 180_000)
        if (pkgRes.exitCode != 0) error("Package install failed: ${pkgRes.output.takeLast(300)}")
    }

    private fun downloadFile(urlStr: String, dest: File) {
        var currentUrl = urlStr
        var conn: HttpURLConnection
        var redirects = 0
        while (true) {
            conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 20_000; readTimeout = 30_000
                setRequestProperty("User-Agent", "StomoBuilder/1.1")
            }
            val code = conn.responseCode
            if (code in 300..399 && redirects < 6) {
                currentUrl = conn.getHeaderField("Location") ?: error("Empty redirect")
                conn.disconnect(); redirects++
            } else {
                if (code !in 200..299) error("HTTP $code")
                break
            }
        }
        conn.inputStream.use { input -> FileOutputStream(dest).use { output -> input.copyTo(output) } }
        conn.disconnect()
    }
}
