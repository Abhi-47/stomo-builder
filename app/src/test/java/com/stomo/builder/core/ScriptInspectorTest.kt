package com.stomo.builder.core

import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.CompressType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ScriptInspectorTest {

    @Test
    fun parsesCustomScriptFlagsAndFeaturesDynamically() {
        val customScript = """
            show_help() {
            cat << 'EOF'
            Target & Build Options:
              --output <DIR>            Override output dir
              --compress-type <type>    Archive format
              --compress-level <0-9>    Compression level
              --keep-gboard             Keep stock Gboard
              --custom-fast             Enable custom fast mode
            Feature Flags (ALL ON by default):
              --no-system-patches       Skip core patches
              --no-my-new-feat          Skip my new custom feature
            EOF
            }
            while [ ${'$'}# -gt 0 ]; do
              case "${'$'}1" in
                --output) need_val "${'$'}1" "${'$'}#"; OUT="${'$'}2"; shift ;;
                --compress-type) need_val "${'$'}1" "${'$'}#"; CT="${'$'}2"; shift ;;
                --compress-level) need_val "${'$'}1" "${'$'}#"; CL="${'$'}2"; shift ;;
                --keep-gboard) DEBLOAT_GBOARD=0 ;;
                --custom-fast) FAST=1 ;;
                --hidden-flag) HIDDEN=1 ;;
                --no-system-patches) FEAT_PATCHES=0 ;;
                --no-my-new-feat) FEAT_NEW=0 ;;
              esac
              shift
            done
            feat_name() {
              case "${'$'}1" in
                1) echo "Core System Patches" ;;
                2) echo "My New Feature" ;;
              esac
            }
        """.trimIndent()

        val caps = ScriptInspector.parseScript(customScript)
        assertTrue(caps.flags.none { it.flag == "--output" })
        assertTrue(caps.flags.none { it.flag == "--compress-type" })
        assertTrue(caps.flags.none { it.flag == "--compress-level" })
        assertTrue(caps.flags.any { it.flag == "--keep-gboard" })
        assertTrue(caps.flags.any { it.flag == "--custom-fast" })
        assertTrue(caps.flags.any { it.flag == "--hidden-flag" })
        assertEquals(2, caps.features.size)
        assertEquals("--no-my-new-feat", caps.features[1].disableFlag)
        assertEquals("My New Feature", caps.features[1].label)
    }

    @Test
    fun discoversDevicesFromDevicesZipAndWiresCompressionArgs() = runBlocking {
        val devZip = File.createTempFile("stomo_devs_", ".zip")
        try {
            ZipOutputStream(devZip.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("devices/-moto-edge-50-pro-eqe/01-eqe.sh"))
                zos.write("echo hi".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("devices/ctwo/product/app/Demo/Demo.apk"))
                zos.write("apk".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("devices/README.txt"))
                zos.write("ignore loose files".toByteArray())
                zos.closeEntry()
            }

            val caps = ScriptInspector.inspect(
                scriptText = "",
                baseZipPath = null,
                devicesZipPath = devZip.absolutePath,
                androidVersion = 16,
                codename = "eqe"
            )
            assertEquals(listOf("ctwo", "eqe"), caps.devices.map { it.codename })
            assertEquals("Moto Edge 50 Pro (eqe)", caps.devices.first { it.codename == "eqe" }.displayName)

            val opts = BuildOptions(
                deviceCodename = "eqe",
                compressType = CompressType.SEVEN_Z.id,
                compressLevel = 9
            )
            val cli = ArgBuilder.args(opts)
            assertTrue(cli.contains("-d") && cli.contains("eqe"))
            assertTrue(cli.contains("--compress-type") && cli.contains("7z"))
            assertTrue(cli.contains("--compress-level") && cli.contains("9"))

            assertEquals(
                "/sdcard/Documents/STOMO_OUTPUT_eqe_A16/STOMO_OS_eqe_A16_20261210.7z",
                LogParser.parseZipPath("  Flash ZIP  : /sdcard/Documents/STOMO_OUTPUT_eqe_A16/STOMO_OS_eqe_A16_20261210.7z")
            )
            assertTrue(WorkspaceScanner.isArchiveName("STOMO_OS_eqe_A16.tar.zst"))
        } finally {
            devZip.delete()
        }
    }
}
