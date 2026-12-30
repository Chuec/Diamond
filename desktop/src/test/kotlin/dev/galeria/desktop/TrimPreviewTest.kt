package dev.galeria.desktop

import androidx.compose.ui.test.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** El recortador comparte el motor con el reproductor: su vista previa no debe cambiar con él. */
@OptIn(ExperimentalTestApi::class)
class TrimPreviewTest : UiHarness() {
    override suspend fun samples(pics: File, vids: File) =
        Ffmpeg.run(listOf("-f", "lavfi", "-i", "testsrc=size=640x360:rate=30:duration=20", "-f", "lavfi", "-i", "sine=440:duration=20", "-pix_fmt", "yuv420p", File(vids, "a.mp4").path)).let { }

    private fun SkikoComposeUiTest.position() = onAllNodes(hasText(" / 00:20.0", substring = true)).fetchSemanticsNodes()
        .firstNotNullOfOrNull { n -> n.config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text.substringBefore(" /").let { t -> t.substringBefore(':').toInt() * 60 + t.substringAfter(':').toDouble() } } ?: -1.0

    @Test fun `mover el final ensena el tramo desde el inicio y lo repite`() = app { m ->
        wait("lista") { m.entries?.size == 1 }; m.go(Screen.Trim(m.entries!!.single()))
        wait("listo") { has(hasText("Quedan 00:20.0")) }
        repeat(3) { icon("Inicio +1 segundos") }; Thread.sleep(500); waitForIdle()
        assertTrue("mover el inicio no reproduce", has(hasContentDescription("Reproducir el tramo"))); assertEquals(3.0, position(), 0.1)
        repeat(13) { icon("Final −1 segundos") }; wait("tramo") { has(hasText("Quedan 00:04.0")) }
        wait("reproduce") { has(hasContentDescription("Pausar")) }
        repeat(2) { wait("desde el inicio") { position() in 2.9..4.0 }; wait("hasta el final") { position() in 6.0..7.1 } }
        icon("Pausar"); wait("en pausa") { has(hasContentDescription("Reproducir el tramo")) }
    }
}
