@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.galeria.feature.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Typeface
import android.media.AudioManager
import android.provider.Settings
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import dev.galeria.core.designsystem.AppTheme
import dev.galeria.core.designsystem.CinemaPanel
import dev.galeria.core.designsystem.ErrorCard
import dev.galeria.core.designsystem.ImmersiveBars
import dev.galeria.core.designsystem.LoadingRing
import dev.galeria.core.designsystem.LoopPill
import dev.galeria.core.designsystem.RenameDialog
import dev.galeria.core.designsystem.ResumeNotice
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.formatTime
import dev.galeria.core.designsystem.hexColor
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.player.AspectMode
import dev.galeria.core.model.player.GestureMath
import dev.galeria.core.model.player.RepeatMode
import dev.galeria.core.model.player.Zone
import dev.galeria.core.model.player.fittedHeight
import dev.galeria.core.model.settings.SubtitleEdge
import dev.galeria.core.model.settings.SubtitleFont
import dev.galeria.core.model.settings.SubtitleStyle
import dev.galeria.core.model.settings.ThemeMode
import dev.galeria.media.player.PlaybackState
import dev.galeria.media.player.PlayerEngine
import dev.galeria.media.player.TrackKind
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private sealed interface Indicator {
    data class Level(val zone: Zone, val value: Float) : Indicator
    data class Message(val text: String) : Indicator
}

@Stable
private class PlayerUi(private val activity: Activity, private val engine: PlayerEngine) : PlayerGestureActions {
    var controls by mutableStateOf(true)
    /** Cambia con cada interacción para reiniciar el temporizador que oculta los controles. */
    var touches by mutableIntStateOf(0)
    var indicator by mutableStateOf<Indicator?>(null)
    var scale by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    var aspect by mutableStateOf(AspectMode.FIT)
    /** Hay un dedo o un cursor sobre los controles. */
    var inUse by mutableStateOf(false)
    var volumeOpen by mutableStateOf(false)
    val volume = VolumeControl(activity, engine)
    var viewport = Offset.Zero
    var jumpSeconds = 5

    private var level: Float? = null
    private var seekStart: Long? = null
    private var seekTarget = 0L

    override val isZoomed get() = scale > 1.01f

    override fun tap() { if (controls && volumeOpen) volumeOpen = false else controls = !controls; touches++ }

    override fun doubleTap(zone: Zone) {
        val ms = jumpSeconds * 1000L
        when (zone) {
            Zone.LEFT -> { engine.seekBy(-ms); indicator = Indicator.Message("−$jumpSeconds s") }
            Zone.RIGHT -> { engine.seekBy(ms); indicator = Indicator.Message("+$jumpSeconds s") }
            Zone.CENTER -> engine.togglePlay()
        }
        touches++
    }

    override fun vertical(zone: Zone, fraction: Float) {
        val next = ((level ?: if (zone == Zone.LEFT) brightness() else volume.now.shown) + fraction).coerceIn(0f, 1f)
        level = next
        if (zone == Zone.LEFT) {
            // Solo afecta a esta ventana; el brillo del sistema no cambia.
            activity.window.attributes = activity.window.attributes.apply { screenBrightness = next.coerceAtLeast(0.01f) }
        } else {
            volume.drag(next)
        }
        indicator = Indicator.Level(zone, next)
    }

    override fun seekDrag(totalDx: Float, width: Float) {
        val duration = engine.state.value.durationMs
        if (duration <= 0) return
        val start = seekStart ?: engine.player.currentPosition.also { seekStart = it }
        seekTarget = (start + GestureMath.seekDelta(totalDx, width, duration)).coerceIn(0, duration)
        engine.seekTo(seekTarget, exact = false)
        val delta = (seekTarget - start) / 1000
        indicator = Indicator.Message("${formatTime(seekTarget)}  (${if (delta >= 0) "+" else "−"}${kotlin.math.abs(delta)} s)")
    }

    override fun transform(zoom: Float, pan: Offset) {
        scale = (scale * zoom).coerceIn(1f, 6f)
        val limit = viewport * ((scale - 1f) / 2f)
        val moved = this.pan * zoom + pan
        this.pan = Offset(moved.x.coerceIn(-limit.x, limit.x), moved.y.coerceIn(-limit.y, limit.y))
    }

    override fun end(committed: Boolean) {
        seekStart?.let { engine.seekTo(if (committed) seekTarget else it) }
        seekStart = null
        if (level != null) volume.settle()
        level = null
        touches++
    }

