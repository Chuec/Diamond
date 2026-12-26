package dev.galeria.feature.viewer

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.image.ExportEstimate
import dev.galeria.core.model.image.ExportEstimator
import dev.galeria.core.model.image.ExportFormat
import dev.galeria.core.model.image.ExportLimits
import dev.galeria.core.model.image.FitMode
import dev.galeria.core.model.image.PixelRect
import dev.galeria.core.model.image.PixelSize
import dev.galeria.core.model.image.ResizePlan
import dev.galeria.core.model.image.ResizePlanner
import dev.galeria.core.model.image.ScaleTarget
import dev.galeria.core.model.settings.ExportSettings
import dev.galeria.core.model.video.CropRect
import dev.galeria.core.settings.SettingsRepository
import dev.galeria.media.image.ExportProgress
import dev.galeria.media.image.ExportRequest
import dev.galeria.media.image.ImageExporter
import dev.galeria.media.image.ScaleQuality
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ResizeState(
    val source: PixelSize? = null,
    val sourceMime: String = "",
    val settings: ExportSettings = ExportSettings(),
    val target: ScaleTarget = ScaleTarget.Factor(2.0),
    val widthText: String = "",
    val heightText: String = "",
    val lockAspect: Boolean = true,
    val fit: FitMode = FitMode.FIT,
    val format: ExportFormat = ExportFormat.JPEG,
    val quality: ScaleQuality = ScaleQuality.SHARP,
    val plan: ResizePlan? = null,
    val estimate: ExportEstimate? = null,
    val progress: Float? = null,
    val message: String? = null,
)

/** [convert]: cambia solo el formato y conserva la medida. Si no, cambia la medida y conserva el formato. */
class ResizeViewModel(private val exporter: ImageExporter, private val settingsRepository: SettingsRepository, val convert: Boolean) : ViewModel() {
    private val mutable = MutableStateFlow(ResizeState())
    val state: StateFlow<ResizeState> = mutable.asStateFlow()
    private var entry: MediaEntry? = null
    private var limits: ExportLimits? = null
    private var job: Job? = null

    fun open(item: MediaEntry) {
        if (entry?.uri == item.uri) return
        job?.cancel()
        entry = item
        mutable.value = ResizeState(target = ScaleTarget.Factor(if (convert) 1.0 else 2.0))
        job = viewModelScope.launch {
            val settings = settingsRepository.settings.first()
            try {
                val info = exporter.inspect(Uri.parse(item.uri))
                limits = withContext(Dispatchers.IO) { exporter.limits(settings.export) }
                mutable.update { it.copy(source = info.size, sourceMime = info.mimeType, settings = settings.export, format = initialFormat(info.mimeType)) }
                change { it }
            } catch (e: IOException) {
                mutable.update { it.copy(message = e.message ?: "No se pudo leer la imagen") }
            }
        }
    }

    private fun initialFormat(mime: String): ExportFormat {
        val same = ExportFormat.entries.firstOrNull { it.mimeType == mime }
        return if (convert) { if (same == ExportFormat.JPEG) ExportFormat.PNG else ExportFormat.JPEG } else same ?: ExportFormat.JPEG
    }

    /** Aplica un cambio de opciones y recalcula plan y estimación. */
    fun change(transform: (ResizeState) -> ResizeState) = mutable.update { old ->
        val s = transform(old).copy(message = null)
        val plan = s.source?.let { ResizePlanner.plan(it, s.target, if (s.lockAspect) FitMode.FIT else s.fit) }
        val shown = if (s.target is ScaleTarget.Custom || plan == null) s
        else s.copy(widthText = plan.output.width.toString(), heightText = plan.output.height.toString())
        shown.copy(plan = plan, estimate = limits?.let { l -> plan?.let { ExportEstimator.estimate(it, s.format, l) } })
    }

    fun setWidth(text: String) = editSize(text, isWidth = true)
    fun setHeight(text: String) = editSize(text, isWidth = false)

    private fun editSize(text: String, isWidth: Boolean) {
        val digits = text.filter(Char::isDigit).take(6)
        change { s ->
            val source = s.source
            val other = if (s.lockAspect && source != null) {
                val ratio = if (isWidth) source.height.toDouble() / source.width else source.width.toDouble() / source.height
                digits.toIntOrNull()?.let { (it * ratio).roundToInt().coerceAtLeast(1).toString() }.orEmpty()
            } else if (isWidth) s.heightText else s.widthText
            val w = if (isWidth) digits else other
            val h = if (isWidth) other else digits
            s.copy(widthText = w, heightText = h, target = ScaleTarget.Custom(w.toIntOrNull() ?: 0, h.toIntOrNull() ?: 0))
        }
    }

    fun export() {
        val s = mutable.value
        val item = entry ?: return
        val plan = s.plan ?: return
        save(item, plan, if (convert) "" else "_${plan.output.width}x${plan.output.height}", s)
    }

    /** Guarda solo esa zona, con sus píxeles originales. */
    fun saveCrop(rect: CropRect) {
        val s = mutable.value
        val item = entry ?: return
        val size = s.source ?: return
        val left = (rect.left * size.width).roundToInt().coerceIn(0, size.width - 1)
        val top = (rect.top * size.height).roundToInt().coerceIn(0, size.height - 1)
        val crop = PixelRect(
            left, top, (rect.width * size.width).roundToInt().coerceIn(1, size.width - left), (rect.height * size.height).roundToInt().coerceIn(1, size.height - top),
        )
        save(item, ResizePlan(size, crop, PixelSize(crop.width, crop.height)), "_recorte", s)
    }

    private fun save(item: MediaEntry, plan: ResizePlan, suffix: String, s: ResizeState) {
        val name = item.name.substringBeforeLast('.') + suffix
        mutable.update { it.copy(progress = 0f, message = null) }
        job = viewModelScope.launch {
            try {
                exporter.export(ExportRequest(Uri.parse(item.uri), name, plan, s.format, s.quality, s.settings)).collect { p ->
                    when (p) {
                        is ExportProgress.Running -> mutable.update { it.copy(progress = p.fraction) }
                        is ExportProgress.Done -> mutable.update { it.copy(message = "Copia guardada en Imágenes/Diamond") }
                    }
                }
            } catch (e: IOException) {
                mutable.update { it.copy(message = e.message ?: "No se pudo exportar") }
            } finally {
                mutable.update { it.copy(progress = null) }
            }
        }
    }

    fun cancel() { job?.cancel() }
}
