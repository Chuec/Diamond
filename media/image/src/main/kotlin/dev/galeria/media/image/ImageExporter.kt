package dev.galeria.media.image

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.exifinterface.media.ExifInterface
import dev.galeria.core.model.image.ExportEstimator
import dev.galeria.core.model.image.ExportFormat
import dev.galeria.core.model.image.ExportLimits
import dev.galeria.core.model.image.FitMode
import dev.galeria.core.model.image.Orientation
import dev.galeria.core.model.image.PixelRowSink
import dev.galeria.core.model.image.PixelSize
import dev.galeria.core.model.image.PngStreamEncoder
import dev.galeria.core.model.image.ResizePlan
import dev.galeria.core.model.image.ResizePlanner
import dev.galeria.core.model.image.ScaleTarget
import dev.galeria.core.model.image.Verdict
import dev.galeria.core.model.settings.ExportSettings
import dev.galeria.media.library.MediaStoreWriter
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/** [size] ya tiene en cuenta la orientación EXIF. */
data class ImageInfo(val size: PixelSize, val mimeType: String, val orientation: Orientation)

data class ExportRequest(
    val source: Uri, val baseName: String, val plan: ResizePlan,
    val format: ExportFormat, val quality: ScaleQuality, val settings: ExportSettings,
)

sealed interface ExportProgress {
    data class Running(val fraction: Float) : ExportProgress
    data class Done(val uri: Uri) : ExportProgress
}

class ExportException(message: String, cause: Throwable? = null) : IOException(message, cause)

class ImageExporter(context: Context) {
    private val context = context.applicationContext
    private val writer = MediaStoreWriter(this.context)

