package com.ordinirapidi.pos.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Misma paleta EXACTA que la web (ver docs/index.html → :root), para que el POS y el
// panel se vean como un solo producto. Es un tema OSCURO: fondo casi negro, texto claro.
val Bg = Color(0xFF15110D)
val Surface = Color(0xFF221B15)
val Surface2 = Color(0xFF2C241C)
val Light = Color(0xFFF7F4EF) // color de TEXTO sobre fondo oscuro, no de fondo
val Accent = Color(0xFFE2672B)
val AccentSoft = Color(0xFF3A2415)
val Ok = Color(0xFF3E9A6E)
val Warn = Color(0xFFD9A62A)
val Crit = Color(0xFFC94A3B)
val Info = Color(0xFF4C8BC9)
val Magenta = Color(0xFFB23A8C)
val Teal = Color(0xFF2F8F86)
val Border = Color(0xFF3A2F25)
val Muted = Color(0xFFA79C8D)

// Colores de la mesa "recién abierta" (.table-cell.t-fresh en la web), aparte de la
// paleta general porque son propios de esa única clase.
val TableFresh = Color(0xFF171A22)
val TableFreshBorder = Color(0xFF3A4356)

// Mantenido por compatibilidad con pantallas que ya referenciaban "Dark" como el color
// de fondo más profundo (antes de corregir el tema, ver commit anterior) — ahora Bg y Dark
// son el mismo valor para no romper nada que ya lo use.
val Dark = Bg

private val AppColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    background = Bg,
    onBackground = Light,
    surface = Surface,
    onSurface = Light,
    surfaceVariant = Surface2,
    onSurfaceVariant = Muted,
    secondary = Info,
    error = Crit,
    onError = Color.White,
    outline = Border
)

@Composable
fun RestaurantPOSTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColors, content = content)
}
