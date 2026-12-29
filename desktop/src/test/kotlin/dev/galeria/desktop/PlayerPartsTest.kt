package dev.galeria.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.player.VideoFacts
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.core.model.settings.UiProfile
import java.io.File
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Assert.*
import org.junit.Test

/** Las piezas del reproductor por separado, sin motor de video. */
@OptIn(ExperimentalTestApi::class)
class PlayerPartsTest {
    private val facts = VideoFacts("viaje.mkv", 1920, 1080, "MKV", "H.265 (HEVC)", "AAC", 23.976f, 2_910_000, 734_003_200)

    private fun show(width: Int = 500, height: Int = 400, scale: Float = 1f, accent: String = UiProfile.BRAND, content: @Composable () -> Unit, check: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(width * scale, height * scale), Density(scale)) {
            val settings = AppSettings().let { it.saveProfile(it.activeProfile.copy(accent = accent)) }
            setContent { AppTheme(settings, dark = true, content = content) }
            waitForIdle(); check()
        }

    // ---- Barra de progreso

    @Composable private fun Seek(duration: Long, calls: MutableList<Pair<String, Long?>>, position: Long = 0) = Box(Modifier.padding(top = 100.dp).width(400.dp)) {
        CinemaSeekBar(position, duration, null, null, { calls += "arrastra" to it }, { calls += "suelta" to it }, { calls += "pasa" to it }, Modifier.testTag("barra")) { SeekBubble(it) }
    }

    @Test fun `arrastrar busca y al soltar da la posicion final`() {
        val calls = mutableListOf<Pair<String, Long?>>()
        show(content = { Seek(100_000, calls) }) {
            onNodeWithTag("barra").performMouseInput { moveTo(Offset(40f, 24f)); press(); moveTo(Offset(120f, 24f)); moveTo(Offset(200f, 24f)); release() }
            waitForIdle()
            val drops = calls.filter { it.first == "suelta" }
            assertEquals("una sola vez al soltar", 1, drops.size); assertEquals(50_000f, drops[0].second!!.toFloat(), 1_000f)
            assertTrue("avisa mientras se arrastra", calls.count { it.first == "arrastra" } >= 3)
        }
    }

    @Test fun `los extremos llegan al principio y al final`() {
        val calls = mutableListOf<Pair<String, Long?>>()
        show(content = { Seek(100_000, calls) }) {
            onNodeWithTag("barra").performTouchInput { down(Offset(200f, 24f)); moveTo(Offset(900f, 24f)); up() }
            onNodeWithTag("barra").performTouchInput { down(Offset(200f, 24f)); moveTo(Offset(-300f, 24f)); up() }
            assertEquals(listOf(100_000L, 0L), calls.filter { it.first == "suelta" }.map { it.second })
        }
    }

    @Test fun `sin duracion conocida no busca`() {
        val calls = mutableListOf<Pair<String, Long?>>()
        show(content = { Seek(0, calls) }) {
            onNodeWithTag("barra").performMouseInput { moveTo(Offset(100f, 24f)); press(); moveTo(Offset(200f, 24f)); release() }
            onNodeWithTag("barra").assertExists(); waitForIdle()
            assertEquals(emptyList<Any>(), calls.filter { it.second != null })
        }
    }

    @Test fun `si la barra desaparece a medio arrastre no busca`() {
        val calls = mutableListOf<Pair<String, Long?>>(); var visible by mutableStateOf(true)
        show(content = { Box(Modifier.fillMaxSize()) { if (visible) Seek(100_000, calls) } }) {
            onNodeWithTag("barra").performMouseInput { moveTo(Offset(100f, 24f)); press(); moveTo(Offset(200f, 24f)) }
            visible = false; waitForIdle()
            assertTrue(calls.any { it.first == "arrastra" }); assertEquals(0, calls.count { it.first == "suelta" })
        }
    }

