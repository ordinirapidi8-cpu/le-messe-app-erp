package com.ordinirapidi.pos.data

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

/**
 * Igual que bcvApiRate/fetchBcvRate() en docs/index.html: la tasa BCV obtenida de la misma API
 * pública (ve.dolarapi.com), para cuando el restaurante NO cargó una tasa manual en Config →
 * Empresa (rateMode == "manual" en RestaurantConfig). Antes la app nativa solo soportaba el
 * modo manual (ver manualBcvRate() más abajo): sin tasa manual cargada, nunca se mostraba
 * "≈ Bs" en ningún lado ni en ningún comprobante — a diferencia de la web, que por defecto
 * (companyRateMode = "auto") ya trae una tasa sola, sin que el admin tenga que configurar nada.
 * Esto cierra esa diferencia: ver effectiveBcvRate() más abajo, que es la función que hay que
 * usar en vez de manualBcvRate() a secas en cualquier pantalla/cobro nuevo.
 */
object BcvRateProvider {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _apiRate = MutableStateFlow<Double?>(null)
    val apiRate: StateFlow<Double?> = _apiRate
    private var started = false

    /** Llamado una sola vez desde RestaurantApp.onCreate(): refresca ya mismo y después cada
     * 6 horas, igual que bcvRateTimer en la web (setInterval(fetchBcvRate, 6*60*60*1000)). */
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
                    // Igual que Number(data.promedio || data.venta || data.compra) en la web.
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
            // la web — un fallo acá nunca debe interrumpir la app ni el cobro.
        }
    }
}

/** Igual que applyEffectiveRate() en la web: si el admin cargó una tasa manual válida
 * (rateMode=="manual"), se usa esa; si no, se usa la última tasa obtenida de la API pública
 * (BcvRateProvider.apiRate) — null solo si tampoco hay conexión o la API no ha respondido
 * todavía (recién instalada la app, sin internet, etc.), igual que en la web. */
fun effectiveBcvRate(config: RestaurantConfig?, apiRate: Double?): Double? =
    manualBcvRate(config) ?: apiRate
