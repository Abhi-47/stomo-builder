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
 * Downloads and installs a standalone Termux runtime + required packages (python, unzip)
 * directly on rooted devices without requiring the external Termux app to be installed.
 */
object TermuxBootstrap {

    private fun abiToTermuxArch(): String = when (Build.SUPPORTED_ABIS.firstOrNull()) {
        "arm64-v8a" -> "aarch64"
        "armeabi-v7a" -> "arm"
        "x86_64" -> "x86_64"
        "x86" -> "i686"
        else -> "aarch64"
    }

    suspend fun ensureRuntimeAndPackages(
        context: Context,
        shell: RootShell,
        log: LogBuffer
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!shell.rootAvailable()) error("Root (su) is required to set up built-in Termux.")

            val hasBash = shell.exec("[ -x ${RootShell.TERMUX_BASH} ] && echo OK", 5_000).output.contains("OK")
            if (!hasBash) {
                installBootstrap(context, shell, log)
            } else {
                log.append("\u001B[1;92m[setup]\u001B[0m Termux base runtime already present.")
            }

            installPackages(shell, log)
        }
    }

    private fun installBootstrap(context: Context, shell: RootShell, log: LogBuffer) {
        val arch = abiToTermuxArch()
        val urlStr = "https://github.com/termux/termux-packages/releases/latest/download/bootstrap-$arch.zip"
        val zipFile = File(context.cacheDir, "bootstrap-$arch.zip")
        val stageDir = File(context.cacheDir, "termux_stage")

        log.append("\u001B[1;96m[setup]\u001B[0m Downloading Termux bootstrap ($arch) without Termux app…")
        downloadWithProgress(urlStr, zipFile, log)

        log.append("\u001B[1;96m[setup]\u001B[0m Extracting Termux bootstrap…")
        if (stageDir.exists()) stageDir.deleteRecursively()
        stageDir.mkdirs()

        val symlinks = mutableListOf<Pair<String, String>>()
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            val buf = ByteArray(32 * 1024)
            while (entry != null) {
                if (entry.name == "SYMLINKS.txt") {
                    val text = zis.readBytes().toString(Charsets.UTF_8)
                    text.lineSequence().forEach { line ->
                        val parts = line.split('←')
                        if (parts.size == 2) symlinks += parts[0] to parts[1]
                    }
                } else {
                    val out = File(stageDir, entry.name)
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { fos ->
                            var n: Int
                            while (zis.read(buf).also { n = it } > 0) fos.write(buf, 0, n)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        zipFile.delete()

        val symlinkScript = File(context.cacheDir, "apply_symlinks.sh")
        symlinkScript.writeText(buildString {
            append("#!/system/bin/sh\nset -e\n")
            append("DST=${ArgBuilder.quote(RootShell.STANDALONE_PREFIX)}\n")
            append("HOME_DST=${ArgBuilder.quote(RootShell.STANDALONE_HOME)}\n")
            append("rm -rf \"\$DST\" && mkdir -p \"\$DST\" \"\$HOME_DST\" \"\$DST/tmp\"\n")
            append("mkdir -p \"\$DST/var/lib/apt/lists/partial\" \"\$DST/var/cache/apt/archives/partial\"\n")
            append("cp -a ${ArgBuilder.quote(stageDir.absolutePath)}/. \"\$DST/\"\n")
            append("cd \"\$DST\"\n")
            for ((target, link) in symlinks) {
                val cleanLink = link.removePrefix("./")
                append("mkdir -p \"\$(dirname ${ArgBuilder.quote(cleanLink)})\" 2>/dev/null || true\n")
                append("ln -sf ${ArgBuilder.quote(target)} ${ArgBuilder.quote(cleanLink)}\n")
            }
            append("chmod -R 755 \"\$DST/bin\" \"\$DST/libexec\" \"\$DST/lib\" \"\$DST/etc/termux\" 2>/dev/null || true\n")
            append("chmod 1777 \"\$DST/tmp\" 2>/dev/null || true\n")
            append("mkdir -p /data/data/com.termux/files\n")
            append("if [ ! -e ${RootShell.TERMUX_PREFIX} ] || [ -L ${RootShell.TERMUX_PREFIX} ]; then\n")
            append("  ln -sfn \"\$DST\" ${RootShell.TERMUX_PREFIX}\n")
            append("  ln -sfn \"\$HOME_DST\" ${RootShell.TERMUX_HOME}\n")
            append("fi\n")
        })

        log.append("\u001B[1;96m[setup]\u001B[0m Installing runtime into ${RootShell.STANDALONE_PREFIX}…")
        val res = shell.exec("sh ${ArgBuilder.quote(symlinkScript.absolutePath)} 2>&1", 120_000)
        stageDir.deleteRecursively()
        symlinkScript.delete()
        if (res.exitCode != 0) {
            error("Bootstrap install failed (${res.exitCode}): ${res.output.takeLast(400)}")
        }
        log.append("\u001B[1;92m[setup]\u001B[0m Built-in Termux bash ready.")
    }

    private fun installPackages(shell: RootShell, log: LogBuffer) {
        log.append("\u001B[1;96m[setup]\u001B[0m Installing python & unzip packages…")
        val script = """
            ${RootShell.termuxEnvPrefix()}
            export SSL_CERT_FILE="${RootShell.TERMUX_PREFIX}/etc/tls/cert.pem"
            export CURL_CA_BUNDLE="${RootShell.TERMUX_PREFIX}/etc/tls/cert.pem"
            mkdir -p "${RootShell.TERMUX_PREFIX}/tmp" "${RootShell.TERMUX_PREFIX}/var/lib/apt/lists/partial" "${RootShell.TERMUX_PREFIX}/var/cache/apt/archives/partial" /data/local/tmp
            chmod 1777 "${RootShell.TERMUX_PREFIX}/tmp" 2>/dev/null || true
            if [ ! -L ${RootShell.TERMUX_PREFIX} ]; then
                TUID=${'$'}(stat -c %u ${RootShell.TERMUX_PREFIX} 2>/dev/null)
                if [ -n "${'$'}TUID" ] && [ "${'$'}TUID" != "0" ]; then
                    su "${'$'}TUID" -s ${RootShell.TERMUX_BASH} -c "export PREFIX=${RootShell.TERMUX_PREFIX} HOME=${RootShell.TERMUX_HOME} PATH=${RootShell.TERMUX_BIN}:${'$'}PATH LD_LIBRARY_PATH=${RootShell.TERMUX_LIB} TMPDIR=${RootShell.TERMUX_PREFIX}/tmp; pkg update -y && pkg install -y python unzip"
                    exit ${'$'}?
                fi
            fi
            export DEBIAN_FRONTEND=noninteractive
            dpkg --configure -a 2>/dev/null || true
            apt-get -o APT::Sandbox::User=root update -y && \
            apt-get -o APT::Sandbox::User=root -o Dpkg::Options::="--force-confdef" -o Dpkg::Options::="--force-confnew" install -y python unzip
        """.trimIndent()

        val pb = ProcessBuilder("su", "-c", script).redirectErrorStream(true)
        val p = pb.start()
        p.outputStream.close()
        p.inputStream.bufferedReader().forEachLine { line -> log.append(line) }
        val code = p.waitFor()
        if (code != 0) error("Package install exited with $code")
        log.append("\u001B[1;92m[setup]\u001B[0m python & unzip installed and ready!")
    }

    private fun downloadWithProgress(urlStr: String, dest: File, log: LogBuffer) {
        var currentUrl = urlStr
        var conn: HttpURLConnection
        var redirects = 0
        while (true) {
            conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "StomoBuilder/1.1")
            }
            val code = conn.responseCode
            if (code in 300..399 && redirects < 6) {
                currentUrl = conn.getHeaderField("Location") ?: error("Empty redirect")
                conn.disconnect()
                redirects++
            } else {
                if (code !in 200..299) error("HTTP $code downloading bootstrap")
                break
            }
        }
        val total = conn.contentLengthLong
        var downloaded = 0L
        var lastPct = -10
        conn.inputStream.use { input ->
            FileOutputStream(dest).use { output ->
                val buf = ByteArray(32 * 1024)
                var n: Int
                while (input.read(buf).also { n = it } > 0) {
                    output.write(buf, 0, n)
                    downloaded += n
                    if (total > 0) {
                        val pct = ((downloaded * 100) / total).toInt()
                        if (pct >= lastPct + 20) {
                            lastPct = pct
                            log.append("\u001B[0;37m[download]\u001B[0m $pct% (${EnvStatus.human(downloaded)} / ${EnvStatus.human(total)})")
                        }
                    }
                }
            }
        }
        conn.disconnect()
    }
}
