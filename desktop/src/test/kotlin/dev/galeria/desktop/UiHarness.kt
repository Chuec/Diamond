package dev.galeria.desktop

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.DpSize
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

/** Prepara la interfaz real sin abrir ventanas, con archivos creados para la prueba. */
@OptIn(ExperimentalTestApi::class)
abstract class UiHarness {
    @get:Rule val temp = TemporaryFolder()
    protected val shots = File(System.getProperty("capturas")).apply { mkdirs() }

    /** Lo que la app ha pedido a la ventana, que aquí no existe. */
    protected var fullscreen by mutableStateOf(false)

    /** Tamaño de la ventana, si se quiere una menor. */
    protected var space by mutableStateOf<DpSize?>(null)

    /** Las teclas de la ventana, que en la app las recibe antes que cualquier menú abierto. */
    protected val windowKeys = Keys()

    /** Archivos de la prueba. */
    protected open suspend fun samples(pics: File, vids: File) {
        for ((i, c) in listOf("orange", "teal", "purple").withIndex())
            Ffmpeg.run(listOf("-f", "lavfi", "-i", "gradients=size=900x600:c0=$c:c1=white:x0=0:y0=0:x1=900:y1=600:seed=7", "-frames:v", "1", File(pics, "foto ${i + 1}.jpg").path))
        for (i in 1..2) Ffmpeg.run(listOf("-f", "lavfi", "-i", "testsrc=size=640x360:rate=30:duration=20", "-f", "lavfi", "-i", "sine=440:duration=20", "-pix_fmt", "yuv420p", File(vids, "video $i.mp4").path))
    }

    protected fun app(block: SkikoComposeUiTest.(AppModel) -> Unit) {
        silentPlayback = true
        val pics = temp.newFolder("Imágenes"); val vids = temp.newFolder("Videos")
        runBlocking { samples(pics, vids) }
        // Fechas fijas: el orden de la cuadrícula no debe depender de lo que tarde cada archivo en crearse.
        (pics.listFiles()!! + vids.listFiles()!!).sortedBy { it.name }.forEachIndexed { i, f -> f.setLastModified(1_760_000_000_000 - i * 60_000) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        try {
            runSkikoComposeUiTest(androidx.compose.ui.geometry.Size(1200f, 800f)) {
                val model = AppModel(AppFiles(temp.newFolder("datos"), pics, vids), scope)
                val keys = windowKeys; val focus = FocusRequester()
                setContent {
                    Box((space?.let { Modifier.size(it) } ?: Modifier).onPreviewKeyEvent(keys::handle).focusRequester(focus).focusable().testTag("ventana")) { App(model, keys, fullscreen) { fullscreen = it } }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
                block(model)
            }
        } finally { scope.cancel() }
    }

    protected fun SkikoComposeUiTest.shot(name: String) =
        File(shots, "$name.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    protected fun SkikoComposeUiTest.wait(what: String, condition: () -> Boolean) =
        try { waitUntil(what, 20_000, condition) } catch (e: ComposeTimeoutException) { shot("fallo-$what".filter { it.isLetterOrDigit() || it in " -" }); throw e }
    protected fun SkikoComposeUiTest.has(m: SemanticsMatcher) = onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    protected fun SkikoComposeUiTest.press(text: String) { wait("texto $text") { has(hasText(text) and hasClickAction()) }; onAllNodes(hasText(text) and hasClickAction()).onLast().performClick() }
    protected fun SkikoComposeUiTest.icon(label: String) { wait("icono $label") { has(hasContentDescription(label)) }; onAllNodes(hasContentDescription(label)).onLast().performClick() }
    /** Opción del panel del reproductor, que se desplaza si no caben todas. */
    protected fun SkikoComposeUiTest.option(text: String) { wait("opción $text") { has(hasText(text) and hasClickAction()) }; onAllNodes(hasText(text) and hasClickAction()).onLast().performScrollTo().performClick() }
    protected fun SkikoComposeUiTest.side(label: String) = onAllNodes(hasText(label) and hasClickAction()).onFirst().performClick()
    protected fun SkikoComposeUiTest.mouse(name: String, block: MouseInjectionScope.() -> Unit) { wait(name) { has(hasContentDescription(name)) }; onAllNodes(hasContentDescription(name)).onFirst().performMouseInput(block); waitForIdle() }
    protected fun SkikoComposeUiTest.open(name: String) = mouse(name) { doubleClick() }
    /**
     * Abre un video y comprueba que el reproductor está en pantalla. La galería mide el doble clic con el reloj real: si el equipo va
     * cargado, los dos clics de la prueba pueden llegar demasiado separados y solo seleccionan. Entonces se repite, como haría una persona.
     */
    protected fun SkikoComposeUiTest.play(m: AppModel, name: String) {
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
    protected fun SkikoComposeUiTest.wake() { x += 1; onNodeWithTag("ventana").performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(x, 300f)) } }
    protected fun SkikoComposeUiTest.keys(block: KeyInjectionScope.() -> Unit) {
        // En la ventana real las teclas llegan aunque nada tenga el foco; aquí hay que dárselo a algo.
        if (!has(isFocused() and hasSetTextAction())) onNodeWithTag("ventana").requestFocus()
        onNodeWithTag("ventana").performKeyInput(block); waitForIdle() }
    protected fun SkikoComposeUiTest.ctrl(key: Key) = keys { withKeyDown(Key.CtrlLeft) { pressKey(key) } }
    protected fun AppModel.picked() = gallery.selection.map { File(it).name }.sorted()
}
