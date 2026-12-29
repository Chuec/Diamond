package dev.galeria.core.designsystem

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.galeria.core.model.player.VideoFacts
import dev.galeria.core.model.player.formatFps
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

// Piezas del reproductor de video. No conocen ningún motor: reciben valores y avisan de lo que se pulsa.
// Van siempre sobre el video, dentro de un tema oscuro; el acento es el del perfil activo.

/** Superficie flotante negra. [opacity] es la «Oscuridad de los controles» que se elige en Ajustes. */
@Composable
fun CinemaSurface(opacity: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(modifier.background(Color.Black.copy(alpha = opacity.coerceIn(0f, 1f)), MaterialTheme.shapes.medium).border(1.dp, Future.Border, MaterialTheme.shapes.medium)) {
        CompositionLocalProvider(LocalContentColor provides Future.Text, content = content)
    }

/** Para leer texto: casi opaca, sea cual sea la oscuridad elegida para la barra. */
private const val READING_OPACITY = 0.88f

@Composable
fun CinemaPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) = CinemaSurface(READING_OPACITY, modifier, content)

// ---- Botones

@Composable
fun CinemaButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, modifier.size(48.dp), enabled) { Icon(icon, label, tint = Future.Text.copy(alpha = if (enabled) 1f else 0.35f)) }

