package dev.galeria.desktop

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.image.*
import dev.galeria.core.model.video.CropRect
import java.io.File
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.*
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data

private enum class Tool { RENAME, WALLPAPER, CROP, RESIZE, CONVERT }

/** Foto cargada: [image] cambia en los GIF animados. */
private class Loaded(val size: PixelSize, image: ImageBitmap?, val error: String? = null) { var image by mutableStateOf(image) }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ViewerScreen(app: AppModel, item: MediaEntry, keys: Keys, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit) {
    var loaded by remember { mutableStateOf<Loaded?>(null) }
    var zoom by remember(item.uri) { mutableStateOf(1f) }
    var pan by remember(item.uri) { mutableStateOf(Offset.Zero) }
    var tool by remember { mutableStateOf<Tool?>(null) }
    var box by remember { mutableStateOf(Offset.Zero) }
    val index = app.queue.indexOfFirst { it.uri == item.uri }
    fun step(by: Int) { app.queue.getOrNull(index + by)?.let(app::show) }
    fun zoomAt(factor: Float, at: Offset) {
        val next = (zoom * factor).coerceIn(1f, 20f)
        val center = at - box / 2f
        pan = if (next == 1f) Offset.Zero else center - (center - pan) * (next / zoom)
        zoom = next
    }

    LaunchedEffect(item.uri, item.modifiedSeconds) {
        loaded = null
        try {
            val bitmap = Images.decode(item.file)
            loaded = Loaded(PixelSize(bitmap.width, bitmap.height), bitmap.asComposeImageBitmap())
            if (item.file.extension.equals("gif", true)) animate(item.file) { loaded?.image = it }
        } catch (e: IOException) { loaded = Loaded(PixelSize(0, 0), null, e.message ?: "No se pudo abrir la imagen") }
    }
    var menu by remember { mutableStateOf(false) }
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    // En pantalla completa los controles solo aparecen al mover el ratón.
    var awake by remember { mutableStateOf(true) }
    var moves by remember { mutableStateOf(0) }
    LaunchedEffect(moves, fullscreen, menu) { awake = true; if (fullscreen && !menu) { delay(2_000); awake = false } }
    val controls = !fullscreen || awake || menu
    fun togglePanel() = app.configure { it.copy(showViewerPanel = !it.showViewerPanel) }
    fun reset() { zoom = 1f; pan = Offset.Zero }

    OnKeys(keys) { e ->
        if (tool != null) return@OnKeys false
        when (e.key) {
            Key.DirectionRight, Key.PageDown -> step(1)
            Key.DirectionLeft, Key.PageUp -> step(-1)
            Key.Escape -> if (fullscreen) onFullscreen(false) else app.back()
            Key.F, Key.F11 -> onFullscreen(!fullscreen)
            Key.Delete -> app.moveToTrash(item)
            Key.Plus, Key.Equals, Key.NumPadAdd -> zoomAt(1.25f, box / 2f)
            Key.Minus, Key.NumPadSubtract -> zoomAt(0.8f, box / 2f)
            Key.Zero, Key.NumPad0 -> reset()
            Key.MoveHome -> app.queue.firstOrNull()?.let(app::show)
            Key.MoveEnd -> app.queue.lastOrNull()?.let(app::show)
            Key.I -> togglePanel()
            Key.F2 -> tool = Tool.RENAME
            Key.C -> if (e.isCtrlPressed) app.copy(item) else return@OnKeys false
            else -> return@OnKeys false
        }
        true
    }