    @Test fun `al cambiar de video a medio arrastre se muestra la posicion del nuevo`() {
        val calls = mutableListOf<Pair<String, Long?>>(); var duration by mutableStateOf(100_000L)
        show(content = { Seek(duration, calls) }) {
            onNodeWithTag("barra").performMouseInput { moveTo(Offset(100f, 24f)); press(); moveTo(Offset(300f, 24f)) }
            duration = 0; waitForIdle(); duration = 50_000; waitForIdle()
            assertEquals(0, calls.count { it.first == "suelta" })
            onNodeWithContentDescription("Progreso").assertRangeInfoEquals(androidx.compose.ui.semantics.ProgressBarRangeInfo(0f, 0f..1f))
        }
    }

    @Test fun `al pasar el cursor enseña el tiempo y al salir lo quita`() {
        val calls = mutableListOf<Pair<String, Long?>>()
        show(content = { Seek(100_000, calls) }) {
            onNodeWithTag("barra").performMouseInput { moveTo(Offset(200f, 24f)) }; waitForIdle()
            onNodeWithText("00:50").assertExists()
            onNodeWithTag("barra").performMouseInput { moveTo(Offset(200f, 250f)) }; waitForIdle()
            onNodeWithText("00:50").assertDoesNotExist(); assertEquals("pasa" to null, calls.last())
        }
    }

    @Test fun `el lector de pantalla puede leer y mover el progreso`() {
        val calls = mutableListOf<Pair<String, Long?>>()
        show(content = { Seek(100_000, calls, 25_000) }) {
            onNodeWithContentDescription("Progreso").assertRangeInfoEquals(androidx.compose.ui.semantics.ProgressBarRangeInfo(0.25f, 0f..1f))
            onNodeWithContentDescription("Progreso").performSemanticsAction(SemanticsActions.SetProgress) { it(0.75f) }
            assertEquals("suelta" to 75_000L, calls.last())
        }
    }

    @Test fun `el volumen avisa al mover y al soltar`() {
        val calls = mutableListOf<String>()
        var value by mutableStateOf(1f)
        show(content = { CinemaSlider(value, "Volumen", { value = it }, { calls += "suelta" }, Modifier.width(200.dp)) }) {
            onNodeWithContentDescription("Volumen").performMouseInput { moveTo(Offset(150f, 24f)); press(); moveTo(Offset(100f, 24f)); release() }; waitForIdle()
            assertEquals(0.5f, value, 0.03f); assertEquals(listOf("suelta"), calls)
        }
    }

    // ---- Botones y avisos

    @Test fun `los botones se nombran y son faciles de pulsar`() {
        var jumps = 0
        show(content = { Row { JumpButton(5, false) { jumps -= 5 }; PlayPauseButton(true) {}; JumpButton(30, true) { jumps += 30 } } }) {
            onNodeWithContentDescription("Retroceder 5 segundos").performClick(); onNodeWithContentDescription("Avanzar 30 segundos").performClick()
            assertEquals(25, jumps)
            onNodeWithContentDescription("Retroceder 5 segundos").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            onNodeWithContentDescription("Pausar").assertWidthIsAtLeast(56.dp)
        }
    }

    @Test fun `el error ofrece salidas y solo las posibles`() {
        val used = mutableListOf<String>(); var next by mutableStateOf(true)
        val toNext: () -> Unit = { used += "siguiente" }
        show(content = { ErrorCard("Formato no reconocido", { used += "reintentar" }, toNext.takeIf { next }, { used += "volver" }) }) {
            onNodeWithText("Formato no reconocido").assertExists()
            for (b in listOf("Reintentar", "Siguiente", "Volver")) onNodeWithText(b).performClick()
            assertEquals(listOf("reintentar", "siguiente", "volver"), used)
            next = false; waitForIdle(); onNodeWithText("Siguiente").assertDoesNotExist()
        }
    }

    @Test fun `el aviso de reanudar`() {
        val used = mutableListOf<String>()
        show(content = { ResumeNotice(724_000, { used += "continuar" }, { used += "empezar" }) }) {
            onNodeWithText("Continúas en 12:04").assertExists()
            onNodeWithText("Continuar").performClick(); onNodeWithText("Empezar de nuevo").performClick()
            assertEquals(listOf("continuar", "empezar"), used)
        }
    }

