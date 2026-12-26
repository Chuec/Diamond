package dev.galeria.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.library.foldersOf

/** Barra lateral fija. Con [compact] solo quedan los iconos, para ventanas estrechas. */
@Composable
fun Sidebar(app: AppModel, screen: Screen, compact: Boolean, icon: Painter) {
    val all = app.entries.orEmpty()
    val albums = remember(all) { foldersOf(all) }
    val memory = app.gallery
    fun here(tab: Tab, album: String? = null) = screen == Screen.Gallery && memory.tab == tab && memory.album == album
    fun open(tab: Tab, album: String? = null) { app.switchTo(Screen.Gallery); memory.open(tab, album) }
    Row(Modifier.fillMaxHeight().width(if (compact) 72.dp else 240.dp).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 14.dp), Arrangement.spacedBy(2.dp)) {
            Row(Modifier.padding(start = 8.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Image(icon, null, Modifier.size(36.dp).clip(CircleShape))
                if (!compact) Text("Diamond", style = MaterialTheme.typography.titleLarge)
            }
            SideItem(if (here(Tab.PHOTOS)) Symbols.PhotoLibraryFill else Symbols.PhotoLibrary, "Fotos", here(Tab.PHOTOS), compact, "${all.count { !it.isVideo }}", "Ctrl+1") { open(Tab.PHOTOS) }
            SideItem(if (here(Tab.VIDEOS)) Symbols.MovieFill else Symbols.Movie, "Videos", here(Tab.VIDEOS), compact, "${all.count { it.isVideo }}", "Ctrl+2") { open(Tab.VIDEOS) }
            SideItem(if (here(Tab.ALBUMS)) Symbols.PhotoAlbumFill else Symbols.PhotoAlbum, "Álbumes", here(Tab.ALBUMS), compact, "${albums.size}", "Ctrl+3") { open(Tab.ALBUMS) }
            if (compact) Spacer(Modifier.weight(1f)) else {
                Text("Carpetas", Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp), MaterialTheme.colorScheme.accentText, style = MaterialTheme.typography.labelMedium)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(albums, key = { it.id }) { a -> SideItem(if (here(Tab.ALBUMS, a.id)) Symbols.FolderFill else Symbols.Folder, a.name, here(Tab.ALBUMS, a.id), false, "${a.photos + a.videos}", a.id, small = true) { open(Tab.ALBUMS, a.id) } }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SideItem(if (screen == Screen.Trash) Symbols.DeleteFill else Symbols.Delete, "Papelera", screen == Screen.Trash, compact, null, null) { app.switchTo(Screen.Trash) }
            SideItem(Symbols.Settings, "Ajustes", screen == Screen.Settings, compact, null, "Ctrl+,") { app.switchTo(Screen.Settings) }
            if (!compact && all.isNotEmpty()) Row(Modifier.padding(start = 14.dp, top = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(Symbols.HardDrive, null, Modifier.size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${formatSize(all.sumOf { it.sizeBytes })} en tu galería", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SideItem(icon: ImageVector, label: String, selected: Boolean, compact: Boolean, count: String?, hint: String?, small: Boolean = false, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
    val tint = if (selected) MaterialTheme.colorScheme.accentText else MaterialTheme.colorScheme.onSurfaceVariant
    TooltipArea({ if (compact || hint != null) Tip(listOfNotNull(label.takeIf { compact }, hint).joinToString("  ·  ")) }) {
        Row(
            Modifier.fillMaxWidth().height(if (small) 36.dp else 44.dp).clip(MaterialTheme.shapes.medium).background(fill).selectable(selected, role = Role.Tab, onClick = onClick)
                .semantics { if (compact) contentDescription = label }.padding(horizontal = 14.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(if (small) 18.dp else 22.dp), tint)
            if (!compact) {
                Text(label, Modifier.weight(1f), if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, style = if (small) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelLarge)
                if (count != null) Text(count, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
