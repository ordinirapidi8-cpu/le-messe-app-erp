package com.ordinirapidi.pos.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TableRestaurant
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ordinirapidi.pos.BuildConfig
import com.ordinirapidi.pos.data.FirestoreRepository
import com.ordinirapidi.pos.data.License
import com.ordinirapidi.pos.data.LicenseState
import com.ordinirapidi.pos.data.ProjectConfigPrefs
import com.ordinirapidi.pos.data.RestaurantConfig
import com.ordinirapidi.pos.data.SessionPrefs
import com.ordinirapidi.pos.data.StaffMember
import com.ordinirapidi.pos.ui.caja.CajaScreen
import com.ordinirapidi.pos.ui.cocina.BarScreen
import com.ordinirapidi.pos.ui.cocina.CocinaScreen
import com.ordinirapidi.pos.ui.config.ConfigScreen
import com.ordinirapidi.pos.ui.login.LoginScreen
import com.ordinirapidi.pos.ui.mesas.MesasScreen
import com.ordinirapidi.pos.ui.setup.ProjectSetupScreen
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.LogoutRed
import com.ordinirapidi.pos.ui.theme.Muted
import kotlinx.coroutines.delay

// La pestaña de Cocina se llama siempre "Pedidos" en la barra (igual que data-view="cocina"
// con texto "Pedidos" en la web), aunque la pantalla y la ruta sigan llamándose "cocina".
private sealed class Dest(val route: String, val label: String, val icon: ImageVector) {
    object Mesas : Dest("mesas", "Mesas", Icons.Filled.TableRestaurant)
    object Cocina : Dest("cocina", "Pedidos", Icons.Filled.Kitchen)
    object Bar : Dest("bar", "Bar", Icons.Filled.LocalBar)
    object Caja : Dest("caja", "Caja", Icons.Filled.PointOfSale)
    object Config : Dest("config", "Config.", Icons.Filled.Settings)
}

// Mismas reglas que getAllowedTabViews() + applyRoleTabVisibility() en docs/index.html: cada
// rol ve solo sus propias pestañas; "Bar" solo existe como pestaña aparte si el Módulo de Bar
// está encendido en Configuración (si no, sus pedidos se ven junto con los de Cocina, en
// "Pedidos"); "Config." es solo para admin. Rol desconocido/sin asignar → acceso mínimo.
private fun allowedTabsFor(role: String?, barOn: Boolean): List<Dest> = when (role) {
    "admin" -> listOfNotNull(Dest.Mesas, Dest.Cocina, Dest.Bar.takeIf { barOn }, Dest.Caja, Dest.Config)
    "mesero" -> listOfNotNull(Dest.Mesas, Dest.Cocina, Dest.Bar.takeIf { barOn })
    "cocina" -> listOf(Dest.Cocina)
    "bar" -> if (barOn) listOf(Dest.Bar) else listOf(Dest.Cocina)
    "caja" -> listOf(Dest.Caja)
    else -> listOf(Dest.Mesas)
}

