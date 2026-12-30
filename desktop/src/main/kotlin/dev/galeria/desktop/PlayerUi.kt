package dev.galeria.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.player.AspectMode
import dev.galeria.core.model.player.RepeatMode
import dev.galeria.core.model.player.VideoId
import dev.galeria.core.model.player.indexAfterEnd
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Rect as SkRect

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

/** El fotograma se lee aquí y al dibujar, nunca se guarda: el anterior se cierra en cuanto llega otro. */
@Composable
private fun PreviewImage(preview: SeekPreview) {
    val now = preview.frame ?: return
    Canvas(Modifier.size(now.width.dp, now.height.dp).semantics { contentDescription = "Vista previa" }) {
        val image = preview.frame ?: return@Canvas
        drawIntoCanvas { it.nativeCanvas.drawImageRect(image, SkRect.makeWH(image.width.toFloat(), image.height.toFloat()), SkRect.makeWH(size.width, size.height), null) }
    }
}

private val appear = fadeIn(tween(160))
private val vanish = fadeOut(tween(220))

/** Avisa de si el cursor está encima o hay un botón pulsado, incluso si se arrastra fuera. */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.watch(onOver: (Boolean) -> Unit, onHeld: (Boolean) -> Unit) = onPointerEvent(PointerEventType.Enter) { onOver(true) }.onPointerEvent(PointerEventType.Exit) { onOver(false) }
    .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { onHeld(true) }.onPointerEvent(PointerEventType.Release, PointerEventPass.Initial) { onHeld(false) }

