// Primera pantalla que ve esta PC si todavía no sabe a qué restaurante conectarse — mismo
// espíritu que el overlay "Configurar este dispositivo" de docs/index.html (device-setup-screen)
// y la pantalla de setup de Android (ProjectSetupScreen.kt), pero pegando el bloque
// "firebaseConfig" (formato Web) en vez de un google-services.json.
package com.ordinirapidi.pos.desktop.ui.setup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ordinirapidi.pos.desktop.data.DeviceConfigStore
import com.ordinirapidi.pos.desktop.data.parseFirebaseConfigBlock
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted

@Composable
fun DeviceSetupScreen(onConfigured: () -> Unit) {
    var label by remember { mutableStateOf("") }
    var pasted by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 480.dp).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Configurar esta PC", style = MaterialTheme.typography.headlineSmall, color = Light)
            Spacer(Modifier.height(4.dp))
            Text(
                "Pegá el bloque \"firebaseConfig\" del restaurante al que se va a conectar " +
                    "esta PC (Firebase Console → Configuración del proyecto → tus apps → app Web).",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Nombre para identificar esta PC (opcional)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = pasted,
                onValueChange = { pasted = it },
                label = { Text("Colocar código (firebaseConfig)") },
                minLines = 6,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth()
            )
            error?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    parseFirebaseConfigBlock(pasted).fold(
                        onSuccess = { config ->
                            DeviceConfigStore.save(config, label.trim())
                            error = null
                            onConfigured()
                        },
                        onFailure = { e -> error = e.message ?: "No se pudo leer la configuración." }
                    )
                },
                enabled = pasted.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Guardar y continuar")
            }
        }
    }
}
