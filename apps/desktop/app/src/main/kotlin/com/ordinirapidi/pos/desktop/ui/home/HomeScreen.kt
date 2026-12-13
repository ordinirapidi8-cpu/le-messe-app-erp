// Pantalla PROVISORIA: solo confirma que el login llegó hasta el final (trajo el documento de
// personal real desde Firestore). Las pantallas de verdad (mesas, cocina, menú, etc.) todavía
// no están portadas a escritorio — ver apps/desktop/README.md, sección "Próximos pasos".
package com.ordinirapidi.pos.desktop.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ordinirapidi.pos.desktop.data.StaffMember
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted

@Composable
fun HomeScreen(staff: StaffMember, onLogout: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("¡Sesión iniciada!", style = MaterialTheme.typography.headlineSmall, color = Light)
            Spacer(Modifier.height(8.dp))
            Text(
                "${staff.name.ifBlank { staff.email }} — ${staff.role}",
                color = Muted,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "El resto de la app (mesas, cocina, menú) todavía no está portado a escritorio.",
                color = Muted,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(24.dp))
            OutlinedButton(onClick = onLogout) {
                Text("Cerrar sesión")
            }
        }
    }
}