    val options: @Composable ColumnScope.() -> Unit = {
        val run = { action: () -> Unit -> { menu = false; menuAt = null; action() } }
        MenuOption(Symbols.Info, "Detalles", "I", onClick = run { app.configure { it.copy(showViewerPanel = true) } })
        MenuOption(Symbols.ContentCopy, "Copiar para compartir", "Ctrl+C", onClick = run { app.copy(item) })
        MenuOption(Symbols.FolderOpen, "Mostrar en su carpeta", onClick = run { app.reveal(item) })
        MenuOption(Symbols.Edit, "Renombrar", "F2", onClick = run { tool = Tool.RENAME })
        MenuOption(Symbols.Wallpaper, "Establecer como fondo", onClick = run { tool = Tool.WALLPAPER })
        MenuLine(); MenuTitle("Editar una copia")
        MenuOption(Symbols.Crop, "Recortar", onClick = run { tool = Tool.CROP })
        MenuOption(Symbols.PhotoSizeSelectLarge, "Reescalar", onClick = run { tool = Tool.RESIZE })
        MenuOption(Symbols.Transform, "Cambiar formato", onClick = run { tool = Tool.CONVERT })
        MenuLine()
        MenuOption(if (fullscreen) Symbols.FullscreenExit else Symbols.Fullscreen, if (fullscreen) "Salir de pantalla completa" else "Pantalla completa", "F", onClick = run { onFullscreen(!fullscreen) })
        MenuOption(Symbols.Delete, "Borrar", "Supr", danger = true, onClick = run { app.moveToTrash(item) })
    }
    val toolbar: @Composable () -> Unit = {
        Toolbar(item.name, listOfNotNull(if (index >= 0) "${index + 1} de ${app.queue.size}" else null, formatDate(item.dateSeconds)).joinToString("  ·  "), { onFullscreen(false); app.back() }) {
            ToolButton(Symbols.ZoomOut, "Alejar", enabled = zoom > 1f, hint = "−") { zoomAt(0.8f, box / 2f) }
            TextButton(::reset, Modifier.width(72.dp), contentPadding = PaddingValues(0.dp)) { Text("${(zoom * 100).roundToInt()} %", color = MaterialTheme.colorScheme.onSurface) }
            ToolButton(Symbols.ZoomIn, "Acercar", hint = "+") { zoomAt(1.25f, box / 2f) }
            ToolButton(Symbols.ContentCopy, "Copiar para compartir", hint = "Ctrl+C") { app.copy(item) }
            ToolButton(Symbols.Delete, "Borrar", hint = "Supr") { app.moveToTrash(item) }
            ToolButton(Symbols.RightPanelOpen, "Propiedades", active = app.config.showViewerPanel, hint = "I") { togglePanel() }
            ToolButton(if (fullscreen) Symbols.FullscreenExit else Symbols.Fullscreen, "Pantalla completa", hint = "F") { onFullscreen(!fullscreen) }
            MoreButton(menu, { menu = it }, options)
        }
    }
    val photo: @Composable (Modifier) -> Unit = { modifier ->
        BoxWithConstraints(
            modifier.background(Color.Black).clipToBounds()
                .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { e -> if (e.button == PointerButton.Secondary) { menuAt = e.changes.first().position; e.changes.forEach { it.consume() } } }
                .onPointerEvent(PointerEventType.Scroll) { e -> val c = e.changes.first(); zoomAt(if (c.scrollDelta.y < 0) 1.2f else 1 / 1.2f, c.position) }
                .pointerInput(item.uri) { detectTapGestures(onDoubleTap = { if (zoom > 1f) reset() else zoomAt(2.5f, it) }) }
                .pointerInput(item.uri) { detectDragGestures { change, drag -> if (zoom > 1f) { change.consume(); pan += drag } } },
            Alignment.Center,
        ) {
            box = Offset(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            val now = loaded
            when {
                now == null -> CircularProgressIndicator()
                now.error != null -> Text(now.error, color = Color.White)
                else -> now.image?.let {
                    val appear = remember(now) { androidx.compose.animation.core.Animatable(0f) }
                    LaunchedEffect(now) { appear.animateTo(1f, androidx.compose.animation.core.tween(160)) }
                    Image(
                        BitmapPainter(it, filterQuality = if (zoom >= 4f) FilterQuality.None else FilterQuality.Medium), item.name,
                        Modifier.fillMaxSize().graphicsLayer { alpha = appear.value; scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y },
                        // Las fotos pequeñas se ven a su tamaño, sin estirarlas.
                        contentScale = ContentScale.Inside,
                    )
                }
            }
            Box(Modifier.align(Alignment.TopStart)) { MenuAt(menuAt, { menuAt = null }, options) }
            androidx.compose.animation.AnimatedVisibility(controls && index > 0, Modifier.align(Alignment.CenterStart).padding(16.dp), fadeIn(), fadeOut()) { RoundButton(Symbols.ChevronLeft, "Anterior") { step(-1) } }
            androidx.compose.animation.AnimatedVisibility(controls && index in 0 until app.queue.lastIndex, Modifier.align(Alignment.CenterEnd).padding(16.dp), fadeIn(), fadeOut()) { RoundButton(Symbols.ChevronRight, "Siguiente") { step(1) } }
        }
    }
    AppTheme(app.settings, dark = true) {
        Surface(Modifier.fillMaxSize().pointerHoverIcon(if (controls) PointerIcon.Default else hiddenPointer).onPointerEvent(PointerEventType.Move, PointerEventPass.Initial) { moves++ }, color = MaterialTheme.colorScheme.background) {
            if (fullscreen) Box {
                photo(Modifier.fillMaxSize())
                AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut()) { Box(Modifier.background(topShade)) { toolbar() } }
                AnimatedVisibility(app.config.showViewerPanel, Modifier.align(Alignment.CenterEnd), fadeIn() + slideInHorizontally { it }, fadeOut() + slideOutHorizontally { it }) { ViewerPanel(app, item, ::togglePanel) }
            } else Column {
                toolbar()
                Row(Modifier.weight(1f)) {
                    photo(Modifier.weight(1f).fillMaxHeight())
                    AnimatedVisibility(app.config.showViewerPanel, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) { ViewerPanel(app, item, ::togglePanel) }
                }
                if (app.queue.size > 1) Filmstrip(app, item)
            }
        }
    }
    val close = { tool = null }
    val size = loaded?.size?.takeIf { it.width > 0 }
    when (tool) {
        Tool.RENAME -> RenameDialog(item, { app.rename(item, it); close() }, close)
        Tool.WALLPAPER -> WallpaperDialog({ app.setWallpaper(item, it); close() }, close)
        Tool.CROP -> { val image = loaded?.image; if (size != null && image != null) CropDialog(app, item, size, image, close) }
        Tool.RESIZE, Tool.CONVERT -> if (size != null) ResizeDialog(app, item, size, tool == Tool.CONVERT, close)
        null -> Unit
    }
}

