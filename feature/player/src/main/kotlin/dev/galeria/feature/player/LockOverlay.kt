package dev.galeria.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.Symbols
import kotlinx.coroutines.delay

private const val HOLD_MS = 1_500
private const val HINT_MS = 2_500L

/** Capa que absorbe todos los toques. Un toque enseña el candado; mantenerlo pulsado 1.5 s desbloquea. */
@Composable
internal fun LockOverlay(onUnlock: () -> Unit) {
    val unlock by rememberUpdatedState(onUnlock)
    var hint by remember { mutableIntStateOf(1) }
    var visible by remember { mutableStateOf(true) }
    var holding by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(hint, holding) {
        visible = true
        if (!holding) { delay(HINT_MS); visible = false }
    }
    LaunchedEffect(holding) {
        if (holding) {
            progress.animateTo(1f, tween(HOLD_MS, easing = LinearEasing))
            unlock()
        } else progress.snapTo(0f)
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                // Al ser la capa superior ya recibe todos los toques. No se consumen aquí:
                // el botón lo tomaría como una cancelación de la pulsación prolongada.
                do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed })
                hint++
            }
        },
        Alignment.Center,
    ) {
        if (visible) Column(Modifier, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Box(
                Modifier.size(72.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .semantics { contentDescription = "Desbloquear"; onLongClick("Desbloquear") { unlock(); true } }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown().consume()
                            holding = true
                            waitForUpOrCancellation()
                            holding = false
                        }
                    },
                Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                    drawArc(Color.White, -90f, 360f * progress.value, false, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                }
                Icon(Symbols.Lock, null, tint = Color.White)
            }
            Text("Mantén pulsado para desbloquear", color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
    }
}
