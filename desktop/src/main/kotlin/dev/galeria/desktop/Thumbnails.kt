package dev.galeria.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import dev.galeria.core.model.MediaEntry
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use

/** Miniaturas con caché en memoria y en disco. */
class Thumbnails(private val dir: File) {
    private val slots = Semaphore(3) // más a la vez dejaría el equipo sin respuesta
    private val memory = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, ImageBitmap>) = size > 400
    }

    fun cached(entry: MediaEntry): ImageBitmap? = synchronized(memory) { memory[key(entry)] }

    /** null si no se puede crear, o si el archivo solo está en la nube. */
    suspend fun load(entry: MediaEntry): ImageBitmap? {
        val key = key(entry)
        cached(entry)?.let { return it }
        return withContext(Dispatchers.IO) {
            slots.withPermit {
                val saved = File(dir, "$key.jpg")
                try {
                    if (!saved.isFile) { if (Library.isOnlineOnly(entry.file)) return@withPermit null; create(entry, saved) }
                    val bitmap = Data.makeFromBytes(saved.readBytes()).use { d -> Codec.makeFromData(d).use { it.readPixels() } }
                    bitmap.setImmutable()
                    bitmap.asComposeImageBitmap().also { synchronized(memory) { memory[key] = it } }
                } catch (_: IOException) { null } catch (_: IllegalArgumentException) { saved.delete(); null }
            }
        }
    }

    private val probes = Semaphore(2)
    private val known = java.util.concurrent.ConcurrentHashMap<String, VideoInfo>()

    fun knownInfo(entry: MediaEntry): VideoInfo? = known[key(entry)]

    /** Duración y medida de un video. Se guarda junto a la miniatura para no volver a leer el archivo. */
    suspend fun info(entry: MediaEntry): VideoInfo? {
        val key = key(entry)
        known[key]?.let { return it }
        return withContext(Dispatchers.IO) {
            probes.withPermit {
                val saved = File(dir, "$key.txt")
                try {
                    val numbers = if (saved.isFile) saved.readText().split(' ').mapNotNull { it.toLongOrNull() } else emptyList()
                    val info = if (numbers.size == 3) VideoInfo(numbers[0], numbers[1].toInt(), numbers[2].toInt())
                    else if (Library.isOnlineOnly(entry.file)) null
                    else Ffmpeg.probe(entry.file)?.also { dir.mkdirs(); saved.writeText("${it.durationMs} ${it.width} ${it.height}") }
                    info?.also { known[key] = it }
                } catch (_: IOException) { null }
            }
        }
    }

    private suspend fun create(entry: MediaEntry, target: File) {
        dir.mkdirs()
        val part = File.createTempFile("mini", ".jpg", dir)
        try {
            if (entry.isVideo) {
                val filter = "scale=$SIZE:$SIZE:force_original_aspect_ratio=increase"
                // El segundo 2 evita los inicios en negro; si el video es más corto, no sale nada y se usa el principio.
                Ffmpeg.run(listOf("-ss", "2", "-i", entry.uri, "-frames:v", "1", "-vf", filter, "-update", "1", part.path))
                if (part.length() == 0L) Ffmpeg.run(listOf("-i", entry.uri, "-frames:v", "1", "-vf", filter, "-update", "1", part.path))
            } else Images.decode(entry.file).use { part.writeBytes(shrink(it)) }
            if (part.length() == 0L) throw IOException("Sin fotogramas")
            if (!part.renameTo(target) && !target.isFile) throw IOException("No se pudo guardar la miniatura")
        } finally {
            part.delete()
        }
    }

    private fun shrink(bitmap: Bitmap): ByteArray {
        val scale = (SIZE.toFloat() / minOf(bitmap.width, bitmap.height)).coerceAtMost(1f)
        val w = max(1, (bitmap.width * scale).toInt()).coerceAtMost(SIZE * 4)
        val h = max(1, (bitmap.height * scale).toInt()).coerceAtMost(SIZE * 4)
        return Surface.makeRasterN32Premul(w, h).use { surface ->
            surface.canvas.clear(0xFFFFFFFF.toInt())
            Image.makeFromBitmap(bitmap).use { image ->
                surface.canvas.drawImageRect(
                    image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()),
                    FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true,
                )
            }
            surface.makeImageSnapshot().use { it.encodeToData(EncodedImageFormat.JPEG, 85)!!.use { d -> d.bytes } }
        }
    }

    private fun key(entry: MediaEntry) = MessageDigest.getInstance("SHA-1").digest("${entry.uri.lowercase()}|${entry.modifiedSeconds}|${entry.sizeBytes}".toByteArray()).toHexString()

    private companion object { const val SIZE = 360 }
}
