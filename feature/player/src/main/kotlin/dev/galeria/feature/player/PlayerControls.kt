package dev.galeria.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.CinemaButton
import dev.galeria.core.designsystem.CinemaPanel
import dev.galeria.core.designsystem.CinemaSeekBar
import dev.galeria.core.designsystem.CinemaSlider
import dev.galeria.core.designsystem.CinemaSurface
import dev.galeria.core.designsystem.Future
import dev.galeria.core.designsystem.JumpButton
import dev.galeria.core.designsystem.PlayPauseButton
import dev.galeria.core.designsystem.PlayerTime
import dev.galeria.core.designsystem.SeekBubble
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.percent
import dev.galeria.core.designsystem.topShade
import dev.galeria.media.player.PlaybackState

/** Desde este ancho caben el progreso y todos los botones en dos filas; por debajo, en tres. */
internal val WIDE: Dp = 600.dp
internal val BAR_WIDTH = 980.dp
internal val BAR_MARGIN = 12.dp

/** Sin pantalla completa se reserva siempre el sitio de las barras del sistema: si no, los controles saltarían al aparecer ellas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun playerInsets(fullscreen: Boolean): WindowInsets = if (fullscreen) WindowInsets.displayCutout else WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

/** Para leer el título sobre un video claro. */
private val legible = Shadow(Color.Black, blurRadius = 8f)

/** Lo que se pulsa en la barra y en el título. */
internal class ControlActions(
    val onBack: () -> Unit, val onPrevious: (() -> Unit)?, val onNext: (() -> Unit)?, val onToggle: () -> Unit, val onJump: (forward: Boolean) -> Unit,
    /** Con [exact] falso se está arrastrando. */
    val onSeek: (ms: Long, exact: Boolean) -> Unit,
    val onVolume: () -> Unit, val onSettings: () -> Unit, val onFullscreen: () -> Unit,
)

/** Avisa de si hay un dedo o un cursor encima, para no ocultar los controles mientras se usan. */
internal fun Modifier.watched(onUse: (Boolean) -> Unit) = pointerInput(Unit) {
    try {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                onUse(e.changes.any { it.pressed } || e.type != PointerEventType.Exit && e.changes.any { it.type == PointerType.Mouse })
            }
        }
    } finally { onUse(false) }
}

@Composable
internal fun PlayerControls(
    title: String, place: String?, state: PlaybackState, opacity: Float, jumpSeconds: Int, silent: Boolean, fullscreen: Boolean,
    actions: ControlActions, onUse: (Boolean) -> Unit, onBarHeight: (Int) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= WIDE
    Row(
        Modifier.fillMaxWidth().background(topShade).watched(onUse).windowInsetsPadding(playerInsets(fullscreen).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .heightIn(min = 64.dp).padding(start = 4.dp, end = 20.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        CinemaButton(Symbols.ArrowBack, "Volver", onClick = actions.onBack)
        Text(title, Modifier.weight(1f), Future.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(shadow = legible))
        if (place != null) Text(place, Modifier.padding(start = 8.dp), Future.Text, maxLines = 1, style = MaterialTheme.typography.bodySmall.copy(shadow = legible))
    }
    Box(
        Modifier.align(Alignment.BottomCenter).onSizeChanged { onBarHeight(it.height) }
            .windowInsetsPadding(playerInsets(fullscreen).only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(BAR_MARGIN),
    ) {
        CinemaSurface(opacity, Modifier.widthIn(max = BAR_WIDTH).fillMaxWidth().watched(onUse)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                if (wide) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayerTime(state.positionMs); Seek(state, actions, Modifier.weight(1f)); PlayerTime(state.durationMs)
                    }
                    Box(Modifier.fillMaxWidth()) {
                        VolumeButton(silent, actions.onVolume, Modifier.align(Alignment.CenterStart))
                        Transport(state, jumpSeconds, actions, Modifier.align(Alignment.Center), Arrangement.spacedBy(12.dp))
                        Row(Modifier.align(Alignment.CenterEnd)) { ScreenButtons(fullscreen, actions) }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).padding(start = 8.dp), Arrangement.spacedBy(6.dp)) {
                            PlayerTime(state.positionMs); Text("/", color = Future.TextMuted, style = MaterialTheme.typography.labelLarge); PlayerTime(state.durationMs, muted = true)
                        }
                        VolumeButton(silent, actions.onVolume); ScreenButtons(fullscreen, actions)
                    }
                    Seek(state, actions)
                    Transport(state, jumpSeconds, actions, Modifier.align(Alignment.CenterHorizontally).widthIn(max = 380.dp).fillMaxWidth(), Arrangement.SpaceEvenly)
                }
            }
        }
    }
}

@Composable
private fun Seek(state: PlaybackState, actions: ControlActions, modifier: Modifier = Modifier) = CinemaSeekBar(
    state.positionMs, state.durationMs, state.loop.a, state.loop.b, { actions.onSeek(it, false) }, { actions.onSeek(it, true) }, {}, modifier,
) { SeekBubble(it) }

@Composable
private fun Transport(state: PlaybackState, jump: Int, actions: ControlActions, modifier: Modifier, spacing: Arrangement.Horizontal) = Row(modifier, spacing, Alignment.CenterVertically) {
    CinemaButton(Symbols.SkipPreviousFill, "Video anterior", enabled = actions.onPrevious != null) { actions.onPrevious?.invoke() }
    JumpButton(jump, false) { actions.onJump(false) }
    PlayPauseButton(state.playing, onClick = actions.onToggle)
    JumpButton(jump, true) { actions.onJump(true) }
    CinemaButton(Symbols.SkipNextFill, "Video siguiente", enabled = actions.onNext != null) { actions.onNext?.invoke() }
}

@Composable
private fun VolumeButton(silent: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) =
    CinemaButton(if (silent) Symbols.VolumeOff else Symbols.VolumeUp, "Volumen", modifier, onClick = onClick)

@Composable
private fun ScreenButtons(fullscreen: Boolean, actions: ControlActions) {
    CinemaButton(Symbols.Settings, "Configuración", onClick = actions.onSettings)
    CinemaButton(if (fullscreen) Symbols.FullscreenExit else Symbols.Fullscreen, if (fullscreen) "Salir de pantalla completa" else "Pantalla completa", onClick = actions.onFullscreen)
}

/** El volumen es el multimedia del móvil; el botón solo calla el reproductor. */
@Composable
internal fun VolumePanel(volume: VolumeControl, modifier: Modifier = Modifier, onTouched: () -> Unit) = CinemaPanel(modifier.widthIn(max = 400.dp).fillMaxWidth()) {
    // El sistema solo tiene unos pocos pasos: mientras se arrastra, el control sigue al dedo.
    var finger by remember { mutableStateOf<Float?>(null) }
    val shown = finger ?: volume.now.shown
    Row(Modifier.padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val silent = volume.now.isSilent
        CinemaButton(if (silent) Symbols.VolumeOff else Symbols.VolumeUp, if (silent) "Activar sonido" else "Silenciar") { volume.toggle(); onTouched() }
        CinemaSlider(shown, "Nivel de volumen", { finger = it; volume.drag(it); onTouched() }, { finger = null; volume.settle(); onTouched() }, Modifier.weight(1f))
        Text(percent(shown), Modifier.padding(start = 8.dp).widthIn(min = 44.dp), maxLines = 1, style = MaterialTheme.typography.labelLarge)
    }
}
