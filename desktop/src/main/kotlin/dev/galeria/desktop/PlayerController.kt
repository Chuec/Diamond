package dev.galeria.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.galeria.core.model.player.AbLoop
import dev.galeria.core.model.player.PlaybackSpeed
import dev.galeria.core.model.settings.SubtitleEdge
import dev.galeria.core.model.settings.SubtitleFont
import dev.galeria.core.model.settings.SubtitleStyle
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Image

data class Track(val type: String, val id: Int, val label: String, val selected: Boolean)

data class Playback(
    val positionMs: Long = 0, val durationMs: Long = 0, val playing: Boolean = false, val speed: Float = 1f, val width: Int = 0, val height: Int = 0,
    val tracks: List<Track> = emptyList(), val subtitleDelayMs: Long = 0, val ended: Boolean = false, val error: String? = null,
)

/** Un video cada vez. Los métodos se llaman desde el hilo de la interfaz. */
class PlayerController(private val scope: CoroutineScope, volume: Int = 100, silent: Boolean = false) : AutoCloseable {
    var state by mutableStateOf(Playback()); private set
    var frame by mutableStateOf<Image?>(null); private set
    var loop by mutableStateOf(AbLoop()); private set
    var volume by mutableStateOf(volume); private set
    var onEnded: (() -> Unit)? = null
    private var closed = false
    // Siempre en el hilo de la interfaz, sea cual sea [scope]: [show] cierra el fotograma anterior y Compose podría estar dibujándolo.
    private val mpv = Mpv { image -> scope.launch(Dispatchers.Main) { show(image) } }
    private var poll: Job? = null
    private var opened = 0L

    init { if (silent) mpv.set("ao", "null"); mpv.set("volume", volume.toString()) }

    private fun show(image: Image) {
        if (closed) { image.close(); return }
        val old = frame
        frame = image
        old?.close() // cada fotograma ocupa varios megas que el recolector de Java no ve
    }

    fun open(path: String, paused: Boolean = false, startMs: Long = 0) {
        state = Playback()
        repeatBetween(AbLoop())
        opened = System.currentTimeMillis()
        mpv.set("pause", if (paused) "yes" else "no")
        mpv.set("sub-delay", "0")
        mpv.set("start", String.format(Locale.ROOT, "%.3f", startMs / 1000.0))
        mpv.command("loadfile", path)
        poll?.cancel()
        poll = scope.launch {
            while (isActive) {
                val next = withContext(Dispatchers.IO) { read() }
                val justEnded = next.ended && !state.ended
                state = next
                if (justEnded) onEnded?.invoke()
                delay(100)
            }
        }
    }

    private fun read(): Playback {
        fun seconds(name: String) = ((mpv.get(name)?.toDoubleOrNull() ?: 0.0) * 1000).toLong()
        val idle = mpv.get("idle-active") == "yes"
        val ended = mpv.get("eof-reached") == "yes"
        return Playback(
            seconds("time-pos").coerceAtLeast(0), seconds("duration"), !idle && !ended && mpv.get("pause") == "no", mpv.get("speed")?.toFloatOrNull() ?: 1f,
            mpv.get("video-out-params/dw")?.toIntOrNull() ?: 0, mpv.get("video-out-params/dh")?.toIntOrNull() ?: 0, tracks(), seconds("sub-delay"), ended,
            if (idle && System.currentTimeMillis() - opened > 1_500) "No se pudo reproducir este archivo" else null,
        )
    }