private suspend fun animate(file: File, onFrame: (ImageBitmap) -> Unit) = withContext(Dispatchers.IO) {
    val codec = try { Codec.makeFromData(Data.makeFromBytes(file.readBytes())) } catch (_: IllegalArgumentException) { return@withContext }
    if (codec.frameCount < 2) return@withContext
    val bitmap = Bitmap().apply { allocPixels(codec.imageInfo) }
    while (true) for (i in 0 until codec.frameCount) {
        codec.readPixels(bitmap, i) // cada fotograma parte del anterior, que sigue en el mismo mapa de bits
        val copy = bitmap.makeClone().asComposeImageBitmap()
        withContext(Dispatchers.Main) { onFrame(copy) }
        delay(codec.getFrameInfo(i).duration.toLong().coerceAtLeast(20))
    }
}

/** Panel de propiedades del visor y del reproductor. */
@Composable
fun ViewerPanel(app: AppModel, item: MediaEntry, onClose: () -> Unit) = Column(
    Modifier.fillMaxHeight().width(300.dp).background(MaterialTheme.colorScheme.surfaceContainer).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Detalles", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); ToolButton(Symbols.Close, "Cerrar detalles", onClick = onClose) }
    FileProperties(app, item)
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.background(Color.Black.copy(alpha = 0.45f), androidx.compose.foundation.shape.CircleShape)) { ToolButton(icon, label, onClick = onClick) }

