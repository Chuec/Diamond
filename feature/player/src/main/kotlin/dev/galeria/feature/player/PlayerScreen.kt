@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.galeria.feature.player

import android.app.Activity
import android.content.Context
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import dev.galeria.core.designsystem.AppTheme
import dev.galeria.core.designsystem.DetailsSheet
import dev.galeria.core.designsystem.ImmersiveBars
import dev.galeria.core.designsystem.RenameDialog
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.formatTime
import dev.galeria.core.designsystem.hexColor
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.player.GestureMath
import dev.galeria.core.model.player.Zone
import dev.galeria.core.model.settings.SubtitleEdge
import dev.galeria.core.model.settings.SubtitleFont
import dev.galeria.core.model.settings.SubtitleStyle
import dev.galeria.core.model.settings.ThemeMode
import dev.galeria.media.player.PlayerEngine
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
    var fill by mutableStateOf(false)
    var viewport = Offset.Zero
    var jumpSeconds = 10

    private val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var level: Float? = null
    private var seekStart: Long? = null
    private var seekTarget = 0L

    override val isZoomed get() = scale > 1.01f

    override fun tap() { controls = !controls; touches++ }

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
        val next = ((level ?: if (zone == Zone.LEFT) brightness() else volume()) + fraction).coerceIn(0f, 1f)
        level = next
        if (zone == Zone.LEFT) {
            // Solo afecta a esta ventana; el brillo del sistema no cambia.
            activity.window.attributes = activity.window.attributes.apply { screenBrightness = next.coerceAtLeast(0.01f) }
        } else {
            val top = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (next * top).roundToInt(), 0)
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
        level = null
        touches++
    }

    private fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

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

private enum class FileDialog { DETAILS, RENAME }

/** Con [actions] nulo se está viendo la zona segura, donde solo cabe sacar el archivo. */
@Composable
fun PlayerScreen(
    uri: String, videos: List<MediaEntry>, viewModel: PlayerViewModel, details: suspend (MediaEntry) -> List<Pair<String, String>>,
    actions: PlayerActions?, onTakeOut: (MediaEntry) -> Unit, onBack: () -> Unit,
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
    var menuOpen by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    // Los .srt no tienen un tipo MIME fiable, así que se valida por extensión al abrirlos.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::addSubtitle) }

    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val current = videos.firstOrNull { it.uri == playlist.current }
    val repeat by viewModel.repeat.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<Pair<FileDialog, MediaEntry>?>(null) }
    LaunchedEffect(uri, videos) { if (!viewModel.follow(uri, videos)) onBack() }
    LaunchedEffect(playlist.current) { ui.scale = 1f; ui.pan = Offset.Zero; ui.touches++ } // el zoom era del video anterior
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { engine.pause(); viewModel.savePosition() }
    LaunchedEffect(Unit) { engine.wake() } // al volver de recortar
    ImmersiveBars(activity, visible = ui.controls && !locked)
    PlaybackWindow(activity, keepScreenOn = state.isPlaying)

    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(ui.controls, ui.touches, state.isPlaying, panel, menuOpen) {
        if (ui.controls && state.isPlaying && panel == null && !menuOpen) {
            val wait = accessibility?.calculateRecommendedTimeoutMillis(3_500, containsIcons = true, containsControls = true) ?: 3_500
            if (wait < Long.MAX_VALUE) { delay(wait); ui.controls = false }
        }
    }
    LaunchedEffect(ui.indicator) { if (ui.indicator != null) { delay(800); ui.indicator = null } }
    LaunchedEffect(message) { if (message != null) { delay(4_000); viewModel.clearMessage() } }

    BackHandler(locked || panel != null) { if (!locked) panel = null }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VideoSurface(engine, state.videoAspect, ui)
        Subtitles(state.cues, settings.player.subtitles, raised = ui.controls && !locked)

        if (locked) {
            LockOverlay { viewModel.setLocked(false); ui.controls = true; ui.touches++ }
        } else {
            Box(Modifier.fillMaxSize().playerGestures(ui))
            // Siempre oscuros: van sobre el video.
            AnimatedVisibility(ui.controls, enter = fadeIn(), exit = fadeOut()) { AppTheme(dark) {
                PlayerControls(
                    current?.name ?: title, state, settings.activeProfile, engine, ui.fill,
                    onBack = onBack,
                    onPrevious = viewModel::previous.takeIf { playlist.hasPrevious },
                    onNext = viewModel::next.takeIf { playlist.hasNext },
                    onMenu = { menuOpen = it; ui.touches++ },
                    onPanel = { panel = it },
                    onLock = { ui.controls = false; viewModel.setLocked(true) },
                    onFit = { ui.fill = !ui.fill; ui.touches++ },
                    onRotate = { activity.toggleLandscape(); ui.touches++ },
                    onTouched = { ui.touches++ },
                    fileOptions = current?.let { item ->
                        fileOptions(item, actions?.pausing(engine), onTakeOut) { dialog = it to item }
                    }.orEmpty(),
                    repeat = repeat, onRepeat = viewModel::cycleRepeat,
                )
            } }
            panel?.let {
                AppTheme(dark) {
                    SidePanel(
                        it, state, engine, settings.player.subtitles, viewModel::setSubtitleStyle,
                        onAddSubtitle = { picker.launch(arrayOf("*/*")) }, onDismiss = { panel = null },
                    )
                }
            }
        }
        IndicatorView(ui.indicator)
        (state.error ?: message)?.let {
            Text(
                it, Modifier.align(Alignment.Center).padding(32.dp).background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(12.dp)).padding(16.dp),
                color = Color.White, textAlign = TextAlign.Center,
            )
        }
    }
    val (kind, item) = dialog ?: return
    val close = { dialog = null }
    when (kind) {
        FileDialog.DETAILS -> DetailsSheet(item, details, close)
        FileDialog.RENAME -> RenameDialog(item, { name -> actions?.onRename?.invoke(item, name) { viewModel.renamed(it.uri) }; close() }, close)
    }
}

