// Espejo de apps/android/.../ui/nav/AppNav.kt (la parte de después del login: barra superior,
// pestañas según rol, chequeo de licencia) — acá sin Navigation-Compose (no está agregado a
// este módulo todavía; con 5 pestañas como mucho, un estado simple alcanza) y reemplaza a la
// HomeScreen.kt provisoria de la primera versión del login.
package com.ordinirapidi.pos.desktop.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TableRestaurant
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ordinirapidi.pos.desktop.data.DesktopRepository
import com.ordinirapidi.pos.desktop.data.License
import com.ordinirapidi.pos.desktop.data.LicenseState
import com.ordinirapidi.pos.desktop.data.StaffMember
import com.ordinirapidi.pos.desktop.ui.mesas.MesasScreen
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.LogoutRed
import com.ordinirapidi.pos.ui.theme.Muted
import kotlinx.coroutines.delay

private sealed class Dest(val id: String, val label: String, val icon: ImageVector) {
    object Mesas : Dest("mesas", "Mesas", Icons.Filled.TableRestaurant)
    object Cocina : Dest("cocina", "Pedidos", Icons.Filled.Kitchen)
    object Bar : Dest("bar", "Bar", Icons.Filled.LocalBar)
    object Caja : Dest("caja", "Caja", Icons.Filled.PointOfSale)
    object Config : Dest("config", "Config.", Icons.Filled.Settings)
}

// Igual que allowedTabsFor() en Android/web.
private fun allowedTabsFor(role: String?, barOn: Boolean): List<Dest> = when (role) {
    "admin" -> listOfNotNull(Dest.Mesas, Dest.Cocina, Dest.Bar.takeIf { barOn }, Dest.Caja, Dest.Config)
    "mesero" -> listOfNotNull(Dest.Mesas, Dest.Cocina, Dest.Bar.takeIf { barOn })
    "cocina" -> listOf(Dest.Cocina)
    "bar" -> if (barOn) listOf(Dest.Bar) else listOf(Dest.Cocina)
    "caja" -> listOf(Dest.Caja)
    else -> listOf(Dest.Mesas)
}

@Composable
fun AppShell(staff: StaffMember, onLogout: () -> Unit) {
    var licenseState by remember(staff.uid) { mutableStateOf<LicenseState>(LicenseState.Checking) }

    // Revisa la licencia al entrar y cada 15 minutos mientras quede abierta, igual que Android.
    LaunchedEffect(staff.uid) {
        while (true) {
            licenseState = DesktopRepository.checkLicense()
            delay(15 * 60 * 1000L)
        }
    }

    when (val state = licenseState) {
        is LicenseState.Checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is LicenseState.Blocked -> LicenseBlockedScreen(reason = state.reason, license = state.license, onLogout = onLogout)
        is LicenseState.Ok -> AuthenticatedShell(staff = staff, onLogout = onLogout)
    }
}

@Composable
private fun LicenseBlockedScreen(reason: String, license: License?, onLogout: () -> Unit) {
    val (title, message) = when (reason) {
        "no-doc" -> "Licencia no configurada" to "Este restaurante todavía no tiene una licencia activa. Contacta al proveedor del sistema."
        "vencida" -> "Licencia vencida" to "La licencia de este restaurante venció. Contacta al proveedor del sistema para renovarla."
        "suspendida" -> "Licencia suspendida" to "La licencia de este restaurante está suspendida. Contacta al proveedor del sistema."
        else -> "No se pudo verificar la licencia" to "Revisa tu conexión a internet e intenta de nuevo."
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
            TextButton(onClick = onLogout) { Text("Cerrar sesión") }
        }
    }
}

@Composable
private fun AuthenticatedShell(staff: StaffMember, onLogout: () -> Unit) {
    val config by DesktopRepository.restaurantConfig.collectAsState()
    val tabs = allowedTabsFor(staff.role, config?.barEnabled == true)
    var activeId by remember { mutableStateOf(tabs.firstOrNull()?.id ?: "mesas") }

    // Si el set de pestañas permitidas cambia (ej. se prendió/apagó el Módulo de Bar) y la
    // pestaña activa ya no es válida, manda a la primera disponible — igual que Android.
    LaunchedEffect(tabs) {
        if (tabs.isNotEmpty() && tabs.none { it.id == activeId }) activeId = tabs.first().id
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    config?.name?.takeIf { it.isNotBlank() } ?: "Restaurant ERP",
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "${staff.name.ifBlank { staff.email }} · ${staff.role}",
                    color = Muted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            TextButton(onClick = onLogout) {
                Text("Cerrar sesión", color = LogoutRed, style = MaterialTheme.typography.labelMedium)
            }
        }
        Divider()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (activeId) {
                "mesas" -> MesasScreen(role = staff.role)
                else -> ComingSoonScreen(tabs.find { it.id == activeId }?.label ?: activeId)
            }
        }
        if (tabs.size > 1) {
            NavigationBar {
                tabs.forEach { dest ->
                    NavigationBarItem(
                        selected = activeId == dest.id,
                        onClick = { activeId = dest.id },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = { Text(dest.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Accent, selectedTextColor = Accent,
                            indicatorColor = Color.Transparent,
                            unselectedIconColor = Muted, unselectedTextColor = Muted
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun ComingSoonScreen(label: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$label — todavía no portado a escritorio", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Mientras tanto, usa la app Android o la web para esta sección.",
                color = Muted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