@Composable
fun PlayPauseButton(playing: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = IconButton(onClick, modifier.size(56.dp)) {
    Icon(if (playing) Symbols.PauseFill else Symbols.PlayArrowFill, if (playing) "Pausar" else "Reproducir", Modifier.size(40.dp), Future.Text)
}

/** Flecha circular con los segundos dentro: el salto se elige en Ajustes, así que no vale un icono fijo. */
@Composable
fun JumpButton(seconds: Int, forward: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    IconButton(onClick, modifier.size(48.dp).semantics { contentDescription = "${if (forward) "Avanzar" else "Retroceder"} $seconds segundos" }) {
        Box(Modifier.size(28.dp).clearAndSetSemantics {}, Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                scale(if (forward) -1f else 1f, 1f) {
                    val line = 2.dp.toPx(); val head = 4.5.dp.toPx(); val top = head
                    val d = size.height - top - line / 2
                    val left = (size.width - d) / 2
                    drawArc(Future.Text, -90f, 300f, false, Offset(left, top), Size(d, d), style = Stroke(line, cap = StrokeCap.Round))
                    drawPath(Path().apply { moveTo(center.x - head, top); lineTo(center.x + 1, top - head); lineTo(center.x + 1, top + head); close() }, Future.Text)
                }
            }
            // En dp y no en sp: debe caber en el círculo aunque el sistema agrande la letra.
            val letter = with(LocalDensity.current) { 10.dp.toSp() }
            Text("$seconds", Modifier.padding(top = 4.dp), Future.Text, fontSize = letter, lineHeight = letter, fontWeight = FontWeight.Bold)
        }
    }

/** Acción del bucle A-B, sobre la barra mientras se usa. */
@Composable
fun LoopPill(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = CinemaPanel(modifier) { NoticeAction(label, strong = true, onClick = onClick) }

// ---- Progreso y volumen

@Composable
fun PlayerTime(ms: Long, muted: Boolean = false) =
    Text(formatTime(ms), color = if (muted) Future.TextMuted else Future.Text, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))

/**
 * Barra de búsqueda. [onDrag] llega en cada movimiento y [onDrop] una vez, al soltar. [onHover] da el punto señalado con el ratón, o null.
 * [bubble] se dibuja encima, centrada en el punto que se señala o se arrastra.
 */
@Composable
fun CinemaSeekBar(
    positionMs: Long, durationMs: Long, loopA: Long?, loopB: Long?, onDrag: (Long) -> Unit, onDrop: (Long) -> Unit, onHover: (Long?) -> Unit,
    modifier: Modifier = Modifier, bubble: @Composable (Long) -> Unit,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    var hovered by remember { mutableStateOf<Float?>(null) }
    val enabled = durationMs > 0
    fun ms(fraction: Float) = (fraction.toDouble() * durationMs).roundToLong()
    LaunchedEffect(enabled) { if (!enabled) dragging = null } // se arrastraba el video anterior
    val shown = dragging ?: if (enabled) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Box(modifier.fillMaxWidth()) {
        CinemaTrack(
            shown, enabled, "Progreso", "${formatTime(ms(shown))} de ${formatTime(durationMs)}",
            if (enabled) listOfNotNull(loopA, loopB).map { it.toFloat() / durationMs } else emptyList(),
            onMove = { dragging = it; onDrag(ms(it)) }, onDrop = { dragging = null; onDrop(ms(it)) }, onHover = { hovered = it; onHover(it?.let(::ms)) }, onCancel = { dragging = null },
        )
        val at = (dragging ?: hovered)?.takeIf { enabled }
        if (at != null) Box(
            Modifier.layout { measurable, constraints ->
                val p = measurable.measure(Constraints())
                val inset = TRACK_INSET.roundToPx()
                val x = inset + at * (constraints.maxWidth - 2 * inset) - p.width / 2f
                // No ocupa sitio: sobresale por encima de la barra, sin salirse por los lados.
                layout(constraints.maxWidth, 0) { p.place(x.roundToInt().coerceIn(0, max(0, constraints.maxWidth - p.width)), -p.height) }
            },
        ) { bubble(ms(at)) }
    }
}

/** Deslizador de 0 a 1, para el volumen. */
@Composable
fun CinemaSlider(value: Float, label: String, onChange: (Float) -> Unit, onSettled: () -> Unit, modifier: Modifier = Modifier) =
    CinemaTrack(value.coerceIn(0f, 1f), true, label, percent(value.coerceIn(0f, 1f)), emptyList(), onChange, { onChange(it); onSettled() }, {}, onSettled, modifier)

private val TRACK_INSET = 8.dp

@Composable
private fun CinemaTrack(
    value: Float, enabled: Boolean, label: String, state: String, marks: List<Float>,
    onMove: (Float) -> Unit, onDrop: (Float) -> Unit, onHover: (Float?) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier,
) {
    val move by rememberUpdatedState(onMove)
    val drop by rememberUpdatedState(onDrop)
    val hover by rememberUpdatedState(onHover)
    val cancel by rememberUpdatedState(onCancel)
    var pressed by remember { mutableStateOf(false) }
    var over by remember { mutableStateOf(false) }
    val thumb by animateDpAsState(if (pressed || over) 7.dp else 5.dp)
    val accent = MaterialTheme.colorScheme.primary
    Canvas(
        modifier.fillMaxWidth().height(48.dp)
            .semantics {
                contentDescription = label; stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                if (enabled) setProgress { drop(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val inset = TRACK_INSET.toPx()
                fun fraction(x: Float) = ((x - inset) / (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var at = fraction(down.position.x)
                    pressed = true
                    var dropped = false
                    try {
                        move(at)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                // Un gesto cortado (la barra desaparece, lo toma el sistema) también termina «soltando», pero ya consumido.
                                dropped = !change.isConsumed
                                change.consume()
                                break
                            }
                            val next = fraction(change.position.x)
                            if (next != at) { at = next; move(at) }
                            change.consume()
                        }
                    } finally { pressed = false; if (!dropped) cancel() } // no se busca: puede que el video ya esté cerrado
                    if (dropped) drop(at)
                }
            }
            .pointerInput(enabled) {
                val inset = TRACK_INSET.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val mouse = event.changes.firstOrNull()?.takeIf { it.type == PointerType.Mouse } ?: continue
                        val inside = event.type != PointerEventType.Exit && mouse.position.y in 0f..size.height.toFloat() && mouse.position.x in 0f..size.width.toFloat()
                        if (inside && enabled) { over = true; hover(((mouse.position.x - inset) / (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)) }
                        else if (over) { over = false; hover(null) }
                    }
                }
            },
    ) {
        val inset = TRACK_INSET.toPx(); val length = size.width - 2 * inset; val y = center.y; val line = 4.dp.toPx()
        drawLine(Color.White.copy(alpha = 0.28f), Offset(inset, y), Offset(inset + length, y), line, StrokeCap.Round)
        if (!enabled) return@Canvas
        // Entre las dos marcas del bucle, el tramo que se repite.
        if (marks.size == 2) drawLine(Color.White.copy(alpha = 0.35f), Offset(inset + marks[0] * length, y), Offset(inset + marks[1] * length, y), line)
        val x = inset + value * length
        drawLine(accent, Offset(inset, y), Offset(x, y), line, StrokeCap.Round)
        for (m in marks) (inset + m * length).let { drawLine(Future.Text, Offset(it, y - 7.dp.toPx()), Offset(it, y + 7.dp.toPx()), 2.dp.toPx(), StrokeCap.Round) }
        drawCircle(accent, thumb.toPx(), Offset(x, y))
    }
}

/** Tiempo señalado y, si la hay, la imagen de ese momento. */
@Composable
fun SeekBubble(ms: Long, picture: (@Composable () -> Unit)? = null) = CinemaPanel(Modifier.padding(bottom = 4.dp)) {
    Column(Modifier.padding(4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        if (picture != null) Box(Modifier.clip(MaterialTheme.shapes.small)) { picture() }
        Box(Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) { PlayerTime(ms) }
    }
}

// ---- Panel de configuración

/** Una página del panel. Sin [title] es la portada. */
@Composable
fun PanelPage(title: String? = null, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
    if (title != null) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) CinemaButton(Symbols.ArrowBack, "Atrás", onClick = onBack)
        Text(title, Modifier.padding(horizontal = if (onBack == null) 12.dp else 4.dp), style = MaterialTheme.typography.titleSmall)
    }
    // El título queda fijo; solo se desplaza el contenido.
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
}

