package dev.galeria.desktop

import com.sun.management.OperatingSystemMXBean
import dev.galeria.core.model.files.freeFile
import dev.galeria.core.model.image.ExportEstimator
import dev.galeria.core.model.image.ExportFormat
import dev.galeria.core.model.image.ExportLimits
import dev.galeria.core.model.image.PixelRowSink
import dev.galeria.core.model.image.PixelRowSource
import dev.galeria.core.model.image.PixelSize
import dev.galeria.core.model.image.PngStreamEncoder
import dev.galeria.core.model.image.ResampleKernel
import dev.galeria.core.model.image.ResizePlan
import dev.galeria.core.model.image.StreamingResampler
import dev.galeria.core.model.image.Verdict
import dev.galeria.core.model.settings.ExportSettings
import java.io.File
import java.io.IOException
import java.lang.management.ManagementFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.EncodedOrigin
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.impl.use

object Images {
    private val native = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    /** Imagen completa y ya enderezada. Quien la pide debe cerrarla. */
    /** Medida tal como se ve, leyendo solo la cabecera. null si no se entiende o si el archivo solo está en la nube. */
    suspend fun size(file: File): PixelSize? = withContext(Dispatchers.IO) {
        if (!file.isFile || Library.isOnlineOnly(file)) return@withContext null
        try {
            Data.makeFromBytes(file.readBytes()).use { d -> Codec.makeFromData(d).use { c -> if (c.encodedOrigin.swapsWidthHeight()) PixelSize(c.height, c.width) else PixelSize(c.width, c.height) } }
        } catch (_: RuntimeException) { try { decode(file).use { PixelSize(it.width, it.height) } } catch (_: IOException) { null } } // HEIC y otros que solo abre FFmpeg
    }

    suspend fun decode(file: File): Bitmap = withContext(Dispatchers.IO) {
        if (file.extension.lowercase() in native) try { return@withContext decodeBytes(file.readBytes()) } catch (_: IllegalArgumentException) {
            // Extensión equivocada o variante rara: que lo intente FFmpeg.
        }
        val temp = File.createTempFile("galeria", ".png")
        try {
            Ffmpeg.run(listOf("-i", file.path, "-frames:v", "1", "-update", "1", temp.path))
            decodeBytes(temp.readBytes())
        } catch (e: IllegalArgumentException) {
            throw IOException("No se pudo abrir la imagen", e)
        } finally {
            temp.delete()
        }
    }

    private fun decodeBytes(bytes: ByteArray): Bitmap = Data.makeFromBytes(bytes).use { data ->
        Codec.makeFromData(data).use { codec ->
            val raw = codec.readPixels()
            raw.setImmutable()
            val origin = codec.encodedOrigin
            if (origin == EncodedOrigin.TOP_LEFT) return raw
            val swap = origin.ordinal >= EncodedOrigin.LEFT_TOP.ordinal
            val upright = Bitmap()
            upright.allocN32Pixels(if (swap) raw.height else raw.width, if (swap) raw.width else raw.height)
            Canvas(upright).use { canvas ->
                canvas.concat(origin.toMatrix(upright.width, upright.height))
                Image.makeFromBitmap(raw).use { canvas.drawImage(it, 0f, 0f) }
            }
            raw.close()
            upright.setImmutable()
            upright
        }
    }

    fun limits(folder: File, settings: ExportSettings): ExportLimits {
        val free = (ManagementFactory.getOperatingSystemMXBean() as OperatingSystemMXBean).freeMemorySize
        val disk = generateSequence(folder) { it.parentFile }.first { it.exists() }.usableSpace
        return ExportLimits(free * settings.ramBudgetPercent.coerceIn(5, 80) / 100, disk, settings.maxMegapixels)
    }

