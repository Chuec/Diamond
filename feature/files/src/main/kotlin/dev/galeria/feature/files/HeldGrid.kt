package dev.galeria.feature.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.galeria.core.designsystem.MediaTile
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.formatTime
import dev.galeria.core.model.MediaKind
import dev.galeria.core.model.files.HeldFile
import dev.galeria.media.library.thumbnail
import dev.galeria.media.library.toEntry
import kotlinx.coroutines.delay

@Composable
internal fun HeldGrid(items: List<HeldFile>, padding: PaddingValues, selected: Set<HeldFile> = emptySet(), onClick: (HeldFile) -> Unit) {
    LazyVerticalGrid(
        GridCells.Adaptive(110.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(6.dp, padding.calculateTopPadding() + 6.dp, 6.dp, padding.calculateBottomPadding() + 6.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items(items, key = { it.file.path }) { item ->
            val entry = remember(item) { item.toEntry() }
            val marked = item in selected
            MediaTile(
                marked, showMark = selected.isNotEmpty(), Modifier.animateItem().semantics { if (selected.isNotEmpty()) this.selected = marked }
                    .clip(MaterialTheme.shapes.extraSmall).clickable { onClick(item) },
                video = entry?.kind == MediaKind.VIDEO, duration = entry?.durationMs?.takeIf { it > 0 }?.let(::formatTime),
            ) { AsyncImage(entry?.thumbnail(), item.file.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Bar(title: String, onBack: () -> Unit, selecting: Boolean = false, actions: @Composable () -> Unit = {}) = TopAppBar(
    { Text(title) }, navigationIcon = { IconButton(onBack) { Icon(if (selecting) Symbols.Close else Symbols.ArrowBack, if (selecting) "Quitar la selección" else "Volver") } }, actions = { actions() },
    colors = TopAppBarDefaults.topAppBarColors(MaterialTheme.colorScheme.background),
)

/** Impide tocar nada mientras se mueve un archivo. Solo aparece si la operación tarda. */
@Composable
fun BusyDialog(viewModel: FilesViewModel) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(busy != null) { visible = false; if (busy != null) { delay(400); visible = true } }
    val label = busy ?: return
    if (visible) Dialog({}, DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.padding(24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                CircularProgressIndicator(); Text(label)
            }
        }
    }
}
