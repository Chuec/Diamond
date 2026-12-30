package dev.galeria.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.galeria.core.model.player.AbLoop
import dev.galeria.core.model.player.AspectMode
import dev.galeria.core.model.player.PlaybackSpeed
import dev.galeria.core.model.player.VideoFacts
import dev.galeria.core.model.player.VolumeLevel
import dev.galeria.core.model.player.codecName
import dev.galeria.core.model.player.containerName
import dev.galeria.core.model.settings.SubtitleEdge
import dev.galeria.core.model.settings.SubtitleFont
import dev.galeria.core.model.settings.SubtitleStyle
import java.io.File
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

data class Track(val type: String, val id: Int, val label: String, val selected: Boolean, val codec: String? = null)

data class Playback(
    val positionMs: Long = 0, val durationMs: Long = 0, val playing: Boolean = false, val speed: Float = 1f, val width: Int = 0, val height: Int = 0,
    val tracks: List<Track> = emptyList(), val subtitleDelayMs: Long = 0, val ended: Boolean = false, val error: String? = null,
    /** El motivo de [error], para explicarlo. */
    val problem: String? = null,
    /** Abriendo, saltando o esperando datos. */
    val loading: Boolean = false,
    /** La posición ya es la de este video; antes no debe guardarse. */
    val ready: Boolean = false,
    val facts: VideoFacts? = null,
)

/** Un video cada vez. Los métodos se llaman desde el hilo de la interfaz. */
class PlayerController(private val scope: CoroutineScope, volume: Int = 100, silent: Boolean = false, lastVolume: Int = 100) : AutoCloseable {
    var state by mutableStateOf(Playback()); private set
    var frame by mutableStateOf<Image?>(null); private set
    var loop by mutableStateOf(AbLoop()); private set
    var volumeLevel by mutableStateOf(VolumeLevel(volume, if (volume > 0) volume else lastVolume)); private set
    val volume get() = volumeLevel.level
    var onEnded: (() -> Unit)? = null
    private var closed = false
    // Siempre en el hilo de la interfaz, sea cual sea [scope]: [show] cierra el fotograma anterior y Compose podría estar dibujándolo.
    private val mpv = Mpv { image -> scope.launch(Dispatchers.Main) { show(image) } }
    private var poll: Job? = null
    private var opened = 0L
    private var path = ""
    /** La última posición real o, si aún no la hay, la pedida al abrir. */
    private var lastMs = 0L
    private var seekedAt = Long.MIN_VALUE / 2

    init { if (silent) mpv.set("ao", "null"); mpv.set("volume", volume.toString()) }

    private fun show(image: Image) {
        if (closed) { image.close(); return }
        val old = frame
        frame = image
        old?.close() // cada fotograma ocupa varios megas que el recolector de Java no ve
    }

    fun open(path: String, paused: Boolean = false, startMs: Long = 0) {
        state = Playback(loading = true)
        this.path = path
        lastMs = startMs
        repeatBetween(AbLoop())
        opened = System.currentTimeMillis()
        mpv.set("pause", if (paused) "yes" else "no")
        mpv.set("sub-delay", "0")
        mpv.set("start", String.format(Locale.ROOT, "%.3f", startMs / 1000.0))
        mpv.load(path)
        if (!paused) mpv.set("pause", "no") // el anterior, al terminar, pudo ponerse en pausa solo justo antes de cargar este
        poll?.cancel()
        poll = scope.launch(Dispatchers.Main) { // como los fotogramas: [open] y [seekTo] no deben cruzarse con esto
            while (isActive) {
                val asked = System.nanoTime()
                // Mientras busca el punto de inicio, el motor puede dar un cero que no es una posición real.
                val next = withContext(Dispatchers.IO) { read(path) }.let {
                    when {
                        !state.ready && it.loading -> it.copy(ready = false)
                        // Tras un salto manda el destino hasta que el motor llegue: si no, dos saltos seguidos partirían del sitio viejo.
                        state.ready && it.ready && (it.loading || asked < seekedAt + SEEK_SETTLES_NS) -> it.copy(positionMs = state.positionMs, ended = false)
                        else -> it
                    }
                }
                // Solo para la apertura: si se queda puesto, al repetir el video volvería a este punto y no al principio.
                if (next.ready && !state.ready) mpv.set("start", "none")
                val justEnded = next.ended && !state.ended
                if (state.ready) lastMs = state.positionMs // antes de cambiarlo: un error no trae posición
                state = next
                if (justEnded) onEnded?.invoke()
                delay(100)
            }
        }
    }

    /** Intenta abrir de nuevo el mismo archivo, donde iba. */
    fun retry() = open(path, startMs = if (state.ready) state.positionMs else lastMs)

    private fun read(path: String): Playback {
        fun seconds(name: String) = ((mpv.get(name)?.toDoubleOrNull() ?: 0.0) * 1000).toLong()
        val idle = mpv.get("idle-active") == "yes"
        val failure = mpv.failure()
        val error = if (failure != null || idle && System.currentTimeMillis() - opened > 1_500) "No se pudo reproducir este archivo" else null
        if (error != null) return Playback(error = error, problem = explain(path, failure))
        // Justo después de abrir, el motor aún puede estar respondiendo por el video anterior.
        if (mpv.get("path") != path) return Playback(loading = true)
        val ended = mpv.get("eof-reached") == "yes"
        val ready = mpv.get("time-pos") != null
        val tracks = tracks()
        return Playback(
            seconds("time-pos").coerceAtLeast(0), seconds("duration"), !idle && !ended && mpv.get("pause") == "no", mpv.get("speed")?.toFloatOrNull() ?: 1f,
            mpv.get("video-out-params/dw")?.toIntOrNull() ?: 0, mpv.get("video-out-params/dh")?.toIntOrNull() ?: 0, tracks, seconds("sub-delay"), ended,
            loading = !ready || !ended && (mpv.get("seeking") == "yes" || mpv.get("paused-for-cache") == "yes"), ready = ready, facts = if (ready) facts(path, tracks) else null,
        )
    }

