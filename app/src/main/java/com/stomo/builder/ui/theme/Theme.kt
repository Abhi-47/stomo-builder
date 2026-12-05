package com.stomo.builder.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class StomoExtraColors(
    val success: Color,
    val warning: Color,
    val terminalBg: Color,
    val terminalHeaderBg: Color
)

val LocalStomoColors = staticCompositionLocalOf {
    StomoExtraColors(
        success = Color(0xFF34D399),
        warning = Color(0xFFFBBF24),
        terminalBg = Color(0xFF06090D),
        terminalHeaderBg = Color(0xFF0E141B)
    )
}

private val StomoDarkScheme = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF041E24),
    primaryContainer = Color(0xFF0E3A46),
    onPrimaryContainer = Color(0xFFA5F3FC),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF052E1F),
    secondaryContainer = Color(0xFF0D3D2B),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = Color(0xFFA78BFA),
    onTertiary = Color(0xFF1E103D),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFE6EDF5),
    surface = Color(0xFF131A22),
    onSurface = Color(0xFFE6EDF5),
    surfaceVariant = Color(0xFF1A232E),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF263241),
    error = Color(0xFFF87171),
    onError = Color(0xFF3B0A0A)
)

private val StomoLightScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF059669),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = Color(0xFF7C3AED),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF3F6FA),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEBF0F6),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF)
)

@Composable
fun StomoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) StomoDarkScheme else StomoLightScheme
    val extras = if (darkTheme) {
        StomoExtraColors(
            success = Color(0xFF34D399),
            warning = Color(0xFFFBBF24),
            terminalBg = Color(0xFF06090D),
            terminalHeaderBg = Color(0xFF0E141B)
        )
    } else {
        StomoExtraColors(
            success = Color(0xFF059669),
            warning = Color(0xFFD97706),
            terminalBg = Color(0xFF0C121A),
            terminalHeaderBg = Color(0xFF16202C)
        )
    }

    CompositionLocalProvider(LocalStomoColors provides extras) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
