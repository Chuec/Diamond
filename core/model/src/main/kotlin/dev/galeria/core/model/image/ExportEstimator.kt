package dev.galeria.core.model.image

import kotlin.math.max
import kotlin.math.min

enum class ExportFormat(val extension: String, val mimeType: String, val maxSide: Int, val bytesPerPixel: Double) {
    JPEG("jpg", "image/jpeg", 65_500, 0.45),
    WEBP("webp", "image/webp", 16_383, 0.30),
    PNG("png", "image/png", ResizePlanner.MAX_SIDE, 2.2);

    /** Android solo comprime JPG y WebP a partir de un Bitmap completo; el PNG lo escribimos por filas. */
    val needsFullBitmap: Boolean get() = this != PNG
}

data class ExportLimits(val ramBudgetBytes: Long, val freeStorageBytes: Long, val maxMegapixels: Int)

enum class Verdict { SAFE, WARNING, BLOCKED }
enum class VerdictReason { DIMENSIONS, MEGAPIXELS, RAM, STORAGE }

data class ExportEstimate(val ramBytes: Long, val fileBytes: Long, val verdict: Verdict, val reason: VerdictReason?)

object ExportEstimator {
    /** Espacio que siempre dejamos libre en el teléfono. */
    private const val STORAGE_RESERVE = 50L * 1024 * 1024

    fun estimate(plan: ResizePlan, format: ExportFormat, limits: ExportLimits): ExportEstimate {
        val out = plan.output
        val ram = StreamingResampler.workingBytes(plan) + if (format.needsFullBitmap) out.pixelCount * 4 else 0L
        // Al ampliar no aparece detalle nuevo, así que los píxeles extra comprimen mucho mejor.
        val real = min(out.pixelCount, plan.crop.width.toLong() * plan.crop.height)
        val file = ((real + (out.pixelCount - real) * 0.35) * format.bytesPerPixel).toLong() + 1024

        val blocked = when {
            max(out.width, out.height) > format.maxSide -> VerdictReason.DIMENSIONS
            out.pixelCount > limits.maxMegapixels * 1_000_000L -> VerdictReason.MEGAPIXELS
            ram > limits.ramBudgetBytes -> VerdictReason.RAM
            file + STORAGE_RESERVE > limits.freeStorageBytes -> VerdictReason.STORAGE
            else -> null
        }
        if (blocked != null) return ExportEstimate(ram, file, Verdict.BLOCKED, blocked)
        val warning = warningFor(ram, file, limits)
        return ExportEstimate(ram, file, if (warning == null) Verdict.SAFE else Verdict.WARNING, warning)
    }

    /** Decide cuándo una exportación que sí cabe merece un aviso. Los casos que no caben ya se bloquearon antes. */
    private fun warningFor(ramBytes: Long, fileBytes: Long, limits: ExportLimits): VerdictReason? {
        // TODO(human): ajusta el criterio. Esta versión solo mira la RAM e ignora el tamaño del archivo.
        return if (ramBytes > limits.ramBudgetBytes * 0.6) VerdictReason.RAM else null
    }
}
