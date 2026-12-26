package com.zhen.code.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ZhenColors = darkColorScheme(
    primary = Color(0xFFF7C928),
    onPrimary = Color(0xFF17140A),
    secondary = Color(0xFFE4C85A),
    background = Color(0xFF0A0A0B),
    surface = Color(0xFF141416),
    surfaceVariant = Color(0xFF202023),
    onBackground = Color(0xFFF4F2EE),
    onSurface = Color(0xFFF4F2EE),
    onSurfaceVariant = Color(0xFFB6B3AD),
    error = Color(0xFFFF6B6B),
)

@Composable
fun ZhenCodeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ZhenColors,
        content = content,
    )
}
