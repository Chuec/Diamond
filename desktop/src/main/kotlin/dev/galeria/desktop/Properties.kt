package dev.galeria.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.image.PixelSize

sealed interface PanelAction {
    data class Open(val item: MediaEntry) : PanelAction
    data class Rename(val item: MediaEntry) : PanelAction
}

/** Medida y duración del archivo, leídas de su cabecera. */
@Composable
fun rememberFileFacts(app: AppModel, item: MediaEntry): List<Pair<String, String>> {
    val facts by produceState(emptyList<Pair<String, String>>(), item) {
        value = emptyList()
        val info = if (item.isVideo) app.thumbnails.info(item) else null
        val size = if (item.isVideo) info?.let { PixelSize(it.width, it.height) } else Images.size(item.file)
        value = listOfNotNull(
            size?.takeIf { it.width > 0 }?.let { "Medidas" to "${it.width} × ${it.height}" + if (item.isVideo) "" else " (%.1f MP)".format(it.pixelCount / 1e6) },
            info?.let { "Duración" to formatTime(it.durationMs) },
        )
    }
    return facts
}

/** Datos de un archivo, para los paneles de propiedades. */
@Composable
fun FileProperties(app: AppModel, item: MediaEntry) = SelectionArea {
    DetailRows(
        listOf("Nombre" to item.name, "Fecha" to formatDate(item.dateSeconds)) + rememberFileFacts(app, item) +
            listOf("Tamaño" to formatSize(item.sizeBytes), "Tipo" to "${if (item.isVideo) "Video" else "Imagen"} ${item.file.extension.uppercase()}", "Carpeta" to item.folderId),
    )
}

@Composable
private fun SelectionArea(content: @Composable () -> Unit) = androidx.compose.foundation.text.selection.SelectionContainer(content = content)

/** Panel derecho de la galería. */
@Composable
fun InfoPanel(app: AppModel, picked: List<MediaEntry>, onAction: (PanelAction) -> Unit) = Row(Modifier.fillMaxHeight().width(300.dp).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    val item = picked.singleOrNull()
    when {
        picked.isEmpty() -> EmptyState(Symbols.Info, "Propiedades", "Haz clic en un archivo para ver sus datos. Con doble clic se abre.")
        item == null -> Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) {
            Text("${picked.size} archivos", style = MaterialTheme.typography.titleMedium)
            DetailRows(listOf("Contenido" to countLabel(picked.count { !it.isVideo }, picked.count { it.isVideo }), "Tamaño total" to formatSize(picked.sumOf { it.sizeBytes })))
            Column {
                PanelButton(Symbols.ContentCopy, "Copiar para compartir") { app.copy(picked) }
                PanelButton(Symbols.Delete, "Borrar", danger = true) { app.moveToTrash(picked) }
            }
        }
        else -> Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(18.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(4f / 3).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                Thumbnail(app, item, Modifier.fillMaxSize(), androidx.compose.ui.layout.ContentScale.Fit, description = null)
            }
            Button({ onAction(PanelAction.Open(item)) }, Modifier.fillMaxWidth()) { Text(if (item.isVideo) "Reproducir" else "Abrir") }
            FileProperties(app, item)
            Column {
                PanelButton(Symbols.ContentCopy, "Copiar para compartir") { app.copy(item) }
                PanelButton(Symbols.FolderOpen, "Mostrar en su carpeta") { app.reveal(item) }
                PanelButton(Symbols.Edit, "Renombrar") { onAction(PanelAction.Rename(item)) }
                PanelButton(Symbols.Delete, "Borrar", danger = true) { app.moveToTrash(item) }
            }
        }
    }
}

@Composable
private fun PanelButton(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Icon(icon, null, Modifier.size(20.dp), tint); Text(label, color = tint, style = MaterialTheme.typography.bodyMedium)
}
