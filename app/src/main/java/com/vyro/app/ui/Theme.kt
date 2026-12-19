package com.vyro.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val VPurple = Color(0xFF6C3BFF)
val VBlue = Color(0xFF2F7BFF)

private val Dark = darkColorScheme(
    primary = VPurple, secondary = VBlue, background = Color(0xFF0E0B1F), surface = Color(0xFF17132E),
    surfaceVariant = Color(0xFF241E45), onPrimary = Color.White, onBackground = Color.White, onSurface = Color.White,
    onSurfaceVariant = Color(0xFFB9B3D9), error = Color(0xFFFF5470)
)
private val Light = lightColorScheme(
    primary = VPurple, secondary = VBlue, background = Color(0xFFFAF9FF), surface = Color.White,
    surfaceVariant = Color(0xFFEDE9FF), onPrimary = Color.White, onBackground = Color(0xFF15122B), onSurface = Color(0xFF15122B),
    onSurfaceVariant = Color(0xFF5E5A7D), error = Color(0xFFD7263D)
)

@Composable
fun VyroTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