    private fun explain(path: String, code: Int?): String {
        val file = File(path)
        return when {
            !file.exists() -> "El archivo ya no está en su sitio. Puede que se haya movido, borrado o que su unidad esté desconectada."
            !file.canRead() -> "Windows no permite leer este archivo."
            code == Mpv.ERROR_UNKNOWN_FORMAT -> "No se reconoce el formato. El archivo puede estar dañado o no ser un video."
            code == Mpv.ERROR_NOTHING_TO_PLAY -> "El archivo no contiene video ni audio que se pueda reproducir."
            code == Mpv.ERROR_LOADING -> "No se pudo abrir el archivo. Puede que otro programa lo esté usando."
            else -> "El reproductor no pudo abrirlo" + (code?.let { " (código $it)." } ?: ".")
        }
    }

    private fun facts(path: String, tracks: List<Track>): VideoFacts {
        fun number(name: String) = mpv.get(name)?.toFloatOrNull()?.takeIf { it > 0 }
        fun codec(type: String) = codecName(tracks.filter { it.type == type }.let { all -> (all.firstOrNull { it.selected } ?: all.firstOrNull())?.codec })
        return VideoFacts(
            width = mpv.get("video-out-params/dw")?.toIntOrNull(), height = mpv.get("video-out-params/dh")?.toIntOrNull(),
            container = containerName(File(path).extension, mpv.get("file-format")), videoCodec = codec("video"), audioCodec = codec("audio"),
            fps = number("container-fps") ?: number("estimated-vf-fps"),
        )
    }

    private fun tracks(): List<Track> = Json.parseToJsonElement(mpv.get("track-list") ?: "[]").jsonArray.map { it.jsonObject }.mapNotNull { t ->
        fun text(key: String) = t[key]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val type = text("type") ?: return@mapNotNull null
        val id = t["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
        val language = text("lang")?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.forLanguageTag("es")) }
        val channels = t["demux-channel-count"]?.jsonPrimitive?.intOrNull?.let { if (it == 1) "mono" else if (it == 2) "estéreo" else "$it canales" }
        Track(type, id, listOfNotNull(text("title"), language, channels).distinct().joinToString(" · ").ifEmpty { "Pista $id" }, t["selected"]?.jsonPrimitive?.booleanOrNull == true, text("codec"))
    }

    fun resize(w: Int, h: Int) = mpv.resize(w, h)

    /** Parado en B, el motor se da por terminado aunque quede video. El recortador cuenta con ese aviso para enseñar el tramo. */
    val atLoopEnd get() = loop.isActive && state.ended && state.positionMs <= loop.b!! + 100

    fun play() {
        val b = loop.b
        if (state.ended && !atLoopEnd) seekTo(0) else if (loop.isActive && b != null && state.positionMs in b - 100..b + 100) seekTo(loop.a!!) // parado en B, el motor no vuelve solo
        mpv.set("pause", "no")
    }
    fun pause() { mpv.set("pause", "yes") }
    fun toggle() { if (state.playing) pause() else play() }

    fun seekTo(ms: Long, exact: Boolean = true) {
        val target = ms.coerceIn(0, state.durationMs)
        state = state.copy(positionMs = target, ended = false)
        seekedAt = System.nanoTime()
        mpv.command("seek", String.format(Locale.ROOT, "%.3f", target / 1000.0), if (exact) "absolute+exact" else "absolute+keyframes")
    }
    fun seekBy(ms: Long) = seekTo(state.positionMs + ms)

    fun setSpeed(value: Float) { mpv.set("speed", String.format(Locale.ROOT, "%.2f", PlaybackSpeed.snap(value))) }
    private fun apply(level: VolumeLevel) { volumeLevel = level; mpv.set("volume", level.level.toString()) }
    fun changeVolume(value: Int) = apply(volumeLevel.changed(value).settled())
    /** Mientras se arrastra el control: el nivel solo se recuerda al soltar, con [settleVolume]. */
    fun dragVolume(value: Int) = apply(volumeLevel.changed(value))
    fun settleVolume() = apply(volumeLevel.settled())
    fun toggleMute() = apply(volumeLevel.toggled())
    fun setRepeatOne(on: Boolean) { mpv.set("loop-file", if (on) "inf" else "no") }
    fun setAspect(mode: AspectMode) {
        mpv.set("video-unscaled", if (mode == AspectMode.ORIGINAL) "downscale-big" else "no")
        mpv.set("panscan", if (mode == AspectMode.FILL) "1" else "0")
    }
    /** [id] nulo la desactiva. [type] es "audio" o "sub". */
    fun select(type: String, id: Int?) { mpv.set(if (type == "audio") "aid" else "sid", id?.toString() ?: "no") }
    fun addSubtitle(path: String) = mpv.command("sub-add", path, "select")
    fun setSubtitleDelay(ms: Long) { mpv.set("sub-delay", String.format(Locale.ROOT, "%.3f", ms / 1000.0)) }
    /** Sube los subtítulos para que no queden tras los controles, que ocupan esta parte del alto. */
    fun raiseSubtitles(covered: Float) { mpv.set("sub-pos", (100 - (covered.coerceIn(0f, 0.6f) * 100).toInt()).toString()) }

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

    private companion object { const val SEEK_SETTLES_NS = 100_000_000L }
}
