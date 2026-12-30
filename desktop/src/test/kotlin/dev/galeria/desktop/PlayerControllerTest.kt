package dev.galeria.desktop

import dev.galeria.core.model.player.AspectMode
import java.io.File
import javax.swing.SwingUtilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.ClassRule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** El estado que el motor da a la pantalla: carga, datos, errores, volumen y dónde empieza. */
class PlayerControllerTest {
    companion object {
        @ClassRule @JvmField val temp = TemporaryFolder()
        lateinit var video: File

        @BeforeClass @JvmStatic fun sample() = runBlocking {
            video = File(temp.root, "video ñ.mp4")
            Ffmpeg.run(listOf("-f", "lavfi", "-i", "testsrc=size=640x360:rate=30:duration=6", "-f", "lavfi", "-i", "sine=440:duration=6", "-g", "30", "-pix_fmt", "yuv420p", video.path))
        }
    }

    private fun <T> ui(block: () -> T): T { var r: Result<T>? = null; SwingUtilities.invokeAndWait { r = runCatching(block) }; return r!!.getOrThrow() }
    private fun PlayerController.until(what: String, ms: Long = 10_000, condition: PlayerController.() -> Boolean) {
        val limit = System.currentTimeMillis() + ms
        while (!ui { condition() }) { if (System.currentTimeMillis() > limit) fail("$what: ${ui { state }}"); Thread.sleep(20) }
    }
    private fun player(volume: Int = 100, last: Int = 100, block: (PlayerController) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val p = ui { PlayerController(scope, volume, silent = true, lastVolume = last).apply { resize(320, 180) } }
        try { block(p) } finally { ui { p.close() }; scope.cancel() }
    }

    @Test fun `da los datos tecnicos del archivo`() = player { p ->
        ui { p.open(video.path); assertFalse("sin posición real todavía", p.state.ready); assertTrue(p.state.loading) }
        p.until("datos") { state.ready && !state.loading && state.facts?.fps != null && state.facts?.audioCodec != null }
        ui { p.state.facts!! }.let {
            assertEquals(640, it.width); assertEquals(360, it.height); assertEquals("MP4", it.container)
            assertEquals("H.264", it.videoCodec); assertEquals("AAC", it.audioCodec); assertEquals(30f, it.fps!!, 0.01f)
        }
        assertNull(ui { p.state.problem })
    }

    @Test fun `explica por que no se puede reproducir y permite reintentar`() = player { p ->
        val text = File(temp.root, "texto.mp4").apply { writeText("esto no es un video ".repeat(200)) }
        ui { p.open(text.path) }
        p.until("formato", 2_000) { state.problem?.contains("formato") == true }
        assertNotNull(ui { p.state.error }); assertFalse(ui { p.state.loading || p.state.ready || p.state.playing })

        val gone = File(temp.root, "movido.mp4")
        ui { p.open(gone.path) }
        p.until("ausente", 2_000) { state.problem?.contains("ya no está en su sitio") == true }
        video.copyTo(gone)
        ui { p.retry() }
        p.until("reproduce") { state.ready && state.playing && state.problem == null }
    }

    @Test fun `reintentar sigue en la ultima posicion real`() = player { p ->
        val file = File(temp.root, "va y viene.mp4"); val absent: PlayerController.() -> Boolean = { state.problem?.contains("ya no está en su sitio") == true }
        ui { p.open(file.path, startMs = 3_000) }; p.until("ausente", condition = absent)
        ui { p.retry() }; p.until("sigue ausente", condition = absent)
        video.copyTo(file)
        ui { p.retry() }; p.until("donde se pidió") { if (state.ready) assertTrue("${state.positionMs}", state.positionMs in 2_900..4_000); state.ready }
        // Si ya se estaba viendo, cuenta el sitio al que se había llegado y no el de apertura.
        ui { p.pause(); p.seekTo(1_500) }; Thread.sleep(500)
        // El motor falla a mitad: con un archivo local no se puede provocar desde fuera, así que se le pide abrir otro que no existe.
        val engine = PlayerController::class.java.getDeclaredField("mpv").apply { isAccessible = true }.get(p) as Mpv
        engine.command("loadfile", File(temp.root, "no existe.mp4").path); p.until("falla") { state.problem != null && !state.ready }
        ui { p.retry() }; p.until("donde iba") { if (state.ready) assertTrue("${state.positionMs}", state.positionMs in 1_400..2_500); state.ready }
        // Y otro video no hereda nada.
        ui { p.open(video.path) }; p.until("otro") { if (state.ready) assertTrue("${state.positionMs}", state.positionMs < 1_000); state.ready }
    }

