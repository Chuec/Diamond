package dev.galeria.core.model.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoFactsTest {
    private fun height(mode: AspectMode, video: Int, aspect: Float = 16 / 9f) = fittedHeight(mode, aspect, video, 800f, 800f)

    @Test fun `aspecto sin deformar`() {
        assertEquals(450f, height(AspectMode.FIT, 360), 0.5f)
        assertEquals(800f, height(AspectMode.FILL, 360), 0.5f)
        assertEquals(360f, height(AspectMode.ORIGINAL, 360), 0.5f)
        assertEquals("no cabe: se reduce", 450f, height(AspectMode.ORIGINAL, 2160), 0.5f)
        assertEquals("vertical", 800f, height(AspectMode.FIT, 1920, 9 / 16f), 0.5f)
        assertEquals("vertical", 800 * 16 / 9f, height(AspectMode.FILL, 1920, 9 / 16f), 0.5f)
    }

    @Test fun `sin medidas todavia ocupa la zona`() {
        assertEquals(800f, height(AspectMode.FIT, 0, 0f), 0f)
        assertEquals("sin alto conocido se ajusta", 450f, height(AspectMode.ORIGINAL, 0), 0.5f)
    }

    @Test fun `nombres de codec`() {
        for (id in listOf("video/avc", "h264")) assertEquals("H.264", codecName(id))
        for (id in listOf("video/hevc", "hevc")) assertEquals("H.265 (HEVC)", codecName(id))
        for (id in listOf("audio/mp4a-latm", "aac")) assertEquals("AAC", codecName(id))
        for (id in listOf("video/x-vnd.on2.vp9", "vp9")) assertEquals("VP9", codecName(id))
        assertEquals("MPEG-1", codecName("video/mpeg")); assertEquals("MP3", codecName("audio/mpeg"))
        assertEquals("H.263", codecName("video/3gpp")); assertEquals("AMR", codecName("audio/3gpp"))
        assertEquals("XYZ", codecName("video/xyz"))
        assertNull(codecName(null)); assertNull(codecName(" "))
    }

    @Test fun `formato del archivo`() {
        assertEquals("MP4", containerName("mp4", "mov,mp4,m4a,3gp,3g2,mj2")); assertEquals("MOV", containerName("MOV", "video/mp4"))
        assertEquals("MKV", containerName("mkv", "matroska,webm")); assertEquals("WEBM", containerName("webm", "video/webm"))
        assertEquals("la extensión miente", "AVI", containerName("mp4", "avi"))
        assertEquals("MKV", containerName("mp4", "video/x-matroska"))
        assertEquals("MP4", containerName("mp4", null)); assertNull(containerName("", null))
    }

    @Test fun `fotogramas por segundo`() {
        assertEquals("23.976 fps", formatFps(23.976f)); assertEquals("23.976 fps", formatFps(24000 / 1001f))
        assertEquals("30 fps", formatFps(30f)); assertEquals("29.97 fps", formatFps(29.97f))
        for (none in listOf(null, -1f, 0f, Float.NaN, Float.POSITIVE_INFINITY)) assertNull(formatFps(none))
    }
}
