package dev.galeria.core.model.image

import kotlin.math.min
import kotlin.math.roundToInt

sealed interface ScaleTarget {
    data class Preset(val shortSide: Int) : ScaleTarget
    data class Factor(val value: Double) : ScaleTarget
    data class Custom(val width: Int, val height: Int) : ScaleTarget
}

/** Cómo encajar la imagen en una medida propia con otra proporción. */
enum class FitMode { FIT, STRETCH, CROP }

data class ResizePlan(val source: PixelSize, val crop: PixelRect, val output: PixelSize)

object ResizePlanner {
    const val MAX_SIDE = 1_000_000

    /** Devuelve null si la medida pedida no tiene sentido. */
    fun plan(source: PixelSize, target: ScaleTarget, fit: FitMode): ResizePlan? {
        if (source.width <= 0 || source.height <= 0) return null
        val full = PixelRect(0, 0, source.width, source.height)
        fun scaled(f: Double): ResizePlan? {
            if (!f.isFinite() || f <= 0) return null
            return validated(source, full, source.width * f, source.height * f)
        }
        return when (target) {
            is ScaleTarget.Factor -> scaled(target.value)
            is ScaleTarget.Preset -> scaled(target.shortSide.toDouble() / min(source.width, source.height))
            is ScaleTarget.Custom -> {
                val w = target.width.toDouble(); val h = target.height.toDouble()
                if (w < 1 || h < 1) return null
                when (fit) {
                    FitMode.FIT -> scaled(min(w / source.width, h / source.height))
                    FitMode.STRETCH -> validated(source, full, w, h)
                    FitMode.CROP -> validated(source, centeredCrop(source, w / h), w, h)
                }
            }
        }
    }

    private fun validated(source: PixelSize, crop: PixelRect, w: Double, h: Double): ResizePlan? {
        if (w > MAX_SIDE || h > MAX_SIDE) return null
        return ResizePlan(source, crop, PixelSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)))
    }

    private fun centeredCrop(s: PixelSize, aspect: Double): PixelRect {
        val w = min(s.width.toDouble(), s.height * aspect).roundToInt().coerceIn(1, s.width)
        val h = min(s.height.toDouble(), s.width / aspect).roundToInt().coerceIn(1, s.height)
        return PixelRect((s.width - w) / 2, (s.height - h) / 2, w, h)
    }
}
