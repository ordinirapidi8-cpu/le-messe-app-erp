package com.ordinirapidi.pos

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.ordinirapidi.pos.ui.nav.AppNav
import com.ordinirapidi.pos.ui.theme.RestaurantPOSTheme

/**
 * Punto de entrada de la versión NATIVA (Compose) de la app: en vez de envolver la web app en
 * un WebView, esta Activity dibuja directamente las pantallas de ui/ (Login, Mesas, Cocina/Bar,
 * Caja) usando Jetpack Compose y habla con Firestore directo desde Kotlin (FirestoreRepository).
 *
 * El flujo del WebView (docs/index.html empaquetado + PrinterBridge expuesto como
 * window.AndroidPrinter) sigue existiendo en el repo por si se necesita volver atrás — ver el
 * historial de git de este archivo — pero mientras se prueba qué tan completa queda la versión
 * nativa, esta Activity arranca directo en AppNav().
 */
class MainActivity : ComponentActivity() {

    // Pide BLUETOOTH_CONNECT/BLUETOOTH_SCAN en tiempo de ejecución (Android 12+ / API 31+).
    // Hace falta para cuando se conecte la impresión nativa (PrinterBridge.printBluetooth);
    // sin este diálogo, declararlos en el manifiesto no alcanza.
    private val bluetoothPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { /* no-op */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestBluetoothPermissionsIfNeeded()

        setContent {
            RestaurantPOSTheme {
                AppNav()
            }
        }
    }

    private fun requestBluetoothPermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return // antes de Android 12 no son "runtime"
        val needed = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
            .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) {
            bluetoothPermissionLauncher.launch(needed.toTypedArray())
        }
    }
}
