package dev.galeria.core.model.image

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class ArraySource(override val width: Int, override val height: Int, val px: IntArray) : PixelRowSource {
    override fun readRows(y: Int, count: Int, dest: IntArray) { px.copyInto(dest, 0, y * width, (y + count) * width) }
}

class ArraySink(size: PixelSize) : PixelRowSink {
    val px = IntArray(size.width * size.height); private var at = 0
    override fun writeRow(argb: IntArray) { argb.copyInto(px, at); at += argb.size }
}

class ResamplerTest {
    private fun run(src: ArraySource, out: PixelSize, k: ResampleKernel, crop: PixelRect = PixelRect(0, 0, src.width, src.height)): IntArray =
        ArraySink(out).also { StreamingResampler.resample(src, crop, out, k, it) }.px

    @Test fun `color uniforme se conserva`() {
        val c = 0xFF336699.toInt()
        for (k in ResampleKernel.entries) for (o in listOf(PixelSize(7, 5), PixelSize(90, 61)))
            assertTrue(run(ArraySource(30, 20, IntArray(600) { c }), o, k).all { it == c })
    }

    @Test fun `escala uno a uno es identidad`() {
        val r = Random(1); val px = IntArray(1000 * 3) { r.nextInt() or (0xFF shl 24) }
        for (k in ResampleKernel.entries) assertArrayEquals(px, run(ArraySource(3, 1000, px), PixelSize(3, 1000), k))
    }

    @Test fun `recorte toma solo su zona`() {
        val red = 0xFFFF0000.toInt(); val blue = 0xFF0000FF.toInt()
        val px = IntArray(100) { if (it % 10 < 5) red else blue }
        assertTrue(run(ArraySource(10, 10, px), PixelSize(20, 20), ResampleKernel.LANCZOS3, PixelRect(5, 0, 5, 10)).all { it == blue })
    }

    @Test fun `borde transparente no oscurece el color`() {
        val px = IntArray(16) { if (it % 4 < 2) 0xFFFFFFFF.toInt() else 0 }
        run(ArraySource(4, 4, px), PixelSize(16, 16), ResampleKernel.BILINEAR)
            .filter { (it ushr 24) > 8 }.forEach { assertTrue((it and 0xFF) >= 250) }
    }

    @Test fun `png se lee igual con y sin alfa`() {
        val r = Random(2)
        for (alpha in listOf(true, false)) {
            val w = 37; val h = 300
            val px = IntArray(w * h) { if (alpha) r.nextInt() else r.nextInt() or (0xFF shl 24) }
            val bytes = ByteArrayOutputStream()
            PngStreamEncoder(bytes, w, h, alpha).use { e -> for (y in 0 until h) e.writeRow(px.copyOfRange(y * w, (y + 1) * w)) }
            val img = ImageIO.read(ByteArrayInputStream(bytes.toByteArray()))
            assertArrayEquals(px, img.getRGB(0, 0, w, h, null, 0, w))
        }
    }

    @Test(expected = IllegalStateException::class) fun `png incompleto falla`() {
        PngStreamEncoder(ByteArrayOutputStream(), 2, 2, false).use { it.writeRow(IntArray(2)) }
    }
}

class OrientationTest {
    // Imagen cruda 3x2:  1 2 3 / 4 5 6. Resultado esperado para cada valor EXIF.
    private val raw = intArrayOf(1, 2, 3, 4, 5, 6)
    private val expected = mapOf(
        1 to listOf(1, 2, 3, 4, 5, 6), 2 to listOf(3, 2, 1, 6, 5, 4),
        3 to listOf(6, 5, 4, 3, 2, 1), 4 to listOf(4, 5, 6, 1, 2, 3),
        5 to listOf(1, 4, 2, 5, 3, 6), 6 to listOf(4, 1, 5, 2, 6, 3),
        7 to listOf(6, 3, 5, 2, 4, 1), 8 to listOf(3, 6, 2, 5, 1, 4),
    )

    @Test fun `las ocho orientaciones, leyendo fila a fila`() {
        val rawSize = PixelSize(3, 2)
        for ((exif, want) in expected) {
            val o = Orientation.fromExif(exif); val size = o.orientedSize(rawSize)
            val got = (0 until size.height).flatMap { y ->
                val r = o.toRaw(PixelRect(0, y, size.width, 1), rawSize)
                val block = IntArray(r.width * r.height) { i -> raw[(r.top + i / r.width) * 3 + r.left + i % r.width] }
                IntArray(size.width).also { o.orient(block, PixelSize(r.width, r.height), it) }.toList()
            }
            assertEquals("EXIF $exif", want, got)
        }
    }
}
