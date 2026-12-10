package com.stomo.builder.core

object LogParser {
    const val TOTAL_STEPS = 11

    fun strip(raw: String): String = raw.replace(Regex("\u001B\\[[0-9;]*[A-Za-z]"), "")

    fun parseStep(line: String): Pair<Int, Int>? {
        val m = Regex("STEP\\s*(\\d+)\\s*/\\s*(\\d+)").find(line) ?: return null
        return m.groupValues[1].toInt() to m.groupValues[2].toInt()
    }

    fun parsePhase(line: String): String? {
        val m = Regex("▶\\s*(.+)").find(line) ?: return null
        return m.groupValues[1].trim().takeIf { it.isNotEmpty() }
    }

    fun parseZipPath(line: String): String? {
        val m = Regex("(?:Flash ZIP|Flash Archive|Flash File)\\s*:\\s*(.+)").find(line) ?: return null
        return m.groupValues[1].trim()
    }

    fun parseOutputDir(line: String): String? {
        val m = Regex("Output Dir\\s*:\\s*(.+)").find(line) ?: return null
        return m.groupValues[1].trim()
    }
}