    private fun brightness(): Float {
        val own = activity.window.attributes.screenBrightness
        return if (own >= 0) own else Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
    }
}

/** Lo que se puede hacer con el archivo que se reproduce, además de verlo. */
class PlayerActions(
    val onShare: (MediaEntry) -> Unit,
    val onTrim: (MediaEntry) -> Unit,
    val onTrash: (MediaEntry) -> Unit,
    val onHide: (MediaEntry) -> Unit,
    /** Se llama antes de abrir el diálogo: puede hacer falta un permiso. */
    val beforeRename: (() -> Unit) -> Unit,
    /** Entrega el archivo con su nombre nuevo antes de que cambie la lista. */
    val onRename: (MediaEntry, String, onRenamed: (MediaEntry) -> Unit) -> Unit,
)

/** Con [actions] nulo se está viendo la zona segura, donde solo cabe sacar el archivo. [busy]: hay una operación con archivos en marcha. */
@Composable
fun PlayerScreen(
    uri: String, videos: List<MediaEntry>, viewModel: PlayerViewModel, details: suspend (MediaEntry) -> List<Pair<String, String>>,
    actions: PlayerActions?, onTakeOut: (MediaEntry) -> Unit, busy: Boolean, onBack: () -> Unit,
) {
    val activity = LocalActivity.current ?: return
    val engine = viewModel.engine
    val state by engine.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val locked by viewModel.locked.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val ui = remember(activity, engine) { PlayerUi(activity, engine) }
    val dark = remember(settings) { settings.copy(theme = settings.theme.copy(mode = ThemeMode.DARK)) }
    ui.jumpSeconds = settings.player.doubleTapSeconds
    var tab by remember { mutableStateOf<PlayerTab?>(null) }
    /** Las barras del sistema no vuelven con los controles. No cambia la orientación. */
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    // Los .srt no tienen un tipo MIME fiable, así que se valida por extensión al abrirlos.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::addSubtitle) }

    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val current = videos.firstOrNull { it.uri == playlist.current }
    val repeat by viewModel.repeat.collectAsStateWithLifecycle()
    val resumedAt by viewModel.resumedAt.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<MediaEntry?>(null) }
    LaunchedEffect(uri, videos) { if (!viewModel.follow(uri, videos)) onBack() }
    LaunchedEffect(playlist.current) { ui.scale = 1f; ui.pan = Offset.Zero; ui.touches++ } // el zoom era del video anterior
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { engine.pause(); viewModel.savePosition() }
    LaunchedEffect(Unit) { engine.wake() } // al volver de recortar
    ImmersiveBars(activity, visible = ui.controls && !locked && !fullscreen)
    PlaybackWindow(activity, keepScreenOn = state.isPlaying)

    // Las teclas del móvil cambian el volumen sin avisar a la app. Con el silencio puesto se mira siempre: subirlo lo quita.
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lifecycle, ui.controls || ui.volume.now.muted) {
        if (ui.controls || ui.volume.now.muted) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { ui.volume.refresh(); delay(300) } }
    }

    /** Las esperas de un instante no cuentan: un bucle corto las repite sin parar. */
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(state.isBuffering) { if (state.isBuffering) { delay(400); waiting = true } else waiting = false }
    val shown = !state.playing || state.problem != null || tab != null || renaming != null || busy
    val kept = waiting || ui.inUse
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(shown) { if (shown) ui.controls = true }
    LaunchedEffect(ui.controls, ui.touches, shown, kept) {
        if (ui.controls && !shown && !kept) {
            val wait = accessibility?.calculateRecommendedTimeoutMillis(3_500, containsIcons = true, containsControls = true) ?: 3_500
            if (wait < Long.MAX_VALUE) { delay(wait); ui.controls = false }
        }
    }
    LaunchedEffect(ui.controls) { if (!ui.controls) ui.volumeOpen = false }
    LaunchedEffect(ui.indicator) { if (ui.indicator != null) { delay(800); ui.indicator = null } }
    LaunchedEffect(message) { if (message != null) { delay(4_000); viewModel.clearMessage() } }
    LaunchedEffect(resumedAt, state.ready) { if (resumedAt != null && state.ready) { delay(8_000); viewModel.dismissResume() } }

    BackHandler(locked || tab != null || ui.volumeOpen) {
        if (!locked) { if (tab != null) tab = if (tab == PlayerTab.HOME) null else PlayerTab.HOME else ui.volumeOpen = false }
    }

    var barHeight by remember { mutableIntStateOf(0) }
    /** Volumen, aviso de retomar y tramo, que van encima de la barra. */
    var extrasHeight by remember { mutableIntStateOf(0) }
    /** Lo que tapa el panel por abajo, en vertical; en horizontal va a un lado. */
    var panelHeight by remember { mutableIntStateOf(0) }
    /** El panel ocupa el sitio de los controles: debajo se transparentarían. */
    val bars = ui.controls && !locked && tab == null
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Las medidas que declara el archivo llegan antes que el primer fotograma: sin ellas se vería estirado un instante.
        val declared = state.facts?.let { f -> f.width?.let { w -> f.height?.let { h -> w.toFloat() / h } } } ?: 0f
        VideoSurface(engine, if (state.videoAspect > 0) state.videoAspect else declared, state.videoHeight, ui)
        val covered = when {
            locked -> 0
            tab != null -> panelHeight
            extrasHeight > 0 -> barHeight + extrasHeight
            bars -> barHeight
            else -> 0
        }
        Subtitles(state.cues, settings.player.subtitles, covered)
        if (!locked) Box(Modifier.fillMaxSize().playerGestures(ui))

        // Siempre oscuro: va sobre el video.
        AppTheme(dark) {
            LoadingRing(state.isBuffering && state.problem == null, Modifier.align(Alignment.Center))
            state.problem?.let {
                ErrorCard(it, engine::retry, viewModel::next.takeIf { playlist.hasNext }, onBack, Modifier.align(Alignment.Center).padding(24.dp).watched { on -> ui.inUse = on })
            }
            if (!locked) {
                AnimatedVisibility(bars, enter = fadeIn(tween(160)), exit = fadeOut(tween(220))) {
                    PlayerControls(
                        current?.name ?: title, "${playlist.index + 1} de ${playlist.videos.size}".takeIf { playlist.videos.size > 1 },
                        state, settings.activeProfile.hudOpacity, ui.jumpSeconds, ui.volume.now.isSilent, fullscreen,
                        ControlActions(
                            onBack, viewModel::previous.takeIf { playlist.hasPrevious }, viewModel::next.takeIf { playlist.hasNext },
                            onToggle = { engine.togglePlay(); ui.touches++ },
                            onJump = { forward -> engine.seekBy(ui.jumpSeconds * if (forward) 1_000L else -1_000L); ui.touches++ },
                            onSeek = { ms, exact -> engine.seekTo(ms, exact); ui.touches++ },
                            onVolume = { ui.volumeOpen = !ui.volumeOpen; ui.touches++ },
                            onSettings = { ui.volumeOpen = false; tab = PlayerTab.HOME },
                            onFullscreen = { fullscreen = !fullscreen; ui.touches++ },
                        ),
                        onUse = { ui.inUse = it }, onBarHeight = { barHeight = it },
                    )
                }
                // Encima de la barra, aunque esté oculta.
                val bar = with(LocalDensity.current) { barHeight.toDp() }
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = bar).windowInsetsPadding(playerInsets(fullscreen).only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = BAR_MARGIN).widthIn(max = BAR_WIDTH).fillMaxWidth().onSizeChanged { extrasHeight = it.height },
                    Arrangement.spacedBy(8.dp),
                ) {
                    val used = Modifier.watched { ui.inUse = it }
                    AnimatedVisibility(bars && state.loop.a != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(220))) {
                        LoopPill(if (state.loop.isActive) "Quitar A-B" else "Marcar B", used) { engine.cycleLoop(); ui.touches++ }
                    }
                    resumedAt?.takeIf { state.ready && tab == null }?.let { ResumeNotice(it, viewModel::dismissResume, viewModel::restart, used) }
                    AnimatedVisibility(bars && ui.volumeOpen, enter = fadeIn(tween(160)), exit = fadeOut(tween(220))) { VolumePanel(ui.volume, used) { ui.touches++ } }
                }
                tab?.let { now ->
                    val close = { tab = null }
                    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClickLabel = "Cerrar configuración", onClick = close))
                    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(playerInsets(fullscreen)).padding(BAR_MARGIN)) {
                        val below = maxWidth < WIDE
                        val size = if (below) Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight * 0.7f)
                        else Modifier.align(Alignment.BottomEnd).width(340.dp).heightIn(max = maxHeight)
                        // El detector vacío evita que un toque entre dos opciones llegue al fondo y cierre el panel.
                        CinemaPanel(size.pointerInput(Unit) {}.onGloballyPositioned { panelHeight = if (below) (it.findRootCoordinates().size.height - it.positionInRoot().y).roundToInt() else 0 }) {
                            PlayerPanel(
                                now, { tab = it }, reproductionOptions(state, engine, ui.aspect, repeat, settings.player.autoplayNext, viewModel, activity::toggleLandscape) { ui.controls = false; viewModel.setLocked(true) },
                                current?.let { item -> fileOptions(item, actions?.pausing(engine), onTakeOut) { renaming = item } }.orEmpty(),
                                state, engine, ui.aspect, { ui.aspect = it }, settings.player.subtitles, viewModel::setSubtitleStyle, { picker.launch(arrayOf("*/*")) },
                                title, current, details,
                            )
                        }
                    }
                }
            }
        }
        IndicatorView(ui.indicator)
        message?.let {
            Text(
                it, Modifier.align(Alignment.Center).padding(32.dp).background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(12.dp)).padding(16.dp),
                color = Color.White, textAlign = TextAlign.Center,
            )
        }
        if (locked) LockOverlay { viewModel.setLocked(false); ui.controls = true; ui.touches++ }
    }
    renaming?.let { item ->
        val close = { renaming = null }
        RenameDialog(item, { name -> actions?.onRename?.invoke(item, name) { viewModel.renamed(it.uri) }; close() }, close)
    }
}

