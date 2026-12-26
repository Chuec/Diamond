package dev.galeria.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.files.HeldFile
import dev.galeria.core.model.settings.ThemeMode
import kotlin.math.roundToInt

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TrashScreen(app: AppModel, keys: Keys) {
    LaunchedEffect(Unit) { app.loadTrash() }
    var tab by remember { mutableStateOf(0) }
    var picked by remember { mutableStateOf(emptySet<HeldFile>()) }
    var deleting by remember { mutableStateOf<List<HeldFile>?>(null) }
    val sections = remember(app.trash) { app.trash.partition { Library.entry(it.file)?.isVideo != true }.toList() }
    // Todas las acciones se limitan al apartado que se está viendo.
    val items = sections[tab]
    val selected = picked.intersect(items.toSet())
    OnKeys(keys) { e ->
        when {
            deleting != null -> return@OnKeys false
            e.isCtrlPressed && e.key == Key.A -> picked = items.toSet()
            e.key == Key.Escape -> picked = emptySet()
            e.key == Key.Delete && selected.isNotEmpty() -> deleting = selected.toList()
            else -> return@OnKeys false
        }
        true
    }
    Column(Modifier.fillMaxSize()) {
        Toolbar("Papelera", "Se quedan aquí hasta que tú los elimines") {
            if (items.isNotEmpty()) {
                TextButton({ picked = items.toSet() }) { Text("Seleccionar todo") }
                TextButton({ deleting = items }) { Text(if (tab == 0) "Vaciar imágenes" else "Vaciar videos", color = MaterialTheme.colorScheme.error) }
            }
        }
        Segments(listOf("Imágenes (${sections[0].size})", "Videos (${sections[1].size})"), tab, Modifier.padding(start = 20.dp, bottom = 14.dp).width(340.dp)) { tab = it; picked = emptySet() }
        Box(Modifier.weight(1f)) {
            if (items.isEmpty()) EmptyState(Symbols.Delete, if (tab == 0) "No hay imágenes en la papelera" else "No hay videos en la papelera", "Lo que borres pasará primero por aquí.")
            else ScrollingGrid(app.config.thumbSize) {
                items(items, key = { it.file.path }) { held ->
                    val on = held in selected
                    val entry = remember(held) { Library.entry(held.file) }
                    val name = held.file.name
                    val hover = remember { MutableInteractionSource() }
                    val hovered by hover.collectIsHoveredAsState()
                    var menuAt by remember { mutableStateOf<Offset?>(null) }
                    val duration by produceState<Long?>(null, entry) { value = entry?.takeIf { it.isVideo }?.let { app.thumbnails.info(it)?.durationMs } }
                    Box(
                        Modifier.animateItem().hoverable(hover).semantics { this.selected = on; contentDescription = name }
                            .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { e -> if (e.button == PointerButton.Secondary) { if (!on) picked = setOf(held); menuAt = e.changes.first().position; e.changes.forEach { it.consume() } } }
                            .clickable { picked = if (on) selected - held else selected + held },
                    ) {
                        MediaTile(on, showMark = hovered || selected.isNotEmpty(), video = entry?.isVideo == true, duration = duration?.let(::formatTime)) { entry?.let { Thumbnail(app, it, Modifier.fillMaxSize(), description = null) } }
                        MenuAt(menuAt, { menuAt = null }) {
                            if (selected.size > 1) MenuTitle("${selected.size} seleccionados")
                            MenuOption(Symbols.RestoreFromTrash, "Restaurar") { menuAt = null; app.restore(selected.toList()) }
                            MenuOption(Symbols.DeleteForever, "Eliminar para siempre", "Supr", danger = true) { menuAt = null; deleting = selected.toList() }
                        }
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(selected.isNotEmpty(), Modifier.align(Alignment.BottomCenter).padding(20.dp), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                Row(Modifier.glass(CircleShape, tint = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f)).padding(start = 20.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(if (selected.size == 1) "1 seleccionado" else "${selected.size} seleccionados", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.labelLarge)
                    TextButton({ deleting = selected.toList() }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
                    Button({ app.restore(selected.toList()) }) { Text("Restaurar") }
                }
            }
        }
    }
    deleting?.let { list ->
        AlertDialog(
            { deleting = null }, title = { Text(if (list.size == 1) "¿Eliminar para siempre?" else "¿Eliminar ${list.size} archivos para siempre?") }, text = { Text("Esta acción no se puede deshacer.") },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancelar") } },
            confirmButton = { TextButton({ deleting = null; app.deleteForever(list) }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) } },
        )
    }
}

private val shortcuts = listOf(
    "Ctrl + 1, 2, 3" to "Fotos, Videos, Álbumes", "Ctrl + F" to "Buscar", "Ctrl + A" to "Seleccionar todo", "Ctrl o Mayús + clic" to "Seleccionar varios", "Ctrl + C" to "Copiar para compartir",
    "Intro o doble clic" to "Abrir", "F2" to "Renombrar", "Supr" to "Mover a la papelera", "Ctrl + I" to "Panel de propiedades", "F5" to "Actualizar", "F" to "Pantalla completa",
    "Espacio" to "Pausar o seguir", "N y P" to "Video siguiente y anterior", "Esc" to "Volver",
)

@Composable
fun SettingsScreen(app: AppModel) {
    val s = app.settings
    Column(Modifier.fillMaxSize()) {
        Toolbar("Ajustes")
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            val first: @Composable () -> Unit = {
                SectionCard("Apariencia", Symbols.Palette) {
                    Chips(listOf(ThemeMode.SYSTEM to "Sistema", ThemeMode.LIGHT to "Claro", ThemeMode.DARK to "Oscuro", ThemeMode.OLED to "Negro"), s.theme.mode) { m -> app.update { it.copy(theme = it.theme.copy(mode = m)) } }
                    Text("Color de acento", style = MaterialTheme.typography.bodyMedium)
                    ColorRow(accentPalette, s.activeProfile.accent) { hex -> app.update { it.saveProfile(it.activeProfile.copy(accent = hex)) } }
                    LabeledSlider("Tamaño de las miniaturas", app.config.thumbSize.toFloat(), 90f..320f, 10f, { "${it.roundToInt()}" }) { v -> app.configure { it.copy(thumbSize = v.roundToInt()) } }
                }
                SectionCard("Carpetas de la galería", Symbols.FolderOpen) {
                    app.config.folders.forEach { f ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Symbols.Folder, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Text(f, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium)
                            ToolButton(Symbols.Close, "Quitar $f de la galería") { app.configure { it.copy(folders = it.folders - f) }; app.rescan() }
                        }
                    }
                    Text("Quitar una carpeta solo la oculta de la galería; no borra nada.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton({ chooseFolder()?.let { app.addFolders(listOf(it)) } }) { Text("Añadir carpeta") }
                }
                SectionCard("Exportar imágenes", Symbols.Image) {
                    LabeledSlider("Calidad JPG y WebP", s.export.quality.toFloat(), 50f..100f, 1f, { "${it.roundToInt()}" }) { v -> app.update { it.copy(export = it.export.copy(quality = v.roundToInt())) } }
                }
            }
            val second: @Composable () -> Unit = {
                SectionCard("Reproductor", Symbols.PlayCircle) {
                    Text("Salto con las flechas del teclado", style = MaterialTheme.typography.bodyMedium)
                    Chips(listOf(5, 10, 15, 30, 60).map { it to "$it s" }, s.player.doubleTapSeconds) { v -> app.update { it.copy(player = it.player.copy(doubleTapSeconds = v)) } }
                }
                SectionCard("Subtítulos", Symbols.Subtitles) { SubtitleStyleEditor(s.player.subtitles) { v -> app.update { it.copy(player = it.player.copy(subtitles = v)) } } }
                SectionCard("Atajos de teclado", Symbols.Tune) {
                    shortcuts.forEach { (key, use) -> Row { Text(use, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(key, color = MaterialTheme.colorScheme.accentText, style = MaterialTheme.typography.labelMedium) } }
                }
            }
            val card = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
            if (maxWidth >= 860.dp) Row(card, Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) { first() }; Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) { second() }
            } else Column(card, Arrangement.spacedBy(16.dp)) { first(); second() }
        }
    }
}
