package com.ordinirapidi.pos.ui.setup

import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ordinirapidi.pos.R
import com.ordinirapidi.pos.RestaurantApp
import com.ordinirapidi.pos.data.ProjectConfigPrefs
import com.ordinirapidi.pos.data.parseGoogleServicesJson
import com.ordinirapidi.pos.ui.theme.Bg
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted

/**
 * Antes, conectar una tablet a OTRO restaurante significaba agregar un flavor de Gradle nuevo
 * (ver el historial de git de app/build.gradle.kts) y volver a compilar — ahora es esto: se
 * muestra una sola vez, antes de LoginScreen, cuando la tablet todavía no tiene guardado a qué
 * restaurante conectarse (ver AppNav.kt → ProjectConfigPrefs.hasConfig()). Pide el mismo
 * google-services.json que ya se descarga al dar de alta un cliente nuevo (ver
 * firebase/README.md) — nada nuevo que generar, solo pasarlo a esta pantalla.
 */
@Composable
fun ProjectSetupScreen(onConfigured: () -> Unit) {
    val context = LocalContext.current
    var label by remember { mutableStateOf("") }
    var pastedText by remember { mutableStateOf("") }
    var pickedFileName by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (text.isNullOrBlank()) {
                error = "Ese archivo está vacío."
            } else {
                pastedText = text
                pickedFileName = queryDisplayName(uri, context)
                error = null
            }
        } catch (e: Exception) {
            error = "No se pudo leer ese archivo: ${e.message}"
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Bg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.logo_restpos),
                contentDescription = null,
                modifier = Modifier.size(72.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text("Configurar este dispositivo", style = MaterialTheme.typography.headlineSmall, color = Light)
            Spacer(Modifier.height(6.dp))
            Text(
                "Antes de usarla, esta tablet necesita saber a qué restaurante conectarse. " +
                    "Pide el archivo google-services.json de ese cliente (Firebase Console → " +
                    "Configuración del proyecto → Tus apps → la app Android) y elígelo o pégalo abajo.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Nombre del restaurante (solo para identificar esta tablet)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { filePicker.launch("*/*") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("📂 Elegir archivo google-services.json")
            }
            pickedFileName?.let {
                Spacer(Modifier.height(6.dp))
                Text("Archivo elegido: $it", style = MaterialTheme.typography.labelSmall, color = Muted)
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "...o pega el contenido completo aquí:",
                style = MaterialTheme.typography.labelSmall,
                color = Muted
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = pastedText,
                onValueChange = {
                    pastedText = it
                    pickedFileName = null
                },
                label = { Text("Contenido de google-services.json") },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
            error?.let { msg ->
                Spacer(Modifier.height(10.dp))
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    parseGoogleServicesJson(pastedText).fold(
                        onSuccess = { parsed ->
                            val config = parsed.copy(label = label.trim())
                            ProjectConfigPrefs.save(context, config)
                            (context.applicationContext as RestaurantApp).initFirebaseFrom(config)
                            error = null
                            onConfigured()
                        },
                        onFailure = { e -> error = e.message ?: "No se pudo leer la configuración." }
                    )
                },
                enabled = pastedText.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Guardar y continuar")
            }
        }
    }
}

/** El nombre del archivo tal como lo ve el usuario (ej. "google-services.json"), solo para
 * mostrar confirmación — si no se puede leer, no es grave, simplemente no se muestra. */
private fun queryDisplayName(uri: Uri, context: android.content.Context): String? {
    var cursor: Cursor? = null
    return try {
        cursor = context.contentResolver.query(uri, null, null, null, null)
        if (cursor != null && cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx) else null
        } else null
    } catch (e: Exception) {
        null
    } finally {
        cursor?.close()
    }
}
