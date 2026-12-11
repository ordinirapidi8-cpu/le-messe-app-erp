package com.ordinirapidi.pos

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import com.ordinirapidi.pos.print.PrinterBridge

/**
 * La app Android es un WebView que carga la MISMA web app (docs/index.html) empaquetada en
 * assets/www — ver sync-web-assets.sh en la raíz de apps/android para mantenerla al día cada
 * vez que cambie docs/index.html. Así la app nativa tiene de una vez TODO lo que ya funciona
 * en la web (licencia, Mesas/Cocina/Bar/Caja, venta directa, reportes, insumos, Bs/USD...),
 * sin reconstruirlo en Kotlin.
 *
 * Lo único genuinamente nativo es el puente de impresión (print/PrinterBridge.kt), expuesto
 * acá como `window.AndroidPrinter`: imprime directo por Red/Bluetooth/USB sin pasar por
 * RawBT ni por el panel de Compartir de Android. docs/index.html detecta `window.AndroidPrinter`
 * y lo usa automáticamente cuando existe (ver la función tryAutoPrint en ese archivo); si no
 * existe (abierto en un navegador normal), sigue funcionando como antes con los botones manuales.
 *
 * Se usa WebViewAssetLoader (en vez de cargar directo file:///android_asset/) para servir
 * los assets bajo un origen https:// virtual — evita problemas de CORS/mixed-content con los
 * <script type="module"> que importan el SDK de Firebase desde el CDN de gstatic.com.
 */
class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView

    // Pide BLUETOOTH_CONNECT/BLUETOOTH_SCAN en tiempo de ejecución (Android 12+ / API 31+).
    // Sin este diálogo, declararlos en el manifiesto no alcanza: PrinterBridge.printBluetooth
    // y listBluetoothDevices seguirían fallando con "Falta el permiso de Bluetooth" aunque el
    // usuario ya haya emparejado la tickera por Bluetooth del sistema.
    private val bluetoothPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { /* no-op */ }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestBluetoothPermissionsIfNeeded()

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        val printerBridge = PrinterBridge(applicationContext)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            // No hace falta acceso a archivos locales (solo servimos vía WebViewAssetLoader).
            settings.allowFileAccess = false
            settings.allowContentAccess = false

            addJavascriptInterface(printerBridge, "AndroidPrinter")

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)
            }

            loadUrl("https://appassets.androidplatform.net/assets/www/index.html")
        }
        printerBridge.webView = webView
        setContentView(webView)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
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
