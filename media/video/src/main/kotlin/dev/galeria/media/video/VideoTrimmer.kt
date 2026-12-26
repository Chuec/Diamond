@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.galeria.media.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.media3.common.MediaItem
import androidx.media3.effect.Crop
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.video.CropRect
import dev.galeria.core.model.video.TrimRange
import dev.galeria.media.library.MediaStoreWriter
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** [range] y [crop] nulos significan que esa parte no cambia. */
data class TrimRequest(val source: MediaEntry, val range: TrimRange?, val crop: CropRect?, val durationMs: Long)

/** Recorta con los códecs del propio móvil y guarda siempre un archivo nuevo. */
class VideoTrimmer(context: Context) {
    private val context = context.applicationContext
    private val writer = MediaStoreWriter(this.context)

    /** [onProgress] recibe de 0 a 1 en el hilo principal. */
    suspend fun export(request: TrimRequest, onProgress: (Float) -> Unit): Uri {
        val dir = File(context.externalCacheDir ?: context.cacheDir, "recortes")
        val temp = withContext(Dispatchers.IO) {
            dir.deleteRecursively() // restos de un recorte que Android interrumpió
            if (!dir.mkdirs() && !dir.isDirectory) throw IOException("No se pudo preparar el recorte")
            val part = request.range?.let { it.lengthMs.toDouble() / request.durationMs.coerceAtLeast(1) } ?: 1.0
            // Hace falta sitio para el archivo temporal y para la copia final.
            if (dir.usableSpace < request.source.sizeBytes * part * 2 + SPACE_MARGIN) throw IOException("No hay espacio suficiente para guardar el recorte")
            File(dir, "recorte.mp4")
        }
        try {
            withContext(Dispatchers.Main) { transform(request, temp) { onProgress(it * TRANSFORM_SHARE) } }
            return withContext(Dispatchers.IO) {
                writer.save(request.source.name.substringBeforeLast('.') + "_recorte", "mp4", "video/mp4") { out ->
                    val job = currentCoroutineContext()
                    temp.inputStream().use { input ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            job.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                        }
                    }
                }
            }.also { onProgress(1f) }
        } finally {
            temp.delete()
        }
    }

    private suspend fun transform(request: TrimRequest, output: File, onProgress: (Float) -> Unit) = coroutineScope {
        val item = MediaItem.Builder().setUri(request.source.uri).apply {
            request.range?.let { r ->
                val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(r.startMs)
                if (r.endMs < request.durationMs) clip.setEndPositionMs(r.endMs)
                setClippingConfiguration(clip.build())
            }
        }.build()
        // Crop usa coordenadas de -1 a 1 con el eje vertical hacia arriba.
        val effects = request.crop?.let { listOf(Crop(it.left * 2 - 1, it.right * 2 - 1, 1 - it.bottom * 2, 1 - it.top * 2)) }.orEmpty()
        val edited = EditedMediaItem.Builder(item).setEffects(Effects(emptyList(), effects)).build()
        // Sin cambio de encuadre basta con recodificar el principio del corte: el resto se copia intacto.
        val transformer = Transformer.Builder(context).experimentalSetTrimOptimizationEnabled(request.crop == null).build()
        val progress = launch {
            val holder = ProgressHolder()
            while (true) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                delay(200)
            }
        }
        try {
            suspendCancellableCoroutine { c ->
                transformer.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) { if (c.isActive) c.resume(Unit) }
                    override fun onError(composition: Composition, result: ExportResult, exception: ExportException) {
                        if (c.isActive) c.resumeWithException(IOException(explain(exception), exception))
                    }
                })
                transformer.start(edited, output.path)
            }
        } finally {
            progress.cancel()
            transformer.cancel() // seguimos en el hilo principal; si ya terminó, no hace nada
        }
    }

    private fun explain(e: ExportException) = when (e.errorCode) {
        in 2000..2999 -> "No se pudo leer o guardar el video"
        in 3000..4999 -> "Tu móvil no puede recortar este formato de video"
        else -> "No se pudo recortar el video (${e.errorCodeName})"
    }

    /** Fotogramas repartidos por el video para la tira de tiempo. Si el móvil no lee el formato, no emite nada. */
    fun frames(uri: Uri, durationMs: Long, count: Int): Flow<Bitmap> = flow {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(context, uri)
            for (i in 0 until count) {
                currentCoroutineContext().ensureActive()
                val us = durationMs * 1000 * (2 * i + 1) / (2 * count)
                val frame = if (Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)
                else reader.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                emit(frame ?: break)
            }
        } catch (_: IllegalArgumentException) {
        } catch (_: SecurityException) {
        } finally {
            reader.release()
        }
    }.flowOn(Dispatchers.IO)

    private companion object {
        const val SPACE_MARGIN = 50L * 1024 * 1024
        const val TRANSFORM_SHARE = 0.95f
    }
}
