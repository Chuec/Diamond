package dev.galeria.core.model.player

import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleTextTest {
    private val s = "¿Mañana? Sí, acción"
    @Test fun utf8() = assertEquals(s, SubtitleText.decode(("\uFEFF$s").toByteArray()))
    @Test fun windows1252() = assertEquals(s, SubtitleText.decode(s.toByteArray(Charset.forName("windows-1252"))))
    @Test fun utf16() = assertEquals(s, SubtitleText.decode(s.toByteArray(Charsets.UTF_16)))
}
