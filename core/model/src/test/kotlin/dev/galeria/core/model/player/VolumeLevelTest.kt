package dev.galeria.core.model.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeLevelTest {
    @Test fun `quitar el silencio devuelve el volumen anterior`() {
        assertEquals(0, VolumeLevel(35, 35).toggled().level)
        assertEquals(35, VolumeLevel(35, 35).toggled().toggled().level)
    }

    @Test fun `arrastrar hasta cero recuerda el nivel previo al arrastre`() =
        assertEquals(70, VolumeLevel(70, 70).changed(30).changed(3).changed(0).settled().toggled().level)

    @Test fun `al soltar se recuerda el nivel elegido`() = assertEquals(40, VolumeLevel(70, 70).changed(40).settled().toggled().toggled().level)

    @Test fun `silencio guardado sin nivel conocido vuelve al maximo`() = assertEquals(100, VolumeLevel(0, 0).toggled().level)

    @Test fun `no se sale de los limites`() {
        assertEquals(100, VolumeLevel().changed(140).level); assertEquals(0, VolumeLevel().changed(-5).level)
    }
}
