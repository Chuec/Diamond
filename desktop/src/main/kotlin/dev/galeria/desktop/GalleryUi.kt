package dev.galeria.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import dev.galeria.core.model.library.*
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import javax.swing.JFileChooser
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

enum class Tab(val label: String) { PHOTOS("Fotos"), VIDEOS("Videos"), ALBUMS("Álbumes") }

/** Lo que se recuerda al abrir un archivo y volver. */
class GalleryMemory {
    var tab by mutableStateOf(Tab.PHOTOS)
    var album by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    /** Rutas de los archivos marcados. */
    var selection by mutableStateOf(emptySet<String>())
    /** Donde empezó la selección por rango, y el último archivo que recorrieron las flechas. */
    private var anchor: String? = null
    var cursor by mutableStateOf<String?>(null); private set
    val grid = LazyGridState()
    /** Se están arrastrando archivos hacia otro programa. */
    var draggingOut = false

    fun open(tab: Tab, album: String? = null) {
        if (this.tab != tab || this.album != album) { clear(); grid.requestScrollToItem(0) }
        this.tab = tab; this.album = album; query = ""
    }
    private var lastPress = "" to 0L
    /** Se recuerda el último clic de toda la cuadrícula: A, B, A muy seguidos no es un doble clic en A. */
    fun isDoubleClick(uri: String): Boolean {
        val now = System.nanoTime() / 1_000_000
        val double = lastPress.first == uri && now - lastPress.second < 400
        lastPress = if (double) "" to 0L else uri to now
        return double
    }
    fun clear() { selection = emptySet(); anchor = null; cursor = null }
    fun only(uri: String) { selection = setOf(uri); anchor = uri; cursor = uri }
    fun toggle(uri: String) { selection = if (uri in selection) selection - uri else selection + uri; anchor = uri; cursor = uri }
    fun rangeTo(uri: String, order: List<String>) {
        val from = order.indexOf(anchor); val to = order.indexOf(uri)
        if (from < 0) return only(uri)
        selection = order.subList(minOf(from, to), maxOf(from, to) + 1).toSet(); cursor = uri
    }
    fun replaced(uri: String, by: String?) {
        if (uri in selection) selection = if (by == null) selection - uri else selection - uri + by
        if (anchor == uri) anchor = by
        if (cursor == uri) cursor = by
    }
}

fun chooseFolder(): String? = JFileChooser().run {
    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    dialogTitle = "Elegir carpeta"
    if (showOpenDialog(null) == JFileChooser.APPROVE_OPTION) selectedFile.path else null
}

fun chooseFile(title: String): String? = FileDialog(null as Frame?, title).run { isVisible = true; file?.let { File(directory, it).path } }