    @Test fun `un error anterior no se atribuye al video siguiente`() = player { p ->
        val bad = File(temp.root, "malo.mp4").apply { writeText("nada") }
        repeat(6) { n ->
            ui { p.open(bad.path) }; Thread.sleep(n * 15L); ui { p.open(video.path) }
            p.until("abre") { assertNull(state.problem); state.ready }
        }
    }

    /** Si se diera la posición del anterior, se guardaría como marca del nuevo. */
    @Test fun `al cambiar de video no se da la posicion del anterior`() = player { p ->
        val short = File(temp.root, "corto.mp4")
        runBlocking { Ffmpeg.run(listOf("-f", "lavfi", "-i", "testsrc=size=320x180:rate=30:duration=2", "-pix_fmt", "yuv420p", short.path)) }
        repeat(5) {
            ui { p.open(video.path, startMs = 4_000) }; p.until("primero") { state.ready && state.positionMs >= 3_900 }
            ui { p.open(short.path, paused = true) }
            p.until("segundo") { if (state.ready) assertTrue("${state.positionMs} de ${state.durationMs}", state.positionMs < 1_000 && state.durationMs in 1..2_500); state.ready }
        }
    }

    @Test fun `retomado a mitad y en repeticion vuelve al principio`() = player { p ->
        ui { p.setRepeatOne(true); p.open(video.path, startMs = 4_500) }
        p.until("empieza donde se pidió") { if (state.ready) assertTrue("${state.positionMs}", state.positionMs >= 4_300); state.ready }
        p.until("vuelta") { state.positionMs in 1..1_500 }
    }

    /** Al llegar a B, el motor cree que el archivo se acabó. */
    @Test fun `marcar el final del bucle en pausa se distingue del final del video`() = repeat(8) { round ->
        player { p ->
            var ended = 0
            ui { p.onEnded = { if (!p.atLoopEnd) ended++ }; p.open(video.path, paused = true) }; p.until("listo") { state.ready }
            ui { p.seekTo(1_000); p.cycleLoop(); p.seekTo(2_000) }; Thread.sleep(round * 15L) // con el salto aún en curso
            ui { p.cycleLoop(); assertTrue(p.loop.isActive) }
            Thread.sleep(700); assertEquals(0, ended); assertTrue(ui { !p.state.ended || p.atLoopEnd })
            ui { p.play() }
            repeat(2) { p.until("vuelve a A") { state.positionMs in 1_000..1_500 }; p.until("avanza") { state.positionMs in 1_600..2_050 } }
            assertEquals(0, ended); assertTrue(ui { p.state.playing })
        }
    }