/** Compartir o pedir un permiso abre otra ventana: el video no debe seguir sonando detrás. */
private fun PlayerActions.pausing(engine: PlayerEngine) = PlayerActions(
    { engine.pause(); onShare(it) }, { engine.sleep(); onTrim(it) }, onTrash, onHide, { engine.pause(); beforeRename(it) }, onRename,
)

private fun fileOptions(item: MediaEntry, actions: PlayerActions?, onTakeOut: (MediaEntry) -> Unit, onDialog: (FileDialog) -> Unit): List<FileOption> =
    listOf(FileOption(Symbols.Info, "Detalles") { onDialog(FileDialog.DETAILS) }) +
        if (actions == null) listOf(FileOption(Symbols.LockOpen, "Sacar de la zona segura") { onTakeOut(item) })
        else listOf(
            FileOption(Symbols.Share, "Compartir") { actions.onShare(item) },
            FileOption(Symbols.ContentCut, "Recortar") { actions.onTrim(item) },
            FileOption(Symbols.Edit, "Renombrar") { actions.beforeRename { onDialog(FileDialog.RENAME) } },
            FileOption(Symbols.ShieldLock, "Mover a la zona segura") { actions.onHide(item) },
            FileOption(Symbols.Delete, "Borrar", danger = true) { actions.onTrash(item) },
        )

/** El zoom cambia el tamaño real del SurfaceView, que así conserva la ruta de video por hardware. */
@Composable
private fun VideoSurface(engine: PlayerEngine, aspect: Float, ui: PlayerUi) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        ui.viewport = Offset(w, h)
        val a = if (aspect > 0) aspect else w / h
        val factor = (if (ui.fill) max(w / a, h) else min(w / a, h)) * ui.scale
        val size = with(LocalDensity.current) { Pair((factor * a).toDp(), factor.toDp()) }
        AndroidView(
            { SurfaceView(it).also(engine.player::setVideoSurfaceView) },
            Modifier.offset { IntOffset(ui.pan.x.roundToInt(), ui.pan.y.roundToInt()) }.requiredSize(size.first, size.second),
            onRelease = engine.player::clearVideoSurfaceView,
        )
    }
}

@Composable
private fun Subtitles(cues: List<Cue>, style: SubtitleStyle, raised: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // SubtitleView mide el texto según el alto; en vertical saldría enorme sin esta corrección.
        val shape = min(1f, constraints.maxWidth.toFloat() / constraints.maxHeight)
        // Por encima de la barra inferior y, en horizontal, por debajo de los botones centrales.
        val controlsShare = (if (maxHeight < 500.dp) 150.dp else 190.dp) / maxHeight
        AndroidView({ SubtitleView(it).apply { setApplyEmbeddedFontSizes(false) } }, Modifier.fillMaxSize()) {
            it.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * shape * style.sizeScale)
            it.setStyle(style.toCaptionStyle())
            it.setApplyEmbeddedStyles(style.useFileStyles)
            val bottom = if (raised) controlsShare else SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION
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
        onDispose { // la galería recupera brillo y giro normales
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
