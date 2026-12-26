package dev.galeria.feature.viewer

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.galeria.core.designsystem.DetailsSheet
import dev.galeria.core.designsystem.Future
import dev.galeria.core.designsystem.FutureMenu
import dev.galeria.core.designsystem.ImmersiveBars
import dev.galeria.core.designsystem.MenuLine
import dev.galeria.core.designsystem.MenuOption
import dev.galeria.core.designsystem.MenuTitle
import dev.galeria.core.designsystem.RenameDialog
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.formatDate
import dev.galeria.core.designsystem.formatTime
import dev.galeria.core.designsystem.topShade
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import dev.galeria.core.model.image.PixelSize
import dev.galeria.media.image.WallpaperPlace
import dev.galeria.media.library.thumbnail
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

/** Lo que se puede hacer con el archivo que se está viendo. */
class ViewerActions(
    val onShare: (MediaEntry) -> Unit,
    val onTrim: (MediaEntry) -> Unit,
    val onTrash: (MediaEntry) -> Unit,
    val onHide: (MediaEntry) -> Unit,
    /** Se llama antes de abrir el diálogo: puede hacer falta un permiso. */
    val beforeRename: (() -> Unit) -> Unit,
    val onRename: (MediaEntry, String) -> Unit,
    val onWallpaper: (MediaEntry, fill: Boolean, WallpaperPlace) -> Unit,
    val screen: () -> PixelSize,
    val resize: @Composable (convert: Boolean) -> ResizeViewModel,
)

private enum class Tool { DETAILS, RENAME, WALLPAPER, CROP, RESIZE, CONVERT }

private const val HIDE_AFTER_MS = 4_000L

