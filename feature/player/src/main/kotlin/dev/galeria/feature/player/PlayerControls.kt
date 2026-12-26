package dev.galeria.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.Future
import dev.galeria.core.designsystem.FutureMenu
import dev.galeria.core.designsystem.MenuLine
import dev.galeria.core.designsystem.MenuOption
import dev.galeria.core.designsystem.MenuTitle
import dev.galeria.core.designsystem.SubtitleStyleEditor
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.accentText
import dev.galeria.core.designsystem.formatTime
import dev.galeria.core.model.player.PlaybackSpeed
import dev.galeria.core.model.player.RepeatMode
import dev.galeria.core.model.settings.SubtitleStyle
import dev.galeria.core.model.settings.UiProfile
import dev.galeria.media.player.PlaybackState
import dev.galeria.media.player.PlayerEngine
import dev.galeria.media.player.TrackKind
import java.util.Locale

/** Opción del menú que actúa sobre el archivo, no sobre la reproducción. */
internal class FileOption(val icon: ImageVector, val label: String, val danger: Boolean = false, val action: () -> Unit)

internal enum class Panel { AUDIO, SUBTITLES, SPEED }

private fun formatSpeed(v: Float) = String.format(Locale.ROOT, "%.2fx", v)

/** Abajo solo lo imprescindible; el resto de opciones se despliega desde los tres puntos. */
@Composable
internal fun PlayerControls(
    title: String, state: PlaybackState, profile: UiProfile, engine: PlayerEngine, fill: Boolean,
    onBack: () -> Unit, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?, onMenu: (Boolean) -> Unit,
    onPanel: (Panel) -> Unit, onLock: () -> Unit, onFit: () -> Unit, onRotate: () -> Unit, onTouched: () -> Unit,
    fileOptions: List<FileOption>, repeat: RepeatMode, onRepeat: () -> Unit,
) {
    val shade = Color.Black.copy(alpha = profile.hudOpacity.coerceIn(0f, 1f))
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(shade, Color.Transparent)))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Control(Symbols.ArrowBack, "Volver", onClick = onBack)
                Text(title, Modifier.weight(1f).padding(end = 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(12.dp).widthIn(max = 760.dp).fillMaxWidth()
                    .background(Future.Ink.copy(alpha = profile.hudOpacity.coerceIn(0f, 1f)), MaterialTheme.shapes.extraLarge)
                    .border(1.dp, Color.White.copy(alpha = 0.08f), MaterialTheme.shapes.extraLarge).padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                SeekBar(state, engine, onTouched)
                Box(Modifier.fillMaxWidth().height(64.dp)) {
                    // Solo mientras se usa el bucle, para marcar B sin volver a abrir el menú.
                    if (state.loop.a != null) TextButton({ engine.cycleLoop(); onTouched() }, Modifier.align(Alignment.CenterStart)) {
                        Text(if (state.loop.isActive) "Quitar A-B" else "Marcar B", color = MaterialTheme.colorScheme.accentText)
                    }
                    Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        Skip(Symbols.SkipPreviousFill, "Video anterior", onPrevious)
                        PlayButton(state) { engine.togglePlay(); onTouched() }
                        Skip(Symbols.SkipNextFill, "Video siguiente", onNext)
                    }
                    MoreMenu(state, engine, fill, fileOptions, repeat, onRepeat, onMenu, onPanel, onLock, onFit, onRotate, Modifier.align(Alignment.CenterEnd))
                }
            }
        }
    }
}

@Composable
private fun Control(icon: ImageVector, label: String, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, label, tint = Color.White) }

@Composable
private fun Skip(icon: ImageVector, label: String, onClick: (() -> Unit)?) = IconButton(onClick ?: {}, enabled = onClick != null) {
    Icon(icon, label, Modifier.size(36.dp), Color.White.copy(alpha = if (onClick != null) 1f else 0.35f))
}

@Composable
private fun PlayButton(state: PlaybackState, onClick: () -> Unit) =
    FilledIconButton(onClick, Modifier.size(56.dp), colors = IconButtonDefaults.filledIconButtonColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)) {
        if (state.isBuffering) CircularProgressIndicator(Modifier.size(28.dp), LocalContentColor.current, strokeWidth = 3.dp)
        else Icon(if (state.isPlaying) Symbols.PauseFill else Symbols.PlayArrowFill, if (state.isPlaying) "Pausar" else "Reproducir", Modifier.size(32.dp))
    }

