package dev.galeria.feature.gallery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.galeria.core.designsystem.AlbumCard
import dev.galeria.core.designsystem.DayHeader
import dev.galeria.core.designsystem.MediaTile
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.dayLabel
import dev.galeria.core.designsystem.formatTime
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import dev.galeria.core.model.library.DayGroup
import dev.galeria.core.model.library.MediaFolder
import dev.galeria.media.library.thumbnail
import java.time.LocalDate
import kotlin.math.roundToInt

/** Ancho de un móvil en vertical: las columnas elegidas se refieren a él, y en pantallas mayores salen más. */
private const val PHONE_WIDTH = 400f

/**
 * Cuadrícula por días. Mantener pulsado selecciona; sin soltar, arrastrar amplía la selección.
 * Pellizcar cambia el número de columnas.
 */
@Composable
internal fun DayGrid(
    days: List<DayGroup>, columns: Int, padding: PaddingValues, selection: Set<String>,
    onSelection: (Set<String>) -> Unit, onColumns: (Int) -> Unit, onOpen: (MediaEntry) -> Unit,
) {
    val today = LocalDate.now()
    val grid = rememberLazyGridState()
    val picker = remember(grid) { DragPicker(grid) }
    picker.uris = remember(days) { days.flatMap { d -> d.entries.map { it.uri } } }
    picker.selection = selection
    picker.onSelection = onSelection
    val haptics = LocalHapticFeedback.current
    picker.onStart = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    LaunchedEffect(picker.speed != 0f) { while (picker.speed != 0f) { withFrameNanos {}; grid.scrollBy(picker.speed); picker.extend() } }
    val selecting = selection.isNotEmpty()

    BoxWithConstraints {
        val count = (columns * maxWidth.value / PHONE_WIDTH).roundToInt().coerceAtLeast(columns).coerceAtLeast(1)
        LazyVerticalGrid(
            GridCells.Fixed(count), Modifier.fillMaxSize().pinchColumns(columns, onColumns).pointerInput(picker) {
                detectDragGesturesAfterLongPress(picker::start, picker::stop, picker::stop) { change, _ -> change.consume(); picker.drag(change.position, size.height.toFloat()) }
            },
            grid, contentPadding = padding.plusSides(), userScrollEnabled = !picker.active, // si no, el arrastre lo tomaría la cuadrícula
            horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            for (group in days) {
                item(key = group.day.toString(), span = { GridItemSpan(maxLineSpan) }, contentType = "dia") {
                    val uris = remember(group) { group.entries.mapTo(HashSet()) { it.uri } }
                    val all = selecting && selection.containsAll(uris)
                    DayHeader(
                        group.day.dayLabel(today), group.entries.size, mark = all.takeIf { selecting },
                        modifier = if (selecting) Modifier.clickable(onClickLabel = "Seleccionar el día") { onSelection(if (all) selection - uris else selection + uris) } else Modifier,
                    )
                }
                items(group.entries, key = { it.uri }, contentType = { "archivo" }) { item ->
                    val on = item.uri in selection
                    MediaTile(
                        on, selecting, Modifier.animateItem().semantics {
                            if (selecting) selected = on
                            onLongClick("Seleccionar") { onSelection(selection + item.uri); true }
                        }.clip(MaterialTheme.shapes.extraSmall).clickable {
                            // Al levantar el dedo tras mantener pulsado también llega aquí un toque: no cuenta.
                            if (!picker.active) if (selecting) onSelection(if (on) selection - item.uri else selection + item.uri) else onOpen(item)
                        },
                        video = item.kind == MediaKind.VIDEO, duration = item.durationMs.takeIf { it > 0 }?.let(::formatTime),
                    ) {
                        // Queda visible si el sistema no sabe crear la miniatura (AVI, WMV...).
                        if (item.kind == MediaKind.VIDEO) Icon(Symbols.Movie, null, Modifier.align(Alignment.Center), MaterialTheme.colorScheme.onSurfaceVariant)
                        AsyncImage(item.thumbnail(large = count <= 2), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
    }
}

@Composable
private fun PaddingValues.plusSides(): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(calculateStartPadding(direction) + 6.dp, calculateTopPadding(), calculateEndPadding(direction) + 6.dp, calculateBottomPadding() + 8.dp)
}

private fun Modifier.pinchColumns(columns: Int, onColumns: (Int) -> Unit): Modifier = this then Modifier.pointerInput(columns) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var zoom = 1f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial) // antes que la cuadrícula, que lo tomaría por desplazamiento
            if (event.changes.count { it.pressed } > 1) {
                zoom *= event.calculateZoom()
                event.changes.forEach { it.consume() }
                val step = if (zoom > 1.3f) -1 else if (zoom < 0.77f) 1 else 0
                if (step != 0) { zoom = 1f; onColumns(columns + step) }
            }
        } while (event.changes.any { it.pressed })
    }
}

/** Selección arrastrando el dedo: del archivo donde empezó hasta el que está ahora debajo. */
private class DragPicker(private val grid: LazyGridState) {
    var uris = emptyList<String>()
    var selection = emptySet<String>()
    var onSelection: (Set<String>) -> Unit = {}
    var onStart: () -> Unit = {}
    var active by mutableStateOf(false); private set
    /** Píxeles por fotograma, cuando el dedo está cerca de un borde. */
    var speed by mutableFloatStateOf(0f); private set
    private var base = emptySet<String>()
    private var from = -1
    private var finger = Offset.Zero

    private fun indexAt(p: Offset): Int {
        val y = p.y + grid.layoutInfo.viewportStartOffset
        val hit = grid.layoutInfo.visibleItemsInfo.firstOrNull { p.x >= it.offset.x && p.x < it.offset.x + it.size.width && y >= it.offset.y && y < it.offset.y + it.size.height }
        return (hit?.key as? String)?.let(uris::indexOf) ?: -1
    }

    fun start(at: Offset) {
        from = indexAt(at)
        if (from < 0) return
        active = true; finger = at; base = selection
        onStart()
        onSelection(base + uris[from])
    }

    fun drag(to: Offset, height: Float) {
        if (!active) return
        finger = to
        val edge = height * 0.14f
        speed = when { to.y < edge -> -(edge - to.y) / edge * 28f; to.y > height - edge -> (to.y - (height - edge)) / edge * 28f; else -> 0f }
        extend()
    }

    fun extend() {
        val to = indexAt(finger)
        if (active && to >= 0 && from in uris.indices) onSelection(base + uris.subList(minOf(from, to), maxOf(from, to) + 1))
    }

    fun stop() { active = false; speed = 0f }
}

@Composable
internal fun AlbumGrid(albums: List<MediaFolder>, padding: PaddingValues, onOpen: (MediaFolder) -> Unit) {
    val direction = LocalLayoutDirection.current
    LazyVerticalGrid(
        GridCells.Adaptive(156.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(padding.calculateStartPadding(direction) + 16.dp, padding.calculateTopPadding() + 12.dp, padding.calculateEndPadding(direction) + 16.dp, padding.calculateBottomPadding() + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            AlbumCard(album, Modifier.animateItem().clip(RoundedCornerShape(24.dp, 24.dp, 10.dp, 10.dp)).clickable(onClickLabel = "Abrir álbum") { onOpen(album) }) {
                album.cover?.let { AsyncImage(it.thumbnail(large = true), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
    }
}