/** Con [actions] nulo se está viendo la zona segura, donde solo cabe sacar el archivo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    items: List<MediaEntry>, startUri: String, details: suspend (MediaEntry) -> List<Pair<String, String>>,
    actions: ViewerActions?, onTakeOut: (MediaEntry) -> Unit = {}, onBack: () -> Unit, onPlay: (MediaEntry) -> Unit,
) {
    val pager = rememberPagerState(remember { items.indexOfFirst { it.uri == startUri }.coerceAtLeast(0) }) { items.size }
    var controls by rememberSaveable { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf<Pair<Tool, MediaEntry>?>(null) }
    val current = items.getOrNull(pager.currentPage)
    LocalActivity.current?.let { ImmersiveBars(it, visible = controls) }

    // Quien usa lector de pantalla o pidió más tiempo en Accesibilidad no pierde los botones.
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(controls, touches, menu, tool, pager.currentPage) {
        if (!controls || menu || tool != null) return@LaunchedEffect
        val wait = accessibility?.calculateRecommendedTimeoutMillis(HIDE_AFTER_MS, containsIcons = true, containsControls = true) ?: HIDE_AFTER_MS
        if (wait < Long.MAX_VALUE) { delay(wait); controls = false }
    }
    LaunchedEffect(zoomed) { if (zoomed) controls = false }

    // Deslizar hacia abajo cierra; hacia arriba, enseña los detalles.
    val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    val reach = with(LocalDensity.current) { 120.dp.toPx() }
    val drag = rememberDraggableState { dy -> scope.launch { pull.snapTo((pull.value + dy).coerceAtLeast(-reach)) } }

    Box(
        Modifier.fillMaxSize().background(Color.Black).draggable(
            drag, Orientation.Vertical, enabled = !zoomed,
            onDragStopped = { velocity ->
                if (pull.value > reach || (pull.value > 0 && velocity > 2_500)) onBack()
                else {
                    if (pull.value < -reach * 0.6f && current != null) tool = Tool.DETAILS to current
                    pull.animateTo(0f)
                }
            },
        ),
    ) {
        HorizontalPager(
            pager, Modifier.fillMaxSize().graphicsLayer {
                translationY = if (pull.value > 0) pull.value else pull.value * 0.3f
                val away = (abs(pull.value) / (reach * 6)).coerceIn(0f, 0.25f)
                scaleX = 1 - away; scaleY = 1 - away; alpha = if (pull.value > 0) 1 - away * 2 else 1f
            },
            pageSpacing = 12.dp, key = { items.getOrNull(it)?.uri ?: it },
        ) { page ->
            val item = items.getOrNull(page) ?: return@HorizontalPager
            if (item.kind == MediaKind.IMAGE) {
                val zoom = rememberZoomableState()
                val far = (zoom.zoomFraction ?: 0f) > 0.01f
                if (page == pager.currentPage) LaunchedEffect(far) { zoomed = far }
                // Telephoto carga por zonas las fotos grandes, así el zoom es nítido sin llenar la memoria.
                ZoomableAsyncImage(item.uri, item.name, Modifier.fillMaxSize(), state = rememberZoomableImageState(zoom), onClick = { controls = !controls })
            } else {
                if (page == pager.currentPage) LaunchedEffect(Unit) { zoomed = false }
                Box(Modifier.fillMaxSize().clickable { onPlay(item) }, Alignment.Center) {
                    AsyncImage(item.thumbnail(large = true), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    Box(Modifier.size(76.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape), Alignment.Center) { Icon(Symbols.PlayArrowFill, "Reproducir", Modifier.size(44.dp), tint = Color.White) }
                }
            }
        }
        val visible = controls && pull.value <= 0f
        AnimatedVisibility(visible, Modifier.align(Alignment.TopCenter), enter = fadeIn() + slideInVertically { -it / 3 }, exit = fadeOut() + slideOutVertically { -it / 3 }) {
            TopAppBar(
                title = { Text("${pager.currentPage + 1} de ${items.size}", style = MaterialTheme.typography.labelLarge) }, modifier = Modifier.background(topShade),
                navigationIcon = { IconButton(onBack) { Icon(Symbols.ArrowBack, "Volver") } },
                actions = {
                    if (current != null) {
                        if (actions != null) {
                            IconButton({ actions.onShare(current) }) { Icon(Symbols.Share, "Compartir") }
                            IconButton({ actions.onTrash(current) }) { Icon(Symbols.Delete, "Borrar") }
                        }
                        Menu(current, actions, menu, { menu = it }, { onTakeOut(current) }) { tool = it to current }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent, titleContentColor = Color.White,
                    navigationIconContentColor = Color.White, actionIconContentColor = Color.White,
                ),
            )
        }
        AnimatedVisibility(visible && current != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) {
            Row(
                Modifier.navigationBarsPadding().padding(16.dp).widthIn(max = 520.dp).fillMaxWidth().background(Future.Ink.copy(alpha = 0.72f), MaterialTheme.shapes.large)
                    .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(current?.name.orEmpty(), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    val length = current?.durationMs?.takeIf { it > 0 }?.let { " · " + formatTime(it) }.orEmpty()
                    Text(current?.let { formatDate(it.dateSeconds) + length }.orEmpty(), color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                IconButton({ current?.let { tool = Tool.DETAILS to it } }) { Icon(Symbols.Info, "Detalles", tint = Color.White) }
            }
        }
    }
    val (kind, item) = tool ?: return
    val close: () -> Unit = { tool = null; touches++ }
    if (kind == Tool.DETAILS) DetailsSheet(item, details, close)
    if (actions != null) when (kind) {
        Tool.DETAILS -> Unit
        Tool.RENAME -> RenameDialog(item, { actions.onRename(item, it); close() }, close)
        Tool.WALLPAPER -> WallpaperDialog(item, actions.screen(), { fill, place -> actions.onWallpaper(item, fill, place); close() }, close)
        Tool.CROP -> CropImageDialog(item, actions.resize(false), close)
        Tool.RESIZE, Tool.CONVERT -> ResizeSheet(item, actions.resize(kind == Tool.CONVERT), close)
    }
}

@Composable
private fun Menu(item: MediaEntry, actions: ViewerActions?, open: Boolean, onOpen: (Boolean) -> Unit, onTakeOut: () -> Unit, onTool: (Tool) -> Unit) = Box {
    IconButton({ onOpen(true) }) { Icon(Symbols.MoreVert, "Más opciones") }
    FutureMenu(open, { onOpen(false) }) {
        fun run(action: () -> Unit) = { onOpen(false); action() }
        MenuOption(Symbols.Info, "Detalles", onClick = run { onTool(Tool.DETAILS) })
        if (actions == null) {
            MenuOption(Symbols.LockOpen, "Sacar de la zona segura", onClick = run(onTakeOut))
            return@FutureMenu
        }
        MenuOption(Symbols.Share, "Compartir", onClick = run { actions.onShare(item) })
        MenuOption(Symbols.Edit, "Renombrar", onClick = run { actions.beforeRename { onTool(Tool.RENAME) } })
        if (item.kind == MediaKind.IMAGE) MenuOption(Symbols.Wallpaper, "Establecer como fondo", onClick = run { onTool(Tool.WALLPAPER) })
        MenuLine()
        MenuTitle("Editar una copia")
        if (item.kind == MediaKind.IMAGE) {
            MenuOption(Symbols.Crop, "Recortar", onClick = run { onTool(Tool.CROP) })
            MenuOption(Symbols.PhotoSizeSelectLarge, "Reescalar", onClick = run { onTool(Tool.RESIZE) })
            MenuOption(Symbols.Transform, "Cambiar formato", onClick = run { onTool(Tool.CONVERT) })
        } else MenuOption(Symbols.ContentCut, "Recortar", onClick = run { actions.onTrim(item) })
        MenuLine()
        MenuOption(Symbols.ShieldLock, "Mover a la zona segura", onClick = run { actions.onHide(item) })
        MenuOption(Symbols.Delete, "Borrar", danger = true, onClick = run { actions.onTrash(item) })
    }
}