private val rowPadding = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 6.dp)

/** [opens] indica que lleva a otra página; sin él, la fila actúa al pulsarla. */
@Composable
fun PanelRow(label: String, value: String? = null, icon: ImageVector? = null, opens: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) MaterialTheme.colorScheme.error else Future.Text
    Row(Modifier.clickable(role = Role.Button, onClick = onClick).then(rowPadding), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), if (danger) tint else Future.TextMuted)
        Text(label, Modifier.weight(1f), tint, style = MaterialTheme.typography.bodyMedium)
        if (value != null) Text(value, Modifier.widthIn(max = 130.dp), Future.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        if (opens) Icon(Symbols.ChevronRight, null, Modifier.size(20.dp), Future.TextMuted)
    }
}

@Composable
fun PanelSwitch(label: String, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) =
    Row(Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange).then(rowPadding), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), Future.TextMuted)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, null)
    }

@Composable
fun PanelChoice(label: String, selected: Boolean, onClick: () -> Unit) = Row(
    Modifier.padding(horizontal = 6.dp).clip(MaterialTheme.shapes.small)
        .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
        .selectable(selected, role = Role.RadioButton, onClick = onClick).fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 6.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    if (selected) Icon(Symbols.Check, null, Modifier.size(20.dp), MaterialTheme.colorScheme.accentText)
}

/** Solo lo que el motor ha podido averiguar. */
@Composable
fun FactRows(facts: VideoFacts) = Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
    DetailRows(
        listOfNotNull(
            facts.name?.let { "Nombre" to it },
            facts.width?.let { w -> facts.height?.let { h -> if (w > 0 && h > 0) "Resolución" to "$w × $h" else null } },
            facts.container?.let { "Formato" to it }, facts.videoCodec?.let { "Códec de video" to it }, facts.audioCodec?.let { "Códec de audio" to it },
            formatFps(facts.fps)?.let { "Fotogramas por segundo" to it },
            facts.durationMs?.takeIf { it > 0 }?.let { "Duración" to formatTime(it) }, facts.sizeBytes?.takeIf { it > 0 }?.let { "Tamaño" to formatSize(it) },
        ),
    )
}

// ---- Avisos

@Composable
private fun NoticeAction(label: String, strong: Boolean = false, onClick: () -> Unit) =
    TextButton(onClick, Modifier.heightIn(min = 48.dp)) { Text(label, color = if (strong) MaterialTheme.colorScheme.accentText else Future.Text) }

@Composable
fun ResumeNotice(positionMs: Long, onContinue: () -> Unit, onRestart: () -> Unit, modifier: Modifier = Modifier) = CinemaPanel(modifier) {
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp)) {
        Text("Continúas en ${formatTime(positionMs)}", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.align(Alignment.End)) { NoticeAction("Empezar de nuevo", onClick = onRestart); NoticeAction("Continuar", strong = true, onClick = onContinue) }
    }
}

/** [onNext] nulo cuando no hay más videos. */
@Composable
fun ErrorCard(message: String, onRetry: () -> Unit, onNext: (() -> Unit)?, onBack: () -> Unit, modifier: Modifier = Modifier) = CinemaPanel(modifier.widthIn(max = 420.dp)) {
    Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
        Text("No se puede reproducir", style = MaterialTheme.typography.titleMedium)
        Text(message, Modifier.padding(end = 8.dp), Future.TextMuted, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.align(Alignment.End)) {
            NoticeAction("Volver", onClick = onBack)
            if (onNext != null) NoticeAction("Siguiente", onClick = onNext)
            NoticeAction("Reintentar", strong = true, onClick = onRetry)
        }
    }
}

/** Espera un poco antes de aparecer: en las cargas breves solo sería un parpadeo. */
@Composable
fun LoadingRing(active: Boolean, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(active) { visible = false; if (active) { delay(400); visible = true } }
    if (active && visible) Box(modifier.size(64.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).semantics { contentDescription = "Cargando" }, Alignment.Center) {
        CircularProgressIndicator(Modifier.size(36.dp), Future.Text, strokeWidth = 3.dp, trackColor = Color.Transparent)
    }
}
