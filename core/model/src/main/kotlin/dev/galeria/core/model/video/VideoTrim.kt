package dev.galeria.core.model.video

import kotlin.math.min
import kotlin.math.roundToInt

/** Tramo que se conserva. Nunca queda más corto que [MIN_MS] ni se sale del video. */
data class TrimRange(val startMs: Long, val endMs: Long) {
    val lengthMs get() = endMs - startMs

    fun withStart(ms: Long) = copy(startMs = ms.coerceIn(0, (endMs - MIN_MS).coerceAtLeast(0)))
    fun withEnd(ms: Long, durationMs: Long) = copy(endMs = ms.coerceIn(min(startMs + MIN_MS, durationMs), durationMs))
    fun isWhole(durationMs: Long) = startMs <= 0 && endMs >= durationMs

    companion object { const val MIN_MS = 500L }
}

enum class Corner(val left: Boolean, val top: Boolean) { TOP_LEFT(true, true), TOP_RIGHT(false, true), BOTTOM_LEFT(true, false), BOTTOM_RIGHT(false, false) }

/** Zona de la imagen que se conserva, en fracciones de 0 a 1 desde la esquina superior izquierda. */
data class CropRect(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val width get() = right - left
    val height get() = bottom - top
    val isWhole get() = left <= 0f && top <= 0f && right >= 1f && bottom >= 1f

    fun moved(dx: Float, dy: Float): CropRect {
        val x = dx.coerceIn(-left, 1f - right)
        val y = dy.coerceIn(-top, 1f - bottom)
        return CropRect(left + x, top + y, right + x, bottom + y)
    }

    /** Mueve una esquina dejando fija la opuesta. [ratio] es ancho/alto en fracciones, o null si la forma es libre. */
    fun resized(corner: Corner, dx: Float, dy: Float, ratio: Float?, min: Float = MIN_SIDE): CropRect {
        val roomX = if (corner.left) right else 1f - left
        val roomY = if (corner.top) bottom else 1f - top
        var w = width + if (corner.left) -dx else dx
        var h = height + if (corner.top) -dy else dy
        if (ratio == null) {
            w = w.coerceIn(min(min, roomX), roomX)
            h = h.coerceIn(min(min, roomY), roomY)
        } else {
            val largest = min(roomX, roomY * ratio)
            w = w.coerceIn(min(maxOf(min, min * ratio), largest), largest)
            h = w / ratio
        }
        return CropRect(
            if (corner.left) right - w else left, if (corner.top) bottom - h else top,
            if (corner.left) right else left + w, if (corner.top) bottom else top + h,
        )
    }

    /** Ajusta a píxeles pares: los códecs de video no admiten medidas impares. */
    fun onEvenPixels(videoWidth: Int, videoHeight: Int): CropRect {
        fun snap(from: Float, to: Float, size: Int): Pair<Float, Float> {
            if (size < 4) return 0f to 1f
            val length = ((to - from) * size / 2).roundToInt().coerceIn(1, size / 2) * 2
            val start = (from * size).roundToInt().coerceIn(0, size - length)
            return start.toFloat() / size to (start + length).toFloat() / size
        }
        val (l, r) = snap(left, right, videoWidth)
        val (t, b) = snap(top, bottom, videoHeight)
        return CropRect(l, t, r, b)
    }

    companion object {
        const val MIN_SIDE = 0.15f

        /** La zona centrada más grande con esa forma. [aspect] y [videoAspect] son ancho/alto en píxeles. */
        fun centered(aspect: Float, videoAspect: Float): CropRect {
            val ratio = aspect / videoAspect
            val w = min(1f, ratio)
            val h = w / ratio
            return CropRect((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2)
        }
    }
}
