// Basado en apps/android/.../ui/login/LoginScreen.kt — misma estructura visual (Regla 1), pero
// en vez de FirebaseAuth.signInWithEmailAndPassword() + Firestore SDK, acá se habla directo
// con las APIs REST (IdentityToolkitClient + FirestoreRestClient), porque Firebase no tiene SDK
// oficial para un escritorio Java/Kotlin puro.
package com.ordinirapidi.pos.desktop.ui.login

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ordinirapidi.pos.desktop.data.AuthSessionManager
import com.ordinirapidi.pos.desktop.data.DesktopRepository
import com.ordinirapidi.pos.desktop.data.FirebaseProjectConfig
import com.ordinirapidi.pos.desktop.data.FirestoreRestClient
import com.ordinirapidi.pos.desktop.data.IdentityToolkitClient
import com.ordinirapidi.pos.desktop.data.SessionStore
import com.ordinirapidi.pos.desktop.data.StaffMember
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LoginScreen(config: FirebaseProjectConfig, onSignedIn: (StaffMember) -> Unit, onReconfigure: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("RestPOS", style = MaterialTheme.typography.headlineSmall, color = Light)
            Spacer(Modifier.height(4.dp))
            Text(
                "Inicia sesión con tu usuario de personal",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Correo") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Contraseña") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            error?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    loading = true
                    error = null
                    val emailTrimmed = email.trim()
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            IdentityToolkitClient.signInWithPassword(config.apiKey, emailTrimmed, password)
                                .mapCatching { session ->
                                    val staff = FirestoreRestClient
                                        .getStaffMember(config.projectId, session.idToken, session.uid)
                                        .getOrThrow()
                                        ?: throw IllegalStateException(
                                            "Este usuario no está registrado como personal del restaurante."
                                        )
                                    val sessionWithEmail = session.copy(email = session.email.ifBlank { emailTrimmed })
                                    SessionStore.markLogin(
                                        refreshToken = sessionWithEmail.refreshToken,
                                        uid = sessionWithEmail.uid,
                                        email = sessionWithEmail.email
                                    )
                                    AuthSessionManager.start(config, sessionWithEmail)
                                    DesktopRepository.start()
                                    staff
                                }
                        }
                        loading = false
                        result.fold(
                            onSuccess = { staff -> onSignedIn(staff) },
                            onFailure = { e -> error = e.message ?: "No se pudo iniciar sesión." }
                        )
                    }
                },
                enabled = !loading && email.isNotBlank() && password.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (loading) "Entrando…" else "Entrar")
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onReconfigure) {
                Text("¿Problema para conectar? Reconfigurar este dispositivo", color = Muted)
            }
        }
    }
}
