package dev.galeria.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowFrameTest {
    @Test fun `la ventana cabe en una pantalla de 1920x1080 al 150 por ciento`() {
        val size = floatingSize(DpSize(1280.dp, 720.dp))
        assertTrue("$size", size.width < 1280.dp && size.height < 720.dp)
    }

    @Test fun `en una pantalla grande conserva su tamaño de siempre`() =
        assertEquals(DpSize(1280.dp, 820.dp), floatingSize(DpSize(2560.dp, 1400.dp)))

    @Test fun `al salir de pantalla completa vuelve a como estaba`() {
        for (before in listOf(WindowPlacement.Maximized, WindowPlacement.Floating)) {
            val state = WindowState(before); val frame = WindowFrame(state)
            frame.fullscreen(true); frame.fullscreen(true); assertTrue(frame.fullscreen)
            frame.fullscreen(false); assertEquals(before, state.placement)
        }
    }

    @Test fun `volver de un video sin pantalla completa no quita el maximizado`() {
        val state = WindowState(WindowPlacement.Maximized)
        WindowFrame(state).fullscreen(false)
        assertEquals(WindowPlacement.Maximized, state.placement)
    }
}
