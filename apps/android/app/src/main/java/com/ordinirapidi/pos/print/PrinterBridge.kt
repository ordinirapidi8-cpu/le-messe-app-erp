package com.ordinirapidi.pos.print

import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.content.ContextCompat
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

private const val TAG = "PrinterBridge"
private const val ACTION_USB_PERMISSION = "com.ordinirapidi.pos.USB_PERMISSION"
private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

/**
 * Puente nativo de impresión, expuesto al WebView como `window.AndroidPrinter` (ver
 * MainActivity.kt → webView.addJavascriptInterface(bridge, "AndroidPrinter")).
 *
 * Reemplaza al flujo de RawBT (navigator.share → el usuario elige la app puente → esa app
 * decide los comandos ESC/POS) por una conexión directa: esta clase arma los bytes ESC/POS
 * ella misma (ver EscPos.kt, incluido el corte) y los manda por Red/Bluetooth/USB sin que
 * el usuario tenga que tocar nada. Cada operación de impresión es asíncrona (conecta por
 * socket/Bluetooth/USB, que son operaciones bloqueantes — no se pueden hacer en el hilo
 * principal): el resultado se avisa de vuelta al JS llamando a
 * `window.__onAndroidPrintResult(requestId, ok, error)`, que el lado JS usa para resolver
 * la promesa pendiente con ese requestId (ver la integración en docs/index.html).
 */
class PrinterBridge(private val context: Context) {
    var webView: WebView? = null

    private val ioExecutor = Executors.newCachedThreadPool()
    private val usbManager by lazy { context.getSystemService(Context.USB_SERVICE) as UsbManager }

    private data class PendingUsbJob(val text: String, val cut: Boolean)
    private val pendingUsbRequests = ConcurrentHashMap<String, PendingUsbJob>()

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != ACTION_USB_PERMISSION) return
            val requestId = intent.getStringExtra("requestId") ?: return
            val job = pendingUsbRequests.remove(requestId) ?: return
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            @Suppress("DEPRECATION")
            val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
            if (granted && device != null) {
                ioExecutor.execute { doUsbPrint(device, job.text, job.cut, requestId) }
            } else {
                postResult(requestId, false, "Permiso USB denegado para la impresora.")
            }
        }
    }

    init {
        val filter = IntentFilter(ACTION_USB_PERMISSION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(usbPermissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(usbPermissionReceiver, filter)
        }
    }

    // ---------------- Red / IP ----------------
    @JavascriptInterface
    fun printNetwork(requestId: String, ip: String, port: Int, text: String, cut: Boolean) {
        ioExecutor.execute {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, port), 5000)
                    val out = socket.getOutputStream()
                    out.write(EscPos.build(text, cut))
                    out.flush()
                }
                postResult(requestId, true, "")
            } catch (e: Exception) {
                Log.e(TAG, "Error imprimiendo por red a $ip:$port", e)
                postResult(requestId, false, "No se pudo conectar a la impresora ($ip): ${e.message}")
            }
        }
    }

    // ---------------- Bluetooth (SPP clásico) ----------------
    @JavascriptInterface
    fun printBluetooth(requestId: String, mac: String, text: String, cut: Boolean) {
        ioExecutor.execute {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    ContextCompat.checkSelfPermission(context, "android.permission.BLUETOOTH_CONNECT")
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    throw SecurityException("Falta el permiso de Bluetooth (BLUETOOTH_CONNECT).")
                }
                val adapter = BluetoothAdapter.getDefaultAdapter()
                    ?: throw IllegalStateException("Este dispositivo no tiene Bluetooth.")
                val device = adapter.bondedDevices.find { it.address == mac }
                    ?: throw IllegalStateException("La impresora ($mac) no está emparejada por Bluetooth.")
                adapter.cancelDiscovery()
                val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                socket.connect()
                try {
                    val out = socket.outputStream
                    out.write(EscPos.build(text, cut))
                    out.flush()
                } finally {
                    socket.close()
                }
                postResult(requestId, true, "")
            } catch (e: Exception) {
                Log.e(TAG, "Error imprimiendo por Bluetooth a $mac", e)
                postResult(requestId, false, "No se pudo imprimir por Bluetooth: ${e.message}")
            }
        }
    }

    @JavascriptInterface
    fun listBluetoothDevices(): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, "android.permission.BLUETOOTH_CONNECT")
                != PackageManager.PERMISSION_GRANTED
            ) return "[]"
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return "[]"
            adapter.bondedDevices.joinToString(",", "[", "]") {
                """{"name":"${jsonEscape(it.name ?: it.address)}","mac":"${it.address}"}"""
            }
        } catch (e: Exception) {
            "[]"
        }
    }

    // ---------------- USB (USB Host) ----------------
    @JavascriptInterface
    fun printUsb(requestId: String, text: String, cut: Boolean) {
        val device = usbManager.deviceList.values.firstOrNull()
        if (device == null) {
            postResult(requestId, false, "No se encontró ninguna impresora USB conectada.")
            return
        }
        if (usbManager.hasPermission(device)) {
            ioExecutor.execute { doUsbPrint(device, text, cut, requestId) }
            return
        }
        pendingUsbRequests[requestId] = PendingUsbJob(text, cut)
        val intent = Intent(ACTION_USB_PERMISSION).putExtra("requestId", requestId)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getBroadcast(context, requestId.hashCode(), intent, flags)
        usbManager.requestPermission(device, pi)
    }

    @JavascriptInterface
    fun listUsbDevices(): String {
        return try {
            usbManager.deviceList.values.joinToString(",", "[", "]") {
                """{"name":"${jsonEscape(it.productName ?: it.deviceName)}","deviceName":"${it.deviceName}"}"""
            }
        } catch (e: Exception) {
            "[]"
        }
    }

    private fun doUsbPrint(device: UsbDevice, text: String, cut: Boolean, requestId: String) {
        try {
            var usbInterface: UsbInterface? = null
            var outEndpoint: UsbEndpoint? = null
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    if (ep.direction == UsbConstants.USB_DIR_OUT && ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        usbInterface = iface
                        outEndpoint = ep
                    }
                }
            }
            if (usbInterface == null || outEndpoint == null) {
                throw IllegalStateException("La impresora USB no tiene una salida de datos compatible (bulk OUT).")
            }
            val connection = usbManager.openDevice(device)
                ?: throw IllegalStateException("No se pudo abrir la conexión con la impresora USB.")
            try {
                connection.claimInterface(usbInterface, true)
                val bytes = EscPos.build(text, cut)
                connection.bulkTransfer(outEndpoint, bytes, bytes.size, 5000)
            } finally {
                connection.releaseInterface(usbInterface)
                connection.close()
            }
            postResult(requestId, true, "")
        } catch (e: Exception) {
            Log.e(TAG, "Error imprimiendo por USB", e)
            postResult(requestId, false, "No se pudo imprimir por USB: ${e.message}")
        }
    }

    // ---------------- Utilidades ----------------
    private fun jsonEscape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun postResult(requestId: String, ok: Boolean, error: String) {
        val wv = webView ?: return
        val safeError = jsonEscape(error).replace("\n", " ")
        wv.post {
            wv.evaluateJavascript(
                "window.__onAndroidPrintResult && window.__onAndroidPrintResult('$requestId', $ok, \"$safeError\");",
                null
            )
        }
    }
}
