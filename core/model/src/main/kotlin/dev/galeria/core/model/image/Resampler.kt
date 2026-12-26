package dev.galeria.core.model.image

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Imagen de entrada que se lee por grupos de filas, en ARGB sin premultiplicar. */
interface PixelRowSource {
    val width: Int
    val height: Int
    fun readRows(y: Int, count: Int, dest: IntArray)
}

/** Destino que recibe las filas en orden. El arreglo se reutiliza entre llamadas. */
fun interface PixelRowSink { fun writeRow(argb: IntArray) }

enum class ResampleKernel(val radius: Double) {
    BILINEAR(1.0) { override fun weight(x: Double) = max(0.0, 1 - abs(x)) },
    LANCZOS3(3.0) {
        override fun weight(x: Double): Double {
            if (abs(x) < 1e-9) return 1.0
            if (abs(x) >= 3) return 0.0
            val p = PI * x
            return 3 * sin(p) * sin(p / 3) / (p * p)
        }
    };

    abstract fun weight(x: Double): Double
}

/**
 * Re-escalado separable en flujo: solo conserva una franja de la fuente y las pocas filas
 * que el filtro vertical necesita, sin importar el tamaño de la salida.
 */
object StreamingResampler {
    const val STRIP_ROWS = 128
    private const val CHANNELS = 4

    fun workingBytes(plan: ResizePlan, kernel: ResampleKernel = ResampleKernel.LANCZOS3): Long {
        // Hasta tres copias de la franja: bitmap decodificado, píxeles crudos y píxeles orientados.
        val strip = plan.source.width.toLong() * min(STRIP_ROWS, plan.source.height) * 4 * 3
        val ring = Axis(plan.crop.height, plan.output.height, kernel).taps.toLong() * plan.output.width * CHANNELS * 4
        val weights = Axis(plan.crop.width, plan.output.width, kernel).taps.toLong() * plan.output.width * 4
        return strip + ring + weights
    }

    /** [onRow] se llama tras cada fila escrita; puede lanzar una excepción para cancelar. */
    fun resample(
        source: PixelRowSource, crop: PixelRect, output: PixelSize, kernel: ResampleKernel,
        sink: PixelRowSink, onRow: (Int) -> Unit = {},
    ) {
        val horizontal = Axis(crop.width, output.width, kernel)
        val hStart = IntArray(output.width)
        val hWeights = FloatArray(output.width * horizontal.taps)
        for (x in 0 until output.width) hStart[x] = horizontal.fill(x, hWeights, x * horizontal.taps)

        val vertical = Axis(crop.height, output.height, kernel)
        val vWeights = FloatArray(vertical.taps)
        val ring = Array(vertical.taps) { FloatArray(output.width * CHANNELS) }
        val ringRow = IntArray(vertical.taps) { -1 }

        val stripRows = min(STRIP_ROWS, crop.height)
        val strip = IntArray(source.width * stripRows)
        var stripTop = -1
        var stripCount = 0

        val sum = FloatArray(output.width * CHANNELS)
        val line = IntArray(output.width)
        for (y in 0 until output.height) {
            val first = vertical.fill(y, vWeights, 0)
            sum.fill(0f)
            for (t in 0 until vertical.taps) {
                val w = vWeights[t]
                val row = first + t
                if (w == 0f || row >= crop.height) continue
                val slot = row % vertical.taps
                if (ringRow[slot] != row) {
                    if (stripTop < 0 || row < stripTop || row >= stripTop + stripCount) {
                        stripTop = row
                        stripCount = min(stripRows, crop.height - row)
                        source.readRows(crop.top + stripTop, stripCount, strip)
                    }
                    scaleRow(strip, (row - stripTop) * source.width + crop.left, hStart, hWeights, horizontal.taps, crop.width, ring[slot])
                    ringRow[slot] = row
                }
                val r = ring[slot]
                for (i in sum.indices) sum[i] += r[i] * w
            }
            pack(sum, line)
            sink.writeRow(line)
            onRow(y + 1)
        }
    }

    /** Filtra una fila en horizontal y la deja con alfa premultiplicado. */
    private fun scaleRow(src: IntArray, offset: Int, starts: IntArray, weights: FloatArray, taps: Int, srcWidth: Int, dest: FloatArray) {
        var o = 0
        for (x in starts.indices) {
            var a = 0f; var r = 0f; var g = 0f; var b = 0f
            val first = starts[x]
            val base = x * taps
            for (t in 0 until min(taps, srcWidth - first)) {
                val w = weights[base + t]
                val p = src[offset + first + t]
                val alpha = p ushr 24
                val wa = if (alpha == 255) w else w * alpha / 255f
                a += w * alpha
                r += wa * ((p shr 16) and 255)
                g += wa * ((p shr 8) and 255)
                b += wa * (p and 255)
            }
            dest[o++] = a; dest[o++] = r; dest[o++] = g; dest[o++] = b
        }
    }

    private fun pack(sum: FloatArray, line: IntArray) {
        var i = 0
        for (x in line.indices) {
            val a = sum[i]
            val alpha = byte(a)
            if (alpha == 0) line[x] = 0 else {
                val k = if (alpha == 255) 1f else 255f / a
                line[x] = (alpha shl 24) or (byte(sum[i + 1] * k) shl 16) or (byte(sum[i + 2] * k) shl 8) or byte(sum[i + 3] * k)
            }
            i += CHANNELS
        }
    }

    private fun byte(v: Float): Int = if (v <= 0f) 0 else if (v >= 255f) 255 else (v + 0.5f).toInt()

    /** Pesos de un eje: qué píxeles de entrada aportan a cada píxel de salida. */
    private class Axis(private val input: Int, output: Int, private val kernel: ResampleKernel) {
        private val scale = input.toDouble() / output
        private val stretch = max(1.0, scale) // al reducir, el filtro se ensancha para no perder detalle
        private val support = kernel.radius * stretch
        val taps: Int = min(input, ceil(support * 2).toInt() + 2)

        /** Escribe [taps] pesos normalizados y devuelve el índice del primer píxel de entrada. */
        fun fill(index: Int, weights: FloatArray, at: Int): Int {
            val center = (index + 0.5) * scale
            val lo = floor(center - support).toInt()
            val hi = ceil(center + support).toInt()
            val first = lo.coerceIn(0, input - taps)
            for (t in 0 until taps) weights[at + t] = 0f
            var total = 0.0
            for (j in lo until hi) total += kernel.weight((j + 0.5 - center) / stretch)
            for (j in lo until hi) {
                val w = kernel.weight((j + 0.5 - center) / stretch) / total
                weights[at + j.coerceIn(0, input - 1) - first] += w.toFloat() // los bordes repiten el último píxel
            }
            return first
        }
    }
}
