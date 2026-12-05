package com.stomo.builder.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val StomoBg = Color(0xFF0B0F14)
val StomoSurface = Color(0xFF131A22)
val StomoSurfaceAlt = Color(0xFF1A232E)
val StomoTerminalBg = Color(0xFF06090D)
val StomoBorder = Color(0xFF263241)
val StomoCyan = Color(0xFF22D3EE)
val StomoGreen = Color(0xFF34D399)
val StomoAmber = Color(0xFFFBBF24)
val StomoRed = Color(0xFFF87171)

private val StomoDarkScheme = darkColorScheme(
    primary = StomoCyan,
    onPrimary = Color(0xFF041E24),
    primaryContainer = Color(0xFF0E3A46),
    onPrimaryContainer = Color(0xFFA5F3FC),
    secondary = StomoGreen,
    onSecondary = Color(0xFF052E1F),
    secondaryContainer = Color(0xFF0D3D2B),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = Color(0xFFA78BFA),
    onTertiary = Color(0xFF1E103D),
    background = StomoBg,
    onBackground = Color(0xFFE6EDF5),
    surface = StomoSurface,
    onSurface = Color(0xFFE6EDF5),
    surfaceVariant = StomoSurfaceAlt,
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = StomoBorder,
    error = StomoRed,
    onError = Color(0xFF3B0A0A)
)

@Composable
fun StomoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = StomoDarkScheme, content = content)
}
