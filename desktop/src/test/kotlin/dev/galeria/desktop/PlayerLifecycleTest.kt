package dev.galeria.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runSkikoComposeUiTest
import dev.galeria.core.model.player.AbLoop
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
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

/** Vida de los fotogramas y de libmpv. Ver docs/superpowers/specs/2026-12-29-cierre-skiko-investigacion.md */
@OptIn(ExperimentalTestApi::class)
class PlayerLifecycleTest {
    companion object {
        @ClassRule @JvmField val temp = TemporaryFolder()
        lateinit var video: File

        @BeforeClass @JvmStatic fun sample() = runBlocking {
            video = File(temp.root, "video.mp4")
            Ffmpeg.run(listOf("-f", "lavfi", "-i", "testsrc=size=640x360:rate=30:duration=20", "-pix_fmt", "yuv420p", video.path))
        }
    }

    /** El despachador de estas pruebas ejecuta en el hilo que llama: sin protección, el de libmpv cerraría lo que se está dibujando. */
    @Test fun `un fotograma no se libera mientras Compose lo dibuja`() = runSkikoComposeUiTest(Size(640f, 360f)) {
        val drawn = AtomicInteger(); val released = AtomicInteger(); val seen = mutableSetOf<Int>()
        setContent {
            val scope = rememberCoroutineScope()
            val player = remember { PlayerController(scope, 0, silent = true) }
            DisposableEffect(player) { player.resize(640, 360); player.open(video.path); onDispose { player.close() } }
            Canvas(Modifier.fillMaxSize()) {
                val image = player.frame ?: return@Canvas
                // Más que lo que dura un fotograma: el siguiente siempre llega durante este dibujo.
                repeat(10) { Thread.sleep(5); if (image.isClosed) { released.incrementAndGet(); return@repeat } }
                seen += System.identityHashCode(image); drawn.incrementAndGet()
            }
        }
        waitUntil("40 dibujos", 20_000) { drawn.get() >= 40 }
        assertTrue("el video debe avanzar: ${seen.size}", seen.size > 10)
        assertEquals("fotogramas liberados durante el dibujo", 0, released.get())
    }

    @Test fun `tras cerrar, ninguna orden llega a libmpv`() {
        val mpv = Mpv { it.close() }
        mpv.set("ao", "null"); mpv.command("loadfile", video.path)
        assertNotNull(mpv.get("volume"))
        mpv.close()
        assertNull(mpv.get("volume"))
        assertFalse(mpv.set("volume", "50"))
        assertFalse(mpv.command("stop"))
        mpv.close() // cerrar dos veces no destruye dos veces
    }

    @Test fun `cerrar mientras otros hilos consultan es seguro`() = repeat(8) {
        val mpv = Mpv { it.close() }
        mpv.set("ao", "null"); mpv.resize(320, 180); mpv.command("loadfile", video.path)
        val closed = java.util.concurrent.atomic.AtomicBoolean(); val late = AtomicInteger(); val answered = AtomicInteger()
        val readers = List(3) {
            thread {
                while (true) {
                    val after = closed.get()
                    if (mpv.get("track-list") != null) { answered.incrementAndGet(); if (after) late.incrementAndGet() }
                    if (after) break
                }
            }
        }
        Thread.sleep(150)
        val start = System.nanoTime(); mpv.close(); val ms = (System.nanoTime() - start) / 1_000_000
        closed.set(true); readers.forEach { it.join(5_000); assertFalse("lectura bloqueada", it.isAlive) }
        assertTrue(answered.get() > 0); assertEquals("respuestas tras cerrar", 0, late.get())
        assertTrue("cerrar tardó $ms ms", ms < 2_000)
    }

    /** Como el recortador: en pausa, con un tramo marcado y saltando, y se cierra con la lectura periódica en marcha. */
    @Test fun `el uso del recortador se puede cerrar en cualquier momento`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        try {
            repeat(12) { n ->
                lateinit var player: PlayerController
                ui { player = PlayerController(scope, 0, silent = true); player.resize(320, 180); player.open(video.path, paused = true) }
                val limit = System.currentTimeMillis() + 10_000
                var ready = false
                while (!ready) { assertTrue("no se abrió", System.currentTimeMillis() < limit); Thread.sleep(20); ui { ready = player.state.durationMs > 0 && player.frame != null } }
                ui { player.repeatBetween(AbLoop().withA(2_000).withB(5_000)); player.seekTo(2_000, exact = false); player.play() }
                Thread.sleep(n * 13L)
                ui { player.close(); assertNull(player.frame); player.pause(); player.seekTo(3_000) }
            }
        } finally { scope.cancel() }
    }
}
