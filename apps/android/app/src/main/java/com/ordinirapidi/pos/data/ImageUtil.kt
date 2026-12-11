package com.ordinirapidi.pos.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Igual que compressImageToDataUrl() en la web (docs/index.html): achica la foto a un JPEG
 * chico en base64 para guardarla directo en el documento de Firestore (sin Storage, sin
 * Blaze, sin links externos) — mismo maxSize=480/quality=0.6 y mismo límite de 900000
 * caracteres.
 *
 * Corre bloqueante (decodifica/escala/comprime un bitmap): llamar siempre desde una
 * corrutina en Dispatchers.IO, nunca desde el hilo principal.
 */
object ImageUtil {
    private const val MAX_SIZE = 480
    private const val QUALITY = 60
    private const val MAX_DATA_URL_LEN = 900_000

    /** Devuelve el data URL ("data:image/jpeg;base64,...") o null si no se pudo leer/
     * comprimir la imagen. Lanza IllegalStateException con el mismo mensaje que la web si la
     * foto comprimida sigue siendo muy grande. */
    fun compressToDataUrl(context: Context, uri: Uri): String? {
        val original = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: return null

        val (targetW, targetH) = scaledSize(original.width, original.height)
        val scaled = if (targetW == original.width && targetH == original.height) {
            original
        } else {
            Bitmap.createScaledBitmap(original, targetW, targetH, true).also {
                if (it !== original) original.recycle()
            }
        }

        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
        if (scaled !== original) scaled.recycle()

        val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        val dataUrl = "data:image/jpeg;base64,$base64"
        if (dataUrl.length > MAX_DATA_URL_LEN) {
            throw IllegalStateException("La foto sigue siendo muy grande, prueba con otra.")
        }
        return dataUrl
    }

    private fun scaledSize(width: Int, height: Int): Pair<Int, Int> {
        if (width <= MAX_SIZE && height <= MAX_SIZE) return width to height
        return if (width > height) {
            MAX_SIZE to (height * (MAX_SIZE.toDouble() / width)).roundToInt()
        } else {
            (width * (MAX_SIZE.toDouble() / height)).roundToInt() to MAX_SIZE
        }
    }
}