    suspend fun inspect(uri: Uri): ImageInfo = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw ExportException("Este formato no se puede re-escalar en este dispositivo")
        // El decodificador de HEIF/AVIF ya aplica la rotación; con el resto hay que leer EXIF.
        val mime = bounds.outMimeType.orEmpty()
        val rotatesItself = mime in setOf("image/heif", "image/heic", "image/avif")
        val exif = if (rotatesItself) 1 else try {
            open(uri).use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        } catch (_: IOException) { 1 }
        val orientation = Orientation.fromExif(exif)
        ImageInfo(orientation.orientedSize(PixelSize(bounds.outWidth, bounds.outHeight)), mime, orientation)
    }

    /** Presupuesto calculado con la memoria y el espacio libres en este momento. */
    fun limits(settings: ExportSettings): ExportLimits {
        val memory = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        val free = (memory.availMem - memory.threshold).coerceAtLeast(0)
        return ExportLimits(
            ramBudgetBytes = free * settings.ramBudgetPercent.coerceIn(5, 80) / 100,
            freeStorageBytes = StatFs(Environment.getExternalStorageDirectory().path).availableBytes,
            maxMegapixels = settings.maxMegapixels,
        )
    }

    fun export(request: ExportRequest): Flow<ExportProgress> = channelFlow {
        val plan = request.plan
        val limits = limits(request.settings)
        // La memoria libre pudo cambiar desde que se mostró la estimación.
        if (ExportEstimator.estimate(plan, request.format, limits).verdict == Verdict.BLOCKED)
            throw ExportException("Ahora mismo no hay recursos suficientes para esta exportación")
        send(ExportProgress.Running(0f))
        val job = currentCoroutineContext()
        var percent = 0
        val onRow = { row: Int ->
            job.ensureActive()
            val p = (row * 100L / plan.output.height).toInt()
            if (p != percent) { percent = p; trySend(ExportProgress.Running(p / 100f)) }
        }
        try {
            val info = inspect(request.source)
            val hasAlpha = info.mimeType != "image/jpeg"
            openSource(request.source, info, limits).use { source ->
                val uri = writer.save(request.baseName, request.format.extension, request.format.mimeType) { out ->
                    if (request.format.needsFullBitmap) {
                        writeBitmap(plan.output, request, hasAlpha, out) { request.quality.scaler.scale(source, plan, it, onRow) }
                    } else {
                        PngStreamEncoder(BufferedOutputStream(out, 64 * 1024), plan.output.width, plan.output.height, hasAlpha)
                            .use { request.quality.scaler.scale(source, plan, it, onRow) }
                    }
                }
                send(ExportProgress.Done(uri))
            }
        } catch (e: OutOfMemoryError) {
            throw ExportException("El dispositivo se quedó sin memoria. Prueba con PNG o una resolución menor", e)
        }
    }.conflate().flowOn(Dispatchers.IO)

    /** Imagen escalada en memoria, para tamaños de pantalla. */
    suspend fun render(uri: Uri, target: ScaleTarget, fit: FitMode): Bitmap = withContext(Dispatchers.IO) {
        try {
            val info = inspect(uri)
            val plan = ResizePlanner.plan(info.size, target, fit) ?: throw ExportException("Medida no válida")
            val bitmap = Bitmap.createBitmap(plan.output.width, plan.output.height, Bitmap.Config.ARGB_8888)
            var y = 0
            openSource(uri, info, limits(ExportSettings())).use { source ->
                ScaleQuality.SHARP.scaler.scale(source, plan, PixelRowSink { bitmap.setPixels(it, 0, bitmap.width, 0, y++, bitmap.width, 1) }) { ensureActive() }
            }
            bitmap
        } catch (e: OutOfMemoryError) {
            throw ExportException("No hay memoria suficiente para preparar esta imagen", e)
        }
    }

    /** Datos de la cámara que haya guardado la foto, listos para mostrar. */
    suspend fun cameraDetails(uri: Uri): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val exif = try { open(uri).use { ExifInterface(it) } } catch (_: IOException) { return@withContext emptyList() }
        fun text(tag: String) = exif.getAttribute(tag)?.trim()?.takeIf { it.isNotEmpty() }
        val maker = text(ExifInterface.TAG_MAKE)
        val model = text(ExifInterface.TAG_MODEL)
        val camera = if (maker != null && model?.startsWith(maker, ignoreCase = true) != true) listOfNotNull(maker, model).joinToString(" ") else model
        val seconds = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
        val shot = listOfNotNull(
            exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).takeIf { it > 0 }?.let { "f/%.1f".format(it) },
            seconds.takeIf { it > 0 }?.let { if (it < 1) "1/${Math.round(1 / it)} s" else "%.1f s".format(it) },
            text(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" },
            exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }?.let { "%.1f mm".format(it) },
        )
        listOfNotNull(camera?.takeIf { it.isNotEmpty() }?.let { "Cámara" to it }, shot.takeIf { it.isNotEmpty() }?.let { "Ajustes de la toma" to it.joinToString("  ·  ") })
    }

    private suspend fun writeBitmap(
        size: PixelSize, request: ExportRequest, hasAlpha: Boolean, out: OutputStream, fill: suspend (PixelRowSink) -> Unit,
    ) {
        val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.setHasAlpha(hasAlpha)
            var y = 0
            fill(PixelRowSink { row ->
                if (hasAlpha && request.format == ExportFormat.JPEG) flattenOnWhite(row) // JPG no tiene transparencia
                bitmap.setPixels(row, 0, size.width, 0, y++, size.width, 1)
            })
            val ok = bitmap.compress(request.format.codec(), request.settings.quality.coerceIn(1, 100), out)
            if (!ok) throw ExportException("No se pudo comprimir la imagen")
        } finally {
            bitmap.recycle()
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

    @Suppress("DEPRECATION")
    private fun ExportFormat.codec() = when (this) {
        ExportFormat.JPEG -> Bitmap.CompressFormat.JPEG
        ExportFormat.PNG -> Bitmap.CompressFormat.PNG
        ExportFormat.WEBP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    }

    private fun openSource(uri: Uri, info: ImageInfo, limits: ExportLimits): OrientedRowSource {
        @Suppress("DEPRECATION")
        val regions = try { open(uri).use { BitmapRegionDecoder.newInstance(it, false) } } catch (_: IOException) { null }
        if (regions != null) return OrientedRowSource.regions(regions, info.orientation)
        // Formatos sin lectura por zonas (GIF, BMP...): decodificación completa, solo si cabe.
        if (info.size.pixelCount * 4 > limits.ramBudgetBytes) throw ExportException("La imagen original es demasiado grande para este formato")
        val bitmap = open(uri).use { BitmapFactory.decodeStream(it, null, srgbOptions()) } ?: throw ExportException("No se pudo leer la imagen")
        return OrientedRowSource.bitmap(bitmap, info.orientation)
    }

    private fun open(uri: Uri): InputStream = context.contentResolver.openInputStream(uri) ?: throw ExportException("No se pudo abrir la imagen")
}
