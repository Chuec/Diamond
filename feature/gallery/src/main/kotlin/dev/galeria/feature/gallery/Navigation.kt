package dev.galeria.feature.gallery

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.Backdrop
import dev.galeria.core.designsystem.BarAction
import dev.galeria.core.designsystem.FutureMenu
import dev.galeria.core.designsystem.MenuOption
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.accentText
import dev.galeria.core.designsystem.glass
import dev.galeria.core.model.MediaEntry

internal enum class Section(val label: String) {
    PHOTOS("Fotos"), VIDEOS("Videos"), ALBUMS("Álbumes");

    fun icon(filled: Boolean): ImageVector = when (this) {
        PHOTOS -> if (filled) Symbols.PhotoLibraryFill else Symbols.PhotoLibrary
        VIDEOS -> if (filled) Symbols.MovieFill else Symbols.Movie
        ALBUMS -> if (filled) Symbols.PhotoAlbumFill else Symbols.PhotoAlbum
    }
}

/** Píldora flotante: secciones de la galería o, al seleccionar archivos, lo que se puede hacer con ellos. */
@Composable
internal fun FloatingBar(
    selecting: Boolean, showSections: Boolean, backdrop: Backdrop, current: Section, found: List<Int>?, onSection: (Section) -> Unit, actions: @Composable RowScope.() -> Unit,
) = Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), Alignment.Center) {
    AnimatedContent(
        selecting, transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { it / 2 } + fadeOut()) }, contentAlignment = Alignment.BottomCenter, label = "barra",
    ) { on ->
        if (on) Row(Modifier.widthIn(max = 460.dp).fillMaxWidth().glass(MaterialTheme.shapes.extraLarge, backdrop).padding(6.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically, actions)
        else if (showSections) Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().glass(CircleShape, backdrop).padding(6.dp).selectableGroup(), Arrangement.spacedBy(4.dp)) {
            Section.entries.forEach { SectionItem(it, it == current, found?.get(it.ordinal), Modifier.weight(1f)) { onSection(it) } }
        }
    }
}

@Composable
private fun SectionItem(section: Section, selected: Boolean, found: Int?, modifier: Modifier, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
    val tint by animateColorAsState(if (selected) MaterialTheme.colorScheme.accentText else MaterialTheme.colorScheme.onSurfaceVariant)
    Column(
        modifier.height(54.dp).clip(CircleShape).background(fill).selectable(selected, role = Role.Tab, onClick = onClick), Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Icon(section.icon(selected), null, Modifier.size(24.dp), tint)
        Text(if (found == null) section.label else "${section.label} ($found)", color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** En tabletas y en horizontal, las secciones van al lado para no quitar altura a las fotos. */
@Composable
internal fun SectionRail(current: Section, found: List<Int>?, onSection: (Section) -> Unit) = NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
    Spacer(Modifier.weight(1f))
    Section.entries.forEach { s ->
        NavigationRailItem(s == current, { onSection(s) }, { Icon(s.icon(s == current), null) }, label = { Text(found?.let { "${s.label} (${it[s.ordinal]})" } ?: s.label) },
            colors = NavigationRailItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.accentText, selectedTextColor = MaterialTheme.colorScheme.accentText))
    }
    Spacer(Modifier.weight(1f))
}

@Composable
internal fun RowScope.SelectionActions(items: List<MediaEntry>, actions: GalleryActions, onDetails: (MediaEntry) -> Unit, onRename: (MediaEntry) -> Unit, onDone: () -> Unit) {
    var more by remember { mutableStateOf(false) }
    BarAction(Symbols.Share, "Compartir", Modifier.weight(1f)) { actions.onShare(items) }
    BarAction(Symbols.ShieldLock, "Ocultar", Modifier.weight(1f)) { actions.onHide(items); onDone() }
    BarAction(Symbols.Delete, "Borrar", Modifier.weight(1f), danger = true) { actions.onTrash(items); onDone() }
    val only = items.singleOrNull()
    if (only != null) Box(Modifier.weight(1f)) {
        BarAction(Symbols.MoreVert, "Más", Modifier.fillMaxWidth()) { more = true }
        FutureMenu(more, { more = false }) {
            MenuOption(Symbols.Info, "Detalles") { more = false; onDetails(only) }
            MenuOption(Symbols.Edit, "Renombrar") { more = false; onRename(only) }
        }
    }
}

internal enum class DrawerAction { HOME, SEARCH, DATES, ADD_FOLDER, TRASH, VAULT, SETTINGS }

@Composable
internal fun GalleryDrawer(totals: Totals?, onAction: (DrawerAction) -> Unit) {
    val context = LocalContext.current
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(4.dp)) {
            Text("Diamond", Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp), style = MaterialTheme.typography.headlineSmall)
            val t = totals ?: Totals(0, 0, 0, 0, 0)
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(8.dp)) {
                Total(Symbols.PhotoLibrary, "Fotos", t.photos, Formatter.formatShortFileSize(context, t.photoBytes), Modifier.weight(1f))
                Total(Symbols.Movie, "Videos", t.videos, Formatter.formatShortFileSize(context, t.videoBytes), Modifier.weight(1f))
                Total(Symbols.PhotoAlbum, "Álbumes", t.albums, Formatter.formatShortFileSize(context, t.photoBytes + t.videoBytes), Modifier.weight(1f))
            }
            @Composable fun Group(title: String, vararg items: Triple<DrawerAction, String, ImageVector>) {
                Text(title, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp), MaterialTheme.colorScheme.accentText, style = MaterialTheme.typography.labelMedium)
                for ((action, label, icon) in items) NavigationDrawerItem(
                    { Text(label) }, false, { onAction(action) }, Modifier.height(50.dp), icon = { Icon(icon, null) },
                    colors = NavigationDrawerItemDefaults.colors(unselectedTextColor = MaterialTheme.colorScheme.onSurface),
                )
            }
            Group(
                "Explorar", Triple(DrawerAction.HOME, "Inicio", Symbols.GridView), Triple(DrawerAction.SEARCH, "Buscar", Symbols.Search),
                Triple(DrawerAction.DATES, "Buscar por fechas", Symbols.CalendarMonth), Triple(DrawerAction.ADD_FOLDER, "Añadir carpeta", Symbols.CreateNewFolder),
            )
            Group("Guardado aparte", Triple(DrawerAction.VAULT, "Zona segura", Symbols.ShieldLock), Triple(DrawerAction.TRASH, "Papelera", Symbols.Delete))
            Group("Aplicación", Triple(DrawerAction.SETTINGS, "Ajustes", Symbols.Settings))
        }
    }
}

@Composable
private fun Total(icon: ImageVector, label: String, count: Int, size: String, modifier: Modifier) = Column(
    modifier.background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium).padding(12.dp), Arrangement.spacedBy(2.dp),
) {
    Icon(icon, null, Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
    Text("$count", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1)
    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    Text(size, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1)
}
