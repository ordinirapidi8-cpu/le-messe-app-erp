package com.ordinirapidi.pos.print

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * Genera un PDF de verdad (no "Imprimir a PDF" del diálogo de Windows como en la web — acá no
 * hay diálogo del sistema operativo) a partir de un texto plano como el de buildCorteZText(),
 * para "📄 Guardar / Compartir PDF" en Reportes. Es la pareja de tryAutoPrintReporte(): esa
 * manda el mismo texto directo a la tickera configurada (ESC/POS crudo), esta arma una página
 * A4 con el mismo contenido para guardar o compartir como archivo .pdf (a Drive, WhatsApp,
 * correo, etc.), sin pasar por ninguna tickera.
 *
 * Devuelve el content:// Uri (vía FileProvider, ver AndroidManifest.xml) del PDF ya escrito
 * en el caché de la app, listo para un Intent.ACTION_SEND con type="application/pdf".
 */
fun buildReportPdf(context: Context, fileLabel: String, title: String, text: String): Uri {
    val pageWidth = 595  // A4 a 72dpi
    val pageHeight = 842
    val margin = 40f
    val titlePaint = Paint().apply {
        typeface = Typeface.DEFAULT_BOLD
        textSize = 16f
        isAntiAlias = true
    }
    val bodyPaint = Paint().apply {
        typeface = Typeface.MONOSPACE
        textSize = 11f
        isAntiAlias = true
    }
    val lineHeight = bodyPaint.fontSpacing

    val document = PdfDocument()
    val lines = text.split("\n")
    var lineIdx = 0
    var pageNum = 0
    while (lineIdx < lines.size || pageNum == 0) {
        pageNum++
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas
        var y = margin + titlePaint.textSize
        if (pageNum == 1) {
            canvas.drawText(title, margin, y, titlePaint)
            y += lineHeight * 1.4f
        } else {
            y += lineHeight * 0.4f
        }
        val maxY = pageHeight - margin
        while (lineIdx < lines.size && y + lineHeight <= maxY) {
            canvas.drawText(lines[lineIdx], margin, y, bodyPaint)
            y += lineHeight
            lineIdx++
        }
        document.finishPage(page)
        if (lines.isEmpty()) break
    }

    val dir = File(context.cacheDir, "pdfs").apply { mkdirs() }
    val file = File(dir, "$fileLabel.pdf")
    FileOutputStream(file).use { document.writeTo(it) }
    document.close()

    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
