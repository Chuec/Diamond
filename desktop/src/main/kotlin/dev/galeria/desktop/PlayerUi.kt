package dev.galeria.desktop

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.player.PlaybackSpeed
import dev.galeria.core.model.player.RepeatMode
import dev.galeria.core.model.player.indexAfterEnd
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage
import kotlin.math.min
import kotlinx.coroutines.delay
import org.jetbrains.skia.Rect as SkRect

private enum class Panel { SUBTITLES, AUDIO, SPEED, DETAILS }

internal val hiddenPointer = PointerIcon(Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), Point(0, 0), "oculto"))

/** Las pruebas de interfaz la activan para no hacer ruido. */
var silentPlayback = false

/** Dónde pintar un fotograma. Al cambiar el tamaño, el último aún tiene la forma anterior: se centra en vez de estirarlo. */
internal fun fitted(w: Int, h: Int, areaW: Float, areaH: Float): SkRect {
    val scale = min(areaW / w, areaH / h)
    val dw = areaW - w * scale; val dh = areaH - h * scale
    // Menos de dos puntos es solo redondeo de la medida.
    return if (dw < 2 && dh < 2) SkRect.makeWH(areaW, areaH) else SkRect.makeXYWH(dw / 2, dh / 2, w * scale, h * scale)
}