/** Compartir o pedir un permiso abre otra ventana: el video no debe seguir sonando detrás. */
private fun PlayerActions.pausing(engine: PlayerEngine) = PlayerActions(
    { engine.pause(); onShare(it) }, { engine.sleep(); onTrim(it) }, onTrash, onHide, { engine.pause(); beforeRename(it) }, onRename,
)

private fun reproductionOptions(
    state: PlaybackState, engine: PlayerEngine, aspect: AspectMode, repeat: RepeatMode, autoplay: Boolean, viewModel: PlayerViewModel, onRotate: () -> Unit, onLock: () -> Unit,
) = listOf(
    PlayerOption(Symbols.Speed, "Velocidad", formatSpeed(state.speed), PlayerTab.SPEED),
    PlayerOption(Symbols.Subtitles, "Subtítulos", state.tracks.firstOrNull { it.kind == TrackKind.SUBTITLE && it.selected }?.label ?: "No", PlayerTab.SUBTITLES),
    PlayerOption(Symbols.MusicNote, "Audio", state.tracks.firstOrNull { it.kind == TrackKind.AUDIO && it.selected }?.label ?: "No", PlayerTab.AUDIO),
    PlayerOption(Symbols.AspectRatio, "Aspecto", aspect.label, PlayerTab.ASPECT),
    PlayerOption(
        if (repeat == RepeatMode.ONE) Symbols.RepeatOne else Symbols.Repeat, "Repetir",
        when (repeat) { RepeatMode.OFF -> "No"; RepeatMode.ONE -> "Este video"; RepeatMode.LIST -> "Toda la lista" }, action = viewModel::cycleRepeat,
    ),
    // Se cierra para dejar a la vista el botón «Marcar B».
    PlayerOption(
        Symbols.ArrowRange, when { state.loop.isActive -> "Quitar bucle A-B"; state.loop.a != null -> "Marcar final (B)"; else -> "Repetir un tramo: marcar inicio (A)" },
        closes = true, action = engine::cycleLoop,
    ),
    PlayerOption(Symbols.PlayCircle, "Siguiente video automático", checked = autoplay) { viewModel.setAutoplay(!autoplay) },
    PlayerOption(Symbols.Info, "Información", tab = PlayerTab.INFO),
    PlayerOption(Symbols.ScreenRotationAlt, "Girar pantalla", closes = true, action = onRotate),
    PlayerOption(Symbols.Lock, "Bloquear pantalla", closes = true, action = onLock),
)

