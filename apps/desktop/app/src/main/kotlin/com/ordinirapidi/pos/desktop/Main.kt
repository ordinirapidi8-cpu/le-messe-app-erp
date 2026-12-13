// Punto de entrada de la versión de escritorio "de verdad nativa" (Kotlin + Compose
// Multiplatform, target Desktop) — no es un navegador embebido, es una app JVM normal con
// su propia ventana. Por ahora solo muestra la pantalla de login (mismo look que Android,
// Regla 1); todavía no habla con Firestore (ver comentario en ui/login/LoginScreen.kt).
package com.ordinirapidi.pos.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.ordinirapidi.pos.desktop.ui.login.LoginScreen
import com.ordinirapidi.pos.ui.theme.RestaurantPOSTheme

fun main() = application {
    // Sin "position": por defecto ya es WindowPosition.PlatformDefault (que decida Windows
    // dónde ponerla). Antes la sacábamos a mano con WindowPosition(PlatformDefault.x, .y) —
    // PlatformDefault no tiene coordenadas reales (es un valor "sin especificar"), así que
    // esos .x/.y daban NaN y reventaban al abrir la ventana ("Cannot round NaN value").
    val windowState = rememberWindowState(
        size = DpSize(1100.dp, 700.dp)
    )
    Window(
        onCloseRequest = ::exitApplication,
        title = "RestPOS",
        state = windowState
    ) {
        RestaurantPOSTheme {
            LoginScreen()
        }
    }
}