    @Test fun `la carga breve no enseña el anillo`() {
        var active by mutableStateOf(false)
        show(content = { LoadingRing(active) }) {
            mainClock.autoAdvance = false
            active = true; mainClock.advanceTimeBy(350); onNodeWithContentDescription("Cargando").assertDoesNotExist()
            mainClock.advanceTimeBy(150); onNodeWithContentDescription("Cargando").assertExists()
            active = false; mainClock.advanceTimeBy(50); onNodeWithContentDescription("Cargando").assertDoesNotExist()
        }
    }

    // ---- Panel

    @Test fun `la informacion omite lo desconocido`() {
        var shown by mutableStateOf(facts)
        show(height = 700, content = { FactRows(shown) }) {
            for (t in listOf("viaje.mkv", "1920 × 1080", "MKV", "H.265 (HEVC)", "AAC", "23.976 fps", "48:30")) onNodeWithText(t).assertExists()
            shown = facts.copy(fps = null, audioCodec = null); waitForIdle()
            onNodeWithText("Fotogramas por segundo").assertDoesNotExist(); onNodeWithText("Códec de audio").assertDoesNotExist()
            shown = VideoFacts(name = "x", durationMs = 0); waitForIdle(); onNodeWithText("Duración").assertDoesNotExist()
        }
    }

    @Test fun `filas interruptores y opciones`() {
        val used = mutableListOf<Any>(); var on by mutableStateOf(true)
        show(content = {
            PanelPage("Aspecto", { used += "atrás" }) {
                PanelRow("Velocidad", "1x") { used += "velocidad" }; PanelSwitch("Siguiente video", on) { on = it }
                PanelChoice("Ajustar", true) { used += "ajustar" }; PanelChoice("Llenar", false) { used += "llenar" }
            }
        }) {
            onNodeWithContentDescription("Atrás").performClick(); onNodeWithText("Velocidad").performClick(); onNodeWithText("Llenar").performClick()
            assertEquals(listOf("atrás", "velocidad", "llenar"), used)
            onNodeWithText("Siguiente video").assertIsOn().performClick(); waitForIdle(); assertFalse(on)
            onNodeWithText("Ajustar").assertIsSelected(); onNodeWithText("Llenar").assertIsNotSelected()
        }
    }

    @Test fun `se respeta el acento del perfil`() {
        fun colors(accent: String): Set<Int> {
            val seen = mutableSetOf<Int>()
            show(accent = accent, content = { Seek(100_000, mutableListOf(), 60_000) }) {
                val b = captureToImage().asSkiaBitmap(); for (x in 0 until 400) seen += b.getColor(x, 124) and 0xFFFFFF
            }
            return seen
        }
        assertTrue(0xA855F7 in colors("#A855F7"))
        colors("#E0A030").let { assertTrue(0xE0A030 in it); assertFalse(0xA855F7 in it) }
    }

    // ---- Capturas para revisar el aspecto

    /** Fondo con zonas claras y oscuras: la barra debe leerse sobre cualquiera. */
    private val scene = Brush.linearGradient(listOf(Color(0xFF0B1026), Color(0xFF274060), Color(0xFFE9A15B), Color(0xFFFFE9C7), Color(0xFF3A5A40)))

    @Composable private fun Transport(playing: Boolean = true, gap: Int = 8) = Row(horizontalArrangement = Arrangement.spacedBy(gap.dp), verticalAlignment = Alignment.CenterVertically) {
        CinemaButton(Symbols.SkipPreviousFill, "Video anterior", enabled = false) {}; JumpButton(5, false) {}; PlayPauseButton(playing) {}; JumpButton(5, true) {}; CinemaButton(Symbols.SkipNextFill, "Video siguiente") {}
    }

