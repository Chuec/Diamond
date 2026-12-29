package dev.galeria.desktop

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import dev.galeria.core.model.settings.ThemeMode
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Recorre la interfaz real sin abrir ventanas, con archivos creados para la prueba. */
@OptIn(ExperimentalTestApi::class)
class UiTest {
    @get:Rule val temp = TemporaryFolder()
    private val shots = File(System.getProperty("capturas")).apply { mkdirs() }

    private fun app(block: SkikoComposeUiTest.(AppModel) -> Unit) {
        silentPlayback = true
        val pics = temp.newFolder("Imágenes"); val vids = temp.newFolder("Videos")
        runBlocking {
            for ((i, c) in listOf("orange", "teal", "purple").withIndex())
                Ffmpeg.run(listOf("-f", "lavfi", "-i", "gradients=size=900x600:c0=$c:c1=white:x0=0:y0=0:x1=900:y1=600", "-frames:v", "1", File(pics, "foto ${i + 1}.jpg").path))
            for (i in 1..2) Ffmpeg.run(listOf("-f", "lavfi", "-i", "testsrc=size=640x360:rate=30:duration=20", "-f", "lavfi", "-i", "sine=440:duration=20", "-pix_fmt", "yuv420p", File(vids, "video $i.mp4").path))
        }
        // Fechas fijas: el orden de la cuadrícula no debe depender de lo que tarde cada archivo en crearse.
        (pics.listFiles()!! + vids.listFiles()!!).sortedBy { it.name }.forEachIndexed { i, f -> f.setLastModified(1_760_000_000_000 - i * 60_000) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        try {
            runSkikoComposeUiTest(androidx.compose.ui.geometry.Size(1200f, 800f)) {
                val model = AppModel(AppFiles(temp.newFolder("datos"), pics, vids), scope)
                val keys = Keys(); val focus = FocusRequester()
                setContent {
                    Box(Modifier.onPreviewKeyEvent(keys::handle).focusRequester(focus).focusable().testTag("ventana")) { App(model, keys, false) {} }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
                block(model)
            }
        } finally { scope.cancel() }
    }

    private fun SkikoComposeUiTest.shot(name: String) =
        File(shots, "$name.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    private fun SkikoComposeUiTest.wait(what: String, condition: () -> Boolean) = waitUntil(what, 20_000, condition)
    private fun SkikoComposeUiTest.has(m: SemanticsMatcher) = onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.press(text: String) { wait("texto $text") { has(hasText(text) and hasClickAction()) }; onAllNodes(hasText(text) and hasClickAction()).onLast().performClick() }
    private fun SkikoComposeUiTest.icon(label: String) { wait("icono $label") { has(hasContentDescription(label)) }; onAllNodes(hasContentDescription(label)).onLast().performClick() }
    private fun SkikoComposeUiTest.side(label: String) = onAllNodes(hasText(label) and hasClickAction()).onFirst().performClick()
    private fun SkikoComposeUiTest.mouse(name: String, block: MouseInjectionScope.() -> Unit) { wait(name) { has(hasContentDescription(name)) }; onAllNodes(hasContentDescription(name)).onFirst().performMouseInput(block); waitForIdle() }
    private fun SkikoComposeUiTest.open(name: String) = mouse(name) { doubleClick() }
    /**
     * Abre un video y comprueba que el reproductor está en pantalla. La galería mide el doble clic con el reloj real: si el equipo va
     * cargado, los dos clics de la prueba pueden llegar demasiado separados y solo seleccionan. Entonces se repite, como haría una persona.
     */
    private fun SkikoComposeUiTest.play(m: AppModel, name: String) {
        fun opened() = (m.screen as? Screen.Viewing)?.let { File(it.uri).name == name } == true
        var tries = 0
        while (!opened() && tries < 5) {
            // Que caduque el intento anterior: si no, el primer clic ya abriría el video y el segundo lo pausaría.
            if (tries++ > 0) Thread.sleep(500)
            open(name)
        }
        assertTrue("$name no se abrió tras $tries intentos: ${m.screen}", opened())
        wait("reproductor de $name") { wake(); has(hasContentDescription("Pantalla completa")) }
    }
    private var x = 300f
    /** Mueve el ratón para que el reproductor enseñe los controles. */
    private fun SkikoComposeUiTest.wake() { x += 1; onNodeWithTag("ventana").performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(x, 300f)) } }
    private fun SkikoComposeUiTest.keys(block: KeyInjectionScope.() -> Unit) {
        // En la ventana real las teclas llegan aunque nada tenga el foco; aquí hay que dárselo a algo.
        if (!has(isFocused() and hasSetTextAction())) onNodeWithTag("ventana").requestFocus()
        onNodeWithTag("ventana").performKeyInput(block); waitForIdle() }
    private fun SkikoComposeUiTest.ctrl(key: Key) = keys { withKeyDown(Key.CtrlLeft) { pressKey(key) } }
    private fun AppModel.picked() = gallery.selection.map { File(it).name }.sorted()

    @Test fun fotos() = app { m ->
        wait("miniaturas") { m.entries?.size == 5 && m.entries!!.filter { !it.isVideo }.all { m.thumbnails.cached(it) != null } }
        mouse("foto 1.jpg") { click() }; wait("propiedades") { has(hasText("900 × 600", substring = true)) }; shot("1-galeria")
        assertEquals(Screen.Gallery, m.screen)
        open("foto 1.jpg"); wait("foto") { m.screen is Screen.Viewing && has(hasText("1 de 3", substring = true)) }; Thread.sleep(500); waitForIdle(); shot("2-foto")
        icon("Siguiente"); wait("foto 2") { has(hasContentDescription("foto 2.jpg")) }
        icon("Más opciones"); shot("3-foto-menu")
        press("Detalles"); wait("medidas") { has(hasText("900 × 600", substring = true)) }; shot("4-detalles"); icon("Cerrar detalles")
        icon("Más opciones"); press("Renombrar"); onNode(hasSetTextAction()).performTextReplacement("playa ñ"); press("Guardar")
        wait("renombrada") { File(m.files.pictures, "playa ñ.jpg").isFile && has(hasText("playa ñ.jpg")) }
        icon("Más opciones"); press("Reescalar"); wait("cálculo") { has(hasText("Resultado: 1800 × 1200", substring = true)) }; shot("5-reescalar")
        press("Guardar copia"); wait("copia") { File(m.files.exports, "playa ñ_1800x1200.jpg").isFile }; press("Cerrar")
        icon("Más opciones"); press("Recortar"); press("1:1"); wait("medida") { has(hasText("600 × 600", substring = true)) }; shot("6-recortar-foto")
        press("Guardar copia"); wait("recorte") { File(m.files.exports, "playa ñ_recorte.jpg").isFile }; press("Cerrar")
        icon("Borrar"); wait("papelera") { !File(m.files.pictures, "playa ñ.jpg").exists() && has(hasText("foto 3.jpg")) }
        icon("Volver"); wait("galería") { has(hasText("Papelera")) }; side("Papelera"); wait("en papelera") { has(hasText("Imágenes (1)")) }
        press("Seleccionar todo"); Thread.sleep(500); waitForIdle(); shot("7-papelera")
        press("Restaurar"); wait("restaurada") { has(hasText("Imágenes (0)")) }
        assertTrue(File(temp.root, "Imágenes").walk().any { it.name == "playa ñ.jpg" })
    }

    @Test fun videos() = app { m ->
        side("Videos"); wait("miniaturas") { m.entries.orEmpty().filter { it.isVideo }.let { v -> v.size == 2 && v.all { m.thumbnails.cached(it) != null } } }
        wait("duración a la vista") { onAllNodes(hasText("00:20")).fetchSemanticsNodes().size == 2 }; shot("8-videos")
        play(m, "video 1.mp4"); wait("duración") { has(hasText("00:20")) }
        wait("avanza") { wake(); (2..19).any { has(hasText("00:%02d".format(it))) } }; wake()
        icon("Pausar"); wait("pausado") { has(hasContentDescription("Reproducir")) }; shot("9-reproductor")
        icon("Más opciones"); shot("10-reproductor-menu"); press("Subtítulos"); wait("panel") { has(hasText("Desactivados")) }; shot("11-subtitulos")
        onNodeWithText("Desactivados").assertExists(); m.back(); wait("lista") { has(hasContentDescription("video 2.mp4")) }
        play(m, "video 1.mp4"); icon("Video siguiente"); wait("segundo") { has(hasText("video 2.mp4")) && has(hasText("00:20")) }
        icon("Más opciones"); press("Renombrar"); onNode(hasSetTextAction()).performTextReplacement("fiesta"); press("Guardar")
        wait("renombrado en uso") { File(m.files.videos, "fiesta.mp4").isFile && has(hasText("fiesta.mp4")) && has(hasText("00:20")) }
        icon("Más opciones"); press("Recortar"); wait("recorte listo") { has(hasText("Quedan 00:20.0")) }
        repeat(3) { icon("Inicio +1 segundos") }; repeat(2) { icon("Final −1 segundos") }; press("1:1"); wait("tramo") { has(hasText("Quedan 00:15.0")) }
        Thread.sleep(2_000); waitForIdle(); shot("12-recortar-video")
        press("Guardar copia"); val out = File(m.files.exports, "fiesta_recorte.mp4"); wait("video recortado") { out.isFile && m.screen is Screen.Viewing }
        assertEquals(listOf("fiesta_recorte.mp4"), m.files.exports.list()!!.toList())
        icon("Más opciones"); press("Borrar"); wait("borrado en uso") { !File(m.files.videos, "fiesta.mp4").exists() && m.busy == null }
        m.switchTo(Screen.Trash); wait("papelera") { has(hasText("Videos (1)")) }
        press("Videos (1)"); press("Vaciar videos"); shot("13-vaciar"); press("Eliminar"); wait("vacía") { has(hasText("Videos (0)")) }
    }

    @Test fun temas() = app { m ->
        wait("lista") { m.entries?.size == 5 }
        side("Ajustes"); wait("ajustes") { has(hasText("Apariencia")) }; Thread.sleep(400); waitForIdle(); shot("14-ajustes")
        side("Álbumes"); wait("álbum") { has(hasText("3 fotos")) }; Thread.sleep(1_500); waitForIdle(); shot("15-albumes")
        press("3 fotos"); wait("álbum abierto") { m.gallery.album == m.files.pictures.path && has(hasContentDescription("foto 1.jpg")) }; icon("Volver")
        side("Fotos"); m.update { it.copy(theme = it.theme.copy(mode = ThemeMode.OLED)) }
        onNode(hasSetTextAction()).performTextInput("foto 2"); wait("búsqueda") { !has(hasContentDescription("foto 1.jpg")) }; shot("16-busqueda")
        icon("Borrar búsqueda"); m.update { it.copy(theme = it.theme.copy(mode = ThemeMode.LIGHT)) }; wait("todas") { has(hasContentDescription("foto 1.jpg")) }; Thread.sleep(400); waitForIdle(); shot("17-claro")
        assertEquals(ThemeMode.LIGHT, m.files.loadSettings().theme.mode)
    }

    @Test fun ratonYTeclado() = app { m ->
        wait("miniaturas") { m.entries?.size == 5 && m.entries!!.filter { !it.isVideo }.all { m.thumbnails.cached(it) != null } }
        mouse("foto 1.jpg") { click() }; assertEquals(listOf("foto 1.jpg"), m.picked())
        keys { keyDown(Key.CtrlLeft) }; mouse("foto 3.jpg") { click() }; keys { keyUp(Key.CtrlLeft) }; assertEquals(listOf("foto 1.jpg", "foto 3.jpg"), m.picked())
        mouse("foto 1.jpg") { click() }; assertEquals(listOf("foto 1.jpg"), m.picked())
        keys { keyDown(Key.ShiftLeft) }; mouse("foto 3.jpg") { click() }; keys { keyUp(Key.ShiftLeft) }; assertEquals(3, m.picked().size)
        Thread.sleep(500); waitForIdle(); shot("18-seleccion")
        mouse("foto 2.jpg") { rightClick() }; wait("menú") { has(hasText("3 seleccionados")) }; shot("19-menu-contextual"); press("Borrar")
        wait("a la papelera") { m.files.pictures.list()!!.isEmpty() && m.busy == null }
        m.switchTo(Screen.Trash); wait("tres") { has(hasText("Imágenes (3)")) }; press("Seleccionar todo"); press("Restaurar"); wait("vuelven") { m.entries?.size == 5 }

        ctrl(Key.One); wait("fotos") { has(hasContentDescription("foto 1.jpg")) }
        ctrl(Key.A); assertEquals(3, m.picked().size); keys { pressKey(Key.Escape) }; assertEquals(0, m.picked().size)
        keys { pressKey(Key.DirectionRight) }; keys { pressKey(Key.DirectionRight) }; assertEquals(1, m.picked().size)
        val second = m.picked().single(); keys { pressKey(Key.Enter) }; wait("abierta") { m.screen is Screen.Viewing && has(hasText(second)) }
        keys { pressKey(Key.DirectionLeft) }; wait("anterior") { has(hasText("1 de 3", substring = true)) }; keys { pressKey(Key.Escape) }; wait("vuelve") { m.screen == Screen.Gallery }
        // Escribiendo, las teclas son para el buscador: Supr y las flechas no deben tocar los archivos.
        ctrl(Key.F); onNode(hasSetTextAction()).assertIsFocused(); keys { pressKey(Key.Delete) }; waitForIdle(); assertEquals(3, m.files.pictures.list()!!.size)
        keys { pressKey(Key.Escape) }
        ctrl(Key.Comma); wait("ajustes") { m.screen == Screen.Settings }

        val extra = temp.newFolder("Viaje"); File(m.files.pictures, "foto 1.jpg").copyTo(File(extra, "mar.jpg"))
        m.dropped(listOf(extra)); wait("carpeta soltada") { m.entries?.size == 6 && extra.path in m.config.folders }
        m.dropped(listOf(File(extra, "mar.jpg"))); wait("archivo soltado") { (m.screen as? Screen.Viewing)?.uri == File(extra, "mar.jpg").path }
    }
}