@Composable
fun AppNav() {
    val context = LocalContext.current

    // En "prod" (cualquier restaurante real) cada tablet guarda su propio proyecto Firebase
    // (ver ui/setup/ProjectSetupScreen.kt, data/ProjectConfig.kt y RestaurantApp.kt) en vez de
    // traerlo horneado en el APK — así que antes de construir FirestoreRepository() (que toca
    // Firebase.db/Firebase.auth al crearse, y revienta si Firebase no está inicializada
    // todavía) hay que asegurarse de que esta tablet YA tiene esa configuración guardada. En
    // "demo" (Emulador) RestaurantApp.kt ya la inicializó sola en onCreate(), siempre.
    var configured by remember {
        mutableStateOf(BuildConfig.USE_FIREBASE_EMULATOR || ProjectConfigPrefs.hasConfig(context))
    }
    if (!configured) {
        ProjectSetupScreen(onConfigured = { configured = true })
        return
    }

    val repo = remember { FirestoreRepository() }
    var staff by remember { mutableStateOf<StaffMember?>(null) }

    // "staff" vive en memoria (remember), así que cualquier cosa que recree la Activity desde
    // cero —girar la pantalla en una tablet sin configChanges, Android matando el proceso en
    // segundo plano, etc.— la perdía, y la app mandaba a LoginScreen pidiendo usuario y
    // contraseña de nuevo AUNQUE FirebaseAuth siguiera con la sesión abierta (FirebaseAuth
    // guarda su propio token en el equipo y lo restaura solo, igual que la web). Esto arregla
    // eso: antes de decidir "no hay sesión, mostrar LoginScreen", primero revisa si ya había
    // una sesión guardada y, si no pasaron más de 24 horas desde ese login (SessionPrefs), la
    // restaura sola sin pasar por LoginScreen. Si FirebaseAuth seguía logueado pero ya se
    // venció esa ventana de 24h, cierra esa sesión vieja y sí pide login de nuevo.
    var restoringSession by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (repo.hasFirebaseSession()) {
            if (SessionPrefs.isSessionStillValid(context)) {
                staff = repo.currentStaff()
                if (staff == null) {
                    // El usuario de Firebase ya no tiene un documento de personal (lo
                    // borraron, por ejemplo): no hay con qué restaurar, se cierra la sesión.
                    repo.signOut()
                    SessionPrefs.clear(context)
                }
            } else {
                // Pasaron más de 24 horas desde el último login: la sesión vence sola.
                repo.signOut()
                SessionPrefs.clear(context)
            }
        }
        restoringSession = false
    }

    if (restoringSession) {
        LoadingScreen()
        return
    }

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
                SessionPrefs.clear(context)
                staff = null
            }
        )
        is LicenseState.Ok -> AuthenticatedNav(
            repo = repo,
            currentStaff = currentStaff,
            onSignOut = {
                SessionPrefs.clear(context)
                staff = null
            }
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
    // Igual que en CajaScreen: repo.restaurantConfig() crea un Flow nuevo en cada llamada, así
    // que sin "remember" cada recomposición de esta función reiniciaba el listener de
    // Firestore (config volvía a null un instante, "tabs" se recalculaba sin el Módulo de
    // Bar, y el LaunchedEffect de abajo podía mandar al usuario de "Bar" a "Pedidos" sin que
    // nadie tocara nada). Con remember, el Flow se crea una sola vez por sesión.
    val configFlow = remember { repo.restaurantConfig() }
    val config by configFlow.collectAsState(initial = null as RestaurantConfig?)
    val tabs = allowedTabsFor(currentStaff.role, config?.barEnabled == true)
    val navController = rememberNavController()

    // Si cambia el set de pestañas permitidas (ej. se encendió/apagó el Módulo de Bar
    // mientras la app estaba abierta, o la config recién terminó de cargar) y la pantalla
    // actual ya no es válida, manda a la primera pestaña disponible — igual que
    // applyRoleTabVisibility() en la web, que reactiva la primera pestaña visible cuando la
    // activa deja de estarlo.
    LaunchedEffect(tabs) {
        val currentRoute = navController.currentBackStackEntry?.destination?.route
        if (tabs.isNotEmpty() && currentRoute !in tabs.map { it.route }) {
            navController.navigate(tabs.first().route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                // Igual que #topbar en la web: nombre del restaurante arriba (grande), y
                // debajo "nombre del personal · rol" en chico (ver staff-who en docs/index.html),
                // no el nombre del empleado como título — antes esta barra mostraba solo
                // currentStaff.name, que es justo lo que hacía ver la app nativa "distinta" a
                // la WebView aunque el resto de la pantalla ya coincidiera.
                title = {
                    Column {
                        Text(
                            config?.name?.takeIf { it.isNotBlank() } ?: "Restaurant ERP",
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "${currentStaff.name.ifBlank { currentStaff.email }} · ${currentStaff.role ?: ""}",
                            color = Muted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                actions = {
                    TextButton(onClick = {
                        repo.signOut()
                        onSignOut()
                    }) {
                        Text("Cerrar sesión", color = LogoutRed, style = MaterialTheme.typography.labelMedium)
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
            composable(Dest.Mesas.route) { MesasScreen(role = currentStaff.role) }
            composable(Dest.Cocina.route) { CocinaScreen(role = currentStaff.role) }
            composable(Dest.Bar.route) { BarScreen(role = currentStaff.role) }
            composable(Dest.Caja.route) {
                // Igual que (currentStaff && (currentStaff.name || currentStaff.email)) || "-"
                // en la web: el nombre de quien cobra, para el campo "Atendido" de la factura.
                CajaScreen(cashierName = currentStaff.name.ifBlank { currentStaff.email }.ifBlank { "-" })
            }
            composable(Dest.Config.route) { ConfigScreen(currentStaff = currentStaff) }
        }
    }
}
