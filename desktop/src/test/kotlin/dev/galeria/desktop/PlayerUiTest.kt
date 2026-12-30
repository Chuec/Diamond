package dev.galeria.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.player.VideoId
import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** El reproductor dentro de la app, con dos videos largos y uno dañado. */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class PlayerUiTest : UiHarness() {
    override suspend fun samples(pics: File, vids: File) {
        Ffmpeg.run(listOf("-f", "lavfi", "-i", "testsrc=size=640x360:rate=30:duration=90", "-f", "lavfi", "-i", "sine=440:duration=90", "-g", "30", "-preset", "ultrafast", "-pix_fmt", "yuv420p", File(vids, "a.mp4").path))
        File(vids, "a.mp4").copyTo(File(vids, "b.mp4"))
        File(vids, "c.mp4").writeText("esto no es un video ".repeat(100))
    }

    private var side = 0
    /** Va casi al final y espera a que se reproduzca [uri] desde el principio. No usa [wake], que en una prueba larga saca el ratón de la ventana. */
    private fun SkikoComposeUiTest.reaches(what: String, m: AppModel, uri: String) { seek(88.5f / 90); wait(what) { side = 1 - side; point(300f + side, 300f); (m.screen as Screen.Viewing).uri == uri && has("Pausar") && seconds() in 1..20 } }
    private fun MediaEntry.id() = VideoId(uri, sizeBytes, modifiedSeconds)
    private fun SkikoComposeUiTest.has(label: String) = has(hasContentDescription(label))
    private fun SkikoComposeUiTest.text(t: String) = has(hasText(t))
    private fun SkikoComposeUiTest.point(x: Float, y: Float) { onNodeWithTag("ventana").performMouseInput { moveTo(Offset(x, y)) }; waitForIdle() }
    private fun SkikoComposeUiTest.seek(fraction: Float) = onNodeWithContentDescription("Progreso").performSemanticsAction(SemanticsActions.SetProgress) { it(fraction) }
    /** Segundos que marca la barra, a la izquierda del progreso. */
    private fun SkikoComposeUiTest.seconds() = (0..90).firstOrNull { s -> text("%02d:%02d".format(s / 60, s % 60)) } ?: -1
    private fun SkikoComposeUiTest.start(m: AppModel, name: String): MediaEntry {
        wait("lista") { m.entries?.size == 3 }
        val all = m.entries!!.sortedBy { it.name }; val item = all.first { it.name == name }
        m.open(item, all); waitForIdle(); return item
    }
    private fun SkikoComposeUiTest.playing(m: AppModel, name: String = "a.mp4") = start(m, name).also { wait("reproduce") { wake(); has("Pausar") && text("01:30") && seconds() in 1..89 } }

    @Test fun `los controles se ocultan solo cuando no se usan`() = app { m ->
        playing(m)
        point(600f, 300f); mainClock.advanceTimeBy(4_000); assertFalse("en el centro se ocultan", has("Pausar"))
        point(610f, 310f); assertTrue("al mover el ratón vuelven", has("Pausar"))
        val bar = onNodeWithContentDescription("Pausar").fetchSemanticsNode().boundsInRoot.center
        point(bar.x + 60, bar.y); mainClock.advanceTimeBy(6_000); assertTrue("con el cursor sobre la barra se quedan", has("Pausar"))
        point(600f, 30f); mainClock.advanceTimeBy(6_000); assertTrue("sobre el título también", has("Pausar"))
        icon("Configuración"); wait("panel") { text("Velocidad") }
        point(300f, 300f); mainClock.advanceTimeBy(6_000); assertTrue("con el panel abierto también", has("Pausar"))
        keys { pressKey(Key.Escape) }; assertFalse("Esc cierra el panel", text("Velocidad"))
        point(305f, 300f); mainClock.advanceTimeBy(4_000); assertFalse("y vuelven a ocultarse", has("Pausar"))
        keys { pressKey(Key.Spacebar) }; wait("en pausa") { has("Reproducir") }
        mainClock.advanceTimeBy(6_000); assertTrue("en pausa se quedan", has("Reproducir"))
        shot("reproductor-1-pausa")
    }

    @Test fun `retoma donde se quedo y permite empezar de nuevo`() = app { m ->
        val item = playing(m)
        seek(20f / 90); wait("20 s") { wake(); seconds() in 20..25 }
        icon("Pausar"); wait("en pausa") { has("Reproducir") }; val at = seconds()
        m.back(); wait("galería") { !has("Reproducir") }
        assertEquals("se guardó al salir", at.toDouble(), m.resume.startFor(item.id()) / 1000.0, 1.5)
        start(m, "a.mp4"); wait("aviso") { wake(); has(hasText("Continúas en 00:", substring = true)) }
        wait("sigue desde ahí") { wake(); seconds() in at..at + 6 }; shot("reproductor-2-continuar")
        press("Continuar"); assertFalse(has(hasText("Continúas en", substring = true)))
        m.back(); waitForIdle(); start(m, "a.mp4"); press("Empezar de nuevo")
        wait("desde el principio") { wake(); seconds() in 0..4 }
        m.back(); waitForIdle(); assertEquals("ya no hay marca", 0, m.resume.startFor(item.id()))
    }

    /** Abrir y salir antes de que cargue no debe pisar la marca con un cero. */
    @Test fun `salir antes de que cargue conserva la marca`() = app { m ->
        wait("lista") { m.entries?.size == 3 }
        val item = m.entries!!.first { it.name == "a.mp4" }
        m.resume.record(item.id(), 40_000, 90_000)
        repeat(4) { start(m, "a.mp4"); m.back(); waitForIdle() }
        assertTrue("${m.resume.startFor(item.id())}", m.resume.startFor(item.id()) in 40_000..45_000)
        // Y al renombrar, la marca sigue al archivo.
        start(m, "a.mp4"); wait("cargado") { wake(); seconds() in 40..50 }
        m.rename(item, "nuevo"); wait("renombrado") { m.busy == null && m.queue.any { it.name == "nuevo.mp4" } }
        wait("sigue en su sitio") { wake(); seconds() in 40..60 && text("nuevo.mp4") }
        m.back(); waitForIdle(); val moved = m.queue.first { it.name == "nuevo.mp4" }
        assertTrue("${m.resume.startFor(moved.id())}", m.resume.startFor(moved.id()) >= 39_000); assertEquals(0, m.resume.startFor(item.id()))
    }

    @Test fun `al terminar pasa al siguiente solo si esta activado`() = app { m ->
        playing(m); assertTrue(m.settings.player.autoplayNext)
        seek(88.5f / 90); wait("pasa a b") { (m.screen as Screen.Viewing).uri.endsWith("b.mp4") }
        wait("b se reproduce") { wake(); has("Pausar") && seconds() in 1..20 }
        icon("Configuración"); press("Siguiente video automático"); assertFalse(m.settings.player.autoplayNext)
        assertFalse("queda guardado", m.files.loadSettings().player.autoplayNext)
        keys { pressKey(Key.Escape) }; seek(88.5f / 90)
        wait("termina") { has("Reproducir") && seconds() in 89..90 }
        Thread.sleep(500); waitForIdle(); assertTrue("se queda en b", (m.screen as Screen.Viewing).uri.endsWith("b.mp4"))
        keys { pressKey(Key.Spacebar) }; wait("vuelve a empezar") { wake(); has("Pausar") && seconds() in 0..10 }
    }

    @Test fun `pausar el siguiente automatico se respeta`() = app { m ->
        playing(m); seek(88.5f / 90); wait("pasa a b") { (m.screen as Screen.Viewing).uri.endsWith("b.mp4") }
        wait("b se reproduce") { wake(); has("Pausar") && seconds() in 1..20 }
        keys { pressKey(Key.Spacebar) }; wait("en pausa") { has("Reproducir") }; Thread.sleep(300); waitForIdle(); val at = seconds()
        Thread.sleep(1_500); waitForIdle(); assertTrue(has("Reproducir")); assertEquals(at, seconds())
        assertTrue((m.screen as Screen.Viewing).uri.endsWith("b.mp4"))
    }

    @Test fun `repetir el video o la lista sigue sin pararse`() = app { m ->
        wait("lista") { m.entries?.size == 3 }
        val (a, b) = m.entries!!.sortedBy { it.name }
        fun again(what: String, uri: String) = reaches(what, m, uri)
        m.update { it.copy(player = it.player.copy(autoplayNext = false)) } // repetir manda aunque esté desactivado
        m.open(a, listOf(a, b)); wait("a") { wake(); has("Pausar") && text("01:30") && seconds() in 1..89 }
        icon("Configuración"); option("Repetir"); assertTrue(text("Este video")); keys { pressKey(Key.Escape) }
        repeat(3) { again("a otra vez", a.uri) }
        icon("Configuración"); option("Repetir"); assertTrue(text("Toda la lista")); keys { pressKey(Key.Escape) }
        repeat(2) { again("b", b.uri); again("vuelve a a", a.uri) }
    }

    @Test fun `repetir una lista de un solo video lo vuelve a empezar`() = app { m ->
        wait("lista") { m.entries?.size == 3 }
        val a = m.entries!!.first { it.name == "a.mp4" }
        m.open(a, listOf(a)); wait("a") { wake(); has("Pausar") && text("01:30") && seconds() in 1..89 }
        icon("Configuración"); repeat(2) { option("Repetir") }; assertTrue(text("Toda la lista")); keys { pressKey(Key.Escape) }
        repeat(4) { reaches("a otra vez", m, a.uri) }
    }

    /** Dos motores tienen el archivo abierto: los dos deben soltarlo. */
    @Test fun `la miniatura sale al señalar y no impide borrar`() = app { m ->
        val item = playing(m); icon("Pausar"); wait("en pausa") { has("Reproducir") }
        val bar = onNodeWithContentDescription("Progreso").fetchSemanticsNode().boundsInRoot
        fun height() = onAllNodes(hasText("01:00")).fetchSemanticsNodes().size
        point(bar.left + 8 + (bar.width - 16) * 2 / 3, bar.center.y); wait("tiempo señalado") { height() == 1 }
        wait("imagen") { has("Vista previa") }; shot("reproductor-10-miniatura")
        keys { pressKey(Key.Delete) }; wait("en la papelera") { m.busy == null && !item.file.exists() }
        wait("sigue con b") { wake(); text("b.mp4") && has("Pausar") }
    }

    @Test fun `en ventanas pequeñas los botones no se pisan`() = app { m ->
        playing(m); icon("Pausar"); wait("en pausa") { has("Reproducir") }
        for (width in listOf(1200, 760, 640, 560, 559, 412)) {
            space = DpSize(width.dp, 420.dp); waitForIdle()
            val boxes = listOf("Silenciar", "Video anterior", "Retroceder 5 segundos", "Reproducir", "Avanzar 5 segundos", "Video siguiente", "Configuración", "Pantalla completa")
                .associateWith { onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot }
            for ((a, x) in boxes) {
                assertTrue("$a se sale a $width dp: $x", x.left >= 0 && x.right <= width && x.bottom <= 420)
                for ((b, y) in boxes) if (a != b) assertFalse("$a pisa a $b a $width dp", x.overlaps(y))
            }
        }
        shot("reproductor-11-estrecho"); icon("Configuración"); option("Información"); wait("datos") { text("H.264") }
    }

    @Test fun `marcar un tramo en pausa no pasa al siguiente video`() = app { m ->
        val item = playing(m); icon("Pausar"); wait("en pausa") { has("Reproducir") }
        for (start in listOf(10, 30, 50, 70)) {
            seek(start / 90f); icon("Configuración"); option("Repetir un tramo: marcar inicio (A)"); keys { pressKey(Key.Escape) }
            keys { pressKey(Key.DirectionRight) }; press("Marcar B"); Thread.sleep(700); waitForIdle()
            assertEquals(item.uri, (m.screen as Screen.Viewing).uri); assertTrue("en B, o un fotograma antes: ${seconds()}", seconds() in start + 4..start + 5)
            keys { pressKey(Key.Spacebar) }; wait("repite desde A") { wake(); seconds() in start..start + 2 }
            icon("Pausar"); wait("en pausa") { has("Reproducir") }; press("Quitar A-B")
        }
        seek(20f / 90); icon("Configuración"); option("Repetir un tramo: marcar inicio (A)"); keys { pressKey(Key.Escape) }
        keys { pressKey(Key.DirectionRight) }; press("Marcar B"); Thread.sleep(700); waitForIdle(); m.back(); wait("galería") { !has("Reproducir") }
        assertEquals("se guarda B, no el final", 25.0, m.resume.startFor(item.id()) / 1000.0, 1.5)
    }

    @Test fun `atajos de teclado`() = app { m ->
        playing(m); icon("Pausar"); wait("en pausa") { has("Reproducir") }
        seek(30f / 90); wait("30 s") { seconds() == 30 }
        keys { pressKey(Key.DirectionRight) }; wait("+5") { seconds() == 35 }
        icon("Retroceder 5 segundos"); wait("-5") { seconds() == 30 }
        m.update { it.copy(player = it.player.copy(doubleTapSeconds = 15)) }; waitForIdle()
        icon("Avanzar 15 segundos"); wait("+15") { seconds() == 45 }
        keys { pressKey(Key.DirectionLeft) }; wait("-15") { seconds() == 30 }
        fun volume() = onNodeWithContentDescription("Volumen").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription]
        repeat(3) { keys { pressKey(Key.DirectionDown) } }; assertEquals("85 %", volume())
        keys { pressKey(Key.M) }; assertEquals("0 %", volume()); assertTrue(has("Activar sonido"))
        keys { pressKey(Key.M) }; assertEquals("85 %", volume())
        keys { pressKey(Key.DirectionUp) }; assertEquals("90 %", volume())
        keys { pressKey(Key.I) }; wait("información") { text("H.264") && text("AAC") && text("30 fps") && text("640 × 360") && text("a.mp4") }; shot("reproductor-3-informacion")
        keys { pressKey(Key.I) }; assertFalse(text("H.264"))
        keys { pressKey(Key.F) }; assertTrue(fullscreen); assertTrue(has("Salir de pantalla completa")); keys { pressKey(Key.Escape) }; assertFalse(fullscreen)
        keys { pressKey(Key.F11) }; assertTrue(fullscreen); icon("Salir de pantalla completa"); assertFalse(fullscreen)
        keys { pressKey(Key.N) }; wait("siguiente") { text("b.mp4") }; keys { pressKey(Key.P) }; wait("anterior") { text("a.mp4") }
        keys { pressKey(Key.Escape) }; wait("sale") { m.screen == Screen.Gallery }
        assertEquals(90, m.config.volume); assertEquals(90, m.config.lastVolume)
    }

    @Test fun `Esc cierra solo el menu del clic derecho`() = app { m ->
        val item = playing(m)
        fun menu() = text("Copiar para compartir")
        fun open() { onNodeWithTag("ventana").performMouseInput { moveTo(Offset(300f, 150f)); rightClick() }; wait("menú") { menu() } }
        fun esc() { runOnIdle { assertTrue(windowKeys.handle(KeyEvent(Key.Escape, KeyEventType.KeyDown))) }; waitForIdle() }
        fun inPlayer() = assertEquals(item.uri, (m.screen as? Screen.Viewing)?.uri)
        // Con el menú abierto: se cierra el menú y nada más.
        open(); esc(); inPlayer(); assertFalse("reproduciendo", menu()); assertTrue("sigue reproduciendo", has("Pausar"))
        icon("Pausar"); wait("en pausa") { has("Reproducir") }; seek(30f / 90); wait("30 s") { seconds() == 30 }
        keys { pressKey(Key.F) }; assertTrue(fullscreen)
        open(); esc(); assertFalse("en pausa", menu()); inPlayer()
        assertTrue("sigue en pantalla completa", fullscreen); assertTrue("sigue en pausa", has("Reproducir")); assertEquals("mismo punto", 30, seconds())
        open(); runOnIdle { windowKeys.handle(KeyEvent(Key.I, KeyEventType.KeyDown)) }; wait("panel") { text("H.264") }
        esc(); assertFalse("con el panel", menu()); assertTrue("el panel sigue", text("H.264"))
        // Con el menú cerrado, lo de siempre: panel, pantalla completa y galería, en ese orden.
        esc(); assertFalse("cierra el panel", text("H.264")); assertTrue(fullscreen); inPlayer()
        esc(); assertFalse("sale de pantalla completa", fullscreen); inPlayer()
        esc(); wait("sale") { m.screen == Screen.Gallery }
    }

    @Test fun `un archivo danado se explica y tiene salida`() = app { m ->
        val item = start(m, "c.mp4"); wait("explicación") { text("No se puede reproducir") && has(hasText("No se reconoce el formato", substring = true)) }; shot("reproductor-4-error")
        assertFalse("es el último: no hay siguiente", text("Siguiente"))
        Thread.sleep(2_000); mainClock.advanceTimeBy(5_000); assertEquals("no salta solo", item.uri, (m.screen as Screen.Viewing).uri)
        File(m.files.videos, "a.mp4").copyTo(item.file, overwrite = true)
        press("Reintentar"); wait("ya se reproduce") { wake(); has("Pausar") && !text("No se puede reproducir") && seconds() in 1..30 }
        File(m.files.videos, "a.mp4").delete(); keys { pressKey(Key.P) }; keys { pressKey(Key.P) }
        wait("ausente") { has(hasText("ya no está en su sitio", substring = true)) }
        press("Siguiente"); wait("b") { wake(); text("b.mp4") && has("Pausar") }
    }

    /** Como al desconectar y volver a conectar la unidad donde está el video. */
    @Test fun `reintentar cuando vuelve el archivo sigue donde se quedo`() = app { m ->
        wait("lista") { m.entries?.size == 3 }
        val item = m.entries!!.first { it.name == "a.mp4" }; val away = File(temp.root, "desconectado.mp4")
        m.resume.record(item.id(), 40_000, 90_000)
        fun saved() = m.resume.startFor(item.id())
        assertTrue(item.file.renameTo(away))
        start(m, "a.mp4"); wait("ausente") { has(hasText("ya no está en su sitio", substring = true)) }
        m.back(); waitForIdle(); assertEquals("salir desde el error conserva la marca", 40_000, saved())
        start(m, "a.mp4"); wait("ausente otra vez") { has(hasText("ya no está en su sitio", substring = true)) }
        press("Reintentar"); waitForIdle(); Thread.sleep(500); wait("sigue ausente") { text("No se puede reproducir") }
        assertEquals("un reintento fallido también", 40_000, saved())
        assertTrue(away.renameTo(item.file))
        press("Reintentar"); wait("se reproduce") { wake(); has("Pausar") && !text("No se puede reproducir") && seconds() >= 0 && text("01:30") }
        assertTrue("sigue en el segundo 40: ${seconds()}", seconds() in 40..46)
        wait("el aviso dice la verdad") { text("Continúas en 00:40") } // se dibuja un instante después que el tiempo
        m.back(); wait("galería") { !has("Pausar") }
        assertTrue("al salir queda guardada: ${saved()}", saved() in 40_000..50_000)
        start(m, "a.mp4"); wait("y al volver a abrir") { wake(); seconds() in 40..56 }
    }

    @Test fun `todas las opciones estan en el panel y en el clic derecho`() = app { m ->
        playing(m); icon("Pausar")
        val options = listOf("Velocidad", "Subtítulos", "Audio", "Aspecto", "Repetir", "Repetir un tramo: marcar inicio (A)", "Siguiente video automático", "Información", "Copiar para compartir", "Mostrar en su carpeta", "Recortar", "Renombrar", "Borrar")
        icon("Configuración"); wait("panel") { text("Velocidad") }; shot("reproductor-5-panel")
        for (o in options) assertTrue("panel: $o", has(hasText(o) and hasClickAction()))
        press("Velocidad"); press("1.5x"); wait("velocidad") { has(hasText("1.50x", substring = true)) }; shot("reproductor-6-velocidad"); icon("Atrás")
        press("Aspecto"); for (o in listOf("Ajustar", "Original", "Llenar")) assertTrue(o, text(o)); press("Llenar"); icon("Atrás"); assertTrue(text("Llenar"))
        press("Subtítulos"); wait("subtítulos") { text("Desactivados") && text("Abrir archivo (.srt, .ass, .vtt)") && has(hasText("Sincronización", substring = true)) && text("Tamaño") }; shot("reproductor-7-subtitulos"); icon("Atrás")
        press("Repetir"); assertTrue(text("Este video")); press("Repetir"); assertTrue(text("Toda la lista"))
        press("Repetir un tramo: marcar inicio (A)"); keys { pressKey(Key.Escape) }
        keys { pressKey(Key.DirectionRight) }; press("Marcar B"); wait("bucle") { text("Quitar A-B") }; shot("reproductor-8-bucle"); press("Quitar A-B"); assertFalse(text("Quitar A-B"))
        onNodeWithTag("ventana").performMouseInput { moveTo(Offset(300f, 150f)); rightClick() }; wait("menú") { text("Velocidad") }; shot("reproductor-9-clic-derecho")
        for (o in options) assertTrue("clic derecho: $o", has(hasText(o) and hasClickAction()))
        press("Información"); wait("abre el panel") { text("H.264") }
    }
}
