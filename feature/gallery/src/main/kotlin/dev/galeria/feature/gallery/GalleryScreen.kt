package dev.galeria.feature.gallery

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.galeria.core.designsystem.DetailsSheet
import dev.galeria.core.designsystem.EmptyState
import dev.galeria.core.designsystem.FutureMenu
import dev.galeria.core.designsystem.MenuLine
import dev.galeria.core.designsystem.MenuOption
import dev.galeria.core.designsystem.MenuTitle
import dev.galeria.core.designsystem.RenameDialog
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.behindGlass
import dev.galeria.core.designsystem.glass
import dev.galeria.core.designsystem.glassTint
import dev.galeria.core.designsystem.rememberBackdrop
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.library.DateFilter
import dev.galeria.core.model.library.DayGroup
import dev.galeria.core.model.library.MediaFilter
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Lo que la galería pide al resto de la app. */
class GalleryActions(
    val onSettings: () -> Unit,
    val onTrashScreen: () -> Unit,
    val onVault: () -> Unit,
    val onColumns: (Int) -> Unit,
    val onShare: (List<MediaEntry>) -> Unit,
    val onTrash: (List<MediaEntry>) -> Unit,
    val onHide: (List<MediaEntry>) -> Unit,
    /** Se llama antes de abrir el diálogo: puede hacer falta un permiso. */
    val beforeRename: (() -> Unit) -> Unit,
    val onRename: (MediaEntry, String) -> Unit,
    val details: suspend (MediaEntry) -> List<Pair<String, String>>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(viewModel: GalleryViewModel, columns: Int, actions: GalleryActions, onOpen: (MediaEntry) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var access by remember { mutableStateOf(context.access()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var pickingDates by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf<MediaEntry?>(null) }
    var renaming by remember { mutableStateOf<MediaEntry?>(null) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val pager = rememberPagerState { Section.entries.size }
    val backdrop = rememberBackdrop()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asked = true
        access = context.access()
        viewModel.refresh()
    }
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(viewModel::addFolder) }
    val pickTree = {
        try { treePicker.launch(null) } catch (_: ActivityNotFoundException) { viewModel.noFolderPicker() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { // el permiso pudo cambiar en Ajustes
        access = context.access()
        viewModel.onAccess(access)
    }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.clearMessage() } }

    val now = state
    val album = filter.folderId != null
    val section = Section.entries[pager.currentPage]
    val closeSearch = { searching = false; viewModel.setFilter(filter.copy(query = "")) }
    val closeAlbum = { searching = false; viewModel.setFilter(filter.copy(folderId = null, query = "")) }
    // Se borró lo último que tenía el álbum abierto.
    LaunchedEffect(now, filter) { if (album && now != null && now.filter == filter && now.album == null) closeAlbum() }

    // La selección se limita siempre a lo que hay en pantalla.
    val days = when { now == null -> emptyList(); album -> now.albumDays; section == Section.PHOTOS -> now.photos; section == Section.VIDEOS -> now.videos; else -> emptyList() }
    val selected = remember(days, viewModel.selection) { if (viewModel.selection.isEmpty()) emptyList() else days.flatMap { it.entries }.filter { it.uri in viewModel.selection } }
    val selecting = selected.isNotEmpty()
    val clear = { viewModel.selection = emptySet() }
    LaunchedEffect(Unit) { snapshotFlow { pager.currentPage }.drop(1).collect { clear() } }
    LaunchedEffect(filter.folderId) { if (now?.filter?.folderId != filter.folderId) clear() }

    BackHandler(album) { closeAlbum() }
    BackHandler(searching) { closeSearch() }
    BackHandler(selecting) { clear() }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }

    // Con una carpeta añadida a mano la galería es útil aunque no haya permiso para ver el resto.
    val showLibrary = access != Access.NONE || now?.albums?.any { it.isTree } == true || searching || album
    val goTo = { target: Section -> if (album) closeAlbum(); scope.launch { pager.animateScrollToPage(target.ordinal) }; Unit }

    ModalNavigationDrawer(
        drawerState = drawer, gesturesEnabled = drawer.isOpen, // cerrado, deslizar cambia de sección
        drawerContent = {
            GalleryDrawer(now?.totals) { action ->
                scope.launch { drawer.close() }
                when (action) {
                    DrawerAction.HOME -> { viewModel.setFilter(MediaFilter()); searching = false; scope.launch { pager.scrollToPage(0) } }
                    DrawerAction.SEARCH -> searching = true
                    DrawerAction.DATES -> pickingDates = true
                    DrawerAction.ADD_FOLDER -> pickTree()
                    DrawerAction.TRASH -> actions.onTrashScreen()
                    DrawerAction.VAULT -> actions.onVault()
                    DrawerAction.SETTINGS -> actions.onSettings()
                }
            }
        },
    ) {
        BoxWithConstraints {
            val wide = maxWidth >= 600.dp
            // Al buscar, cada sección dice cuántos resultados tiene: pueden estar en otra distinta de la abierta.
            val found = now?.takeIf { filter.query.isNotBlank() && !album }?.let { s -> listOf(s.photos.sumOf { it.entries.size }, s.videos.sumOf { it.entries.size }, s.albums.size) }
            Row {
                if (wide && showLibrary) SectionRail(section, found, goTo)
                Scaffold(
                    // La barra lateral ya deja sitio a la cámara: sin esto el margen se aplicaría dos veces.
                    Modifier.weight(1f).then(if (wide && showLibrary) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier),
                    snackbarHost = { SnackbarHost(snackbar) },
                    topBar = {
                        Column(Modifier.fillMaxWidth().glass(RectangleShape, backdrop, MaterialTheme.colorScheme.background.copy(alpha = glassTint().alpha + 0.08f), border = false)) {
                            TopAppBar(
                                title = {
                                    when {
                                        selecting -> Text(if (selected.size == 1) "1 seleccionado" else "${selected.size} seleccionados", maxLines = 1)
                                        searching -> SearchField(filter.query) { viewModel.setFilter(filter.copy(query = it)) }
                                        else -> Text(if (album) now?.album?.name.orEmpty() else section.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                },
                                navigationIcon = {
                                    when {
                                        selecting -> IconButton(clear) { Icon(Symbols.Close, "Quitar la selección") }
                                        searching -> IconButton(closeSearch) { Icon(Symbols.ArrowBack, "Cerrar búsqueda") }
                                        album -> IconButton(closeAlbum) { Icon(Symbols.ArrowBack, "Volver") }
                                        else -> IconButton({ scope.launch { drawer.open() } }) { Icon(Symbols.Menu, "Menú") }
                                    }
                                },
                                actions = {
                                    if (selecting) IconButton({ viewModel.selection = days.flatMapTo(HashSet()) { d -> d.entries.map { it.uri } } }) { Icon(Symbols.SelectAll, "Seleccionar todo") }
                                    else {
                                        if (!searching) IconButton({ searching = true }) { Icon(Symbols.Search, "Buscar") }
                                        ViewMenu(
                                            filter.date, { viewModel.setFilter(filter.copy(date = it)) }, { pickingDates = true }, pickTree,
                                            onForget = now?.album?.takeIf { album && it.isTree }?.let { shown -> { viewModel.removeFolder(shown.id) } }, actions.onSettings,
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(Color.Transparent, Color.Transparent),
                            )
                            if (showLibrary && access != Access.FULL) TextButton({ launcher.launch(requested) }, Modifier.align(Alignment.CenterHorizontally)) {
                                Text(if (access == Access.PARTIAL) "Solo ves los archivos elegidos · Elegir más" else "Solo ves tus carpetas · Ver todo")
                            }
                            if (showLibrary && filter.date != DateFilter.Any) InputChip(
                                true, { viewModel.setFilter(filter.copy(date = DateFilter.Any)) }, { Text(filter.date.label()) },
                                Modifier.padding(horizontal = 16.dp), trailingIcon = { Icon(Symbols.Close, "Quitar filtro de fecha") },
                            )
                        }
                    },
                    bottomBar = {
                        if (showLibrary) FloatingBar(selecting, showSections = !wide, backdrop, section, found, goTo) {
                            SelectionActions(selected, actions, onDetails = { showing = it }, onRename = { item -> actions.beforeRename { renaming = item } }, onDone = clear)
                        }
                    },
                ) { padding ->
                    Box(Modifier.fillMaxSize().behindGlass(backdrop, MaterialTheme.colorScheme.background)) {
                        val open = { list: List<DayGroup>, item: MediaEntry -> viewModel.opened(list); onOpen(item) }
                        @Composable fun Grid(list: List<DayGroup>) = if (list.isEmpty()) Empty(filter, padding) else DayGrid(
                            list, columns, padding, viewModel.selection, { viewModel.selection = it }, actions.onColumns,
                        ) { open(list, it) }
                        when {
                            !showLibrary -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { PermissionRequest(asked, onAllow = { launcher.launch(requested) }, onPickFolder = pickTree) }
                            now == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                            else -> AnimatedContent(
                                now.album?.id, transitionSpec = {
                                    if (targetState != null) (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith fadeOut()
                                    else fadeIn() togetherWith (fadeOut() + scaleOut(targetScale = 0.94f))
                                }, label = "álbum",
                            ) { id ->
                                if (id != null) {
                                    // Mientras se cierra, el álbum ya no está en el estado: se conserva lo último que mostró.
                                    var last by remember { mutableStateOf(now.albumDays) }
                                    if (now.album?.id == id) last = now.albumDays
                                    Grid(last)
                                } else HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !selecting) { page ->
                                    when (Section.entries[page]) {
                                        Section.PHOTOS -> Grid(now.photos)
                                        Section.VIDEOS -> Grid(now.videos)
                                        Section.ALBUMS -> if (now.albums.isEmpty()) Empty(filter, padding) else AlbumGrid(now.albums, padding) {
                                            searching = false
                                            viewModel.setFilter(filter.copy(folderId = it.id, query = ""))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (pickingDates) RangeDialog(filter.date as? DateFilter.Range, { pickingDates = false }) {
        viewModel.setFilter(filter.copy(date = it)); pickingDates = false
    }
    showing?.let { DetailsSheet(it, actions.details) { showing = null } }
    renaming?.let { item -> RenameDialog(item, { actions.onRename(item, it); renaming = null; clear() }) { renaming = null } }
}

@Composable
private fun Empty(filter: MediaFilter, padding: PaddingValues) =
    if (filter.query.isNotBlank() || filter.date != DateFilter.Any) EmptyState(Symbols.Search, "Nada coincide con tu búsqueda", "Prueba con otro nombre o cambia las fechas.", Modifier.padding(padding))
    else EmptyState(Symbols.PhotoLibrary, "Aquí no hay nada todavía", "Tus fotos y videos aparecerán aquí en cuanto los haya.", Modifier.padding(padding))

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // El texto vive aquí: si dependiera del filtro, que va por otro hilo, el cursor saltaría al escribir rápido.
    var text by rememberSaveable { mutableStateOf(query) }
    TextField(
        text, { text = it; onChange(it) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text("Buscar por nombre") },
        trailingIcon = { if (text.isNotEmpty()) IconButton({ text = ""; onChange("") }) { Icon(Symbols.Close, "Borrar texto") } },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun ViewMenu(date: DateFilter, onDate: (DateFilter) -> Unit, onPickDates: () -> Unit, onAddFolder: () -> Unit, onForget: (() -> Unit)?, onSettings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Symbols.MoreVert, "Más opciones") }
        FutureMenu(open, { open = false }) {
            val run = { action: () -> Unit -> { open = false; action() } }
            MenuTitle("Mostrar")
            for (d in listOf(DateFilter.Any, DateFilter.LastDays(1), DateFilter.LastDays(7), DateFilter.LastDays(30), DateFilter.LastDays(365)))
                MenuOption(if (d == date) Symbols.CheckCircleFill else Symbols.RadioButtonUnchecked, if (d == DateFilter.Any) "Cualquier fecha" else d.label(), onClick = run { onDate(d) })
            MenuOption(Symbols.CalendarMonth, "Elegir fechas…", onClick = run(onPickDates))
            MenuLine()
            MenuOption(Symbols.CreateNewFolder, "Añadir carpeta…", onClick = run(onAddFolder))
            if (onForget != null) MenuOption(Symbols.VisibilityOff, "Dejar de mostrar esta carpeta", onClick = run(onForget))
            MenuOption(Symbols.Settings, "Ajustes", onClick = run(onSettings))
        }
    }
}