private fun fileOptions(item: MediaEntry, actions: PlayerActions?, onTakeOut: (MediaEntry) -> Unit, onRename: () -> Unit): List<PlayerOption> =
    if (actions == null) listOf(PlayerOption(Symbols.LockOpen, "Sacar de la zona segura", closes = true) { onTakeOut(item) })
    else listOf(
        PlayerOption(Symbols.Share, "Compartir", closes = true) { actions.onShare(item) },
        PlayerOption(Symbols.ContentCut, "Recortar", closes = true) { actions.onTrim(item) },
        PlayerOption(Symbols.Edit, "Renombrar", closes = true) { actions.beforeRename(onRename) },
        PlayerOption(Symbols.ShieldLock, "Mover a la zona segura", closes = true) { actions.onHide(item) },
        PlayerOption(Symbols.Delete, "Borrar", closes = true, danger = true) { actions.onTrash(item) },
    )

/** El zoom cambia el tamaño real del SurfaceView, que así conserva la ruta de video por hardware. */
@Composable
private fun VideoSurface(engine: PlayerEngine, aspect: Float, videoHeight: Int, ui: PlayerUi) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        ui.viewport = Offset(w, h)
        val a = if (aspect > 0) aspect else w / h
        val factor = fittedHeight(ui.aspect, a, videoHeight, w, h) * ui.scale
        val size = with(LocalDensity.current) { Pair((factor * a).toDp(), factor.toDp()) }
        AndroidView(
            { SurfaceView(it).also(engine.player::setVideoSurfaceView) },
            Modifier.offset { IntOffset(ui.pan.x.roundToInt(), ui.pan.y.roundToInt()) }.requiredSize(size.first, size.second),
            onRelease = engine.player::clearVideoSurfaceView,
        )
    }
}

