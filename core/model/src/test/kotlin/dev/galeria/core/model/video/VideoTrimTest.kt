package dev.galeria.core.model.video

import org.junit.Assert.*
import org.junit.Test

class VideoTrimTest {
    private fun near(e: CropRect, a: CropRect) {
        assertEquals(e.left, a.left, 1e-4f); assertEquals(e.top, a.top, 1e-4f); assertEquals(e.right, a.right, 1e-4f); assertEquals(e.bottom, a.bottom, 1e-4f)
    }

    @Test fun `el inicio y el final no se cruzan ni se salen`() {
        val r = TrimRange(0, 10_000)
        assertEquals(9_500, r.withStart(20_000).startMs); assertEquals(0, r.withStart(-5).startMs)
        assertEquals(4_500, r.withStart(4_000).withEnd(1_000, 10_000).endMs); assertEquals(10_000, r.withEnd(99_000, 10_000).endMs)
    }
    @Test fun `un video mas corto que el minimo no falla`() {
        val r = TrimRange(0, 300)
        assertEquals(r, r.withStart(200)); assertEquals(r, r.withEnd(100, 300)); assertTrue(r.isWhole(300))
    }
    @Test fun `cuadrado centrado en un video apaisado`() = near(CropRect(0.21875f, 0f, 0.78125f, 1f), CropRect.centered(1f, 16f / 9))
    @Test fun `apaisado centrado en un video vertical`() {
        val c = CropRect.centered(16f / 9, 9f / 16)
        assertEquals(1f, c.width, 1e-4f); assertEquals(16f / 9, c.width * 9 / (c.height * 16), 1e-3f)
    }
    @Test fun `mover no se sale de la imagen`() = near(CropRect(0.5f, 0f, 1f, 0.5f), CropRect(0.2f, 0.2f, 0.7f, 0.7f).moved(9f, -9f))
    @Test fun `esquina libre con limites`() {
        val c = CropRect(0.2f, 0.2f, 0.8f, 0.8f)
        near(CropRect(0f, 0.3f, 0.8f, 0.8f), c.resized(Corner.TOP_LEFT, -5f, 0.1f, null))
        near(CropRect(0.2f, 0.2f, 0.35f, 0.35f), c.resized(Corner.BOTTOM_RIGHT, -5f, -5f, null))
    }
    @Test fun `esquina con forma fija la conserva en los bordes`() {
        for (corner in Corner.entries) for (d in listOf(-5f, -0.1f, 0.1f, 5f)) {
            val c = CropRect(0.3f, 0.2f, 0.6f, 0.8f).resized(corner, d, d, 0.5f)
            assertEquals(0.5f, c.width / c.height, 1e-3f)
            assertTrue("$corner $d $c", c.left >= -1e-4 && c.top >= -1e-4 && c.right <= 1.0001 && c.bottom <= 1.0001 && c.width > 0.1)
        }
    }
    @Test fun `medidas pares`() {
        val c = CropRect(0.1f, 0.1f, 0.777f, 0.9f).onEvenPixels(1921, 1079)
        val w = c.width * 1921; val h = c.height * 1079
        assertEquals(0f, Math.round(w) % 2f, 0f); assertEquals(0f, Math.round(h) % 2f, 0f); assertTrue(c.right <= 1f && c.bottom <= 1f)
    }
}
