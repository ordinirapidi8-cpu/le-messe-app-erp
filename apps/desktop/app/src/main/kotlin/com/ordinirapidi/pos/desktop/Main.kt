// Punto de entrada de la versión de escritorio "de verdad nativa" (Kotlin + Compose
// Multiplatform, target Desktop) — no es un navegador embebido, es una app JVM normal con su
// propia ventana. Conecta las tres pantallas de arranque: configurar el dispositivo (primera
// vez), login, y una pantalla "Home" provisoria que confirma que el login llegó hasta el final
// (el resto de la app todavía no está portado — ver README.md).
package com.ordinirapidi.pos.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.ordinirapidi.pos.desktop.data.AuthSessionManager
import com.ordinirapidi.pos.desktop.data.BcvRateProvider
import com.ordinirapidi.pos.desktop.data.DesktopRepository
import com.ordinirapidi.pos.desktop.data.DeviceConfigStore
import com.ordinirapidi.pos.desktop.data.FirestoreRestClient
import com.ordinirapidi.pos.desktop.data.IdentityToolkitClient
import com.ordinirapidi.pos.desktop.data.SessionStore
import com.ordinirapidi.pos.desktop.data.StaffMember
import com.ordinirapidi.pos.desktop.ui.home.AppShell
import com.ordinirapidi.pos.desktop.ui.login.LoginScreen
import com.ordinirapidi.pos.desktop.ui.setup.DeviceSetupScreen
import com.ordinirapidi.pos.ui.theme.RestaurantPOSTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed class Screen {
    // Mientras se intenta restaurar una sesión guardada (o se decide que no hay ninguna) —
    // dura una fracción de segundo normalmente, pero puede tardar un poco si hay que hablarle
    // a la red para refrescar el token.
    object Restoring : Screen()
    object DeviceSetup : Screen()
    object Login : Screen()
    data class Home(val staff: StaffMember) : Screen()
}

fun main() = application {
    // Igual que RestaurantApp.onCreate() en Android: arranca una sola vez, sin importar si
    // hay sesión — es una API pública, no necesita estar logueado.
    BcvRateProvider.startAutoRefresh()
    val windowState = rememberWindowState(size = DpSize(1100.dp, 700.dp))
    Window(onCloseRequest = ::exitApplication, title = "RestPOS", state = windowState) {
        RestaurantPOSTheme {
            var config by remember { mutableStateOf(DeviceConfigStore.load()) }
            var screen by remember {
                mutableStateOf<Screen>(if (config == null) Screen.DeviceSetup else Screen.Restoring)
            }

            // Al abrir la app (con un dispositivo ya configurado), si hay una sesión guardada
            // y todavía no vencieron las 24hs, la restaura sola con el refresh token — mismo
            // comportamiento que Android (ver AppNav.kt + SessionPrefs.kt), ahí lo resolvía
            // FirebaseAuth guardando la sesión por su cuenta; acá hay que pedirla a mano.
            LaunchedEffect(config) {
                val cfg = config
                if (cfg == null) {
                    screen = Screen.DeviceSetup
                    return@LaunchedEffect
                }
                if (screen !is Screen.Restoring) return@LaunchedEffect

                val refreshToken = SessionStore.savedRefreshToken()
                if (refreshToken == null || !SessionStore.isSessionStillValid()) {
                    screen = Screen.Login
                    return@LaunchedEffect
                }
                val result = withContext(Dispatchers.IO) {
                    IdentityToolkitClient.refreshIdToken(cfg.apiKey, refreshToken).mapCatching { session ->
                        val staff = FirestoreRestClient
                            .getStaffMember(cfg.projectId, session.idToken, session.uid)
                            .getOrThrow()
                            ?: throw IllegalStateException("Usuario ya no registrado como personal.")
                        SessionStore.markLogin(session.refreshToken, session.uid, session.email)
                        AuthSessionManager.start(cfg, session)
                        DesktopRepository.start()
                        staff
                    }
                }
                screen = result.fold(
                    onSuccess = { staff -> Screen.Home(staff) },
                    onFailure = {
                        SessionStore.clear()
                        Screen.Login
                    }
                )
            }

            when (val s = screen) {
                is Screen.DeviceSetup -> DeviceSetupScreen(onConfigured = {
                    config = DeviceConfigStore.load()
                    screen = Screen.Login
                })
                is Screen.Restoring -> Unit // pantalla en blanco momentánea, ver LaunchedEffect de arriba
                is Screen.Login -> LoginScreen(
                    config = config!!,
                    onSignedIn = { staff -> screen = Screen.Home(staff) },
                    onReconfigure = {
                        DeviceConfigStore.clear()
                        SessionStore.clear()
                        AuthSessionManager.clear()
                        DesktopRepository.stop()
                        config = null
                        screen = Screen.DeviceSetup
                    }
                )
                is Screen.Home -> AppShell(
                    staff = s.staff,
                    onLogout = {
                        SessionStore.clear()
                        AuthSessionManager.clear()
                        DesktopRepository.stop()
                        screen = Screen.Login
                    }
                )
            }
        }
    }
}
