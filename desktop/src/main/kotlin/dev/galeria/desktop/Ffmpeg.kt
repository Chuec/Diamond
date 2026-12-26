package dev.galeria.desktop

import dev.galeria.core.model.video.CropRect
import dev.galeria.core.model.video.TrimRange
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

val nativeDir: File get() = File(System.getProperty("compose.application.resources.dir") ?: throw IOException("Faltan los componentes de video de la app"))

data class VideoInfo(val durationMs: Long, val width: Int, val height: Int)

/** El ffmpeg.exe que acompaña a la app. No usa el que pueda haber instalado en el equipo. */
object Ffmpeg {
    /** Cancelar la corrutina detiene el proceso. [onProgress] recibe de 0 a 1 desde un hilo secundario. */
    suspend fun run(args: List<String>, durationMs: Long = 0, onProgress: (Float) -> Unit = {}) = runInterruptible(Dispatchers.IO) {
        val process = ProcessBuilder(listOf(File(nativeDir, "ffmpeg.exe").path, "-hide_banner", "-nostdin", "-v", "error", "-progress", "pipe:1", "-y") + args).start()
        try {
            val errors = StringBuilder()
            val reader = thread(isDaemon = true) { process.errorStream.bufferedReader().forEachLine { if (errors.length < 4_000) errors.appendLine(it) } }
            val output = thread(isDaemon = true) {
                process.inputStream.bufferedReader().forEachLine { line ->
                    val us = line.removePrefix("out_time_us=").takeIf { it != line }?.toLongOrNull()
                    if (us != null && durationMs > 0) onProgress((us / 1000f / durationMs).coerceIn(0f, 1f))
                }
            }
            val code = process.waitFor()
            reader.join(); output.join()
            if (code != 0) throw IOException("No se pudo procesar el archivo: " + (errors.lineSequence().lastOrNull { it.isNotBlank() } ?: "error $code"))
        } finally {
            process.destroyForcibly()
            process.waitFor()
        }
    }

    /** Duración y medida de un video, o null si no se entienden. */
    suspend fun probe(file: File): VideoInfo? = runInterruptible(Dispatchers.IO) {
        // Sin archivo de salida termina con error, pero antes describe el de entrada.
        val process = ProcessBuilder(File(nativeDir, "ffmpeg.exe").path, "-hide_banner", "-nostdin", "-i", file.path).redirectErrorStream(true).start()
        try { parseInfo(process.inputStream.bufferedReader().readText()) } finally { process.destroyForcibly(); process.waitFor() }
    }

    fun parseInfo(text: String): VideoInfo? {
        val (h, m, s) = Regex("""Duration: (\d+):(\d+):(\d+\.\d+)""").find(text)?.destructured ?: return null
        val size = Regex("""Video: .*?\b(\d{2,5})x(\d{2,5})\b""").find(text)?.destructured
        return VideoInfo(((h.toLong() * 3600 + m.toLong() * 60) * 1000 + s.toDouble() * 1000).toLong(), size?.component1()?.toInt() ?: 0, size?.component2()?.toInt() ?: 0)
    }

    /** [fast] copia sin recodificar: es inmediato y no pierde calidad, pero el inicio se adelanta al fotograma completo anterior. */
    fun trimArgs(source: File, target: File, range: TrimRange?, crop: CropRect?, width: Int, height: Int, fast: Boolean): List<String> = buildList {
        range?.let { add("-ss"); add(seconds(it.startMs)) }
        add("-i"); add(source.path)
        range?.let { add("-t"); add(seconds(it.lengthMs)) }
        addAll(listOf("-map", "0:v:0", "-map", "0:a?", "-sn", "-dn", "-map_metadata", "0"))
        if (fast && crop == null) addAll(listOf("-c", "copy", "-avoid_negative_ts", "make_zero"))
        else {
            val r = (crop ?: CropRect()).onEvenPixels(width, height)
            fun px(f: Float, size: Int) = Math.round(f * size)
            val w = px(r.width, width) / 2 * 2; val h = px(r.height, height) / 2 * 2
            addAll(listOf("-vf", "crop=$w:$h:${px(r.left, width)}:${px(r.top, height)}", "-c:v", "libx264", "-crf", "18", "-preset", "fast", "-pix_fmt", "yuv420p"))
            addAll(listOf("-c:a", "aac", "-b:a", "192k"))
        }
        if (target.extension.lowercase() in setOf("mp4", "mov", "m4v")) { add("-movflags"); add("+faststart") }
        add(target.path)
    }

    private fun seconds(ms: Long) = String.format(Locale.ROOT, "%.3f", ms / 1000.0)
}
