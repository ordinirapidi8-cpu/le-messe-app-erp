package com.ordinirapidi.pos.print

import java.nio.charset.Charset

/**
 * Construcción mínima de comandos ESC/POS en crudo, sin librerías externas.
 *
 * Por qué existe esto en vez de solo mandar el texto: cuando se imprime vía RawBT (el
 * bridge-app de Android), es RawBT quien decide qué bytes de inicialización/corte manda —
 * y ahí es donde se perdía el control del corte automático. Acá los armamos nosotros mismos,
 * así que el corte depende solo de esta función, no de la configuración de ninguna app externa.
 *
 * Codificación de acentos: Android no trae el codepage clásico de impresoras térmicas
 * (CP437/CP850) en su proveedor de Charset por defecto, así que usamos "windows-1252"
 * (que sí viene en Android y cubre á/é/í/ó/ú/ñ/¿/¡) y le pedimos a la impresora, con el
 * comando ESC t 16, que interprete el texto con esa misma tabla (WPC1252) — es la tabla de
 * caracteres n.º 16 en el firmware de la inmensa mayoría de clones ESC/POS (los mismos
 * chipsets que ya usan apps como RawBT). Si en algún modelo puntual los acentos salen mal,
 * el valor a cambiar es SELECT_CODEPAGE (ver tabla de "Select character code table" del
 * manual ESC/POS de esa impresora).
 */
object EscPos {
    private val INIT = byteArrayOf(0x1B, 0x40) // ESC @ — reinicia la impresora
    private val SELECT_CODEPAGE = byteArrayOf(0x1B, 0x74, 16) // ESC t 16 — tabla WPC1252
    private val ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00) // ESC a 0
    // GS V 66 0 — corta con feed 0 (variante "parcial con feed" más compatible que GS V 0).
    private val CUT = byteArrayOf(0x1D, 0x56, 0x42, 0x00)

    private val charset: Charset = try {
        Charset.forName("windows-1252")
    } catch (e: Exception) {
        Charsets.ISO_8859_1
    }

    /** Arma los bytes completos a mandar a la impresora: init + texto + (corte si corresponde). */
    fun build(text: String, cut: Boolean): ByteArray {
        val body = (text.trimEnd('\n') + "\n\n\n").toByteArray(charset)
        var out = INIT + ALIGN_LEFT + SELECT_CODEPAGE + body
        if (cut) out += CUT
        return out
    }
}
