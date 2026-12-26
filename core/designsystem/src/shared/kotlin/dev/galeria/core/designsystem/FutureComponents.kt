package dev.galeria.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import dev.galeria.core.model.library.MediaFolder

private fun <T> springy() = spring<T>(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)

/** Círculo que se rellena al seleccionar. */
@Composable
fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    val scale by animateFloatAsState(if (selected) 1f else 0f, springy())
    Box(
        modifier.size(24.dp).background(Color.Black.copy(alpha = 0.35f), CircleShape).border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape),
        Alignment.Center,
    ) {
        Box(Modifier.size(24.dp).graphicsLayer { scaleX = scale; scaleY = scale }.background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) {
            Icon(Symbols.Check, null, Modifier.size(16.dp), MaterialTheme.colorScheme.onPrimary)
        }
    }
}

/** Miniatura de la cuadrícula. Al seleccionarla se encoge un poco y gana un borde del color de acento. */
@Composable
fun MediaTile(selected: Boolean, showMark: Boolean, modifier: Modifier = Modifier, video: Boolean = false, duration: String? = null, image: @Composable BoxScope.() -> Unit) {
    val inset by animateDpAsState(if (selected) 8.dp else 0.dp, springy())
    val corner by animateDpAsState(if (selected) 14.dp else 6.dp)
    val ring by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
    Box(modifier.aspectRatio(1f).background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, RoundedCornerShape(6.dp))) {
        val shape = RoundedCornerShape(corner)
        Box(Modifier.fillMaxSize().padding(inset.coerceAtLeast(0.dp)).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).then(if (selected) Modifier.border(2.dp, ring, shape) else Modifier)) {
            image()
            if (video) VideoBadge(duration, Modifier.align(Alignment.BottomEnd).padding(6.dp))
        }
        AnimatedVisibility(showMark, Modifier.align(Alignment.TopStart).padding(6.dp), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) { SelectionMark(selected) }
    }
}

@Composable
private fun VideoBadge(duration: String?, modifier: Modifier) = Row(
    modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(start = 5.dp, end = if (duration == null) 5.dp else 8.dp, top = 3.dp, bottom = 3.dp),
    Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
) {
    Icon(Symbols.PlayArrowFill, null, Modifier.size(14.dp), Color.White)
    if (duration != null) Text(duration, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
}

/** Tarjeta de álbum; [cover] pinta la portada. */
@Composable
fun AlbumCard(album: MediaFolder, modifier: Modifier = Modifier, cover: @Composable BoxScope.() -> Unit) = Column(modifier.padding(bottom = 6.dp)) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), MaterialTheme.shapes.large),
    ) {
        Icon(Symbols.Folder, null, Modifier.align(Alignment.Center).size(40.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        cover()
    }
    Text(album.name, Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
    Text(countLabel(album.photos, album.videos), Modifier.padding(horizontal = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
}

fun countLabel(photos: Int, videos: Int): String = listOfNotNull(
    (if (photos == 1) "1 foto" else "$photos fotos").takeIf { photos > 0 || videos == 0 }, (if (videos == 1) "1 video" else "$videos videos").takeIf { videos > 0 },
).joinToString(" · ")

/** Separador de fecha. Con [mark] no nulo se puede seleccionar el día entero. */
@Composable
fun DayHeader(text: String, count: Int, modifier: Modifier = Modifier, mark: Boolean? = null) = Row(
    modifier.fillMaxWidth().padding(start = 10.dp, end = 12.dp, top = 22.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
    Text("$count", Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    AnimatedVisibility(mark != null) { SelectionMark(mark == true) }
}

/** Pestañas en forma de píldora. */
@Composable
fun Segments(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) = Row(
    modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(4.dp).selectableGroup(),
) {
    labels.forEachIndexed { i, label ->
        val on = i == selected
        val fill by animateColorAsState(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        Box(
            Modifier.weight(1f).clip(CircleShape).background(fill).selectable(on, role = Role.Tab) { onSelect(i) }.heightIn(min = 40.dp).padding(horizontal = 12.dp), Alignment.Center,
        ) { Text(label, color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
    }
}

/** Grupo de ajustes dentro de una tarjeta. */
@Composable
fun SectionCard(title: String, icon: ImageVector, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
) {
    Column(Modifier.padding(18.dp), Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        }
        content()
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, detail: String? = null, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) = Box(modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
    Column(Modifier.widthIn(max = 380.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        val glow = MaterialTheme.colorScheme.primary
        Box(Modifier.size(112.dp).background(Brush.radialGradient(listOf(glow.copy(alpha = 0.22f), Color.Transparent))), Alignment.Center) { Icon(icon, null, Modifier.size(40.dp), glow) }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (detail != null) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        action()
    }
}

/** Menú contextual de toda la app. */
@Composable
fun FutureMenu(open: Boolean, onClose: () -> Unit, offset: DpOffset = DpOffset.Zero, content: @Composable ColumnScope.() -> Unit) = DropdownMenu(
    open, onClose, Modifier.widthIn(min = 220.dp), offset, shape = MaterialTheme.shapes.medium, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 0.dp, shadowElevation = 6.dp, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), content = content,
)

@Composable
fun MenuTitle(text: String) = Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), MaterialTheme.colorScheme.accentText, style = MaterialTheme.typography.labelMedium)

@Composable
fun MenuLine() = HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun MenuOption(icon: ImageVector, label: String, value: String? = null, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        { Text(label) }, onClick, leadingIcon = { Icon(icon, null, Modifier.size(22.dp)) }, trailingIcon = value?.let { { Text(it, style = MaterialTheme.typography.labelMedium) } }, enabled = enabled,
        colors = MenuDefaults.itemColors(textColor = tint, leadingIconColor = if (danger) tint else MaterialTheme.colorScheme.onSurfaceVariant, trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant),
    )
}

/** Botón con icono y texto debajo, para las barras de acciones flotantes. */
@Composable
fun BarAction(icon: ImageVector, label: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Surface(onClick, modifier, shape = MaterialTheme.shapes.medium, color = Color.Transparent, contentColor = tint) {
        Column(Modifier.heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 6.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(24.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

/** Datos de un archivo, uno por línea. */
@Composable
fun DetailRows(rows: List<Pair<String, String>>) = Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    for ((label, value) in rows) Column {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Sombra para leer texto blanco sobre una foto. */
val topShade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent))
val bottomShade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))
