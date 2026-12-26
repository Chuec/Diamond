package dev.galeria.feature.files

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.galeria.core.designsystem.EmptyState
import dev.galeria.core.designsystem.FutureMenu
import dev.galeria.core.designsystem.MenuOption
import dev.galeria.core.designsystem.Segments
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.glass
import dev.galeria.core.model.MediaKind
import dev.galeria.core.model.files.HeldFile
import dev.galeria.media.library.toEntry
import kotlinx.coroutines.launch

@Composable
fun TrashScreen(viewModel: FilesViewModel, withAccess: (() -> Unit) -> Unit, onChanged: () -> Unit, onBack: () -> Unit) {
    val loaded by viewModel.trash.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf(emptySet<HeldFile>()) }
    var deleting by remember { mutableStateOf<List<HeldFile>?>(null) }
    var menu by remember { mutableStateOf(false) }
    val allowed = viewModel.canManage()
    LaunchedEffect(allowed) { viewModel.loadTrash() }
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState { 2 }
    val sections = remember(loaded) {
        val (videos, images) = loaded.orEmpty().partition { it.toEntry()?.kind == MediaKind.VIDEO }
        listOf(images, videos)
    }
    // Todas las acciones se limitan al apartado que se está viendo.
    val section = pager.currentPage
    val sectionName = if (section == 0) "imágenes" else "videos"
    val items = sections[section]
    LaunchedEffect(section) { picked = emptySet() }
    val selected = picked.intersect(items.toSet())
    BackHandler(selected.isNotEmpty()) { picked = emptySet() }

    Scaffold(
        topBar = { Column {
            Bar(
                if (selected.isEmpty()) "Papelera" else if (selected.size == 1) "1 seleccionado" else "${selected.size} seleccionados",
                { if (selected.isEmpty()) onBack() else picked = emptySet() }, selecting = selected.isNotEmpty(),
            ) {
                if (items.isNotEmpty()) {
                    IconButton({ menu = true }) { Icon(Symbols.MoreVert, "Más opciones") }
                    FutureMenu(menu, { menu = false }) {
                        MenuOption(Symbols.SelectAll, "Seleccionar todo: $sectionName") { menu = false; picked = items.toSet() }
                        MenuOption(Symbols.DeleteForever, "Vaciar: $sectionName", danger = true) { menu = false; deleting = items }
                    }
                }
            }
            if (allowed && loaded != null) Segments(
                listOf("Imágenes (${sections[0].size})", "Videos (${sections[1].size})"), section, Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            ) { scope.launch { pager.animateScrollToPage(it) } }
        } },
        bottomBar = {
            AnimatedVisibility(selected.isNotEmpty(), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).glass(MaterialTheme.shapes.extraLarge).padding(10.dp), Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton({ deleting = selected.toList() }, Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Eliminar") }
                    Button({ withAccess { viewModel.restore(selected.toList(), onChanged) } }, Modifier.weight(1f)) { Text("Restaurar") }
                }
            }
        },
    ) { padding ->
        when {
            !allowed -> EmptyState(Symbols.Delete, "La papelera necesita permiso", "Sin él, la app no puede mover ni recuperar archivos.", Modifier.padding(padding)) {
                Button({ withAccess { viewModel.loadTrash() } }) { Text("Dar permiso") }
            }
            loaded == null -> Unit
            else -> HorizontalPager(pager, Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) { page ->
                val list = sections[page]
                if (list.isEmpty()) EmptyState(Symbols.Delete, if (page == 0) "No hay imágenes en la papelera" else "No hay videos en la papelera", "Lo que borres esperará aquí hasta que decidas.")
                else Column {
                    Text(
                        "Se quedan aquí hasta que tú los elimines. Toca un archivo para seleccionarlo.",
                        Modifier.padding(horizontal = 18.dp, vertical = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                    HeldGrid(list, PaddingValues(bottom = padding.calculateBottomPadding()), selected) { picked = if (it in selected) selected - it else selected + it }
                }
            }
        }
    }
    deleting?.let { list ->
        AlertDialog(
            { deleting = null }, title = { Text(if (list.size == 1) "¿Eliminar para siempre?" else "¿Eliminar ${list.size} archivos para siempre?") },
            text = { Text("Esta acción no se puede deshacer.") }, dismissButton = { TextButton({ deleting = null }) { Text("Cancelar") } },
            confirmButton = { TextButton({ deleting = null; withAccess { viewModel.deleteForever(list) } }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) } },
        )
    }
}