/** Muestra los fotogramas tal como los entrega el reproductor. */
@Composable
fun VideoSurface(player: PlayerController, modifier: Modifier) = Canvas(modifier.onSizeChanged { s ->
    // Por encima de este tamaño, pintar por software deja de ser fluido; la pantalla amplía el resto.
    val scale = min(1f, 2560f / maxOf(s.width, 1))
    player.resize((s.width * scale).toInt(), (s.height * scale).toInt())
}) {
    val image = player.frame ?: return@Canvas
    drawIntoCanvas { it.nativeCanvas.drawImageRect(image, SkRect.makeWH(image.width.toFloat(), image.height.toFloat()), fitted(image.width, image.height, size.width, size.height), null) }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(app: AppModel, item: MediaEntry, keys: Keys, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    val created = remember { runCatching { PlayerController(scope, app.config.volume, silentPlayback) } }
    val player = created.getOrNull() ?: return Note(created.exceptionOrNull()?.message ?: "No se pudo iniciar el reproductor")
    val videos = app.queue.filter { it.isVideo }
    val index = videos.indexOfFirst { it.uri == item.uri }
    val state = player.state
    var repeat by remember { mutableStateOf(RepeatMode.OFF) }
    var fill by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var menu by remember { mutableStateOf(false) }
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var touches by remember { mutableStateOf(0) }
    val jump = app.settings.player.doubleTapSeconds * 1000L
    fun step(by: Int) { videos.getOrNull(index + by)?.let(app::show) }
    fun touched() { controls = true; touches++ }

    DisposableEffect(player) {
        val release: suspend () -> Unit = player::unload
        app.releaseFile = release
        onDispose { if (app.releaseFile === release) app.releaseFile = null; player.close() }
    }
    var resumeAt by remember { mutableStateOf(0L) }
    LaunchedEffect(item.uri, app.reopen) { player.open(item.uri, startMs = resumeAt); resumeAt = 0; touched() }
    LaunchedEffect(app.settings.player.subtitles) { player.style(app.settings.player.subtitles) }
    SideEffect {
        player.onEnded = {
            indexAfterEnd(index, videos.size, repeat)?.let { next -> if (next == index) { player.seekTo(0); player.play() } else app.show(videos[next]) }
        }
    }
    val pinned = !state.playing || panel != null || menu || menuAt != null || renaming
    LaunchedEffect(touches, pinned) { if (!pinned) { delay(2_500); controls = false } else controls = true }
    LaunchedEffect(controls) { player.raiseSubtitles(if (controls) 0.18f else 0f) }

    OnKeys(keys) { e ->
        if (renaming) return@OnKeys false
        when (e.key) {
            Key.Spacebar, Key.K -> player.toggle()
            Key.DirectionRight -> player.seekBy(jump)
            Key.DirectionLeft -> player.seekBy(-jump)
            Key.DirectionUp -> player.changeVolume(player.volume + 5)
            Key.DirectionDown -> player.changeVolume(player.volume - 5)
            Key.N, Key.PageDown -> step(1)
            Key.P, Key.PageUp -> step(-1)
            Key.M -> player.changeVolume(if (player.volume == 0) 100 else 0)
            Key.I -> panel = if (panel == Panel.DETAILS) null else Panel.DETAILS
            Key.F2 -> { player.pause(); renaming = true }
            Key.C -> if (e.isCtrlPressed) app.copy(item) else return@OnKeys false
            Key.F, Key.F11 -> onFullscreen(!fullscreen)
            Key.Delete -> app.moveToTrash(item)
            Key.Escape -> if (panel != null) panel = null else if (fullscreen) onFullscreen(false) else app.back()
            else -> return@OnKeys false
        }
        touched()
        true
    }
    DisposableEffect(Unit) { onDispose { app.configure { it.copy(volume = player.volume) } } }

    val options: @Composable ColumnScope.() -> Unit = {
        val run = { action: () -> Unit -> { menu = false; menuAt = null; action() } }
        MenuTitle("Reproducción")
        MenuOption(Symbols.Subtitles, "Subtítulos", onClick = run { panel = Panel.SUBTITLES })
        MenuOption(Symbols.MusicNote, "Pista de audio", onClick = run { panel = Panel.AUDIO })
        MenuOption(Symbols.Speed, "Velocidad", "%.2fx".format(state.speed), onClick = run { panel = Panel.SPEED })
        MenuOption(if (repeat == RepeatMode.ONE) Symbols.RepeatOne else Symbols.Repeat, "Repetir", when (repeat) { RepeatMode.OFF -> "No"; RepeatMode.ONE -> "Este video"; RepeatMode.LIST -> "Toda la lista" }, onClick = run {
            repeat = RepeatMode.entries[(repeat.ordinal + 1) % RepeatMode.entries.size]; player.setRepeatOne(repeat == RepeatMode.ONE)
        })
        MenuOption(Symbols.ArrowRange, if (player.loop.isActive) "Quitar bucle A-B" else if (player.loop.a != null) "Marcar final (B)" else "Repetir un tramo: marcar inicio (A)", onClick = run { player.cycleLoop() })
        MenuOption(Symbols.AspectRatio, if (fill) "Ajustar a la ventana" else "Llenar la ventana", onClick = run { fill = !fill; player.setAspect(if (fill) dev.galeria.core.model.player.AspectMode.FILL else dev.galeria.core.model.player.AspectMode.FIT) })
        MenuLine(); MenuTitle("Archivo")
        MenuOption(Symbols.Info, "Detalles", "I", onClick = run { panel = Panel.DETAILS })
        MenuOption(Symbols.ContentCopy, "Copiar para compartir", "Ctrl+C", onClick = run { app.copy(item) })
        MenuOption(Symbols.FolderOpen, "Mostrar en su carpeta", onClick = run { app.reveal(item) })
        MenuOption(Symbols.ContentCut, "Recortar", onClick = run { onFullscreen(false); app.go(Screen.Trim(item)) })
        MenuOption(Symbols.Edit, "Renombrar", "F2", onClick = run { player.pause(); renaming = true })
        MenuOption(Symbols.Delete, "Borrar", "Supr", danger = true, onClick = run { app.moveToTrash(item) })
    }

    AppTheme(app.settings, dark = true) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).pointerHoverIcon(if (controls) PointerIcon.Default else hiddenPointer)
                .onPointerEvent(PointerEventType.Move) { touched() }
                .onPointerEvent(PointerEventType.Scroll) { e -> if (panel == null && !menu) { player.changeVolume(player.volume - (e.changes.first().scrollDelta.y * 5).toInt()); touched() } },
        ) {
            VideoSurface(
                player,
                Modifier.fillMaxSize().onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { e -> if (e.button == PointerButton.Secondary) { menuAt = e.changes.first().position; e.changes.forEach { it.consume() } } }
                    .pointerInput(player) { detectTapGestures(onDoubleTap = { onFullscreen(!fullscreen) }) { player.toggle(); touched() } },
            )
            state.error?.let { Text(it, Modifier.align(Alignment.Center), Color.White) }
            AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut()) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.background(topShade)) { Toolbar(item.name, if (index >= 0) "${index + 1} de ${videos.size}" else null, { onFullscreen(false); app.back() }) }
                        Column(
                            Modifier.align(Alignment.BottomCenter).padding(20.dp).widthIn(max = 980.dp).fillMaxWidth()
                                .background(Future.Ink.copy(alpha = app.settings.activeProfile.hudOpacity.coerceIn(0f, 1f)), MaterialTheme.shapes.extraLarge)
                                .border(1.dp, Color.White.copy(alpha = 0.08f), MaterialTheme.shapes.extraLarge).padding(horizontal = 20.dp, vertical = 8.dp),
                        ) {
                            SeekBar(player, ::touched)
                            Box(Modifier.fillMaxWidth().height(60.dp)) {
                                Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                                    ToolButton(if (player.volume == 0) Symbols.VolumeOff else Symbols.VolumeUp, "Silenciar", hint = "M") { player.changeVolume(if (player.volume == 0) 100 else 0) }
                                    Slider(player.volume / 100f, { player.changeVolume((it * 100).toInt()); touched() }, Modifier.width(110.dp), colors = playerSlider())
                                    if (player.loop.a != null) TextButton({ player.cycleLoop() }) { Text(if (player.loop.isActive) "Quitar A-B" else "Marcar B", color = MaterialTheme.colorScheme.accentText) }
                                }
                                Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                                    ToolButton(Symbols.SkipPreviousFill, "Video anterior", enabled = index > 0, hint = "P") { step(-1) }
                                    FilledIconButton(player::toggle, Modifier.size(52.dp), colors = IconButtonDefaults.filledIconButtonColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)) {
                                        Icon(if (state.playing) Symbols.PauseFill else Symbols.PlayArrowFill, if (state.playing) "Pausar" else "Reproducir", Modifier.size(30.dp))
                                    }
                                    ToolButton(Symbols.SkipNextFill, "Video siguiente", enabled = index in 0 until videos.lastIndex, hint = "N") { step(1) }
                                }
                                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                                    ToolButton(if (fullscreen) Symbols.FullscreenExit else Symbols.Fullscreen, "Pantalla completa", hint = "F") { onFullscreen(!fullscreen) }
                                    MoreButton(menu, { menu = it }, options)
                                }
                            }
                        }
                    }
                }
            }
            MenuAt(menuAt, { menuAt = null }, options)
            panel?.let { p -> SidePanel(p, app, item, player) { panel = null } }
        }
    }
    if (renaming) RenameDialog(item, { resumeAt = state.positionMs; renaming = false; app.rename(item, it) }) { renaming = false }
}

