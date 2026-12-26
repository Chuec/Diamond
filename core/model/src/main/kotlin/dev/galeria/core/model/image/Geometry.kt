package dev.galeria.core.model.image

data class PixelSize(val width: Int, val height: Int) {
    val pixelCount: Long get() = width.toLong() * height
}

data class PixelRect(val left: Int, val top: Int, val width: Int, val height: Int)
