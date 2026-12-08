package com.ordinirapidi.pos.ui.nav

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.TableRestaurant
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ordinirapidi.pos.data.StaffMember
import com.ordinirapidi.pos.ui.caja.CajaScreen
import com.ordinirapidi.pos.ui.cocina.CocinaScreen
import com.ordinirapidi.pos.ui.login.LoginScreen
import com.ordinirapidi.pos.ui.mesas.MesasScreen

private sealed class Dest(val route: String, val label: String, val icon: ImageVector) {
    object Mesas : Dest("mesas", "Mesas", Icons.Filled.TableRestaurant)
    object Cocina : Dest("cocina", "Cocina", Icons.Filled.Kitchen)
    object Caja : Dest("caja", "Caja", Icons.Filled.PointOfSale)
}

private val tabs = listOf(Dest.Mesas, Dest.Cocina, Dest.Caja)

@Composable
fun AppNav() {
    var staff by remember { mutableStateOf<StaffMember?>(null) }

    val currentStaff = staff
    if (currentStaff == null) {
        LoginScreen(onSignedIn = { staff = it })
        return
    }

    val navController = rememberNavController()
    Scaffold(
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
                        label = { Text(dest.label) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Dest.Mesas.route,
            modifier = Modifier.padding(padding)
        ) {
            composable(Dest.Mesas.route) { MesasScreen() }
            composable(Dest.Cocina.route) { CocinaScreen() }
            composable(Dest.Caja.route) { CajaScreen() }
        }
    }
}
