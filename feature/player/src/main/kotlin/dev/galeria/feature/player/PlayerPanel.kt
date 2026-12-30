package dev.galeria.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.DetailRows
import dev.galeria.core.designsystem.FactRows
import dev.galeria.core.designsystem.MenuLine
import dev.galeria.core.designsystem.MenuTitle
import dev.galeria.core.designsystem.PanelChoice
import dev.galeria.core.designsystem.PanelPage
import dev.galeria.core.designsystem.PanelRow
import dev.galeria.core.designsystem.PanelSwitch
import dev.galeria.core.designsystem.SubtitleStyleEditor
import dev.galeria.core.designsystem.formatDate
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.player.AspectMode
import dev.galeria.core.model.player.PlaybackSpeed
import dev.galeria.core.model.player.VideoFacts
import dev.galeria.core.model.player.containerName
import dev.galeria.core.model.settings.SubtitleStyle
import dev.galeria.media.player.PlaybackState
import dev.galeria.media.player.PlayerEngine
import dev.galeria.media.player.TrackKind
import java.util.Locale

internal enum class PlayerTab { HOME, SPEED, SUBTITLES, AUDIO, ASPECT, INFO }

/** Una opción de la portada del panel. Con [tab] abre una página; si no, hace [action] y, con [closes], cierra el panel. */
internal class PlayerOption(
    val icon: ImageVector, val label: String, val value: String? = null, val tab: PlayerTab? = null, val checked: Boolean? = null,
    val closes: Boolean = false, val danger: Boolean = false, val action: () -> Unit = {},
)

internal val AspectMode.label get() = when (this) { AspectMode.FIT -> "Ajustar"; AspectMode.ORIGINAL -> "Original"; AspectMode.FILL -> "Llenar" }
internal fun formatSpeed(v: Float) = String.format(Locale.ROOT, "%.2fx", v)

private val inset = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)

/** Contenido del panel de configuración. [onTab] nulo lo cierra. */
@Composable
internal fun PlayerPanel(
    tab: PlayerTab, onTab: (PlayerTab?) -> Unit, reproduction: List<PlayerOption>, file: List<PlayerOption>, state: PlaybackState, engine: PlayerEngine,
    aspect: AspectMode, onAspect: (AspectMode) -> Unit, subtitles: SubtitleStyle, onSubtitles: (SubtitleStyle) -> Unit, onAddSubtitle: () -> Unit,
    title: String, item: MediaEntry?, details: suspend (MediaEntry) -> List<Pair<String, String>>,
) {
    val home = { onTab(PlayerTab.HOME) }
    @Composable fun Rows(options: List<PlayerOption>) = options.forEach { o ->
        if (o.checked != null) PanelSwitch(o.label, o.checked, o.icon) { o.action() }
        else PanelRow(o.label, o.value, o.icon, opens = o.tab != null, danger = o.danger) { if (o.tab != null) onTab(o.tab) else { if (o.closes) onTab(null); o.action() } }
    }
    when (tab) {
        PlayerTab.HOME -> PanelPage { Rows(reproduction); if (file.isNotEmpty()) { MenuLine(); MenuTitle("Archivo"); Rows(file) } }
        PlayerTab.SPEED -> PanelPage("Velocidad", home) {
            Column(inset, Arrangement.spacedBy(4.dp)) {
                Text("Ahora: ${formatSpeed(state.speed)}", style = MaterialTheme.typography.bodyMedium)
                Slider(state.speed, engine::setSpeed, valueRange = PlaybackSpeed.MIN..PlaybackSpeed.MAX)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ engine.setSpeed(state.speed - 0.05f) }) { Text("−0.05") }
                    OutlinedButton({ engine.setSpeed(state.speed + 0.05f) }) { Text("+0.05") }
                }
                PlaybackSpeed.shortcuts.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { v -> FilterChip(state.speed == v, { engine.setSpeed(v) }, { Text(formatSpeed(v)) }) } }
                }
            }
        }
        PlayerTab.SUBTITLES -> PanelPage("Subtítulos", home) {
            val tracks = state.tracks.filter { it.kind == TrackKind.SUBTITLE }
            PanelChoice("Desactivados", tracks.none { it.selected }, engine::disableSubtitles)
            tracks.forEach { t -> PanelChoice(t.label, t.selected) { engine.select(t) } }
            Column(inset, Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onAddSubtitle) { Text("Abrir archivo (.srt, .ass, .vtt)") }
                Text("Sincronización: ${"%+d".format(Locale.ROOT, state.subtitleDelayMs)} ms", style = MaterialTheme.typography.titleSmall)
                Text("Positivo retrasa los subtítulos; negativo los adelanta.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (step in listOf(-500L, -50L, 50L, 500L)) TextButton({ engine.setSubtitleDelay(state.subtitleDelayMs + step) }, Modifier.weight(1f)) {
                        Text("%+d".format(Locale.ROOT, step), maxLines = 1, softWrap = false)
                    }
                }
                TextButton({ engine.setSubtitleDelay(0) }) { Text("Restablecer") }
                Text("Aspecto", style = MaterialTheme.typography.titleSmall)
                SubtitleStyleEditor(subtitles, onSubtitles)
            }
        }
        PlayerTab.AUDIO -> PanelPage("Audio", home) {
            val tracks = state.tracks.filter { it.kind == TrackKind.AUDIO }
            if (tracks.isEmpty()) Text("Este video no tiene audio compatible", inset, style = MaterialTheme.typography.bodyMedium)
            tracks.forEach { t -> PanelChoice(t.label, t.selected) { engine.select(t) } }
        }
        PlayerTab.ASPECT -> PanelPage("Aspecto", home) { for (mode in AspectMode.entries) PanelChoice(mode.label, mode == aspect) { onAspect(mode) } }
        PlayerTab.INFO -> PanelPage("Información", home) {
            val name = item?.name ?: title
            val facts = (state.facts ?: VideoFacts()).let {
                it.copy(
                    name = name.ifEmpty { null }, width = state.videoWidth, height = state.videoHeight, container = containerName(name.substringAfterLast('.', ""), it.container),
                    durationMs = state.durationMs, sizeBytes = item?.sizeBytes,
                )
            }
            // La duración y el tamaño ya están arriba.
            val more by produceState(emptyList<Pair<String, String>>(), item) { value = item?.let { i -> details(i).filterNot { it.first == "Duración" || it.first == "Tamaño" } }.orEmpty() }
            SelectionContainer {
                Column { FactRows(facts); if (item != null) Box(inset) { DetailRows(listOf("Fecha" to formatDate(item.dateSeconds)) + more) } }
            }
        }
    }
}
