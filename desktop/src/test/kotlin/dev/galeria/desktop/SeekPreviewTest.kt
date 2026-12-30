package dev.galeria.desktop

import java.io.File
import javax.swing.SwingUtilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.ClassRule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SeekPreviewTest {
    companion object {
        @ClassRule @JvmField val temp = TemporaryFolder()
        lateinit var video: File

        /** Un color por cada dos segundos: rojo, verde y azul. */
        @BeforeClass @JvmStatic fun sample() = runBlocking {
            video = File(temp.root, "colores.mp4")
            Ffmpeg.run(listOf("red", "lime", "blue").flatMap { listOf("-f", "lavfi", "-i", "color=$it:size=640x360:rate=30:duration=2") } +
                listOf("-filter_complex", "[0][1][2]concat=n=3", "-g", "30", "-pix_fmt", "yuv420p", video.path))
        }
    }

    private fun <T> ui(block: () -> T): T { var r: Result<T>? = null; SwingUtilities.invokeAndWait { r = runCatching(block) }; return r!!.getOrThrow() }
    private fun until(what: String, ms: Long = 5_000, condition: () -> Boolean) {
        val limit = System.currentTimeMillis() + ms
        while (!ui(condition)) { if (System.currentTimeMillis() > limit) fail(what); Thread.sleep(20) }
    }
    private fun SeekPreview.color(): String? = frame?.let { i ->
        val c = Bitmap.makeFromImage(i).getColor(i.width / 2, i.height / 2)
        listOf("rojo" to (c shr 16 and 255), "verde" to (c shr 8 and 255), "azul" to (c and 255)).maxBy { it.second }.first
    }
    private fun preview(idleMs: Long = 10_000, block: (SeekPreview) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val p = ui { SeekPreview(scope, idleMs) }
        try { block(p) } finally { ui { p.close() }; scope.cancel() }
    }

    @Test fun `cada momento da su imagen`() = preview { p ->
        ui { p.show(video.path, 1_000, 16f / 9) }; until("rojo") { p.color() == "rojo" }
        ui { p.frame!! }.let { assertEquals(240, it.width); assertEquals(135, it.height) }
        ui { p.show(video.path, 5_000, 16f / 9) }; until("azul") { p.color() == "azul" }
        ui { p.show(video.path, 3_000, 9f / 16) }; until("vertical") { p.color() == "verde" && p.frame!!.height == 160 && p.frame!!.width == 90 }
    }

    @Test fun `de muchas peticiones seguidas queda la ultima`() = preview { p ->
        repeat(5) { round ->
            for (ms in 0..5_500L step 550) { ui { p.show(video.path, ms, 16f / 9) }; Thread.sleep(8) }
            val (ms, color) = listOf(1_000L to "rojo", 3_000L to "verde", 5_000L to "azul")[round % 3]
            ui { p.show(video.path, ms, 16f / 9) }; until("$round $color") { p.color() == color }
            Thread.sleep(300); assertEquals(color, ui { p.color() })
        }
    }

    @Test fun `al soltarlo Windows deja mover el archivo`() = preview { p ->
        repeat(4) { n ->
            val file = File(temp.root, "mover$n.mp4"); video.copyTo(file)
            ui { p.show(file.path, 1_000, 16f / 9) }; if (n > 0) until("abierto") { p.color() == "rojo" } // la primera, a medio abrir
            runBlocking { withContext(Dispatchers.Main) { p.unload() } }
            assertNull(ui { p.frame }); assertTrue("en uso", file.renameTo(File(temp.root, "movido$n.mp4")))
        }
    }

    @Test fun `se apaga sin uso y vuelve cuando hace falta`() = preview(idleMs = 400) { p ->
        ui { p.show(video.path, 1_000, 16f / 9) }; until("rojo") { p.color() == "rojo" }; assertTrue(p.running)
        until("apagado") { !p.running }
        ui { p.show(video.path, 5_000, 16f / 9) }; until("azul") { p.color() == "azul" }
    }

    @Test fun `cerrar a mitad y un archivo que no existe no molestan`() {
        repeat(6) { n -> preview { p -> ui { p.show(video.path, 1_000, 16f / 9) }; Thread.sleep(n * 25L) } }
        preview { p ->
            ui { p.show(File(temp.root, "nada.mp4").path, 1_000, 16f / 9) }; Thread.sleep(600); assertNull(ui { p.frame })
            ui { p.show(video.path, 1_000, 16f / 9) }; until("rojo") { p.color() == "rojo" }
        }
    }
}
