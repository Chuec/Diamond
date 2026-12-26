package dev.galeria.core.model.player

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

object SubtitleText {
    /** Muchos .srt en español vienen en Windows-1252; sin convertir, las tildes salen rotas. */
    fun decode(bytes: ByteArray): String {
        fun at(i: Int) = bytes.getOrElse(i) { 0 }.toInt() and 0xFF
        if (at(0) == 0xFF && at(1) == 0xFE || at(0) == 0xFE && at(1) == 0xFF) return String(bytes, Charsets.UTF_16)
        val text = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
        return text.removePrefix("\uFEFF")
    }
}