    private fun tracks(): List<Track> = Json.parseToJsonElement(mpv.get("track-list") ?: "[]").jsonArray.map { it.jsonObject }.mapNotNull { t ->
        fun text(key: String) = t[key]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val type = text("type") ?: return@mapNotNull null
        val id = t["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
        val language = text("lang")?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.forLanguageTag("es")) }
        val channels = t["demux-channel-count"]?.jsonPrimitive?.intOrNull?.let { if (it == 1) "mono" else if (it == 2) "estéreo" else "$it canales" }
        Track(type, id, listOfNotNull(text("title"), language, channels).distinct().joinToString(" · ").ifEmpty { "Pista $id" }, t["selected"]?.jsonPrimitive?.booleanOrNull == true)
    }

    fun resize(w: Int, h: Int) = mpv.resize(w, h)

    fun play() { if (state.ended) seekTo(0); mpv.set("pause", "no") }
    fun pause() { mpv.set("pause", "yes") }
    fun toggle() { if (state.playing) pause() else play() }

    fun seekTo(ms: Long, exact: Boolean = true) {
        val target = ms.coerceIn(0, state.durationMs)
        state = state.copy(positionMs = target, ended = false)
        mpv.command("seek", String.format(Locale.ROOT, "%.3f", target / 1000.0), if (exact) "absolute+exact" else "absolute+keyframes")
    }
    fun seekBy(ms: Long) = seekTo(state.positionMs + ms)

    fun setSpeed(value: Float) { mpv.set("speed", String.format(Locale.ROOT, "%.2f", PlaybackSpeed.snap(value))) }
    fun changeVolume(value: Int) { volume = value.coerceIn(0, 100); mpv.set("volume", volume.toString()) }
    fun setRepeatOne(on: Boolean) { mpv.set("loop-file", if (on) "inf" else "no") }
    fun setFill(on: Boolean) { mpv.set("panscan", if (on) "1" else "0") }
    /** [id] nulo la desactiva. [type] es "audio" o "sub". */
    fun select(type: String, id: Int?) { mpv.set(if (type == "audio") "aid" else "sid", id?.toString() ?: "no") }
    fun addSubtitle(path: String) = mpv.command("sub-add", path, "select")
    fun setSubtitleDelay(ms: Long) { mpv.set("sub-delay", String.format(Locale.ROOT, "%.3f", ms / 1000.0)) }
    /** Sube los subtítulos para que no queden tras los controles. */
    fun raiseSubtitles(on: Boolean) { mpv.set("sub-pos", if (on) "82" else "100") }

    fun repeatBetween(value: AbLoop) {
        loop = value
        mpv.set("ab-loop-a", if (value.isActive) "${value.a!! / 1000.0}" else "no")
        mpv.set("ab-loop-b", if (value.isActive) "${value.b!! / 1000.0}" else "no")
    }
    fun cycleLoop() = repeatBetween(
        when {
            loop.a == null -> loop.withA(state.positionMs)
            loop.b == null -> loop.withB(state.positionMs).let { if (it.isActive) it else loop }
            else -> AbLoop()
        },
    )

    fun style(s: SubtitleStyle) {
        mpv.set("sub-scale", s.sizeScale.toString())
        mpv.set("sub-font", when (s.font) { SubtitleFont.SANS -> "Segoe UI"; SubtitleFont.SERIF -> "Georgia"; SubtitleFont.MONO -> "Consolas"; SubtitleFont.CASUAL -> "Comic Sans MS" })
        mpv.set("sub-color", s.textColor)
        mpv.set("sub-back-color", "#%02X%s".format((s.backgroundOpacity.coerceIn(0f, 1f) * 255).toInt(), s.backgroundColor.removePrefix("#")))
        mpv.set("sub-border-style", if (s.backgroundOpacity > 0) "background-box" else "outline-and-shadow")
        mpv.set("sub-outline-size", if (s.edge == SubtitleEdge.OUTLINE) "3" else "0")
        mpv.set("sub-shadow-offset", if (s.edge == SubtitleEdge.SHADOW) "2" else "0")
        mpv.set("sub-ass-override", if (s.useFileStyles) "scale" else "force")
    }

    /** Cierra el archivo y espera a que Windows lo dé por libre. */
    suspend fun unload() {
        poll?.cancel()
        mpv.command("stop")
        withContext(Dispatchers.IO) { repeat(40) { if (mpv.get("idle-active") == "yes") return@withContext; delay(50) } }
    }

    override fun close() {
        closed = true
        poll?.cancel()
        mpv.close()
        frame?.close(); frame = null
    }
}
