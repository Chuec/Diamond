package dev.galeria.core.model.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaVolumeTest {
    private val v = MediaVolume(system = 9, top = 15, last = 9)

    @Test fun `silenciar calla sin tocar el volumen del sistema`() {
        val off = v.toggled()
        assertTrue(off.muted); assertEquals(9, off.system); assertEquals(0f, off.shown); assertTrue(off.isSilent)
        assertEquals(v, off.toggled())
    }

    @Test fun `subir el volumen por fuera quita el silencio y bajarlo no`() {
        val off = v.toggled()
        assertTrue(off.observed(8).muted); assertTrue(off.observed(9).muted)
        val on = off.observed(8).observed(10)
        assertFalse(on.muted); assertEquals(10, on.system); assertEquals(10, on.last)
    }

    @Test fun `arrastrar hasta cero recuerda donde se empezo`() {
        val zero = v.dragged(0.4f).dragged(0.1f).dragged(0f).settled()
        assertEquals(0, zero.system); assertTrue(zero.isSilent); assertFalse(zero.muted)
        assertEquals("vuelve al nivel previo, no al último que se rozó", 9, zero.toggled().system)
    }

    @Test fun `arrastrar hacia arriba quita el silencio`() {
        val up = v.toggled().dragged(0.2f).settled()
        assertFalse(up.muted); assertEquals(3, up.system); assertEquals(3, up.last)
        assertTrue("quedarse en cero no", v.toggled().dragged(0f).muted)
    }

    @Test fun `sin un nivel conocido no vuelve de golpe al maximo`() {
        assertEquals(5, MediaVolume(system = 0, top = 15).toggled().system)
        assertEquals(1, MediaVolume(system = 0, top = 2).toggled().system)
    }

    @Test fun `no se sale de los limites`() {
        assertEquals(15, v.dragged(3f).system); assertEquals(0, v.dragged(-1f).system)
        assertEquals(0f, MediaVolume(0, 0).shown)
    }
}