    /**
     * Al llegar al final, el motor se pone solo en pausa, una décima después de avisar. Si lo hace entre que se quita la pausa y se carga
     * el archivo, el siguiente nacería parado. Aquí se retiene la carga hasta que ocurre, en vez de esperar a que coincida.
     */
    private fun PlayerController.openWhileEnginePauses(next: File, then: PlayerController.() -> Unit = {}) {
        fun field(owner: Any, name: String) = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)
        fun soon(what: String, condition: () -> Boolean) { val limit = System.currentTimeMillis() + 5_000; while (!condition()) { if (System.currentTimeMillis() > limit) fail(what); Thread.sleep(1) } }
        val engine = field(this, "mpv") as Mpv; val window = ui { Thread.currentThread() }
        ui { open(video.path, startMs = 5_500) }; until("termina") { state.ended }
        synchronized(field(engine, "events")) { // la carga lo necesita para empezar
            SwingUtilities.invokeLater { open(next.path); then() }
            soon("la carga no llegó a esperar") { window.state == Thread.State.BLOCKED && window.stackTrace.any { it.className == Mpv::class.java.name && it.methodName == "load" } }
            soon("el motor no se pausó") { engine.get("pause") == "yes" }
        }
        until("abre el siguiente") { state.ready && !state.loading && state.durationMs > 0 }
    }

    @Test fun `el siguiente se reproduce aunque el motor se pause al terminar`() = player { p ->
        val next = video.copyTo(File(temp.root, "siguiente.mp4"))
        repeat(5) { p.openWhileEnginePauses(next); p.until("avanza solo", 3_000) { state.playing && state.positionMs in 300..3_000 } }
    }

    @Test fun `abrir el siguiente no quita una pausa pedida`() = player { p ->
        val next = video.copyTo(File(temp.root, "otro siguiente.mp4"))
        fun stays(what: String) { val at = ui { p.state.positionMs }; Thread.sleep(800); ui { assertFalse(what, p.state.playing); assertEquals(what, at, p.state.positionMs) } }
        // En el mismo instante en que se abre, antes de que cargue.
        p.openWhileEnginePauses(next) { pause() }; stays("al abrirse")
        // Ya en marcha.
        p.openWhileEnginePauses(next); p.until("en marcha") { state.playing && state.positionMs > 300 }
        ui { p.pause() }; p.until("en pausa") { !state.playing }; Thread.sleep(150); stays("en marcha")
        // Y lo que se pide abrir en pausa, como en el recortador, sigue en pausa.
        ui { p.open(video.path, startMs = 5_500) }; p.until("termina") { state.ended }
        ui { p.open(next.path, paused = true) }; p.until("listo") { state.ready && !state.loading && state.positionMs < 1_000 }; stays("pedido en pausa")
    }

    /** Una lectura en curso no debe devolver el sitio viejo y desviar el salto siguiente. */
    @Test fun `los saltos seguidos se suman`() = player { p ->
        ui { p.open(video.path, paused = true) }; p.until("listo") { state.ready }
        repeat(12) { round ->
            ui { p.seekTo(0) }
            repeat(5) { Thread.sleep(10L + round * 7); ui { p.seekBy(1_000) } }
            assertEquals("ronda $round", 5_000, ui { p.state.positionMs })
        }
        p.until("llega") { !state.loading && state.positionMs in 4_900..5_100 }
    }

    @Test fun `silenciar y volver recupera el volumen`() = player(35, 80) { p ->
        ui {
            p.toggleMute(); assertEquals(0, p.volume); p.toggleMute(); assertEquals(35, p.volume)
            for (v in 30 downTo 0 step 3) p.dragVolume(v)
            p.settleVolume(); assertEquals(0, p.volume); p.toggleMute(); assertEquals("el nivel de antes de arrastrar", 35, p.volume)
        }
    }

    @Test fun `se abre en silencio y recuerda el nivel de otra sesion`() = player(0, 45) { p -> ui { p.toggleMute(); assertEquals(45, p.volume) } }

    /** La imagen tiene el tamaño de la ventana: se mide qué parte ocupa el video y cuál queda negra. */
    @Test fun `aspecto ajustar, original y llenar`() = player { p ->
        val white = File(temp.root, "blanco.mp4")
        runBlocking { Ffmpeg.run(listOf("-f", "lavfi", "-i", "color=white:size=640x360:rate=30:duration=2", "-pix_fmt", "yuv420p", white.path)) }
        ui { p.resize(1280, 960); p.open(white.path, paused = true) }
        fun width(mode: AspectMode): Pair<Int, Int> {
            ui { p.setAspect(mode) }; Thread.sleep(500)
            return ui {
                org.jetbrains.skia.Bitmap.makeFromImage(p.frame!!).let { b ->
                    fun lit(x: Int, y: Int) = (b.getColor(x, y) and 0xFFFFFF).let { (it and 255) + (it shr 8 and 255) + (it shr 16) > 60 }
                    (0 until b.width).count { lit(it, 480) } to (0 until b.height).count { lit(640, it) }
                }
            }
        }
        p.until("listo") { state.ready && frame != null }
        width(AspectMode.FIT).let { (w, h) -> assertTrue("ajustar $w x $h", w == 1280 && h in 718..722) }
        width(AspectMode.ORIGINAL).let { (w, h) -> assertTrue("original $w x $h", w in 638..642 && h in 358..362) }
        width(AspectMode.FILL).let { (w, h) -> assertTrue("llenar $w x $h", w == 1280 && h == 960) }
    }
}
