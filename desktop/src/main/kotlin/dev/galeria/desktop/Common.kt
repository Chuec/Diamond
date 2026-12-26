package dev.galeria.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import dev.galeria.core.designsystem.*
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.core.model.settings.ThemeMode

@OptIn(ExperimentalTextApi::class)
private val inter = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { Font("inter.ttf", it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight))) },
)

@Composable
fun isAppDark(settings: AppSettings): Boolean = when (settings.theme.mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; else -> true }

/** Colores, letra y formas: los mismos que en el móvil (core/designsystem/src/shared). */
@Composable
fun AppTheme(settings: AppSettings, dark: Boolean? = null, content: @Composable () -> Unit) =
    FutureTheme(futureScheme(hexColor(settings.activeProfile.accent), dark ?: isAppDark(settings), settings.theme.mode == ThemeMode.OLED), inter, blur = true, content = content)

/** Barra superior de cada pantalla. */
@Composable
fun Toolbar(title: String, detail: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().height(68.dp).padding(start = if (onBack == null) 20.dp else 8.dp, end = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    if (onBack != null) ToolButton(Symbols.ArrowBack, "Volver", onClick = onBack)
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f, fill = false), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
        if (detail != null) Text(detail, Modifier.padding(start = 12.dp), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, style = MaterialTheme.typography.bodySmall)
    }
    actions()
}

@Composable
fun Tip(text: String) = Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.onSurface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
    Text(text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
}

/** Menú que se abre donde se hizo clic; [at] nulo lo cierra. Va dentro de un Box. */
@Composable
fun MenuAt(at: Offset?, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    var last by remember { mutableStateOf(Offset.Zero) }
    if (at != null) last = at // al cerrarse sigue en su sitio mientras se desvanece
    Box(Modifier.offset { IntOffset(last.x.roundToInt(), last.y.roundToInt()) }.size(1.dp)) { FutureMenu(at != null, onClose, content = content) }
}

/** Botón de tres puntos. Las opciones reciben cómo cerrar el menú. */
@Composable
fun MoreButton(open: Boolean, onOpen: (Boolean) -> Unit, content: @Composable ColumnScope.() -> Unit) = Box {
    ToolButton(Symbols.MoreVert, "Más opciones") { onOpen(true) }
    FutureMenu(open, { onOpen(false) }, content = content)
}

/** Botón de icono con su nombre al pasar el ratón. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ToolButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, active: Boolean = false, hint: String? = null, onClick: () -> Unit) = TooltipArea({ Tip(if (hint == null) label else "$label  ·  $hint") }, modifier) {
    IconButton(
        onClick, enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(if (active) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent, if (active) MaterialTheme.colorScheme.accentText else LocalContentColor.current),
    ) { Icon(icon, label) }
}

@Composable
fun SearchBox(query: String, focus: FocusRequester, onFocus: (Boolean) -> Unit, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        query, onChange, modifier.height(42.dp).focusRequester(focus).onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }, singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface), cursorBrush = SolidColor(colors.primary),
        decorationBox = { field ->
            Row(
                Modifier.background(colors.surfaceContainer, CircleShape).border(if (focused) 1.5.dp else 1.dp, if (focused) colors.primary else colors.outlineVariant, CircleShape).padding(start = 14.dp, end = 6.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Icon(Symbols.Search, null, Modifier.size(20.dp), colors.onSurfaceVariant)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Buscar por nombre", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    field()
                }
                if (query.isNotEmpty()) IconButton({ onChange("") }, Modifier.size(30.dp)) { Icon(Symbols.Close, "Borrar búsqueda", Modifier.size(18.dp)) }
            }
        },
    )
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize().padding(32.dp), Alignment.Center) { Text(text, textAlign = TextAlign.Center) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    options.forEach { (value, label) -> FilterChip(selected == value, { onSelect(value) }, { Text(label) }) }
}
