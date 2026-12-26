package dev.galeria.media.image

import dev.galeria.core.model.image.PixelRowSink
import dev.galeria.core.model.image.PixelRowSource
import dev.galeria.core.model.image.ResampleKernel
import dev.galeria.core.model.image.ResizePlan
import dev.galeria.core.model.image.StreamingResampler

/** Estrategia de escalado. Un futuro modelo de upscaling local solo tiene que implementar esto. */
interface ImageScaler {
    suspend fun scale(source: PixelRowSource, plan: ResizePlan, sink: PixelRowSink, onRow: (Int) -> Unit)
}

enum class ScaleQuality(val scaler: ImageScaler) {
    FAST(KernelScaler(ResampleKernel.BILINEAR)),
    SHARP(KernelScaler(ResampleKernel.LANCZOS3)),
}

private class KernelScaler(private val kernel: ResampleKernel) : ImageScaler {
    override suspend fun scale(source: PixelRowSource, plan: ResizePlan, sink: PixelRowSink, onRow: (Int) -> Unit) =
        StreamingResampler.resample(source, plan.crop, plan.output, kernel, sink, onRow)
}