/** Tira con las demás fotos y videos; la rueda del ratón la desplaza. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Filmstrip(app: AppModel, item: MediaEntry) {
    val index = app.queue.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
    val state = rememberLazyListState(index)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        val half = constraints.maxWidth / 2
        val cell = with(androidx.compose.ui.platform.LocalDensity.current) { 60.dp.roundToPx() }
        var first by remember { mutableStateOf(true) }
        LaunchedEffect(index, half) { val offset = -(half - cell / 2); if (first) state.scrollToItem(index, offset) else state.animateScrollToItem(index, offset); first = false }
        LazyRow(
            Modifier.fillMaxWidth().height(60.dp).onPointerEvent(PointerEventType.Scroll) { e -> state.dispatchRawDelta(e.changes.first().scrollDelta.y * cell); e.changes.forEach { it.consume() } },
            state, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            items(app.queue, key = { it.uri }) { other ->
                val on = other.uri == item.uri
                val scale by animateFloatAsState(if (on) 1f else 0.86f)
                val shape = MaterialTheme.shapes.small
                Box(
                    Modifier.size(60.dp).graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (on) 1f else 0.6f }.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
                        .then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier).clickable(onClickLabel = "Ver ${other.name}") { app.show(other) },
                ) {
                    Thumbnail(app, other, Modifier.fillMaxSize(), description = null)
                    if (other.isVideo) Icon(Symbols.PlayArrowFill, null, Modifier.align(Alignment.Center).size(22.dp), Color.White)
                }
            }
        }
    }
}

@Composable
private fun WallpaperDialog(onSet: (Boolean) -> Unit, onClose: () -> Unit) {
    var fill by remember { mutableStateOf(true) }
    AlertDialog(
        onClose, title = { Text("Establecer como fondo") }, confirmButton = { TextButton({ onSet(fill) }) { Text("Establecer") } }, dismissButton = { TextButton(onClose) { Text("Cancelar") } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chips(listOf(true to "Llenar pantalla", false to "Imagen completa"), fill) { fill = it }
                Text("Se ajusta a tu pantalla; si es más pequeña, se amplía. La foto original no cambia.", style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}

/** Exporta en segundo plano; cerrar el diálogo cancela. */
@Composable
private fun rememberExport(app: AppModel): Pair<Float?, (suspend ((Float) -> Unit) -> File) -> Unit> {
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    return progress to { block ->
        progress = 0f
        scope.launch {
            try { app.message = "Copia guardada: ${block { progress = it }.path}"; app.rescan() } catch (e: IOException) { app.message = e.message ?: "No se pudo exportar" } finally { progress = null }
        }
    }
}

private fun formatOf(item: MediaEntry) = when (item.file.extension.lowercase()) { "png", "bmp", "gif" -> ExportFormat.PNG; "webp" -> ExportFormat.WEBP; else -> ExportFormat.JPEG }

@Composable
private fun CropDialog(app: AppModel, item: MediaEntry, size: PixelSize, image: ImageBitmap, onClose: () -> Unit) {
    var shape by remember { mutableStateOf(CropShape.FREE) }
    var crop by remember { mutableStateOf(CropRect(0.1f, 0.1f, 0.9f, 0.9f)) }
    val (progress, export) = rememberExport(app)
    val aspect = size.width.toFloat() / size.height
    val left = (crop.left * size.width).roundToInt().coerceIn(0, size.width - 1); val top = (crop.top * size.height).roundToInt().coerceIn(0, size.height - 1)
    val rect = PixelRect(left, top, (crop.width * size.width).roundToInt().coerceIn(1, size.width - left), (crop.height * size.height).roundToInt().coerceIn(1, size.height - top))
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(0.92f), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
                Text("Recortar foto", style = MaterialTheme.typography.titleLarge)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    val height = min(maxWidth.value / aspect, maxHeight.value)
                    Box(Modifier.size((height * aspect).dp, height.dp)) {
                        Image(BitmapPainter(image, filterQuality = FilterQuality.Medium), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                        if (shape != CropShape.WHOLE) CropOverlay(crop, shape.aspect?.let { it / aspect }) { crop = it }
                    }
                }
                Chips(CropShape.entries.map { it to it.label }, shape) { shape = it; crop = it.startingCrop(crop, aspect) }
                progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Quedará de ${rect.width} × ${rect.height} píxeles", Modifier.weight(1f))
                    TextButton(onClose) { Text(if (progress == null) "Cerrar" else "Cancelar") }
                    Button({
                        export { p -> Images.export(item.file, ResizePlan(size, rect, PixelSize(rect.width, rect.height)), formatOf(item), ResampleKernel.BILINEAR, app.files.exports, "_recorte", app.settings.export, p) }
                    }, enabled = !crop.isWhole && progress == null) { Text("Guardar copia") }
                }
            }
        }
    }
}

