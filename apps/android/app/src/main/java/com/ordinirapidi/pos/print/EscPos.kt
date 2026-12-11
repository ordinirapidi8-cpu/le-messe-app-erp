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
 *
 * CANCEL_KANJI (FS .): muchísimos clones ESC/POS "multi-idioma" (los mismos que venden como
 * tickeras genéricas) traen de fábrica, además de la tabla de un solo byte de arriba, un modo
 * de caracteres chinos (Kanji/GBK) que viene ACTIVADO por defecto y que ESC t 16 por sí solo
 * no apaga. En ese modo la impresora agrupa de a DOS bytes cualquier byte ≥ 0x80 (todas las
 * tildes/ñ en windows-1252 son ≥ 0x80) junto con el byte siguiente, y los imprime como UN
 * carácter chino — por eso salían símbolos chinos sueltos que además "se comían" la letra de
 * al lado (ej.: "Ración" → "Raci[chino]", con la "ó" y la "n" fundidas en un solo símbolo; o
 * "p. m." → "p.[chino]" cuando el separador de la hora en es-VE es un espacio NBSP, que
 * también es ≥ 0x80 y se combinaba con la "m" siguiente). FS . (Cancel Kanji Character Mode,
 * comando estándar ESC/POS para esta familia de impresoras) apaga ese modo para que cada byte
 * se imprima solo, con la tabla de SELECT_CODEPAGE — sin esto, ESC t 16 queda sin efecto en
 * estas impresoras aunque el comando en sí no falle.
 */
object EscPos {
    private val INIT = byteArrayOf(0x1B, 0x40) // ESC @ — reinicia la impresora
    private val CANCEL_KANJI = byteArrayOf(0x1C, 0x2E) // FS . — apaga el modo de chino/Kanji
    private val SELECT_CODEPAGE = byteArrayOf(0x1B, 0x74, 16) // ESC t 16 — tabla WPC1252
    private val ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00) // ESC a 0
    // GS V 66 0 — corta con feed 0 (variante "parcial con feed" más compatible que GS V 0).
    private val CUT = byteArrayOf(0x1D, 0x56, 0x42, 0x00)

    private val charset: Charset = try {
        Charset.forName("windows-1252")
    } catch (e: Exception) {
        Charsets.ISO_8859_1
    }

    /** Arma los bytes completos a mandar a la impresora: init + texto + (corte si corresponde).
     * El espacio "NBSP" (U+00A0) se normaliza a un espacio normal antes de codificar: algunos
     * formatos de hora de Android en español (ej. "04:26 p. m.") lo usan como separador, y aun
     * con CANCEL_KANJI de arriba no hay garantía de que TODO modelo de impresora lo dibuje como
     * espacio en blanco — un espacio normal sí es seguro en cualquier tabla de un solo byte. */
    fun build(text: String, cut: Boolean): ByteArray {
        val body = (text.replace(' ', ' ').trimEnd('\n') + "\n\n\n").toByteArray(charset)
        var out = INIT + CANCEL_KANJI + ALIGN_LEFT + SELECT_CODEPAGE + body
        if (cut) out += CUT
        return out
    }
}