@Composable
private fun Subtitles(cues: List<Cue>, style: SubtitleStyle, covered: Int) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // SubtitleView mide el texto según el alto; en vertical saldría enorme sin esta corrección.
        val shape = min(1f, constraints.maxWidth.toFloat() / constraints.maxHeight)
        val height = constraints.maxHeight
        AndroidView({ SubtitleView(it).apply { setApplyEmbeddedFontSizes(false) } }, Modifier.fillMaxSize()) {
            it.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * shape * style.sizeScale)
            it.setStyle(style.toCaptionStyle())
            it.setApplyEmbeddedStyles(style.useFileStyles)
            val bottom = max(SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION, covered.toFloat() / height) // por encima de la barra
            it.setBottomPaddingFraction(bottom)
            it.setCues(cues.map { cue -> cue.keptAbove(1f - bottom) })
        }
    }
}

/** Los .ass y algunos .vtt fijan su altura e ignoran el margen inferior: sin esto quedarían tras los controles. */
private fun Cue.keptAbove(limit: Float): Cue =
    if (lineType == Cue.LINE_TYPE_FRACTION && lineAnchor == Cue.ANCHOR_TYPE_END && line > limit) buildUpon().setLine(limit, Cue.LINE_TYPE_FRACTION).build()
    else this

private fun SubtitleStyle.toCaptionStyle() = CaptionStyleCompat(
    hexColor(textColor, Color.White).toArgb(),
    hexColor(backgroundColor, Color.Black).copy(alpha = backgroundOpacity.coerceIn(0f, 1f)).toArgb(),
    Color.Transparent.toArgb(),
    when (edge) {
        SubtitleEdge.NONE -> CaptionStyleCompat.EDGE_TYPE_NONE
        SubtitleEdge.OUTLINE -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
        SubtitleEdge.SHADOW -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
    },
    Color.Black.toArgb(),
    when (font) {
        SubtitleFont.SANS -> Typeface.SANS_SERIF
        SubtitleFont.SERIF -> Typeface.SERIF
        SubtitleFont.MONO -> Typeface.MONOSPACE
        SubtitleFont.CASUAL -> Typeface.create("cursive", Typeface.NORMAL)
    },
)

@Composable
private fun IndicatorView(indicator: Indicator?) {
    Box(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 72.dp)) {
        when (indicator) {
            is Indicator.Level -> {
                val left = indicator.zone == Zone.LEFT
                Column(Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    Box(Modifier.width(6.dp).height(140.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.3f)), Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight(indicator.value).background(MaterialTheme.colorScheme.primary))
                    }
                    Icon(if (left) Symbols.Brightness6 else Symbols.VolumeUp, if (left) "Brillo" else "Volumen", tint = Color.White)
                }
            }
            is Indicator.Message -> Text(
                indicator.text,
                Modifier.align(Alignment.TopCenter).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
                color = Color.White, style = MaterialTheme.typography.titleMedium,
            )
            null -> Unit
        }
    }
}

@Composable
private fun PlaybackWindow(activity: Activity, keepScreenOn: Boolean) {
    LaunchedEffect(keepScreenOn) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (keepScreenOn) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
    }
    DisposableEffect(activity) {
        // También en pausa: si no, Android dirige las teclas de volumen a otro canal.
        val stream = activity.volumeControlStream
        activity.volumeControlStream = AudioManager.STREAM_MUSIC
        onDispose { // la galería recupera brillo, giro y teclas de volumen normales
            activity.volumeControlStream = stream
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.window.attributes = activity.window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}

private fun Activity.toggleLandscape() {
    requestedOrientation = if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}