@Composable
private fun playerSlider() = SliderDefaults.colors(inactiveTrackColor = Color.White.copy(alpha = 0.25f))

@Composable
private fun SeekBar(player: PlayerController, onTouched: () -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val s = player.state
    val duration = s.durationMs.coerceAtLeast(1).toFloat()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(formatTime((dragging ?: s.positionMs.toFloat()).toLong()), style = MaterialTheme.typography.labelLarge)
        Box(Modifier.weight(1f), Alignment.Center) {
            Slider(
                (dragging ?: s.positionMs.toFloat()).coerceIn(0f, duration), { dragging = it; player.seekTo(it.toLong(), exact = false); onTouched() }, valueRange = 0f..duration, enabled = s.durationMs > 0,
                onValueChangeFinished = { dragging?.let { player.seekTo(it.toLong()) }; dragging = null }, colors = playerSlider(),
            )
            val mark = MaterialTheme.colorScheme.accentText
            Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                for (ms in listOfNotNull(player.loop.a, player.loop.b)) drawLine(mark, Offset(ms / duration * size.width, 0f), Offset(ms / duration * size.width, size.height), 3.dp.toPx())
            }
        }
        Text(formatTime(s.durationMs), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SidePanel(panel: Panel, app: AppModel, item: MediaEntry, player: PlayerController, onClose: () -> Unit) {
    val s = player.state
    Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onClose)) {
        Surface(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(360.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(8.dp)) {
                @Composable fun Choice(label: String, selected: Boolean, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) { RadioButton(selected, onClick); Text(label) }
                when (panel) {
                    Panel.DETAILS -> { Text("Detalles", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium); FileProperties(app, item) }
                    Panel.AUDIO -> {
                        Text("Pista de audio", style = MaterialTheme.typography.titleMedium)
                        val tracks = s.tracks.filter { it.type == "audio" }
                        if (tracks.isEmpty()) Text("Este video no tiene audio")
                        tracks.forEach { t -> Choice(t.label, t.selected) { player.select("audio", t.id) } }
                    }
                    Panel.SUBTITLES -> {
                        Text("Subtítulos", style = MaterialTheme.typography.titleMedium)
                        val tracks = s.tracks.filter { it.type == "sub" }
                        Choice("Desactivados", tracks.none { it.selected }) { player.select("sub", null) }
                        tracks.forEach { t -> Choice(t.label, t.selected) { player.select("sub", t.id) } }
                        OutlinedButton({ chooseFile("Abrir subtítulos")?.let { if (!player.addSubtitle(it)) app.message = "No se pudo abrir ese archivo de subtítulos" } }) { Text("Abrir archivo (.srt, .ass, .vtt)") }
                        Text("Sincronización: ${"%+d".format(s.subtitleDelayMs)} ms", style = MaterialTheme.typography.titleSmall)
                        Row { for (step in listOf(-500L, -50L, 50L, 500L)) TextButton({ player.setSubtitleDelay(s.subtitleDelayMs + step) }) { Text("%+d".format(step)) } }
                        TextButton({ player.setSubtitleDelay(0) }) { Text("Restablecer") }
                        SubtitleStyleEditor(app.settings.player.subtitles) { v -> app.update { it.copy(player = it.player.copy(subtitles = v)) } }
                    }
                    Panel.SPEED -> {
                        Text("Velocidad: ${"%.2f".format(s.speed)}x", style = MaterialTheme.typography.titleMedium)
                        Slider(s.speed, player::setSpeed, valueRange = PlaybackSpeed.MIN..PlaybackSpeed.MAX)
                        Chips(PlaybackSpeed.shortcuts.map { it to "${it}x" }, s.speed, player::setSpeed)
                    }
                }
            }
        }
    }
}
