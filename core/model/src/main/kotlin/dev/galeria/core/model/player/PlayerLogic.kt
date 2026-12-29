package dev.galeria.core.model.player

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Bucle entre dos marcas. Si B queda antes que A, se intercambian. */
class AbLoop private constructor(val a: Long?, val b: Long?) {
    constructor() : this(null, null)

    fun withA(ms: Long) = ordered(ms, b)
    fun withB(ms: Long) = ordered(a, ms)

    /** Un tramo diminuto haría saltar al reproductor sin parar. */
    val isActive: Boolean get() = a != null && b != null && b - a >= MIN_LENGTH_MS

    fun seekTarget(positionMs: Long): Long? = if (isActive && positionMs >= b!!) a else null

    private fun ordered(x: Long?, y: Long?) = if (x != null && y != null && y < x) AbLoop(y, x) else AbLoop(x, y)

    companion object { const val MIN_LENGTH_MS = 300L }
}

enum class DragKind { NONE, HORIZONTAL, VERTICAL }
enum class Zone { LEFT, CENTER, RIGHT }

object GestureMath {
    private const val FULL_SWIPE_MS = 90_000L

    fun classify(dx: Float, dy: Float, slop: Float): DragKind = when {
        abs(dx) < slop && abs(dy) < slop -> DragKind.NONE
        abs(dx) > abs(dy) -> DragKind.HORIZONTAL
        else -> DragKind.VERTICAL
    }

    fun zone(x: Float, width: Float): Zone = when {
        x < width * 0.35f -> Zone.LEFT
        x > width * 0.65f -> Zone.RIGHT
        else -> Zone.CENTER
    }

    /** Recorrer todo el ancho avanza 90 s, o el video completo si dura menos. */
    fun seekDelta(dx: Float, width: Float, durationMs: Long): Long =
        if (width <= 0f) 0 else (dx.toDouble() / width * min(FULL_SWIPE_MS, durationMs)).toLong()
}

object PlaybackSpeed {
    const val MIN = 0.25f
    const val MAX = 4f
    val shortcuts = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    fun snap(value: Float): Float = ((value * 20).roundToInt() / 20f).coerceIn(MIN, MAX)
}

/**
 * Posición en la lista [new] de lo que se veía en [index] de [old], tras borrar, esconder o renombrar.
 * Si el archivo ya no está, ocupa su sitio el siguiente (o el último que quede); null si no queda ninguno.
 */
fun followedIndex(old: List<String>, index: Int, new: List<String>): Int? {
    val same = new.indexOf(old.getOrNull(index))
    return if (same >= 0) same else index.coerceAtMost(new.lastIndex).takeIf { it >= 0 }
}

enum class RepeatMode { OFF, ONE, LIST }

/** Qué se reproduce al terminar el video [index]; null si hay que parar. Con [autoplay] se pasa al siguiente aunque no se repita la lista. */
fun indexAfterEnd(index: Int, size: Int, mode: RepeatMode, autoplay: Boolean = false): Int? = when {
    size <= 0 -> null
    mode == RepeatMode.OFF -> (index + 1).takeIf { autoplay && index >= 0 && it < size }
    mode == RepeatMode.ONE -> index
    else -> (index + 1) % size
}