/** Nombre y atajo del botón al pasar el ratón. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Hinted(hint: String, content: @Composable () -> Unit) = TooltipArea({ Tip(hint) }, content = content)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(app: AppModel, item: MediaEntry, keys: Keys, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    val created = remember { runCatching { PlayerController(scope, app.config.volume, silentPlayback, app.config.lastVolume) } }
    val player = created.getOrNull() ?: return Note(created.exceptionOrNull()?.message ?: "No se pudo iniciar el reproductor")
    val preview = remember { SeekPreview(scope) }
    val videos = app.queue.filter { it.isVideo }
    val index = videos.indexOfFirst { it.uri == item.uri }
    val state = player.state
    var repeat by remember { mutableStateOf(RepeatMode.OFF) }
    var aspect by remember { mutableStateOf(AspectMode.FIT) }
    var tab by remember { mutableStateOf<PlayerTab?>(null) }
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var touches by remember { mutableStateOf(0) }
    var overBar by remember { mutableStateOf(false) }
    var overTitle by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    /** Compose repite el último movimiento cuando algo cambia de sitio: sin comparar, los controles volverían al ocultarse. */
    var pointer by remember { mutableStateOf(Offset.Unspecified) }
    var barHeight by remember { mutableStateOf(0) }
    var resumedAt by remember { mutableStateOf<Long?>(null) }
    val jump = app.settings.player.doubleTapSeconds
    fun step(by: Int) { videos.getOrNull(index + by)?.let(app::show) }
    fun touched() { controls = true; touches++ }

    // ---- Posición guardada

    /** El video al que pertenece [state]. Al cambiar de uno a otro, [item] ya es el nuevo y el motor sigue con el anterior. */
    var loaded by remember { mutableStateOf<MediaEntry?>(null) }
    /** Archivo que se soltó para renombrarlo o borrarlo, y dónde iba. */
    var released by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var renamed by remember { mutableStateOf(false) }
    var jumps by remember { mutableStateOf(0) }
    /** Cómo anotar la posición de ahora, o null si el motor aún no ha dado una real. */
    fun mark(): (() -> Unit)? {
        val video = loaded ?: return null
        val now = player.state
        if (!now.ready) return null
        return { app.resume.record(VideoId(video.uri, video.sizeBytes, video.modifiedSeconds), if (now.ended && !player.atLoopEnd) now.durationMs else now.positionMs, now.durationMs) }
    }
    suspend fun save() { mark()?.let { withContext(Dispatchers.IO) { it() } } }
    fun seekTo(ms: Long) { player.seekTo(ms); jumps++ }
    fun seekBy(seconds: Int) = seekTo(player.state.positionMs + seconds * 1000L)

    /** Con una operación de archivo en marcha no se abre: impediría moverlo. */
    fun peek(ms: Long) { if (app.busy == null && state.ready) preview.show(item.uri, ms, if (state.height > 0) state.width.toFloat() / state.height else 0f) }

    DisposableEffect(player) {
        val release: suspend () -> Unit = {
            save()
            released = loaded?.let { it.uri to player.state.positionMs }
            loaded = null
            preview.unload()
            player.unload()
        }
        app.releaseFile = release
        onDispose {
            if (app.releaseFile === release) app.releaseFile = null
            mark()?.invoke() // se espera a que quede escrito: la app puede estar cerrándose
            preview.close()
            player.close()
        }
    }
    LaunchedEffect(item.uri, app.reopen) {
        save()
        val before = released?.takeIf { renamed || it.first == item.uri }?.second
        released = null; renamed = false
        val start = before ?: app.resume.startFor(VideoId(item.uri, item.sizeBytes, item.modifiedSeconds))
        resumedAt = start.takeIf { before == null && it > 0 }
        player.open(item.uri, startMs = start)
        loaded = item
        touched()
    }
    LaunchedEffect(loaded, state.playing) { do { save(); delay(5_000) } while (player.state.playing) }
    LaunchedEffect(jumps) { delay(500); save() }
    LaunchedEffect(resumedAt, state.ready) { if (resumedAt != null && state.ready) { delay(8_000); resumedAt = null } }

    LaunchedEffect(app.settings.player.subtitles) { player.style(app.settings.player.subtitles) }
    SideEffect {
        player.onEnded = {
            if (!player.atLoopEnd) indexAfterEnd(index, videos.size, repeat, app.settings.player.autoplayNext)?.let { next -> if (next == index) { player.seekTo(0); player.play() } else app.show(videos[next]) }
        }
    }

    // ---- Cuándo se ven los controles

    /** Las esperas de un instante no cuentan: un bucle corto las repite sin parar. */
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading) { if (state.loading) { delay(400); waiting = true } else waiting = false }
    val shown = !state.playing || state.problem != null || tab != null || menuAt != null || renaming
    val kept = waiting || overBar || overTitle || held || app.busy != null
    LaunchedEffect(touches, shown, kept) { if (shown) controls = true else if (!kept) { delay(2_500); controls = false } }

    OnKeys(keys) { e ->
        if (renaming) return@OnKeys false
        when (e.key) {
            Key.Spacebar, Key.K -> player.toggle()
            Key.DirectionRight -> seekBy(jump)
            Key.DirectionLeft -> seekBy(-jump)
            Key.DirectionUp -> player.changeVolume(player.volume + 5)
            Key.DirectionDown -> player.changeVolume(player.volume - 5)
            Key.N, Key.PageDown -> step(1)
            Key.P, Key.PageUp -> step(-1)
            Key.M -> player.toggleMute()
            Key.I -> tab = if (tab == PlayerTab.INFO) null else PlayerTab.INFO
            Key.F2 -> { player.pause(); renaming = true }
            Key.C -> if (e.isCtrlPressed) app.copy(item) else return@OnKeys false
            Key.F, Key.F11 -> onFullscreen(!fullscreen)
            Key.Delete -> app.moveToTrash(item)
            Key.Escape -> if (menuAt != null) menuAt = null else if (tab != null) tab = null else if (fullscreen) onFullscreen(false) else app.back()
            else -> return@OnKeys false
        }
        touched()
        true
    }
    DisposableEffect(Unit) { onDispose { app.configure { it.copy(volume = player.volume, lastVolume = player.volumeLevel.last) } } }

    // Una sola lista para el panel y el clic derecho: así ninguno se queda sin una opción.
    val reproduction = listOf(
        PlayerOption(Symbols.Speed, "Velocidad", "%.2fx".format(state.speed), PlayerTab.SPEED),
        PlayerOption(Symbols.Subtitles, "Subtítulos", state.tracks.firstOrNull { it.type == "sub" && it.selected }?.label ?: "No", PlayerTab.SUBTITLES),
        PlayerOption(Symbols.MusicNote, "Audio", state.tracks.firstOrNull { it.type == "audio" && it.selected }?.label ?: "No", PlayerTab.AUDIO),
        PlayerOption(Symbols.AspectRatio, "Aspecto", aspect.label, PlayerTab.ASPECT),
        PlayerOption(if (repeat == RepeatMode.ONE) Symbols.RepeatOne else Symbols.Repeat, "Repetir", when (repeat) { RepeatMode.OFF -> "No"; RepeatMode.ONE -> "Este video"; RepeatMode.LIST -> "Toda la lista" }) {
            repeat = RepeatMode.entries[(repeat.ordinal + 1) % RepeatMode.entries.size]; player.setRepeatOne(repeat == RepeatMode.ONE)
        },
        PlayerOption(Symbols.ArrowRange, if (player.loop.isActive) "Quitar bucle A-B" else if (player.loop.a != null) "Marcar final (B)" else "Repetir un tramo: marcar inicio (A)") { player.cycleLoop() },
        PlayerOption(Symbols.PlayCircle, "Siguiente video automático", checked = app.settings.player.autoplayNext) { app.update { it.copy(player = it.player.copy(autoplayNext = !it.player.autoplayNext)) } },
        PlayerOption(Symbols.Info, "Información", tab = PlayerTab.INFO),
    )
    val file = listOf(
        PlayerOption(Symbols.ContentCopy, "Copiar para compartir", closes = true) { app.copy(item) },
        PlayerOption(Symbols.FolderOpen, "Mostrar en su carpeta", closes = true) { app.reveal(item) },
        PlayerOption(Symbols.ContentCut, "Recortar", closes = true) { onFullscreen(false); app.go(Screen.Trim(item)) },
        PlayerOption(Symbols.Edit, "Renombrar", closes = true) { player.pause(); renaming = true },
        PlayerOption(Symbols.Delete, "Borrar", closes = true, danger = true) { app.moveToTrash(item) },
    )

    AppTheme(app.settings, dark = true) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Color.Black).pointerHoverIcon(if (controls) PointerIcon.Default else hiddenPointer)
                .onPointerEvent(PointerEventType.Move) { e -> e.changes.first().position.let { if (it != pointer) { pointer = it; touched() } } }
                .onPointerEvent(PointerEventType.Scroll) { e -> if (tab == null && menuAt == null) { player.changeVolume(player.volume - (e.changes.first().scrollDelta.y * 5).toInt()); touched() } },
        ) {
            val wide = maxWidth >= 760.dp
            val narrow = maxWidth < 560.dp // no caben todos los botones en una fila
            val area = maxHeight
            val density = LocalDensity.current
            val barSpace = with(density) { barHeight.toDp() } + BAR_MARGIN
            val covered = if (controls && area.value > 0) barSpace / area else 0f
            LaunchedEffect(covered) { player.raiseSubtitles(covered) }

            VideoSurface(
                player,
                Modifier.fillMaxSize().onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { e -> if (e.button == PointerButton.Secondary) { menuAt = e.changes.first().position; e.changes.forEach { it.consume() } } }
                    .pointerInput(player) { detectTapGestures(onDoubleTap = { onFullscreen(!fullscreen) }) { player.toggle(); touched() } },
            )
            LoadingRing(state.loading && state.problem == null, Modifier.align(Alignment.Center))
            if (tab != null) Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { tab = null })

            AnimatedVisibility(controls, enter = appear, exit = vanish) {
                TitleRow(item.name, if (index >= 0) "${index + 1} de ${videos.size}" else null, Modifier.watch({ overTitle = it }, { held = it })) { onFullscreen(false); app.back() }
            }
            state.problem?.let { problem ->
                ErrorCard(problem, player::retry, if (index in 0 until videos.lastIndex) ({ step(1) }) else null, { onFullscreen(false); app.back() }, Modifier.align(Alignment.Center))
            }
            AnimatedVisibility(controls, Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp).padding(bottom = BAR_MARGIN), enter = appear, exit = vanish) {
                CinemaSurface(app.settings.activeProfile.hudOpacity, Modifier.widthIn(max = BAR_WIDTH).fillMaxWidth().onSizeChanged { barHeight = it.height }.watch({ overBar = it }, { held = it })) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PlayerTime(state.positionMs)
                            CinemaSeekBar(
                                state.positionMs, state.durationMs, player.loop.a, player.loop.b,
                                onDrag = { player.seekTo(it, exact = false); peek(it); touched() }, onDrop = { seekTo(it); touched() }, onHover = { at -> if (at != null) peek(at) }, Modifier.weight(1f),
                            ) { ms -> SeekBubble(ms, if (preview.frame == null) null else ({ PreviewImage(preview) })) }
                            PlayerTime(state.durationMs)
                        }
                        Box(Modifier.fillMaxWidth()) {
                            val sides = Modifier.padding(top = if (narrow) 56.dp else 0.dp) // el alto del botón de reproducir
                            Row(sides.align(if (narrow) Alignment.TopStart else Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                                val muted = player.volume == 0
                                Hinted(if (muted) "Activar sonido  ·  M" else "Silenciar  ·  M") { CinemaButton(if (muted) Symbols.VolumeOff else Symbols.VolumeUp, if (muted) "Activar sonido" else "Silenciar", onClick = player::toggleMute) }
                                if (wide) CinemaSlider(player.volume / 100f, "Volumen", { player.dragVolume((it * 100).roundToInt()); touched() }, player::settleVolume, Modifier.width(110.dp))
                            }
                            Row(Modifier.align(if (narrow) Alignment.TopCenter else Alignment.Center), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                Hinted("Video anterior  ·  P") { CinemaButton(Symbols.SkipPreviousFill, "Video anterior", enabled = index > 0) { step(-1) } }
                                Hinted("Retroceder $jump s  ·  ←") { JumpButton(jump, false) { seekBy(-jump); touched() } }
                                Hinted("${if (state.playing) "Pausar" else "Reproducir"}  ·  Espacio") { PlayPauseButton(state.playing) { player.toggle(); touched() } }
                                Hinted("Avanzar $jump s  ·  →") { JumpButton(jump, true) { seekBy(jump); touched() } }
                                Hinted("Video siguiente  ·  N") { CinemaButton(Symbols.SkipNextFill, "Video siguiente", enabled = index in 0 until videos.lastIndex) { step(1) } }
                            }
                            Row(sides.align(if (narrow) Alignment.TopEnd else Alignment.CenterEnd)) {
                                Hinted("Configuración") { CinemaButton(Symbols.Settings, "Configuración") { tab = if (tab == null) PlayerTab.HOME else null } }
                                val screen = if (fullscreen) "Salir de pantalla completa" else "Pantalla completa"
                                Hinted("$screen  ·  F") { CinemaButton(if (fullscreen) Symbols.FullscreenExit else Symbols.Fullscreen, screen) { onFullscreen(!fullscreen) } }
                            }
                        }
                    }
                }
            }
            // Encima de la barra y alineado con ella, aunque la barra esté oculta.
            Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp).padding(bottom = barSpace + 8.dp).widthIn(max = BAR_WIDTH).fillMaxWidth()) {
                Column(Modifier.align(Alignment.BottomStart), Arrangement.spacedBy(8.dp)) {
                    AnimatedVisibility(controls && player.loop.a != null, enter = appear, exit = vanish) { LoopPill(if (player.loop.isActive) "Quitar A-B" else "Marcar B") { player.cycleLoop(); touched() } }
                    resumedAt?.takeIf { state.ready && tab == null }?.let { at -> ResumeNotice(at, { resumedAt = null }, { resumedAt = null; seekTo(0) }) }
                }
                tab?.let { now ->
                    CinemaPanel(Modifier.align(Alignment.BottomEnd).width(340.dp).heightIn(max = (area - barSpace - TITLE_HEIGHT - 8.dp).coerceAtLeast(160.dp))) {
                        PlayerPanel(now, { tab = it }, reproduction, file, app, item, player, aspect, { aspect = it; player.setAspect(it) })
                    }
                }
            }
            MenuAt(menuAt, { menuAt = null }) {
                @Composable fun Group(title: String, options: List<PlayerOption>) {
                    MenuTitle(title)
                    for (o in options) MenuOption(o.icon, o.label, o.checked?.let { if (it) "Sí" else "No" } ?: o.value, danger = o.danger) { menuAt = null; if (o.tab != null) tab = o.tab else o.action() }
                }
                Group("Reproducción", reproduction); MenuLine(); Group("Archivo", file)
            }
        }
    }
    if (renaming) RenameDialog(item, { renamed = true; renaming = false; app.rename(item, it) }) { renaming = false }
}

/** Para leer el título sobre un video claro. */
private val legible = Shadow(Color.Black, blurRadius = 8f)
private val BAR_WIDTH = 980.dp
private val BAR_MARGIN = 20.dp
private val TITLE_HEIGHT = 64.dp

@Composable
private fun TitleRow(name: String, place: String?, modifier: Modifier, onBack: () -> Unit) = CompositionLocalProvider(LocalContentColor provides Future.Text) {
    Row(Modifier.fillMaxWidth().background(topShade).then(modifier).height(TITLE_HEIGHT).padding(start = 8.dp, end = 24.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Hinted("Volver  ·  Esc") { CinemaButton(Symbols.ArrowBack, "Volver", onClick = onBack) }
        Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(shadow = legible))
        if (place != null) Text(place, maxLines = 1, style = MaterialTheme.typography.bodySmall.copy(shadow = legible))
    }
}
