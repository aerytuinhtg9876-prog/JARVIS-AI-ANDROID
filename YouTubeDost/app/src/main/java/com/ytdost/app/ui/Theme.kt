package com.ytdost.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Neon {
    val Cyan = Color(0xFF00E5FF)
    val Magenta = Color(0xFFFF2BD6)
    val Purple = Color(0xFF9B5CFF)
    val Bg = Color(0xFF05060F)
    val Panel = Color(0xFF0E1030)
    val Text = Color(0xFFE6E8FF)
    val Danger = Color(0xFFFF5C7A)
}

private val Scheme = darkColorScheme(
    primary = Neon.Cyan,
    onPrimary = Color.Black,
    secondary = Neon.Magenta,
    tertiary = Neon.Purple,
    background = Neon.Bg,
    onBackground = Neon.Text,
    surface = Neon.Panel,
    onSurface = Neon.Text,
    surfaceVariant = Color(0xFF15183A),
    onSurfaceVariant = Color(0xFFB9BDE8),
    outline = Color(0xFF3A3F7A)
)

@Composable
fun YtDostTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