@Composable
private fun MoreMenu(
    state: PlaybackState, engine: PlayerEngine, fill: Boolean, fileOptions: List<FileOption>, repeat: RepeatMode, onRepeat: () -> Unit, onMenu: (Boolean) -> Unit, onPanel: (Panel) -> Unit,
    onLock: () -> Unit, onFit: () -> Unit, onRotate: () -> Unit, modifier: Modifier,
) {
    var open by remember { mutableStateOf(false) }
    fun show(value: Boolean) { open = value; onMenu(value) }
    Box(modifier) {
        Control(Symbols.MoreVert, "Más opciones") { show(true) }
        FutureMenu(open, { show(false) }) {
            @Composable fun Option(icon: ImageVector, label: String, value: String? = null, danger: Boolean = false, action: () -> Unit) =
                MenuOption(icon, label, value, danger) { show(false); action() }
            MenuTitle("Reproducción")
            Option(Symbols.Subtitles, "Subtítulos") { onPanel(Panel.SUBTITLES) }
            Option(Symbols.MusicNote, "Pista de audio") { onPanel(Panel.AUDIO) }
            Option(Symbols.Speed, "Velocidad", formatSpeed(state.speed)) { onPanel(Panel.SPEED) }
            val (icon, value) = when (repeat) {
                RepeatMode.OFF -> Symbols.Repeat to "No"
                RepeatMode.ONE -> Symbols.RepeatOne to "Este video"
                RepeatMode.LIST -> Symbols.Repeat to "Toda la lista"
            }
            Option(icon, "Repetir", value, action = onRepeat)
            Option(Symbols.ArrowRange, when { state.loop.isActive -> "Quitar bucle A-B"; state.loop.a != null -> "Marcar final (B)"; else -> "Repetir un tramo: marcar inicio (A)" }, action = engine::cycleLoop)
            Option(Symbols.AspectRatio, if (fill) "Ajustar a la pantalla" else "Llenar la pantalla", action = onFit)
            Option(Symbols.ScreenRotationAlt, "Girar pantalla", action = onRotate)
            Option(Symbols.Lock, "Bloquear pantalla", action = onLock)
            if (fileOptions.isNotEmpty()) { MenuLine(); MenuTitle("Archivo") }
            fileOptions.forEach { Option(it.icon, it.label, danger = it.danger, action = it.action) }
        }
    }
}

@Composable
private fun SeekBar(state: PlaybackState, engine: PlayerEngine, onTouched: () -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(1).toFloat()
    val shown = dragging ?: state.positionMs.toFloat()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(formatTime(shown.toLong()), style = MaterialTheme.typography.labelMedium)
        Box(Modifier.weight(1f), Alignment.Center) {
            Slider(
                shown.coerceIn(0f, duration),
                { dragging = it; engine.seekTo(it.toLong(), exact = false); onTouched() },
                valueRange = 0f..duration, enabled = state.durationMs > 0,
                colors = SliderDefaults.colors(inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
                onValueChangeFinished = { dragging?.let { engine.seekTo(it.toLong()) }; dragging = null },
            )
            val mark = MaterialTheme.colorScheme.accentText
            Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                for (ms in listOfNotNull(state.loop.a, state.loop.b)) {
                    val x = ms / duration * size.width
                    drawLine(mark, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
                }
            }
        }
        Text(formatTime(state.durationMs), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun SidePanel(
    panel: Panel, state: PlaybackState, engine: PlayerEngine, subtitleStyle: SubtitleStyle,
    onSubtitleStyle: (SubtitleStyle) -> Unit, onAddSubtitle: () -> Unit, onDismiss: () -> Unit,
) {
    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = onDismiss)) {
        Surface(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().widthIn(max = 340.dp).fillMaxWidth(0.85f)
                .clickable(interactionSource = null, indication = null) {},
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(8.dp)) {
                when (panel) {
                    Panel.AUDIO -> {
                        Text("Pista de audio", style = MaterialTheme.typography.titleMedium)
                        val tracks = state.tracks.filter { it.kind == TrackKind.AUDIO }
                        if (tracks.isEmpty()) Text("Este video no tiene audio compatible")
                        tracks.forEach { t -> Choice(t.label, t.selected) { engine.select(t) } }
                    }
                    Panel.SUBTITLES -> {
                        val tracks = state.tracks.filter { it.kind == TrackKind.SUBTITLE }
                        Text("Subtítulos", style = MaterialTheme.typography.titleMedium)
                        Choice("Desactivados", tracks.none { it.selected }) { engine.disableSubtitles() }
                        tracks.forEach { t -> Choice(t.label, t.selected) { engine.select(t) } }
                        OutlinedButton(onAddSubtitle) { Text("Abrir archivo (.srt, .ass, .vtt)") }
                        Text("Sincronización: ${"%+d".format(Locale.ROOT, state.subtitleDelayMs)} ms", style = MaterialTheme.typography.titleSmall)
                        Text("Positivo retrasa los subtítulos; negativo los adelanta.", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (step in listOf(-500L, -50L, 50L, 500L)) TextButton({ engine.setSubtitleDelay(state.subtitleDelayMs + step) }, Modifier.weight(1f)) {
                                Text("%+d".format(Locale.ROOT, step), maxLines = 1, softWrap = false)
                            }
                        }
                        TextButton({ engine.setSubtitleDelay(0) }) { Text("Restablecer") }
                        Text("Aspecto", style = MaterialTheme.typography.titleSmall)
                        SubtitleStyleEditor(subtitleStyle, onSubtitleStyle)
                    }
                    Panel.SPEED -> {
                        Text("Velocidad: ${formatSpeed(state.speed)}", style = MaterialTheme.typography.titleMedium)
                        Slider(state.speed, engine::setSpeed, valueRange = PlaybackSpeed.MIN..PlaybackSpeed.MAX)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ engine.setSpeed(state.speed - 0.05f) }) { Text("−0.05") }
                            OutlinedButton({ engine.setSpeed(state.speed + 0.05f) }) { Text("+0.05") }
                        }
                        PlaybackSpeed.shortcuts.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { v -> FilterChip(state.speed == v, { engine.setSpeed(v) }, { Text(formatSpeed(v)) }) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Text(label)
    }
}