@Composable
fun GalleryScreen(app: AppModel, keys: Keys) {
    val memory = app.gallery
    val zone = remember { ZoneId.systemDefault() }
    val all = app.entries
    val albums = remember(all) { foldersOf(all.orEmpty()) }
    val album = memory.album?.let { id -> albums.firstOrNull { it.id == id } }
    val kind = when { album != null -> null; memory.tab == Tab.PHOTOS -> MediaKind.IMAGE; else -> MediaKind.VIDEO }
    val showsAlbums = album == null && memory.tab == Tab.ALBUMS
    val days = remember(all, album, kind, memory.query, showsAlbums) {
        if (showsAlbums) emptyList() else all.orEmpty().applyFilter(MediaFilter(kind, album?.id, query = memory.query), LocalDate.now(), zone).byDay(zone)
    }
    val files = remember(days) { days.flatMap { it.entries } }
    val order = remember(files) { files.map { it.uri } }
    val picked = remember(files, memory.selection) { files.filter { it.uri in memory.selection } }
    var renaming by remember { mutableStateOf<MediaEntry?>(null) }
    var typing by remember { mutableStateOf(false) }
    val search = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val open = { item: MediaEntry -> memory.only(item.uri); app.open(item, files) }

    fun move(by: Int, extend: Boolean) {
        if (order.isEmpty()) return
        val now = order.indexOf(memory.cursor)
        val next = if (now < 0) 0 else (now + by).coerceIn(order.indices)
        if (extend) memory.rangeTo(order[next], order) else memory.only(order[next])
        if (memory.grid.layoutInfo.visibleItemsInfo.none { it.key == order[next] && it.offset.y >= 0 && it.offset.y + it.size.height <= memory.grid.layoutInfo.viewportEndOffset }) {
            var row = next; for (d in days) { row++; if (order[next] in d.entries.map { it.uri }) break } // cada día añade su encabezado
            scope.launch { memory.grid.animateScrollToItem(row, -200) }
        }
    }
    OnKeys(keys) { e ->
        if (renaming != null) return@OnKeys false
        if (e.isCtrlPressed) when (e.key) {
            Key.F -> search.requestFocus()
            Key.A -> if (typing) return@OnKeys false else memory.selection = order.toSet()
            Key.C -> if (typing || picked.isEmpty()) return@OnKeys false else app.copy(picked)
            Key.I -> app.configure { it.copy(showPanel = !it.showPanel) }
            else -> return@OnKeys false
        } else if (typing) { if (e.key == Key.Escape || e.key == Key.Enter) focus.clearFocus() else return@OnKeys false } else {
            val columns = memory.grid.layoutInfo.maxSpan.coerceAtLeast(1)
            when (e.key) {
                Key.DirectionRight -> move(1, e.isShiftPressed)
                Key.DirectionLeft -> move(-1, e.isShiftPressed)
                Key.DirectionDown -> move(columns, e.isShiftPressed)
                Key.DirectionUp -> move(-columns, e.isShiftPressed)
                Key.Enter, Key.Spacebar -> files.firstOrNull { it.uri == memory.cursor }?.let(open) ?: return@OnKeys false
                Key.Delete -> app.moveToTrash(picked)
                Key.F2 -> renaming = picked.singleOrNull()
                Key.F5 -> app.rescan()
                Key.Escape -> if (memory.selection.isNotEmpty()) memory.clear() else if (album != null) memory.open(Tab.ALBUMS)
                else -> return@OnKeys false
            }
        }
        true
    }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f)) {
            Toolbar(
                album?.name ?: memory.tab.label, if (all == null) null else if (showsAlbums) "${albums.size}" else countLabel(files.count { !it.isVideo }, files.count { it.isVideo }),
                onBack = if (album != null) ({ memory.open(Tab.ALBUMS) }) else null,
            ) {
                SearchBox(memory.query, search, { typing = it }, Modifier.weight(1.3f)) { memory.query = it }
                if (!showsAlbums) Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Symbols.GridView, null, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                    var size by remember { mutableStateOf(app.config.thumbSize.toFloat()) }
                    Slider(
                        app.config.thumbSize.toFloat().coerceIn(90f, 320f), { size = it; app.previewThumbSize(it.roundToInt()) }, Modifier.width(110.dp).padding(horizontal = 8.dp).semantics { this.contentDescriptionOf("Tamaño de las miniaturas") },
                        valueRange = 90f..320f, onValueChangeFinished = { app.configure { it.copy(thumbSize = size.roundToInt()) } },
                    )
                }
                ToolButton(Symbols.CreateNewFolder, "Añadir carpeta") { chooseFolder()?.let { app.addFolders(listOf(it)) } }
                ToolButton(Symbols.Refresh, "Actualizar", hint = "F5") { app.rescan() }
                if (!showsAlbums) ToolButton(Symbols.RightPanelOpen, "Propiedades", active = app.config.showPanel, hint = "Ctrl+I") { app.configure { it.copy(showPanel = !it.showPanel) } }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                    // Un clic en un hueco quita la selección, como en el Explorador.
                    awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Press) { focus.clearFocus(); if (e.changes.none { it.isConsumed }) memory.clear() } } }
                },
            ) {
                when {
                    all == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    showsAlbums -> {
                        val found = albums.filter { it.name.contains(memory.query.trim(), ignoreCase = true) }
                        if (found.isEmpty()) EmptyState(Symbols.PhotoAlbum, "No hay álbumes") else AlbumGrid(app, found) { memory.open(Tab.ALBUMS, it.id) }
                    }
                    files.isEmpty() && memory.query.isNotBlank() -> EmptyState(Symbols.Search, "Sin resultados para «${memory.query}»", "Prueba con otra parte del nombre.")
                    files.isEmpty() -> EmptyState(Symbols.PhotoLibrary, "Aquí no hay nada todavía", "Arrastra una carpeta hasta aquí o elígela con el botón.") {
                        Button({ chooseFolder()?.let { app.addFolders(listOf(it)) } }) { Text("Añadir carpeta") }
                    }
                    else -> DayGrid(app, days, order, picked, open) { renaming = it }
                }
                androidx.compose.animation.AnimatedVisibility(
                    picked.size > 1, Modifier.align(Alignment.BottomCenter).padding(20.dp), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
                ) { SelectionBar(app, picked) }
            }
        }
        AnimatedVisibility(app.config.showPanel && !showsAlbums, enter = androidx.compose.animation.expandHorizontally() + fadeIn(), exit = androidx.compose.animation.shrinkHorizontally() + fadeOut()) {
            InfoPanel(app, picked) { if (it is PanelAction.Open) open(it.item) else if (it is PanelAction.Rename) renaming = it.item }
        }
    }
    renaming?.let { item -> RenameDialog(item, { app.rename(item, it); renaming = null }) { renaming = null } }
}

private fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.contentDescriptionOf(text: String) { this[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription] = listOf(text) }

@Composable
private fun SelectionBar(app: AppModel, items: List<MediaEntry>) = Row(
    Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
        .glass(CircleShape, tint = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f)).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    Text("${items.size} seleccionados", style = MaterialTheme.typography.labelLarge)
    Text(formatSize(items.sumOf { it.sizeBytes }), Modifier.padding(start = 6.dp, end = 12.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    ToolButton(Symbols.ContentCopy, "Copiar para compartir", hint = "Ctrl+C") { app.copy(items) }
    ToolButton(Symbols.Delete, "Borrar", hint = "Supr") { app.moveToTrash(items) }
    ToolButton(Symbols.Close, "Quitar la selección", hint = "Esc") { app.gallery.clear() }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun DayGrid(app: AppModel, days: List<DayGroup>, order: List<String>, picked: List<MediaEntry>, onOpen: (MediaEntry) -> Unit, onRename: (MediaEntry) -> Unit) {
    val today = LocalDate.now()
    val memory = app.gallery
    val currentPicked by rememberUpdatedState(picked)
    val currentOrder by rememberUpdatedState(order)
    ScrollingGrid(app.config.thumbSize, memory.grid) {
        for (group in days) {
            item(key = group.day.toString(), span = { GridItemSpan(maxLineSpan) }, contentType = "dia") { DayHeader(group.day.dayLabel(today), group.entries.size) }
            items(group.entries, key = { it.uri }, contentType = { "archivo" }) { item ->
                val on = item.uri in memory.selection
                val hover = remember { MutableInteractionSource() }
                val hovered by hover.collectIsHoveredAsState()
                var menuAt by remember { mutableStateOf<Offset?>(null) }
                var onlyOnRelease by remember { mutableStateOf(false) }
                val info by produceState(app.thumbnails.knownInfo(item), item) { if (item.isVideo && value == null) value = app.thumbnails.info(item) }
                Box(
                    Modifier.animateItem().hoverable(hover).semantics { selected = on; onClick("Abrir") { onOpen(item); true } }
                        .dragAndDropSource({ drawRoundRect(Future.Purple, size = Size(96f, 96f), cornerRadius = CornerRadius(18f), alpha = 0.75f) }) {
                            val files = if (item.uri in memory.selection) currentPicked else listOf(item)
                            memory.draggingOut = true
                            DragAndDropTransferData(DragAndDropTransferable(fileTransfer(files)), listOf(DragAndDropTransferAction.Copy), onTransferCompleted = { memory.draggingOut = false })
                        }
                        .onPointerEvent(PointerEventType.Press) { e ->
                            val keys = e.keyboardModifiers
                            if (e.button == PointerButton.Secondary) {
                                if (item.uri !in memory.selection) memory.only(item.uri)
                                menuAt = e.changes.first().position
                            } else if (e.button == null || e.button == PointerButton.Primary) {
                                val double = memory.isDoubleClick(item.uri)
                                onlyOnRelease = false
                                when {
                                    keys.isCtrlPressed -> memory.toggle(item.uri)
                                    keys.isShiftPressed -> memory.rangeTo(item.uri, currentOrder)
                                    double -> onOpen(item)
                                    // Con varios marcados se espera a soltar: puede ser el principio de un arrastre.
                                    item.uri in memory.selection -> onlyOnRelease = true
                                    else -> memory.only(item.uri)
                                }
                            }
                            e.changes.forEach { it.consume() }
                        }
                        .onPointerEvent(PointerEventType.Release) { if (onlyOnRelease && !memory.draggingOut) memory.only(item.uri); onlyOnRelease = false },
                ) {
                    MediaTile(on, showMark = hovered || memory.selection.size > 1, video = item.isVideo, duration = info?.durationMs?.let(::formatTime)) { Thumbnail(app, item, Modifier.fillMaxSize()) }
                    if (hovered || memory.selection.size > 1) Box(
                        Modifier.size(36.dp).semantics { selected = on; contentDescriptionOf("Marcar ${item.name}") }
                            .onPointerEvent(PointerEventType.Press) { e -> if (e.button != PointerButton.Secondary) { memory.toggle(item.uri); e.changes.forEach { it.consume() } } },
                    )
                    MenuAt(menuAt, { menuAt = null }) {
                        val several = picked.size > 1
                        val run = { action: () -> Unit -> { menuAt = null; action() } }
                        if (several) MenuTitle("${picked.size} seleccionados")
                        if (!several) MenuOption(Symbols.OpenInFull, "Abrir", "Intro", onClick = run { onOpen(item) })
                        MenuOption(Symbols.ContentCopy, "Copiar para compartir", "Ctrl+C", onClick = run { app.copy(picked) })
                        if (!several) {
                            MenuOption(Symbols.FolderOpen, "Mostrar en su carpeta", onClick = run { app.reveal(item) })
                            MenuOption(Symbols.Edit, "Renombrar", "F2", onClick = run { onRename(item) })
                        }
                        MenuLine()
                        MenuOption(Symbols.Delete, "Borrar", "Supr", danger = true, onClick = run { app.moveToTrash(picked) })
                    }
                }
            }
        }
    }
}

@Composable
fun ScrollingGrid(cell: Int, state: LazyGridState = rememberLazyGridState(), gap: Int = 4, content: LazyGridScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(cell.dp), Modifier.fillMaxSize(), state, contentPadding = PaddingValues(start = 16.dp, end = 22.dp, bottom = 88.dp),
            horizontalArrangement = Arrangement.spacedBy(gap.dp), verticalArrangement = Arrangement.spacedBy(gap.dp), content = content,
        )
        VerticalScrollbar(
            rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 4.dp),
            style = LocalScrollbarStyle.current.copy(thickness = 8.dp, shape = CircleShape, unhoverColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), hoverColor = MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
fun Thumbnail(app: AppModel, item: MediaEntry, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, description: String? = item.name) {
    val image by produceState(app.thumbnails.cached(item), item) { if (value == null) value = app.thumbnails.load(item) }
    Box(modifier, Alignment.Center) {
        image?.let { Image(it, description, Modifier.fillMaxSize(), contentScale = scale) }
            ?: Icon(if (item.isVideo) Symbols.Movie else Symbols.Image, description, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AlbumGrid(app: AppModel, albums: List<MediaFolder>, onOpen: (MediaFolder) -> Unit) = ScrollingGrid(190, gap = 18) {
    items(albums, key = { it.id }) { album ->
        AlbumCard(album, Modifier.animateItem().clip(RoundedCornerShape(24.dp, 24.dp, 10.dp, 10.dp)).clickable { onOpen(album) }) { album.cover?.let { Thumbnail(app, it, Modifier.fillMaxSize()) } }
    }
}
