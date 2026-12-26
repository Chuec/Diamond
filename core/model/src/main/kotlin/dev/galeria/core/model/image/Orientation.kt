package dev.galeria.core.model.image

/** Orientación EXIF expresada como transposición más volteos de los ejes crudos. */
enum class Orientation(private val swap: Boolean, private val flipX: Boolean, private val flipY: Boolean) {
    NORMAL(false, false, false), FLIP_H(false, true, false), ROTATE_180(false, true, true), FLIP_V(false, false, true),
    TRANSPOSE(true, false, false), ROTATE_90(true, false, true), TRANSVERSE(true, true, true), ROTATE_270(true, true, false);

    fun orientedSize(raw: PixelSize) = if (swap) PixelSize(raw.height, raw.width) else raw

    /** Zona cruda que contiene los píxeles de [r], dado en coordenadas ya orientadas. */
    fun toRaw(r: PixelRect, raw: PixelSize): PixelRect {
        val w = if (swap) r.height else r.width
        val h = if (swap) r.width else r.height
        val u = if (swap) r.top else r.left
        val v = if (swap) r.left else r.top
        return PixelRect(if (flipX) raw.width - u - w else u, if (flipY) raw.height - v - h else v, w, h)
    }

    /** Endereza un bloque crudo completo de tamaño [size] y lo escribe en [dest]. */
    fun orient(block: IntArray, size: PixelSize, dest: IntArray) {
        val out = orientedSize(size)
        var i = 0
        for (y in 0 until out.height) for (x in 0 until out.width) {
            val u = if (swap) y else x
            val v = if (swap) x else y
            val rx = if (flipX) size.width - 1 - u else u
            val ry = if (flipY) size.height - 1 - v else v
            dest[i++] = block[ry * size.width + rx]
        }
    }

    companion object { fun fromExif(value: Int) = entries.getOrElse(value - 1) { NORMAL } }
}
