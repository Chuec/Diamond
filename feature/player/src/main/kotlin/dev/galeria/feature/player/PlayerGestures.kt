package dev.galeria.feature.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import dev.galeria.core.model.player.DragKind
import dev.galeria.core.model.player.GestureMath
import dev.galeria.core.model.player.Zone
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal interface PlayerGestureActions {
    val isZoomed: Boolean
    fun tap()
    fun doubleTap(zone: Zone)
    /** Fracción de la altura recorrida; positiva hacia arriba. */
    fun vertical(zone: Zone, fraction: Float)
    fun seekDrag(totalDx: Float, width: Float)
    fun transform(zoom: Float, pan: Offset)
    fun end(committed: Boolean)
}

private enum class Mode { UNDECIDED, IGNORED, VERTICAL, SEEK, PAN, ZOOM }

/** Un único detector decide qué gesto es, para que brillo, búsqueda y zoom no compitan entre sí. */
internal fun Modifier.playerGestures(actions: PlayerGestureActions): Modifier = composed {
    val current by rememberUpdatedState(actions)
    pointerInput(Unit) {
        val edge = 32.dp.toPx() // deja libres los gestos del sistema en los bordes
        val slop = viewConfiguration.touchSlop
        coroutineScope {
            var pendingTap: Job? = null
            var lastTapTime = Long.MIN_VALUE / 2
            var lastZone = Zone.CENTER
            awaitEachGesture {
                val down = awaitFirstDown()
                val zone = GestureMath.zone(down.position.x, size.width.toFloat())
                val nearEdge = down.position.y < edge || down.position.y > size.height - edge ||
                    down.position.x < edge / 2 || down.position.x > size.width - edge / 2
                var mode = Mode.UNDECIDED
                var total = Offset.Zero
                var upTime = down.uptimeMillis
                var released = false
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    upTime = event.changes.first().uptimeMillis
                    if (pressed.isEmpty()) { released = event.changes.none { it.isConsumed }; break }
                    if (pressed.size >= 2) {
                        if (mode == Mode.SEEK) current.end(committed = false)
                        mode = Mode.ZOOM
                    } else if (mode != Mode.ZOOM) {
                        total += pressed[0].positionChange()
                    }
                    if (mode == Mode.UNDECIDED) {
                        val kind = GestureMath.classify(total.x, total.y, slop)
                        mode = when {
                            kind == DragKind.NONE -> Mode.UNDECIDED
                            current.isZoomed -> Mode.PAN
                            nearEdge -> Mode.IGNORED
                            kind == DragKind.HORIZONTAL -> Mode.SEEK
                            zone == Zone.CENTER -> Mode.IGNORED
                            else -> Mode.VERTICAL
                        }
                    }
                    when (mode) {
                        Mode.ZOOM -> current.transform(event.calculateZoom(), event.calculatePan())
                        Mode.PAN -> current.transform(1f, pressed[0].positionChange())
                        Mode.SEEK -> current.seekDrag(total.x, size.width.toFloat())
                        Mode.VERTICAL -> current.vertical(zone, -pressed[0].positionChange().y / size.height)
                        else -> Unit
                    }
                    if (mode != Mode.UNDECIDED) event.changes.forEach { it.consume() }
                }
                if (mode != Mode.UNDECIDED) { current.end(committed = true); return@awaitEachGesture }
                if (!released || upTime - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture

                pendingTap?.cancel()
                if (down.uptimeMillis - lastTapTime < viewConfiguration.doubleTapTimeoutMillis && zone == lastZone) {
                    current.doubleTap(zone) // cada toque adicional suma otro salto
                } else {
                    pendingTap = launch { delay(viewConfiguration.doubleTapTimeoutMillis); current.tap() }
                }
                lastTapTime = upTime
                lastZone = zone
            }
        }
    }
}
