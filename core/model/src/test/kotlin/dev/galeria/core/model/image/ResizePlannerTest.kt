package dev.galeria.core.model.image

import org.junit.Assert.*
import org.junit.Test

class ResizePlannerTest {
    private val photo = PixelSize(4000, 3000)

    @Test fun `preset usa el lado corto y conserva proporcion`() {
        assertEquals(PixelSize(1440, 1080), ResizePlanner.plan(photo, ScaleTarget.Preset(1080), FitMode.FIT)!!.output)
        assertEquals(PixelSize(1080, 1440), ResizePlanner.plan(PixelSize(3000, 4000), ScaleTarget.Preset(1080), FitMode.FIT)!!.output)
    }

    @Test fun `factor 4x`() {
        assertEquals(PixelSize(16000, 12000), ResizePlanner.plan(photo, ScaleTarget.Factor(4.0), FitMode.FIT)!!.output)
    }

    @Test fun `ajustar cabe dentro de la caja`() {
        assertEquals(PixelSize(1000, 750), ResizePlanner.plan(photo, ScaleTarget.Custom(1000, 1000), FitMode.FIT)!!.output)
    }

    @Test fun `recorte centrado`() {
        val p = ResizePlanner.plan(photo, ScaleTarget.Custom(1000, 1000), FitMode.CROP)!!
        assertEquals(PixelRect(500, 0, 3000, 3000), p.crop)
        assertEquals(PixelSize(1000, 1000), p.output)
    }

    @Test fun `medidas invalidas`() {
        assertNull(ResizePlanner.plan(photo, ScaleTarget.Custom(0, 100), FitMode.STRETCH))
        assertNull(ResizePlanner.plan(photo, ScaleTarget.Custom(-5, 100), FitMode.FIT))
        assertNull(ResizePlanner.plan(photo, ScaleTarget.Factor(Double.NaN), FitMode.FIT))
    }

    @Test fun `imagen muy alargada nunca baja de un pixel`() {
        assertEquals(1, ResizePlanner.plan(PixelSize(10000, 2), ScaleTarget.Factor(0.1), FitMode.FIT)!!.output.height)
    }
}

class ExportEstimatorTest {
    private val mb = 1024L * 1024
    private val limits = ExportLimits(ramBudgetBytes = 300 * mb, freeStorageBytes = 5000 * mb, maxMegapixels = 200)
    private fun plan(w: Int, h: Int) =
        ResizePlanner.plan(PixelSize(4000, 3000), ScaleTarget.Custom(w, h), FitMode.STRETCH)!!

    @Test fun `100000 x 100000 bloqueada sin desbordar`() {
        val e = ExportEstimator.estimate(plan(100_000, 100_000), ExportFormat.PNG, limits)
        assertEquals(Verdict.BLOCKED, e.verdict)
        assertTrue(e.fileBytes > 0)
    }

    @Test fun `4x en jpg supera la ram pero png por franjas no`() {
        assertEquals(VerdictReason.RAM, ExportEstimator.estimate(plan(16000, 12000), ExportFormat.JPEG, limits).reason)
        val png = ExportEstimator.estimate(plan(16000, 12000), ExportFormat.PNG, limits)
        assertNotEquals(Verdict.BLOCKED, png.verdict)
        assertTrue(png.ramBytes < 100 * mb)
    }

    @Test fun `sin espacio se bloquea`() {
        val e = ExportEstimator.estimate(plan(4000, 3000), ExportFormat.PNG, limits.copy(freeStorageBytes = mb))
        assertEquals(VerdictReason.STORAGE, e.reason)
        assertEquals(Verdict.BLOCKED, e.verdict)
    }

    @Test fun `webp limita el lado a 16383`() {
        val e = ExportEstimator.estimate(plan(17000, 100), ExportFormat.WEBP, limits)
        assertEquals(VerdictReason.DIMENSIONS, e.reason)
    }

    @Test fun `salida modesta es segura`() {
        assertEquals(Verdict.SAFE, ExportEstimator.estimate(plan(1440, 1080), ExportFormat.JPEG, limits).verdict)
    }
}