    /** Guarda una copia nueva y devuelve su archivo. Usa el mismo escalador que la app del móvil. */
    suspend fun export(
        source: File, plan: ResizePlan, format: ExportFormat, kernel: ResampleKernel, folder: File, suffix: String, settings: ExportSettings, onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.Default) {
        if (ExportEstimator.estimate(plan, format, limits(folder, settings)).verdict == Verdict.BLOCKED) throw IOException("Ahora mismo no hay memoria o espacio suficiente para esta exportación")
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("No se pudo crear ${folder.path}")
        val part = File.createTempFile(".galeria", ".part", folder)
        try {
            decode(source).use { bitmap ->
                val alpha = bitmap.imageInfo.colorAlphaType != ColorAlphaType.OPAQUE
                var percent = 0
                fun scale(sink: PixelRowSink) = StreamingResampler.resample(BitmapRows(bitmap), plan.crop, plan.output, kernel, sink) { row ->
                    ensureActive()
                    val p = (row * 100L / plan.output.height).toInt()
                    if (p != percent) { percent = p; onProgress(p / 100f) }
                }
                if (format == ExportFormat.PNG) part.outputStream().buffered(1 shl 16).use { out ->
                    PngStreamEncoder(out, plan.output.width, plan.output.height, alpha).use { scale(it) }
                } else part.writeBytes(encode(plan.output, format, settings.quality, ::scale))
            }
            val target = freeFile(folder, source.nameWithoutExtension + suffix + "." + format.extension)
            if (!part.renameTo(target)) throw IOException("No se pudo guardar la copia")
            target
        } finally {
            part.delete()
        }
    }

    /** Imagen escalada en memoria, por ejemplo para el fondo de pantalla. */
    suspend fun render(source: File, plan: ResizePlan, target: File) = withContext(Dispatchers.Default) {
        decode(source).use { bitmap ->
            target.parentFile.mkdirs()
            target.writeBytes(encode(plan.output, ExportFormat.JPEG, 95) { StreamingResampler.resample(BitmapRows(bitmap), plan.crop, plan.output, ResampleKernel.LANCZOS3, it) { ensureActive() } })
        }
    }

    private fun encode(size: PixelSize, format: ExportFormat, quality: Int, fill: (PixelRowSink) -> Unit): ByteArray {
        val rowBytes = size.width * 4
        if (rowBytes.toLong() * size.height > Int.MAX_VALUE - 16) throw IOException("Esa medida es demasiado grande para ${format.extension.uppercase()}. Prueba con PNG")
        val pixels = ByteBuffer.allocate(rowBytes * size.height).order(ByteOrder.LITTLE_ENDIAN)
        val ints = pixels.asIntBuffer()
        fill(PixelRowSink { row ->
            if (format == ExportFormat.JPEG) flattenOnWhite(row) // JPG no tiene transparencia
            ints.put(row, 0, size.width)
        })
        val info = ImageInfo(size.width, size.height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val kind = if (format == ExportFormat.JPEG) EncodedImageFormat.JPEG else EncodedImageFormat.WEBP
        return Image.makeRaster(info, pixels.array(), rowBytes).use { image ->
            image.encodeToData(kind, quality.coerceIn(1, 100))?.use { it.bytes } ?: throw IOException("No se pudo comprimir la imagen")
        }
    }

    private fun flattenOnWhite(row: IntArray) {
        for (i in row.indices) {
            val p = row[i]; val a = p ushr 24
            if (a == 255) continue
            fun mix(shift: Int) = (((p shr shift) and 255) * a + 255 * (255 - a) + 127) / 255 shl shift
            row[i] = (255 shl 24) or mix(16) or mix(8) or mix(0)
        }
    }

    private class BitmapRows(private val bitmap: Bitmap) : PixelRowSource {
        override val width = bitmap.width
        override val height = bitmap.height
        override fun readRows(y: Int, count: Int, dest: IntArray) {
            val info = ImageInfo(width, count, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
            val bytes = bitmap.readPixels(info, width * 4, 0, y) ?: throw IOException("No se pudo leer la imagen")
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(dest, 0, width * count)
        }
    }
}
