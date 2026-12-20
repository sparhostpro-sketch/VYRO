package com.vyro.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val VPurple = Color(0xFF8B3DFF)
val VBlue = Color(0xFF3B82F6)
val VNeon = Color(0xFFD946EF)
val VCyan = Color(0xFF22D3EE)
val VGold = Color(0xFFFFC857)

val BrandBrush = Brush.linearGradient(listOf(Color(0xFF6D28D9), VPurple, VNeon))

private val Dark = darkColorScheme(
    primary = VPurple, secondary = VNeon, tertiary = VCyan,
    background = Color(0xFF08050F), surface = Color(0xFF130C26), surfaceVariant = Color(0xFF211548),
    onPrimary = Color.White, onBackground = Color.White, onSurface = Color.White,
    onSurfaceVariant = Color(0xFFB9B3D9), error = Color(0xFFFF5470), outline = Color(0xFF4A3B7A)
)
private val Light = lightColorScheme(
    primary = VPurple, secondary = VNeon, tertiary = VCyan,
    background = Color(0xFFFAF8FF), surface = Color.White, surfaceVariant = Color(0xFFEDE7FF),
    onPrimary = Color.White, onBackground = Color(0xFF15122B), onSurface = Color(0xFF15122B),
    onSurfaceVariant = Color(0xFF5E5A7D), error = Color(0xFFD7263D), outline = Color(0xFFC9BEF0)
)

@Composable
fun VyroTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
