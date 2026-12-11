package com.ordinirapidi.pos.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.TableRestaurant
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.License
import com.ordinirapidi.pos.data.LicenseState
import com.ordinirapidi.pos.data.StaffMember
import com.ordinirapidi.pos.ui.caja.CajaScreen
import com.ordinirapidi.pos.ui.cocina.BarScreen
import com.ordinirapidi.pos.ui.cocina.CocinaScreen
import com.ordinirapidi.pos.ui.login.LoginScreen
import com.ordinirapidi.pos.ui.mesas.MesasScreen
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.Muted
import kotlinx.coroutines.delay

private sealed class Dest(val route: String, val label: String, val icon: ImageVector, val roles: Set<String>) {
    object Mesas : Dest("mesas", "Mesas", Icons.Filled.TableRestaurant, setOf("admin", "mesero"))
    object Cocina : Dest("cocina", "Cocina", Icons.Filled.Kitchen, setOf("admin", "mesero", "cocina"))
    object Bar : Dest("bar", "Bar", Icons.Filled.LocalBar, setOf("admin", "mesero", "bar"))
    object Caja : Dest("caja", "Caja", Icons.Filled.PointOfSale, setOf("admin", "caja"))
}

private val allTabs = listOf(Dest.Mesas, Dest.Cocina, Dest.Bar, Dest.Caja)

// Mismas reglas que getAllowedTabViews() en docs/index.html: cada rol solo ve sus pestañas.
// Rol desconocido/sin asignar → acceso mínimo (solo Mesas), igual que la web app.
private fun allowedTabsFor(role: String?): List<Dest> =
    allTabs.filter { role != null && role in it.roles }.ifEmpty { listOf(Dest.Mesas) }

@Composable
fun AppNav() {
    val repo = remember { FirestoreRepository() }
    var staff by remember { mutableStateOf<StaffMember?>(null) }

    // Igual que la web app (ver docs/index.html → onAuthStateChanged): primero se inicia
    // sesión, y SOLO DESPUÉS se revisa la licencia. Las reglas de Firestore exigen estar
    // autenticado para poder leer config/license (ver firestore.rules → isAuthed()), así
    // que revisarla antes de loguearse siempre da "permiso denegado" — no es un problema
    // de red ni de configuración, es el orden de las dos cosas.
    val currentStaff = staff
    if (currentStaff == null) {
        LoginScreen(onSignedIn = { staff = it })
        return
    }

    var licenseState by remember(currentStaff) { mutableStateOf<LicenseState>(LicenseState.Checking) }

    // Revisa la licencia al entrar y cada 15 minutos mientras quede abierta (igual que el
    // chequeo por hora de la web app, pero más seguido porque en una tablet la sesión suele
    // quedar abierta todo el turno): si se vence o se suspende a mitad de sesión, bloquea en
    // el siguiente ciclo.
    LaunchedEffect(currentStaff) {
        while (true) {
            licenseState = repo.checkLicense()
            delay(15 * 60 * 1000L)
        }
    }

    when (val state = licenseState) {
        is LicenseState.Checking -> LoadingScreen()
        is LicenseState.Blocked -> LicenseBlockedScreen(
            reason = state.reason,
            license = state.license,
            onLogout = {
                repo.signOut()
                staff = null
            }
        )
        is LicenseState.Ok -> AuthenticatedNav(
            repo = repo,
            currentStaff = currentStaff,
            onSignOut = { staff = null }
        )
    }
}

@Composable
private fun LoadingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun LicenseBlockedScreen(reason: String, license: License?, onLogout: () -> Unit) {
    val (title, message) = when (reason) {
        "no-doc" -> "Licencia no configurada" to
            "Este restaurante todavía no tiene una licencia activa. Contacta al proveedor del sistema."
        "vencida" -> "Licencia vencida" to
            "La licencia de este restaurante venció. Contacta al proveedor del sistema para renovarla."
        "suspendida" -> "Licencia suspendida" to
            "La licencia de este restaurante está suspendida. Contacta al proveedor del sistema."
        else -> "No se pudo verificar la licencia" to
            "Revisa tu conexión a internet e intenta de nuevo."
    }
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            if (license?.plan != null) {
                Spacer(Modifier.height(8.dp))
                Text("Plan: ${license.plan} · Estado: ${license.status}", style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onLogout) {
                Text("Cerrar sesión")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedNav(repo: FirestoreRepository, currentStaff: StaffMember, onSignOut: () -> Unit) {
    val tabs = allowedTabsFor(currentStaff.role)
    val navController = rememberNavController()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(currentStaff.name.ifBlank { currentStaff.email }) },
                actions = {
                    IconButton(onClick = {
                        repo.signOut()
                        onSignOut()
                    }) {
                        Icon(Icons.Filled.ExitToApp, contentDescription = "Cerrar sesión")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route
                tabs.forEach { dest ->
                    NavigationBarItem(
                        selected = currentRoute == dest.route,
                        onClick = {
                            navController.navigate(dest.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = { Text(dest.label) },
                        // Igual que .tab-btn.active { color: var(--accent) } en la web: solo
                        // cambia el color del ícono/texto, sin la "píldora" de fondo que trae
                        // por defecto Material3 (que salía en un morado que no es de la
                        // paleta, porque nunca se definió secondaryContainer en el tema).
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Accent,
                            selectedTextColor = Accent,
                            indicatorColor = Color.Transparent,
                            unselectedIconColor = Muted,
                            unselectedTextColor = Muted
                        )
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = tabs.first().route,
            modifier = Modifier.padding(padding)
        ) {
            composable(Dest.Mesas.route) { MesasScreen() }
            composable(Dest.Cocina.route) { CocinaScreen(role = currentStaff.role) }
            composable(Dest.Bar.route) { BarScreen(role = currentStaff.role) }
            composable(Dest.Caja.route) { CajaScreen() }
        }
    }
}
