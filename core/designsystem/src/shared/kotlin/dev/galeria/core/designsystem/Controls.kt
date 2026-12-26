package dev.galeria.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.galeria.core.model.settings.SubtitleEdge
import dev.galeria.core.model.settings.SubtitleFont
import dev.galeria.core.model.settings.SubtitleStyle
import dev.galeria.core.model.settings.UiProfile
import dev.galeria.core.model.settings.isHexColor
import kotlin.math.roundToInt

val accentPalette = listOf(
    "Diamond" to UiProfile.BRAND, "Morado" to "#9C27B0", "Violeta" to "#6750A4", "Azul" to "#1565C0", "Verde azulado" to "#00897B", "Verde" to "#2E7D32",
    "Ámbar" to "#E0A030", "Naranja" to "#E65100", "Rojo" to "#C62828", "Rosa" to "#AD1457", "Gris" to "#546E7A",
)
private val subtitlePalette = listOf(
    "Blanco" to "#FFFFFF", "Amarillo" to "#FFEB3B", "Cian" to "#4DD0E1", "Verde" to "#81C784", "Rosa" to "#F48FB1", "Gris" to "#9E9E9E", "Negro" to "#000000",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorRow(palette: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    // Un color escrito a mano aparece también en la fila, para que siempre haya uno marcado.
    val shown = if (palette.any { it.second.equals(selected, true) } || !isHexColor(selected)) palette else palette + ("Personalizado" to selected)
    FlowRow(Modifier.fillMaxWidth()) {
        for ((name, hex) in shown) {
            val on = hex.equals(selected, true)
            Box(
                Modifier.size(48.dp).selectable(on, role = Role.RadioButton) { onSelect(hex) }.semantics { contentDescription = name }
                    .border(2.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape).padding(6.dp)
                    .clip(CircleShape).background(hexColor(hex, Color.Gray)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
        }
    }
}

/** Mueve el control al instante, pero solo entrega el valor al soltar: así no se escribe en disco en cada píxel. */
@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, step: Float, format: (Float) -> String, onChange: (Float) -> Unit) {
    var shown by remember(value) { mutableFloatStateOf(value) }
    Column {
        Row { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(format(shown), color = MaterialTheme.colorScheme.accentText, style = MaterialTheme.typography.labelLarge) }
        Slider(
            shown.coerceIn(range), { shown = ((it / step).roundToInt() * step).coerceIn(range) },
            Modifier.semantics { contentDescription = label }, valueRange = range, onValueChangeFinished = { onChange(shown) },
        )
    }
}

@Composable
fun SwitchRow(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, null)
    }
}

@Composable
fun <T> ChipRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        for ((value, label) in options) FilterChip(value == selected, { onSelect(value) }, { Text(label) })
    }
}

fun percent(v: Float) = "${(v * 100).roundToInt()} %"

/** Se usa en los ajustes y dentro del reproductor. */
@Composable
fun SubtitleStyleEditor(style: SubtitleStyle, onChange: (SubtitleStyle) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SubtitleSample(style)
        LabeledSlider("Tamaño", style.sizeScale, 0.5f..2.5f, 0.1f, ::percent) { onChange(style.copy(sizeScale = it)) }
        ChipRow(
            listOf(SubtitleFont.SANS to "Normal", SubtitleFont.SERIF to "Serif", SubtitleFont.MONO to "Mono", SubtitleFont.CASUAL to "Informal"),
            style.font,
        ) { onChange(style.copy(font = it)) }
        Text("Color del texto", style = MaterialTheme.typography.bodyMedium)
        ColorRow(subtitlePalette, style.textColor) { onChange(style.copy(textColor = it)) }
        ChipRow(
            listOf(SubtitleEdge.NONE to "Sin borde", SubtitleEdge.OUTLINE to "Contorno", SubtitleEdge.SHADOW to "Sombra"), style.edge,
        ) { onChange(style.copy(edge = it)) }
        LabeledSlider("Opacidad del fondo", style.backgroundOpacity, 0f..1f, 0.05f, ::percent) { onChange(style.copy(backgroundOpacity = it)) }
        if (style.backgroundOpacity > 0) {
            Text("Color del fondo", style = MaterialTheme.typography.bodyMedium)
            ColorRow(subtitlePalette, style.backgroundColor) { onChange(style.copy(backgroundColor = it)) }
        }
        SwitchRow("Usar los estilos del archivo", "Colores y cursivas que traiga el subtítulo", style.useFileStyles) { onChange(style.copy(useFileStyles = it)) }
    }
}

@Composable
private fun SubtitleSample(style: SubtitleStyle) {
    val shadow = when (style.edge) { // aproximación: el contorno real lo dibuja el reproductor
        SubtitleEdge.NONE -> null
        SubtitleEdge.OUTLINE -> Shadow(Color.Black, Offset.Zero, 8f)
        SubtitleEdge.SHADOW -> Shadow(Color.Black, Offset(5f, 5f), 6f)
    }
    Box(Modifier.fillMaxWidth().background(Color(0xFF5B7083), MaterialTheme.shapes.medium).padding(16.dp), Alignment.Center) {
        Text(
            "Así se verán",
            Modifier.background(hexColor(style.backgroundColor, Color.Black).copy(alpha = style.backgroundOpacity)).padding(horizontal = 6.dp),
            color = hexColor(style.textColor, Color.White), fontSize = (18 * style.sizeScale).sp, lineHeight = (24 * style.sizeScale).sp,
            fontFamily = when (style.font) {
                SubtitleFont.SANS -> FontFamily.SansSerif
                SubtitleFont.SERIF -> FontFamily.Serif
                SubtitleFont.MONO -> FontFamily.Monospace
                SubtitleFont.CASUAL -> FontFamily.Cursive
            },
            style = MaterialTheme.typography.bodyLarge.copy(shadow = shadow),
        )
    }
}
