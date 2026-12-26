package dev.galeria.media.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ColorSpace
import android.graphics.Rect
import dev.galeria.core.model.image.Orientation
import dev.galeria.core.model.image.PixelRect
import dev.galeria.core.model.image.PixelRowSource
import dev.galeria.core.model.image.PixelSize
import java.io.Closeable
import java.io.IOException

internal fun srgbOptions() = BitmapFactory.Options().apply {
    inPreferredConfig = Bitmap.Config.ARGB_8888
    inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
}

/** Lee la imagen por zonas y la endereza según EXIF, sin decodificarla entera. */
internal class OrientedRowSource(
    private val raw: PixelSize,
    private val orientation: Orientation,
    private val readRaw: (PixelRect, IntArray) -> Unit,
    private val onClose: () -> Unit,
) : PixelRowSource, Closeable {
    private val size = orientation.orientedSize(raw)
    override val width = size.width
    override val height = size.height
    private var block = IntArray(0)

    override fun readRows(y: Int, count: Int, dest: IntArray) {
        val zone = orientation.toRaw(PixelRect(0, y, width, count), raw)
        if (orientation == Orientation.NORMAL) return readRaw(zone, dest)
        if (block.size < width * count) block = IntArray(width * count)
        readRaw(zone, block)
        orientation.orient(block, PixelSize(zone.width, zone.height), dest)
    }

    override fun close() = onClose()

    companion object {
        fun regions(decoder: BitmapRegionDecoder, orientation: Orientation): OrientedRowSource {
            val options = srgbOptions()
            return OrientedRowSource(PixelSize(decoder.width, decoder.height), orientation, { r, dest ->
                val part = decoder.decodeRegion(Rect(r.left, r.top, r.left + r.width, r.top + r.height), options)
                    ?: throw IOException("No se pudo leer una zona de la imagen")
                part.getPixels(dest, 0, r.width, 0, 0, r.width, r.height)
                part.recycle()
            }, decoder::recycle)
        }

        fun bitmap(bitmap: Bitmap, orientation: Orientation) = OrientedRowSource(
            PixelSize(bitmap.width, bitmap.height), orientation,
            { r, dest -> bitmap.getPixels(dest, 0, r.width, r.left, r.top, r.width, r.height) }, bitmap::recycle,
        )
    }
}
