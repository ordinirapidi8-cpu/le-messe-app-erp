package com.ordinirapidi.pos.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Misma paleta que la demo web, para que el POS y el panel se vean como
// un solo producto.
val Dark = Color(0xFF1C1713)
val Light = Color(0xFFF7F4EF)
val Accent = Color(0xFFE2672B)
val AccentSoft = Color(0xFFFBEFE7)
val Ok = Color(0xFF3E9A6E)
val Warn = Color(0xFFD9A62A)
val Crit = Color(0xFFC94A3B)
val Info = Color(0xFF4C8BC9)

private val AppColors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    background = Light,
    surface = Color.White,
    onBackground = Dark,
    onSurface = Dark,
    secondary = Info,
    error = Crit
)

@Composable
fun RestaurantPOSTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColors, content = content)
}
