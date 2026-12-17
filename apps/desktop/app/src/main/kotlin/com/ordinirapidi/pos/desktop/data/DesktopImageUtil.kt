// Espejo de data/ImageUtil.kt de Android, con el mismo maxSize=480/quality=0.6/límite de
// 900000 caracteres -- pero leyendo un java.io.File (elegido con java.awt.FileDialog, el
// selector de archivos nativo de Windows) en vez de un content:// Uri de Android, y
// comprimiendo con javax.imageio en vez del Bitmap/BitmapFactory de Android.
package com.ordinirapidi.pos.desktop.data

import java.awt.FileDialog
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.roundToInt

object DesktopImageUtil {
    private const val MAX_SIZE = 480
    private const val QUALITY = 0.60f
    private const val MAX_DATA_URL_LEN = 900_000

    /** Abre el selector de archivos nativo de Windows, filtrado a imágenes. Devuelve null si
     * el usuario cancela. Esto abre una ventana modal (bloquea el hilo que la llama) -- llamar
     * siempre desde una corrutina en Dispatchers.IO, nunca desde el hilo de Compose. */
    fun pickImageFile(): File? {
        val dialog = FileDialog(null as java.awt.Frame?, "Elegí una foto", FileDialog.LOAD)
        dialog.setFilenameFilter { _, name ->
            val n = name.lowercase()
            n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".bmp") || n.endsWith(".gif")
        }
        dialog.isVisible = true
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(dir, name)
    }

    /** Devuelve el data URL ("data:image/jpeg;base64,...") o lanza IllegalStateException si la
     * foto no se pudo leer o si comprimida sigue siendo muy grande (mismo mensaje que Android). */
    fun compressToDataUrl(file: File): String {
        val original = ImageIO.read(file) ?: throw IllegalStateException("No se pudo leer la imagen.")
        val (targetW, targetH) = scaledSize(original.width, original.height)
        val scaled = if (targetW == original.width && targetH == original.height) {
            original
        } else {
            val img = BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB)
            val g = img.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(original, 0, 0, targetW, targetH, null)
            g.dispose()
            img
        }

        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        val ios = ImageIO.createImageOutputStream(out)
        writer.output = ios
        val params = writer.defaultWriteParam
        params.compressionMode = ImageWriteParam.MODE_EXPLICIT
        params.compressionQuality = QUALITY
        writer.write(null, IIOImage(scaled, null, null), params)
        writer.dispose()
        ios.close()

        val base64 = Base64.getEncoder().encodeToString(out.toByteArray())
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
