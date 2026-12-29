package dev.galeria.core.model.player

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class AspectMode { FIT, ORIGINAL, FILL }

/** Alto con el que se ve el video, sin deformarlo. [aspect] es ancho entre alto; 0 si aún no se conoce. */
fun fittedHeight(mode: AspectMode, aspect: Float, videoHeight: Int, areaW: Float, areaH: Float): Float {
    if (aspect <= 0f) return areaH
    val fit = min(areaW / aspect, areaH)
    return when (mode) {
        AspectMode.FIT -> fit
        AspectMode.ORIGINAL -> if (videoHeight > 0) min(fit, videoHeight.toFloat()) else fit
        AspectMode.FILL -> max(areaW / aspect, areaH)
    }
}

/** Datos técnicos que ha dado el motor. Lo que no se sabe es null y no se enseña. */
data class VideoFacts(
    val name: String? = null, val width: Int? = null, val height: Int? = null, val container: String? = null,
    val videoCodec: String? = null, val audioCodec: String? = null, val fps: Float? = null, val durationMs: Long? = null, val sizeBytes: Long? = null,
)

private val codecs = mapOf(
    "H.264" to "avc h264", "H.265 (HEVC)" to "hevc h265", "H.263" to "h263 video/3gpp", "AV1" to "av01 av1", "VP8" to "vp8", "VP9" to "vp9",
    "MPEG-4" to "mp4v-es mpeg4", "MPEG-1" to "video/mpeg mpeg1video", "MPEG-2" to "mpeg2 mpeg2video", "Dolby Vision" to "dolby-vision", "AAC" to "mp4a-latm aac", "MP3" to "audio/mpeg mp3", "AMR" to "audio/3gpp amr-wb amr_nb amr_wb",
    "Dolby Digital" to "ac3", "Dolby Digital Plus" to "eac3 eac3-joc", "Dolby TrueHD" to "true-hd truehd", "DTS" to "vnd.dts dts", "DTS-HD" to "vnd.dts.hd",
    "Opus" to "opus", "Vorbis" to "vorbis", "FLAC" to "flac",
).flatMap { (name, ids) -> ids.split(' ').map { it to name } }.toMap()

/** Admite los tipos MIME de Android y los nombres cortos de FFmpeg. */
fun codecName(id: String?): String? {
    val full = id?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    val short = full.substringAfter("/").removePrefix("x-vnd.on2.")
    return codecs[full] ?: codecs[short] ?: short.uppercase() // «mpeg» y «3gpp» son distintos en video y en audio
}

private class Family(val label: String, ids: String, extensions: String) {
    val ids = ids.split(' ')
    val extensions = extensions.split(' ')
}

private val families = listOf(
    Family("MP4", "mp4 mov quicktime 3gpp", "mp4 m4v mov 3gp"), Family("MKV", "matroska webm", "mkv webm"), Family("AVI", "avi msvideo", "avi"),
    Family("FLV", "flv", "flv"), Family("WMV", "asf ms-asf", "wmv"), Family("MPEG-TS", "mpegts mp2t", "ts m2ts mts"),
    Family("MPEG", "mpeg mpegvideo mp2p", "mpg mpeg vob"), Family("OGV", "ogg", "ogv"),
)

/** La extensión, salvo que el motor haya encontrado otra cosa dentro. */
fun containerName(extension: String, detected: String?): String? {
    val own = extension.uppercase().ifEmpty { null }
    val ids = detected?.lowercase()?.split(',')?.map { it.trim().substringAfter('/').removePrefix("x-") }.orEmpty()
    val family = families.firstOrNull { f -> f.ids.any { it in ids } } ?: return own
    return if (extension.lowercase() in family.extensions) own else family.label
}

fun formatFps(fps: Float?): String? {
    if (fps == null || !fps.isFinite() || fps <= 0f) return null
    val whole = fps.roundToInt()
    val text = if (abs(fps - whole) < 0.005f) "$whole" else String.format(Locale.ROOT, "%.3f", fps).trimEnd('0').trimEnd('.')
    return "$text fps"
}