/** [convert]: cambia solo el formato y conserva la medida. */
@Composable
private fun ResizeDialog(app: AppModel, item: MediaEntry, size: PixelSize, convert: Boolean, onClose: () -> Unit) {
    val settings = app.settings.export
    var target by remember { mutableStateOf<ScaleTarget>(ScaleTarget.Factor(if (convert) 1.0 else 2.0)) }
    var width by remember { mutableStateOf("") }
    var height by remember { mutableStateOf("") }
    var fit by remember { mutableStateOf(FitMode.FIT) }
    var sharp by remember { mutableStateOf(true) }
    var format by remember { mutableStateOf(formatOf(item).let { if (!convert) it else if (it == ExportFormat.JPEG) ExportFormat.PNG else ExportFormat.JPEG }) }
    val limits by produceState<ExportLimits?>(null) { value = withContext(Dispatchers.IO) { Images.limits(app.files.exports, settings) } }
    val (progress, export) = rememberExport(app)
    val plan = remember(target, fit) { ResizePlanner.plan(size, target, fit) }
    val estimate = plan?.let { p -> limits?.let { ExportEstimator.estimate(p, format, it) } }
    AlertDialog(
        onClose, title = { Text(if (convert) "Cambiar formato" else "Reescalar") },
        dismissButton = { TextButton(onClose) { Text(if (progress == null) "Cerrar" else "Cancelar") } },
        confirmButton = {
            Button({
                val p = plan ?: return@Button
                val suffix = if (convert) "" else "_${p.output.width}x${p.output.height}"
                export { on -> Images.export(item.file, p, format, if (sharp) ResampleKernel.LANCZOS3 else ResampleKernel.BILINEAR, app.files.exports, suffix, settings, on) }
            }, enabled = progress == null && estimate != null && estimate.verdict != Verdict.BLOCKED) { Text("Guardar copia") }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Original: ${size.width} × ${size.height}")
                if (convert) Chips(ExportFormat.entries.map { it to it.extension.uppercase() }, format) { format = it }
                else {
                    Chips(settings.factors.map { ScaleTarget.Factor(it) to "${it}x".replace(".0x", "x") }, target) { target = it }
                    Chips(settings.presets.map { ScaleTarget.Preset(it.shortSide) to it.name }, target) { target = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        fun custom(w: String, h: String) { width = w.filter(Char::isDigit).take(6); height = h.filter(Char::isDigit).take(6); target = ScaleTarget.Custom(width.toIntOrNull() ?: 0, height.toIntOrNull() ?: 0) }
                        OutlinedTextField(width, { custom(it, height) }, Modifier.weight(1f), label = { Text("Ancho") }, singleLine = true)
                        OutlinedTextField(height, { custom(width, it) }, Modifier.weight(1f), label = { Text("Alto") }, singleLine = true)
                    }
                    if (target is ScaleTarget.Custom) Chips(listOf(FitMode.FIT to "Mantener proporción", FitMode.CROP to "Recortar", FitMode.STRETCH to "Estirar"), fit) { fit = it }
                    Chips(listOf(true to "Nítido", false to "Rápido"), sharp) { sharp = it }
                }
                if (plan == null) Text("Escribe una medida válida") else {
                    Text("Resultado: ${plan.output.width} × ${plan.output.height}" + (estimate?.let { ", unos ${formatSize(it.fileBytes)}" } ?: ""))
                    when (estimate?.verdict) {
                        Verdict.WARNING -> Text("Usará bastante memoria (${formatSize(estimate.ramBytes)}); puede tardar.", color = MaterialTheme.colorScheme.tertiary)
                        Verdict.BLOCKED -> Text(when (estimate.reason) {
                            VerdictReason.DIMENSIONS -> "${format.extension.uppercase()} no admite una imagen tan grande"
                            VerdictReason.MEGAPIXELS -> "Supera el límite de ${settings.maxMegapixels} megapíxeles"
                            VerdictReason.RAM -> "No hay memoria libre suficiente"
                            else -> "No hay espacio suficiente en el disco"
                        }, color = MaterialTheme.colorScheme.error)
                        else -> Unit
                    }
                }
                progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
            }
        },
    )
}
