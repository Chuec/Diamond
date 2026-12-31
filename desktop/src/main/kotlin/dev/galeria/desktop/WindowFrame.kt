package dev.galeria.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinUser.WINDOWPLACEMENT
import java.awt.Window

/** Tamaño de la ventana cuando no está maximizada: si no cabe, la barra de título queda fuera de la pantalla. */
fun floatingSize(screen: DpSize) = DpSize(min(1280.dp, screen.width * 0.85f), min(820.dp, screen.height * 0.85f))

/** Entra y sale de pantalla completa. Al salir, la ventana vuelve a como estaba: maximizada o flotante. */
class WindowFrame(private val state: WindowState) {
    private var before = state.placement
    private var normal: WINDOWPLACEMENT? = null
    /** La ventana real, cuando ya existe. */
    var window: Window? = null
    val fullscreen get() = state.placement == WindowPlacement.Fullscreen

    fun fullscreen(on: Boolean) {
        if (on == fullscreen) return
        if (on) { before = state.placement; normal = if (before == WindowPlacement.Maximized) window?.let(::placementOf) else null }
        state.placement = if (on) WindowPlacement.Fullscreen else before
    }

    /** Windows toma la pantalla completa como tamaño normal: sin esto, al quitar el maximizado la ventana ocuparía toda la pantalla. */
    fun restoreNormal() {
        if (state.placement != WindowPlacement.Maximized) return
        val saved = normal ?: return
        normal = null
        window?.let { User32.INSTANCE.SetWindowPlacement(it.hwnd, saved) }
    }

    private fun placementOf(w: Window) = WINDOWPLACEMENT().apply { length = size() }.takeIf { User32.INSTANCE.GetWindowPlacement(w.hwnd, it).booleanValue() }
    private val Window.hwnd get() = HWND(Native.getComponentPointer(this))
}
