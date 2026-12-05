package com.stomo.builder.core

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

object AnsiParser {
    private val SGR_REGEX = Regex("\u001B\\[([0-9;]*)m")
    private val OTHER_ESC_REGEX = Regex("\u001B\\[[0-9;?]*[A-Za-z]")

    private val DEFAULT_FG = Color(0xFFD6E2F0)

    fun toAnnotatedString(raw: String): AnnotatedString {
        val cleaned = raw.replace(OTHER_ESC_REGEX) { m ->
            if (m.value.endsWith("m")) m.value else ""
        }
        return buildAnnotatedString {
            var idx = 0
            var color = DEFAULT_FG
            var bold = false

            for (match in SGR_REGEX.findAll(cleaned)) {
                if (match.range.first > idx) {
                    val seg = cleaned.substring(idx, match.range.first)
                    pushStyle(SpanStyle(color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
                    append(seg)
                    pop()
                }
                val codes = match.groupValues[1]
                    .split(';')
                    .mapNotNull { it.toIntOrNull() }
                    .ifEmpty { listOf(0) }
                for (code in codes) {
                    when (code) {
                        0 -> { color = DEFAULT_FG; bold = false }
                        1 -> bold = true
                        22 -> bold = false
                        30 -> color = Color(0xFF6B7280)
                        31, 91 -> color = Color(0xFFF87171)
                        32, 92 -> color = Color(0xFF4ADE80)
                        33, 93 -> color = Color(0xFFFACC15)
                        34, 94 -> color = Color(0xFF60A5FA)
                        35, 95 -> color = Color(0xFFE879F9)
                        36, 96 -> color = Color(0xFF22D3EE)
                        37 -> color = Color(0xFF94A3B8)
                        97 -> color = Color(0xFFF8FAFC)
                        39 -> color = DEFAULT_FG
                    }
                }
                idx = match.range.last + 1
            }
            if (idx < cleaned.length) {
                pushStyle(SpanStyle(color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
                append(cleaned.substring(idx))
                pop()
            }
        }
    }
}
