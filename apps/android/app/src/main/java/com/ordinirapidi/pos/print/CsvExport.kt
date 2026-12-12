package com.ordinirapidi.pos.print

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Arma un .csv real (no .xlsx como exportRowsToExcel() en la web — nativo solo usa CSV, ver
 * la nota en PurchaseImportCsv.kt sobre por qué) y lo deja listo para compartir con un
 * Intent.ACTION_SEND (type="text/csv"), igual en espíritu a buildReportPdf() para el PDF del
 * Corte Z: ambos escriben a context.cacheDir y devuelven un content:// Uri vía FileProvider.
 */

/** RFC4180: entre comillas si el valor trae coma, comilla o salto de línea; las comillas
 * internas se escapan duplicándolas. */
fun csvField(value: String): String =
    if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
        "\"" + value.replace("\"", "\"\"") + "\""
    } else value

fun buildCsvText(header: List<String>, rows: List<List<String>>): String {
    val sb = StringBuilder()
    sb.append(header.joinToString(",") { csvField(it) }).append("\r\n")
    rows.forEach { row -> sb.append(row.joinToString(",") { csvField(it) }).append("\r\n") }
    return sb.toString()
}

/** [fileLabel] sin extensión. Agrega un BOM UTF-8 al inicio: sin esto, Excel en Windows suele
 * abrir un .csv con tildes/ñ mal decodificado (como Latin-1) — con XLSX real (la web) esto no
 * hace falta porque el encoding no es ambiguo. */
fun buildCsvFile(context: Context, fileLabel: String, header: List<String>, rows: List<List<String>>): Uri {
    val text = buildCsvText(header, rows)
    val dir = File(context.cacheDir, "csv").apply { mkdirs() }
    val file = File(dir, "$fileLabel.csv")
    file.writeBytes((("﻿" + text).toByteArray(Charsets.UTF_8)))
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
