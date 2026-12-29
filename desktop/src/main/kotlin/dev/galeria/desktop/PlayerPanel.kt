package dev.galeria.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.player.AspectMode
import dev.galeria.core.model.player.PlaybackSpeed
import dev.galeria.core.model.player.VideoFacts

enum class PlayerTab { HOME, SPEED, SUBTITLES, AUDIO, ASPECT, INFO }

/** Una opción del reproductor, para el panel y para el menú del clic derecho. Con [tab] abre una página; si no, hace [action]. */
class PlayerOption(
    val icon: ImageVector, val label: String, val value: String? = null, val tab: PlayerTab? = null, val checked: Boolean? = null,
    val closes: Boolean = false, val danger: Boolean = false, val action: () -> Unit = {},
)

internal val AspectMode.label get() = when (this) { AspectMode.FIT -> "Ajustar"; AspectMode.ORIGINAL -> "Original"; AspectMode.FILL -> "Llenar" }

private val inset = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)

/** Contenido del panel de configuración. [onTab] nulo lo cierra. */
@Composable
internal fun PlayerPanel(
    tab: PlayerTab, onTab: (PlayerTab?) -> Unit, reproduction: List<PlayerOption>, file: List<PlayerOption>,
    app: AppModel, item: MediaEntry, player: PlayerController, aspect: AspectMode, onAspect: (AspectMode) -> Unit,
) {
    val s = player.state
    val home = { onTab(PlayerTab.HOME) }
    @Composable fun Rows(options: List<PlayerOption>) = options.forEach { o ->
        if (o.checked != null) PanelSwitch(o.label, o.checked, o.icon) { o.action() }
        else PanelRow(o.label, o.value, o.icon, opens = o.tab != null, danger = o.danger) { if (o.tab != null) onTab(o.tab) else { if (o.closes) onTab(null); o.action() } }
    }
    when (tab) {
        PlayerTab.HOME -> PanelPage { Rows(reproduction); MenuLine(); MenuTitle("Archivo"); Rows(file) }
        PlayerTab.SPEED -> PanelPage("Velocidad", home) {
            Column(inset, Arrangement.spacedBy(4.dp)) {
                Text("Ahora: ${"%.2f".format(s.speed)}x", style = MaterialTheme.typography.bodyMedium)
                Slider(s.speed, player::setSpeed, valueRange = PlaybackSpeed.MIN..PlaybackSpeed.MAX)
                Chips(PlaybackSpeed.shortcuts.map { it to "${it}x" }, s.speed, player::setSpeed)
            }
        }
        PlayerTab.SUBTITLES -> PanelPage("Subtítulos", home) {
            val tracks = s.tracks.filter { it.type == "sub" }
            PanelChoice("Desactivados", tracks.none { it.selected }) { player.select("sub", null) }
            tracks.forEach { t -> PanelChoice(t.label, t.selected) { player.select("sub", t.id) } }
            Column(inset, Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ chooseFile("Abrir subtítulos")?.let { if (!player.addSubtitle(it)) app.message = "No se pudo abrir ese archivo de subtítulos" } }) { Text("Abrir archivo (.srt, .ass, .vtt)") }
                Text("Sincronización: ${"%+d".format(s.subtitleDelayMs)} ms", style = MaterialTheme.typography.titleSmall)
                Row { for (step in listOf(-500L, -50L, 50L, 500L)) TextButton({ player.setSubtitleDelay(s.subtitleDelayMs + step) }) { Text("%+d".format(step)) } }
                TextButton({ player.setSubtitleDelay(0) }) { Text("Restablecer") }
                SubtitleStyleEditor(app.settings.player.subtitles) { v -> app.update { it.copy(player = it.player.copy(subtitles = v)) } }
            }
        }
        PlayerTab.AUDIO -> PanelPage("Audio", home) {
            val tracks = s.tracks.filter { it.type == "audio" }
            if (tracks.isEmpty()) Text("Este video no tiene audio", inset, style = MaterialTheme.typography.bodyMedium)
            tracks.forEach { t -> PanelChoice(t.label, t.selected) { player.select("audio", t.id) } }
        }
        PlayerTab.ASPECT -> PanelPage("Aspecto", home) { for (mode in AspectMode.entries) PanelChoice(mode.label, mode == aspect) { onAspect(mode) } }
        PlayerTab.INFO -> PanelPage("Información", home) {
            SelectionContainer {
                Column {
                    FactRows((s.facts ?: VideoFacts()).copy(name = item.name, durationMs = s.durationMs, sizeBytes = item.sizeBytes))
                    Box(inset) { DetailRows(listOf("Fecha" to formatDate(item.dateSeconds), "Carpeta" to item.folderId)) }
                }
            }
        }
    }
}
