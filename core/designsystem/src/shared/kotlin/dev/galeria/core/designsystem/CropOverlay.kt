package dev.galeria.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.galeria.core.model.video.Corner
import dev.galeria.core.model.video.CropRect

/** Forma del encuadre; [aspect] es ancho/alto, o null si no se fija. */
enum class CropShape(val label: String, val aspect: Float?) {
    WHOLE("Completo", null), FREE("Libre", null), SQUARE("1:1", 1f), PORTRAIT("9:16", 9f / 16), LANDSCAPE("16:9", 16f / 9), FEED("4:5", 4f / 5);

    /** Encuadre inicial al elegir esta forma. [current] se respeta si la forma es libre. */
    fun startingCrop(current: CropRect, imageAspect: Float): CropRect = when {
        this == WHOLE || imageAspect <= 0 -> CropRect()
        aspect == null -> if (current.isWhole) CropRect(0.1f, 0.1f, 0.9f, 0.9f) else current
        else -> CropRect.centered(aspect, imageAspect)
    }
}

/** Botones para elegir la forma del encuadre. */
@Composable
fun CropShapes(selected: CropShape, onSelect: (CropShape) -> Unit, modifier: Modifier = Modifier) =
    Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        CropShape.entries.forEach { FilterChip(selected == it, { onSelect(it) }, { Text(it.label) }) }
    }

@Composable
fun CropOverlay(crop: CropRect, ratio: Float?, modifier: Modifier = Modifier, onCrop: (CropRect) -> Unit) {
    val current by rememberUpdatedState(crop)
    Canvas(
        modifier.fillMaxSize().semantics { contentDescription = "Encuadre: arrastra las esquinas o el centro" }.pointerInput(ratio) {
            var corner: Corner? = null
            detectDragGestures(onDragStart = { at ->
                val reach = 40.dp.toPx()
                corner = Corner.entries.map { it to (current.corner(it, size.width.toFloat(), size.height.toFloat()) - at).getDistance() }
                    .minBy { it.second }.takeIf { it.second < reach }?.first
            }) { change, drag ->
                change.consume()
                val dx = drag.x / size.width
                val dy = drag.y / size.height
                onCrop(corner?.let { current.resized(it, dx, dy, ratio) } ?: current.moved(dx, dy))
            }
        },
    ) {
        val r = Rect(crop.left * size.width, crop.top * size.height, crop.right * size.width, crop.bottom * size.height)
        shadeOutside(r)
        drawRect(Color.White, r.topLeft, r.size, style = Stroke(2.dp.toPx()))
        for (i in 1..2) {
            val x = r.left + r.width * i / 3
            val y = r.top + r.height * i / 3
            drawLine(Color.White.copy(alpha = 0.4f), Offset(x, r.top), Offset(x, r.bottom))
            drawLine(Color.White.copy(alpha = 0.4f), Offset(r.left, y), Offset(r.right, y))
        }
        Corner.entries.forEach { drawCircle(Color.White, 8.dp.toPx(), crop.corner(it, size.width, size.height)) }
    }
}

private fun CropRect.corner(c: Corner, w: Float, h: Float) = Offset((if (c.left) left else right) * w, (if (c.top) top else bottom) * h)

fun DrawScope.shadeOutside(r: Rect) {
    val shade = Color.Black.copy(alpha = 0.6f)
    drawRect(shade, Offset.Zero, Size(size.width, r.top))
    drawRect(shade, Offset(0f, r.bottom), Size(size.width, size.height - r.bottom))
    drawRect(shade, Offset(0f, r.top), Size(r.left, r.height))
    drawRect(shade, Offset(r.right, r.top), Size(size.width - r.right, r.height))
}
