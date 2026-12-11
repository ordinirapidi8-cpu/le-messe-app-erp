package com.ordinirapidi.pos.print

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

private const val TAG = "UsbPrinterBridge"
private const val ACTION_USB_PERMISSION = "com.ordinirapidi.pos.USB_PERMISSION_NATIVE"

/**
 * Impresión USB para la app NATIVA (Compose): mismo mecanismo que printUsb()/doUsbPrint() en
 * PrinterBridge.kt (el puente viejo, pensado para window.AndroidPrinter dentro de un WebView),
 * pero expuesto como una función suspend que tryAutoPrintComanda/tryAutoPrintFactura (ver
 * ComandaPrinter.kt) pueden llamar directo — sin WebView ni JavascriptInterface de por medio.
 *
 * Pedir permiso USB es asíncrono: Android no lo resuelve en la misma llamada, manda un
 * broadcast con la respuesta del usuario (ACTION_USB_PERMISSION) — por eso hace falta un
 * BroadcastReceiver registrado de antemano (acá, contra el Application, una sola vez: ver
 * registerIfNeeded) y requestPermission() usa suspendCancellableCoroutine para "esperar" ese
 * broadcast sin bloquear ningún hilo.
 *
 * Nota: el diálogo de permiso solo aparece si todavía no se le dio acceso a esa impresora
 * antes; una vez que el usuario acepta una vez, Android recuerda el permiso mientras el
 * dispositivo siga conectado (no hay que repetirlo en cada comanda/factura).
 */
object UsbPrinterBridge {
    private var receiverRegistered = false
    private val pendingRequests = ConcurrentHashMap<String, (Boolean) -> Unit>()
    private val nextRequestId = AtomicInteger(0)

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != ACTION_USB_PERMISSION) return
            val requestId = intent.getStringExtra("requestId") ?: return
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            pendingRequests.remove(requestId)?.invoke(granted)
        }
    }

    private fun registerIfNeeded(context: Context) {
        if (receiverRegistered) return
        val filter = IntentFilter(ACTION_USB_PERMISSION)
        val appContext = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(usbPermissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appContext.registerReceiver(usbPermissionReceiver, filter)
        }
        receiverRegistered = true
    }

    private suspend fun requestPermission(context: Context, usbManager: UsbManager, device: UsbDevice): Boolean {
        registerIfNeeded(context)
        return suspendCancellableCoroutine { cont ->
            val requestId = "usb_${nextRequestId.getAndIncrement()}"
            pendingRequests[requestId] = { granted -> if (cont.isActive) cont.resume(granted) }
            val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName).putExtra("requestId", requestId)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pi = PendingIntent.getBroadcast(context, requestId.hashCode(), intent, flags)
            usbManager.requestPermission(device, pi)
            cont.invokeOnCancellation { pendingRequests.remove(requestId) }
        }
    }

    /**
     * Igual que doUsbPrint() en PrinterBridge.kt: toma el primer dispositivo USB conectado
     * (una tickera térmica USB no comparte el puerto con nada más, así que no hace falta
     * elegir entre varios), pide permiso si todavía no lo tiene, y manda el texto ya armado
     * en bytes ESC/POS (EscPos.build, con corte) por su endpoint bulk OUT.
     */
    suspend fun printUsbRaw(context: Context, text: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val usbManager = context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager
                ?: return@withContext false
            val device = usbManager.deviceList.values.firstOrNull() ?: return@withContext false
            if (!usbManager.hasPermission(device)) {
                val granted = requestPermission(context, usbManager, device)
                if (!granted) return@withContext false
            }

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
                Log.e(TAG, "La impresora USB no tiene una salida de datos compatible (bulk OUT).")
                return@withContext false
            }
            val connection = usbManager.openDevice(device) ?: run {
                Log.e(TAG, "No se pudo abrir la conexión con la impresora USB.")
                return@withContext false
            }
            try {
                connection.claimInterface(usbInterface, true)
                val bytes = EscPos.build(text, true)
                connection.bulkTransfer(outEndpoint, bytes, bytes.size, 5000)
            } finally {
                connection.releaseInterface(usbInterface)
                connection.close()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error imprimiendo por USB", e)
            false
        }
    }
}
