package dev.galeria.desktop

import dev.galeria.core.model.image.ExportFormat
import dev.galeria.core.model.image.FitMode
import dev.galeria.core.model.image.PixelRect
import dev.galeria.core.model.image.PixelSize
import dev.galeria.core.model.image.ResampleKernel
import dev.galeria.core.model.image.ResizePlan
import dev.galeria.core.model.image.ResizePlanner
import dev.galeria.core.model.image.ScaleTarget
import dev.galeria.core.model.settings.ExportSettings
import dev.galeria.core.model.video.CropRect
import dev.galeria.core.model.video.TrimRange
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.jetbrains.skia.impl.use
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.ClassRule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EngineTest {
    companion object {
        @ClassRule @JvmField val temp = TemporaryFolder()
        lateinit var video: File
        lateinit var photo: File

        @BeforeClass @JvmStatic fun samples() = runBlocking {
            video = File(temp.root, "vídeo ñ.mp4"); photo = File(temp.root, "foto.png")
            Ffmpeg.run(listOf("-f", "lavfi", "-i", "testsrc=size=640x360:rate=30:duration=6", "-f", "lavfi", "-i", "sine=440:duration=6", "-g", "60", "-pix_fmt", "yuv420p", video.path))
            // Mitad izquierda roja, mitad derecha azul.
            Ffmpeg.run(listOf("-f", "lavfi", "-i", "color=red:size=100x80,format=rgb24", "-f", "lavfi", "-i", "color=blue:size=100x80,format=rgb24", "-filter_complex", "hstack", "-frames:v", "1", photo.path))
        }
    }

    private fun near(expected: Int, bitmap: Bitmap, x: Int, y: Int) {
        val c = bitmap.getColor(x, y)
        for (s in listOf(16, 8, 0)) assertEquals("en $x,$y era ${c.toUInt().toString(16)}", ((expected shr s) and 255).toFloat(), ((c shr s) and 255).toFloat(), 12f)
    }

    @Test fun `la biblioteca encuentra fotos y videos sin repetir`() {
        val dir = temp.newFolder("biblio"); val sub = File(dir, "sub").apply { mkdirs() }
        photo.copyTo(File(dir, "a.png")); video.copyTo(File(sub, "b.mp4")); File(dir, "nota.txt").writeText("x"); File(dir, "codigo.ts").writeText("const a = 1")
        assertEquals(setOf("a.png", "b.mp4"), Library.scan(listOf(dir.path, sub.path)).map { it.name }.toSet())
        assertEquals(2, Library.scan(listOf(dir.path, sub.path)).size)
    }

    @Test fun `miniaturas de foto y video`() = runBlocking {
        val thumbs = Thumbnails(temp.newFolder("mini"))
        assertEquals(200, thumbs.load(Library.entry(photo)!!)!!.width)
        assertEquals(640, thumbs.load(Library.entry(video)!!)!!.width)
        val broken = File(temp.root, "rota.jpg").apply { writeText("esto no es una foto") }
        assertNull(thumbs.load(Library.entry(broken)!!))
    }

    @Test fun `escalar y cambiar de formato`() = runBlocking {
        val out = temp.newFolder("salida")
        val plan = ResizePlanner.plan(PixelSize(200, 80), ScaleTarget.Factor(2.0), FitMode.FIT)!!
        for (format in ExportFormat.entries) {
            val f = Images.export(photo, plan, format, ResampleKernel.LANCZOS3, out, "_x2", ExportSettings()) {}
            Images.decode(f).use { assertEquals(400, it.width); assertEquals(160, it.height); near(0xFF0000, it, 50, 80); near(0x0000FF, it, 350, 80) }
        }
        val again = Images.export(photo, plan, ExportFormat.PNG, ResampleKernel.BILINEAR, out, "_x2", ExportSettings()) {}
        assertEquals("foto_x2 (1).png", again.name)
        assertEquals(4, out.listFiles()!!.size) // sin restos temporales
    }

    @Test fun `recortar una foto deja solo esa zona`() = runBlocking {
        val plan = ResizePlan(PixelSize(200, 80), PixelRect(110, 10, 60, 40), PixelSize(60, 40))
        val f = Images.export(photo, plan, ExportFormat.PNG, ResampleKernel.BILINEAR, temp.newFolder("corte"), "_recorte", ExportSettings()) {}
        Images.decode(f).use { assertEquals(60, it.width); near(0x0000FF, it, 1, 1); near(0x0000FF, it, 58, 38) }
    }

    @Test fun `una foto girada se endereza`() = runBlocking {
        val jpg = File(temp.root, "girada.jpg")
        Ffmpeg.run(listOf("-i", photo.path, "-q:v", "2", jpg.path))
        // Cabecera EXIF mínima con orientación 6 (girar 90° a la derecha).
        val exif = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, 34) + "Exif".toByteArray() + byteArrayOf(0, 0) + "MM".toByteArray() +
            byteArrayOf(0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0)
        val raw = jpg.readBytes(); jpg.writeBytes(raw.copyOfRange(0, 2) + exif + raw.copyOfRange(2, raw.size))
        Images.decode(jpg).use { assertEquals(80, it.width); assertEquals(200, it.height); near(0xFF0000, it, 40, 30); near(0x0000FF, it, 40, 170) }
    }

    @Test fun `recorte de video exacto y encuadre`() = runBlocking {
        val exact = File(temp.root, "exacto.mp4")
        var last = 0f
        Ffmpeg.run(Ffmpeg.trimArgs(video, exact, TrimRange(1_500, 4_000), CropRect(0f, 0f, 0.5f, 1f), 640, 360, fast = false), 2_500) { last = it }
        assertTrue("avance $last", last > 0.9f)
        play(exact) { mpv, _ ->
            assertEquals(2.5, mpv.get("duration")!!.toDouble(), 0.1); assertEquals("320", mpv.get("video-out-params/w")); assertEquals("360", mpv.get("video-out-params/h"))
        }
        val fast = File(temp.root, "rapido.mp4")
        Ffmpeg.run(Ffmpeg.trimArgs(video, fast, TrimRange(2_000, 5_000), null, 640, 360, fast = true))
        play(fast) { mpv, _ -> assertEquals(3.0, mpv.get("duration")!!.toDouble(), 0.2) }
    }

    @Test fun `el reproductor entrega fotogramas y salta`() = play(video) { mpv, frame ->
        assertEquals(6.0, mpv.get("duration")!!.toDouble(), 0.1)
        assertEquals(640, frame.width); assertEquals(360, frame.height)
        val bitmap = Bitmap.makeFromImage(frame)
        assertTrue("la imagen no puede ser toda igual", (0 until 640 step 20).map { bitmap.getColor(it, 100) }.toSet().size > 4)
        assertEquals("un fotograma no puede ser transparente", 255, bitmap.getColor(5, 5) ushr 24)
        assertTrue(mpv.command("seek", "4", "absolute+exact"))
        until { (mpv.get("time-pos")?.toDoubleOrNull() ?: 0.0) >= 3.9 }
        assertTrue(mpv.get("track-list")!!.startsWith("["))
    }

    private fun play(file: File, check: (Mpv, Image) -> Unit) {
        val frame = AtomicReference<Image?>()
        Mpv { frame.set(it) }.use { mpv ->
            mpv.set("ao", "null"); mpv.set("pause", "yes"); mpv.resize(640, 360)
            assertTrue(mpv.command("loadfile", file.path))
            until { mpv.get("video-out-params/w") != null && frame.get() != null && mpv.get("duration") != null }
            Thread.sleep(300)
            check(mpv, frame.get()!!)
        }
    }

    private fun until(condition: () -> Boolean) {
        val limit = System.currentTimeMillis() + 10_000
        while (!condition()) { if (System.currentTimeMillis() > limit) fail("Tardó demasiado"); Thread.sleep(30) }
    }

    /** Si dos fotogramas compartieran memoria, el que se está pintando se mezclaría con el siguiente. */
    @Test fun `un fotograma entregado no cambia al llegar los siguientes`() {
        val video = File(temp.root, "movimiento.mp4")
        runBlocking { Ffmpeg.run(listOf("-f", "lavfi", "-i", "testsrc=size=640x360:rate=30:duration=4", "-pix_fmt", "yuv420p", video.path)) }
        val frames = java.util.concurrent.LinkedBlockingQueue<Pair<org.jetbrains.skia.Image, Int>>()
        fun hash(i: org.jetbrains.skia.Image) = org.jetbrains.skia.Bitmap().let { b -> b.allocPixels(i.imageInfo); i.readPixels(b); b.readPixels()!!.contentHashCode() }
        Mpv { frames.add(it to hash(it)) }.use { mpv ->
            mpv.set("ao", "null"); mpv.resize(640, 360); mpv.command("loadfile", video.path)
            val kept = List(20) { frames.poll(10, java.util.concurrent.TimeUnit.SECONDS)!! }
            assertTrue("el video debe moverse", kept.map { it.second }.distinct().size > 5)
            assertEquals("fotogramas alterados", 0, kept.count { (image, before) -> hash(image) != before })
        }
    }

    @Test fun `al cambiar la ventana el fotograma anterior no se estira`() {
        fitted(1600, 900, 1000f, 1000f).let { assertEquals(1600f / 900, it.width / it.height, 0.01f); assertEquals(it.top, 1000f - it.bottom, 0.5f) }
        fitted(1600, 900, 1600.4f, 900.3f).let { assertEquals(1600.4f, it.width, 0.01f); assertEquals(900.3f, it.height, 0.01f) }
    }
}
