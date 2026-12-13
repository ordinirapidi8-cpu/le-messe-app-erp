// Copia EXACTA de apps/android/.../ui/theme/Theme.kt — no usa ninguna API específica de
// Android (nada de android.*), así que Compose Multiplatform la corre igual en escritorio.
// Si se edita acá, replicar el cambio también en la copia de Android (y viceversa) — Regla 2.
package com.ordinirapidi.pos.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
// Alias: este archivo ya define "val Surface = Color(...)" para el color de fondo de
// tarjetas (igual que --surface en la web); importar el composable de Material3 con el
// mismo nombre "Surface" sería confuso de leer aunque Kotlin lo resuelva bien por contexto.
import androidx.compose.material3.Surface as Material3Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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

// Igual que #logout-btn { color: #FF8A73 } en la web: un coral propio, distinto de Crit
// (#C94A3B, que es para errores/borrar), usado solo para el botón "Cerrar sesión".
val LogoutRed = Color(0xFFFF8A73)

// Colores de la mesa "recién abierta" (.table-cell.t-fresh en la web), aparte de la
// paleta general porque son propios de esa única clase.
val TableFresh = Color(0xFF171A22)
val TableFreshBorder = Color(0xFF3A4356)

// Mantenido por compatibilidad con pantallas que ya referenciaban "Dark" como el color
// de fondo más profundo (antes de corregir el tema, ver commit anterior) — ahora Bg y Dark
// son el mismo valor para no romper nada que ya lo use.
val Dark = Bg

// Igual que CAT_COLORS en la web (docs/index.html): cada categoría de menú (Entradas,
// Principales, Bebidas, etc.) tiene su propio color sólido, en vez de un único color de
// acento — se le asigna por índice dentro de la lista de categorías del restaurante, y se
// repite en ciclo si hay más categorías que colores.
val CatColors = listOf(Crit, Accent, Info, Ok, Magenta, Teal, Warn)
fun catColor(index: Int): Color = CatColors[((index % CatColors.size) + CatColors.size) % CatColors.size]

// Igual que CAT_ICONS/CAT_ICON_KEYWORDS/catIcon() en la web: coincidencia exacta primero, y
// si no, la primera palabra clave que aparezca dentro del nombre (así "Jugos naturales" o
// "Carta de vinos" sacan ícono sin tener que estar en la lista exacta). Por defecto 🍽️.
private val CatIcons = mapOf(
    "Entradas" to "🍤", "Principales" to "🍖", "Bebidas" to "🥤", "Postres" to "🍰",
    "Cócteles" to "🍹", "Cerveza" to "🍺", "Cervezas" to "🍺", "Vino" to "🍷", "Licores" to "🥃",
    "Desayuno" to "🍳", "Almuerzo" to "🍛", "Parrilla" to "🔥", "Sopas" to "🍲", "Ensaladas" to "🥗"
)
private val CatIconKeywords = listOf(
    "🍺" to listOf("cerveza", "birra", "chop"),
    "🍷" to listOf("vino", "sangria", "sangría"),
    "🥃" to listOf("whisky", "whiskey", "ron", "vodka", "tequila", "ginebra", "alcohol", "licor"),
    "🍹" to listOf("coctel", "cóctel", "cocteles", "cócteles"),
    "🧃" to listOf("jugo", "zumo"),
    "☕" to listOf("cafe", "café", "espresso"),
    "🥤" to listOf("bebida", "vaso", "copa", "taza", "refresco", "soda", "gaseosa", "malta"),
    "🍲" to listOf("sopa", "crema", "caldo"),
    "🥗" to listOf("ensalada"),
    "🍰" to listOf("postre", "dulce", "torta", "pastel"),
    "🍳" to listOf("desayuno", "huevo"),
    "🔥" to listOf("parrilla", "asado", "bbq"),
    "🍗" to listOf("pollo"),
    "🥩" to listOf("carne", "res"),
    "🐟" to listOf("pescado", "marisco", "camaron", "camarón"),
    "🍝" to listOf("pasta", "spaghetti", "espagueti"),
    "🍕" to listOf("pizza"),
    "🍔" to listOf("hamburguesa", "burger"),
    "🌮" to listOf("taco"),
    "🍞" to listOf("pan", "panaderia", "panadería"),
    "🍤" to listOf("entrada", "tequeño", "pasapalo", "picoteo"),
    "🍛" to listOf("almuerzo", "principal")
)
private fun normalizeForMatch(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
fun catIcon(category: String): String {
    CatIcons[category]?.let { return it }
    val norm = normalizeForMatch(category)
    for ((icon, words) in CatIconKeywords) {
        if (words.any { norm.contains(normalizeForMatch(it)) }) return icon
    }
    return "🍽️"
}

// Igual que STATION_COLORS/STATION_ICONS en la web: cada estación de cocina conocida tiene
// su propio color e ícono; una estación nueva que el admin inventa al crear un producto (ej.
// "Asado") no tiene entrada acá y usa el color/ícono por defecto (Surface2 / 🍽️).
val StationColors = mapOf(
    "Parrilla" to Crit, "Fritos" to Warn, "Bebidas" to Info, "Postres" to Magenta,
    "Sopas" to Teal, "Ensaladas" to Ok, "Desayuno" to Accent, "Almuerzo" to Crit
)
val StationIcons = mapOf(
    "Parrilla" to "🔥", "Fritos" to "🍟", "Bebidas" to "🥤", "Postres" to "🍰",
    "Sopas" to "🍲", "Ensaladas" to "🥗", "Desayuno" to "🍳", "Almuerzo" to "🍛"
)
fun stationColor(station: String): Color = StationColors[station] ?: Surface2
fun stationIcon(station: String): String = StationIcons[station] ?: "🍽️"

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
    // Un Text()/Icon() sin "color" explícito toma LocalContentColor, que por defecto es
    // NEGRO — y MaterialTheme() por sí solo no lo cambia, solo deja disponibles los colores
    // del tema para quien los pida a mano. Sin un Surface() de por medio (como aquí faltaba),
    // ese texto sin color quedaba negro sobre el fondo casi negro del tema: invisible, aunque
    // "Light" ya estuviera bien definido como onBackground. Con Surface(color = background),
    // Material3 calcula el contentColor correcto (onBackground = Light) para toda la app.
    MaterialTheme(colorScheme = AppColors) {
        Material3Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}
