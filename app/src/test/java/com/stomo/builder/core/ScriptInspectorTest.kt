package com.stomo.builder.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
