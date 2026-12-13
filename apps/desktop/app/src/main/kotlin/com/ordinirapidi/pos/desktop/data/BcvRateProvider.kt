// Espejo de apps/android/.../data/BcvRateProvider.kt: la tasa BCV de la misma API pública
// (ve.dolarapi.com), para cuando el restaurante no cargó una tasa manual en Config → Empresa.
// 100% portable tal cual a un JVM plano (ya usaba HttpURLConnection + org.json, ninguna API de
// Android) — se deja igual, solo cambiando el import de JSONObject al mismo paquete org.json.
package com.ordinirapidi.pos.desktop.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object BcvRateProvider {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _apiRate = MutableStateFlow<Double?>(null)
    val apiRate: StateFlow<Double?> = _apiRate
    private var started = false

    /** Llamar una sola vez al arrancar la app: refresca ya mismo y después cada 6 horas, igual
     * que en Android/web. */
    fun startAutoRefresh() {
        if (started) return
        started = true
        scope.launch {
            while (true) {
                refreshOnce()
                delay(6 * 60 * 60 * 1000L)
            }
        }
    }

    private suspend fun refreshOnce() {
        try {
            val rate = withContext(Dispatchers.IO) {
                val conn = URL("https://ve.dolarapi.com/v1/dolares/oficial").openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.requestMethod = "GET"
                try {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    var value = json.optDouble("promedio", Double.NaN)
                    if (!value.isFinite() || value <= 0) value = json.optDouble("venta", Double.NaN)
                    if (!value.isFinite() || value <= 0) value = json.optDouble("compra", Double.NaN)
                    value
                } finally {
                    conn.disconnect()
                }
            }
            if (rate.isFinite() && rate > 0) _apiRate.value = rate
        } catch (e: Exception) {
            // Sin conexión o la API no respondió: seguimos mostrando solo USD, igual que en
            // Android/web — un fallo acá nunca debe interrumpir la app.
        }
    }
}

/** Igual que effectiveBcvRate() en Android/web: tasa manual si está cargada, si no la última de
 * la API pública — null solo si tampoco hay conexión o todavía no respondió. */
fun effectiveBcvRate(config: RestaurantConfig?, apiRate: Double?): Double? =
    manualBcvRate(config) ?: apiRate

/** Igual que formatBs()/bsSubline() en Android/web. */
fun formatBs(n: Double): String {
    val fmt = java.text.NumberFormat.getNumberInstance(java.util.Locale("es", "VE"))
    fmt.minimumFractionDigits = 2
    fmt.maximumFractionDigits = 2
    return fmt.format(n)
}

fun bsSubline(usd: Double, rate: Double?): String? {
    if (rate == null || rate <= 0) return null
    return "≈ Bs " + formatBs(usd * rate)
}