    @Composable private fun WideBar(modifier: Modifier = Modifier) = CinemaSurface(0.6f, modifier) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlayerTime(724_000)
                CinemaSeekBar(724_000, 2_910_000, 900_000, 1_500_000, {}, {}, {}, Modifier.weight(1f).testTag("barra")) { ms -> SeekBubble(ms) { Box(Modifier.size(200.dp, 112.dp).background(scene)) } }
                PlayerTime(2_910_000)
            }
            Box(Modifier.fillMaxWidth()) {
                Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) { CinemaButton(Symbols.VolumeUp, "Silenciar") {}; CinemaSlider(0.6f, "Volumen", {}, {}, Modifier.width(110.dp)) }
                Box(Modifier.align(Alignment.Center)) { Transport() }
                Row(Modifier.align(Alignment.CenterEnd)) { CinemaButton(Symbols.Settings, "Configuración") {}; CinemaButton(Symbols.Fullscreen, "Pantalla completa") {} }
            }
        }
    }

    @Composable private fun TallBar(modifier: Modifier = Modifier) = CinemaSurface(0.6f, modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerTime(724_000); Text(" / ", color = Future.TextMuted); PlayerTime(2_910_000, muted = true); Spacer(Modifier.weight(1f))
                CinemaButton(Symbols.VolumeOff, "Activar sonido") {}; CinemaButton(Symbols.Settings, "Configuración") {}; CinemaButton(Symbols.Fullscreen, "Pantalla completa") {}
            }
            CinemaSeekBar(724_000, 2_910_000, null, null, {}, {}, {}) { SeekBubble(it) }
            Transport(false, 4)
        }
    }

    private fun shot(name: String, width: Int, height: Int, accent: String = UiProfile.BRAND, before: SkikoComposeUiTest.() -> Unit = {}, content: @Composable BoxScope.() -> Unit) =
        show(width, height, 2f, accent, { Box(Modifier.fillMaxSize().background(scene), content = content) }) {
            before(); waitForIdle()
            val file = File(System.getProperty("capturas"), "$name.png").apply { parentFile.mkdirs() }
            file.writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }

    @Test fun `capturas de la barra`() {
        val hover: SkikoComposeUiTest.() -> Unit = { onNodeWithTag("barra").performMouseInput { moveTo(Offset(width * 0.62f, height / 2f)) } }
        shot("piezas-1-barra-ancha", 1000, 340, before = hover) {
            Column(Modifier.align(Alignment.BottomCenter).padding(20.dp), Arrangement.spacedBy(10.dp)) { LoopPill("Marcar B") {}; WideBar() }
        }
        shot("piezas-2-barra-vertical", 390, 260) { TallBar(Modifier.align(Alignment.BottomCenter).padding(12.dp)) }
        shot("piezas-3-otro-acento", 1000, 340, "#E0A030", hover) { WideBar(Modifier.align(Alignment.BottomCenter).padding(20.dp)) }
    }

    @Test fun `capturas del panel y los avisos`() {
        shot("piezas-4-panel", 1000, 560) {
            Row(Modifier.padding(24.dp), Arrangement.spacedBy(24.dp), Alignment.Bottom) {
                val page = Modifier.width(300.dp)
                CinemaPanel(page) {
                    PanelPage {
                        PanelRow("Velocidad", "1x", Symbols.Speed) {}; PanelRow("Subtítulos", "Español", Symbols.Subtitles) {}; PanelRow("Audio", "Estéreo", Symbols.MusicNote) {}
                        PanelRow("Aspecto", "Ajustar", Symbols.AspectRatio) {}; PanelRow("Repetir", "No", Symbols.Repeat, opens = false) {}
                        PanelSwitch("Siguiente video automático", true, Symbols.PlayCircle) {}; PanelRow("Información", null, Symbols.Info) {}
                        MenuLine(); MenuTitle("Archivo"); PanelRow("Recortar", null, Symbols.ContentCut, opens = false) {}; PanelRow("Borrar", null, Symbols.Delete, opens = false, danger = true) {}
                    }
                }
                CinemaPanel(page) { PanelPage("Velocidad", {}) { for (v in listOf("0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x")) PanelChoice(v, v == "1x") {} } }
                CinemaPanel(page) { PanelPage("Información", {}) { FactRows(facts) } }
            }
        }
        shot("piezas-5-avisos", 1000, 300, before = { mainClock.advanceTimeBy(700) }) {
            Row(Modifier.fillMaxSize().padding(24.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                ErrorCard("Este formato no se reconoce. Puede que el archivo esté dañado.", {}, {}, {}, Modifier.width(380.dp)); LoadingRing(true); ResumeNotice(724_000, {}, {})
            }
        }
    }
}
