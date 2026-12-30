@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.galeria.media.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import dev.galeria.core.model.player.AbLoop
import dev.galeria.core.model.player.PlaybackSpeed
import dev.galeria.core.model.player.SubtitleText
import dev.galeria.core.model.player.VideoFacts
import dev.galeria.core.model.player.codecName
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegMediaSourceFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import io.github.anilbeesetti.nextlib.media3ext.renderer.subtitleDelayMilliseconds
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TrackKind { AUDIO, SUBTITLE }

data class TrackOption(val kind: TrackKind, val group: Int, val index: Int, val label: String, val selected: Boolean)

data class PlaybackState(
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** Lo que se ha pedido: sigue en marcha aunque ahora mismo esté cargando. */
    val playing: Boolean = false,
    /** El motor ya ha dado una posición real de este video. */
    val ready: Boolean = false,
    val speed: Float = 1f,
    val loop: AbLoop = AbLoop(),
    val subtitleDelayMs: Long = 0,
    val tracks: List<TrackOption> = emptyList(),
    val cues: List<Cue> = emptyList(),
    val videoAspect: Float = 0f,
    /** Medidas tal como se ven, ya girado el video. */
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val facts: VideoFacts? = null,
    /** El silencio es solo del reproductor: no cambia el volumen del sistema. */
    val muted: Boolean = false,
    val error: String? = null,
    /** El motivo del fallo, explicado para la tarjeta de error del reproductor. [error] es el texto del recortador. */
    val problem: String? = null,
)

/** Envuelve ExoPlayer y expone un único estado observable. Debe usarse desde el hilo principal. */
class PlayerEngine(context: Context, private val scope: CoroutineScope) {
    private val context = context.applicationContext
    private val mutable = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = mutable.asStateFlow()

    private var item: MediaItem? = null
    private var usingFfmpegContainer = false
    private var pendingSubtitleId: String? = null
    private var refreshStep = -1L
    private var lastRecoveryMs = -5_001L

    /** Se llama al llegar al final, salvo que se esté repitiendo el mismo video. */
    var onEnded: (() -> Unit)? = null

    val player: ExoPlayer = ExoPlayer.Builder(
        this.context,
        // Primero el hardware del móvil; FFmpeg solo si no hay códec para el formato.
        NextRenderersFactory(this.context)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON),
    )
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            mutable.update {
                it.copy(
                    isPlaying = player.isPlaying,
                    isBuffering = player.playbackState == Player.STATE_BUFFERING,
                    playing = isGoing(player),
                    ready = it.ready || player.playbackState == Player.STATE_READY,
                    durationMs = player.duration.takeIf { d -> d != C.TIME_UNSET } ?: 0,
                    positionMs = player.currentPosition,
                    speed = player.playbackParameters.speed,
                )
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) onEnded?.invoke() }

        override fun onCues(cueGroup: CueGroup) = mutable.update { it.copy(cues = cueGroup.cues) }

        override fun onVideoSizeChanged(size: VideoSize) = mutable.update {
            it.copy(
                videoAspect = if (size.height == 0) 0f else size.width * size.pixelWidthHeightRatio / size.height,
                videoWidth = size.width, videoHeight = size.height,
            )
        }

        override fun onTracksChanged(tracks: Tracks) {
            selectPendingSubtitle(tracks)
            val playable = tracks.isEmpty || tracks.groups.any { (it.type == C.TRACK_TYPE_VIDEO || it.type == C.TRACK_TYPE_AUDIO) && it.isSupported(true) }
            mutable.update { it.copy(tracks = options(tracks), facts = facts(tracks), problem = it.problem ?: if (playable) null else UNDECODABLE) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val container = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
            val now = SystemClock.elapsedRealtime()
            if (container && !usingFfmpegContainer) {
                usingFfmpegContainer = true
                load(player.currentPosition)
            } else if (error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT && now - lastRecoveryMs > 5_000) {
                // Un móvil lento puede tardar demasiado en soltar la superficie cuando otra ventana tapa el video.
                // El archivo está bien: basta con volver a preparar, que conserva la posición.
                lastRecoveryMs = now
                Log.w("PlayerEngine", "Se reanuda tras un tiempo de espera agotado", error)
                player.prepare()
            } else {
                mutable.update { it.copy(error = if (container) "Este formato de video no es compatible todavía" else "No se pudo reproducir el video (código ${error.errorCode})", problem = explain(error)) }
            }
        }
    }

    init {
        player.addListener(listener)
        scope.launch {
            while (true) {
                val position = player.currentPosition
                val loop = mutable.value.loop
                val target = loop.seekTarget(position).takeIf { player.isPlaying }
                if (target != null) player.seekTo(target)
                mutable.update { it.copy(positionMs = target ?: position) }
                delay(if (loop.isActive) 30 else 200)
            }
        }
    }

    fun open(uri: String, startMs: Long = 0) {
        if (item?.localConfiguration?.uri.toString() == uri) return
        item = MediaItem.fromUri(uri)
        usingFfmpegContainer = false
        // Se conserva la proporción hasta conocer la nueva: si no, el último fotograma se estira un instante.
        mutable.value = PlaybackState(videoAspect = mutable.value.videoAspect, muted = mutable.value.muted)
        player.subtitleDelayMilliseconds = 0 // el desfase era del video anterior
        load(startMs)
        player.play()
    }

    /** El mismo video cambió de dirección (se renombró): sigue donde iba, con sus subtítulos y ajustes. */
    fun moved(uri: String) {
        item = item?.buildUpon()?.setUri(uri)?.build() ?: return
        load(player.currentPosition)
    }

    private fun load(positionMs: Long) {
        val current = item ?: return
        mutable.update { it.copy(error = null, problem = null) }
        if (usingFfmpegContainer) {
            player.setMediaSource(FfmpegMediaSourceFactory(DefaultDataSource.Factory(context)).createMediaSource(current), positionMs)
        } else {
            player.setMediaItem(current, positionMs)
        }
        player.prepare()
    }

    /** Vuelve a intentarlo desde donde iba; el archivo puede haber cambiado, así que se empieza por el lector normal. */
    fun retry() {
        usingFfmpegContainer = false
        load(player.currentPosition)
        player.play()
    }

    fun setMuted(value: Boolean) {
        player.volume = if (value) 0f else 1f
        mutable.update { it.copy(muted = value) }
    }

    fun togglePlay() { if (isGoing(player)) player.pause() else play() }

    /** También mientras carga: así se puede pausar un video que aún no ha arrancado. */
    private fun isGoing(player: Player) = player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
        (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)

    fun play() {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        player.play()
    }

    fun pause() = player.pause()

    /** Suelta los códecs, que en muchos móviles son muy pocos, sin perder el video ni la posición. */
    fun sleep() { player.pause(); player.stop() }
    fun wake() { if (item != null && player.playbackState == Player.STATE_IDLE && mutable.value.error == null) player.prepare() }

    fun seekTo(positionMs: Long, exact: Boolean = true) {
        val target = positionMs.coerceIn(0, mutable.value.durationMs.coerceAtLeast(0))
        // Al arrastrar se salta al keyframe más cercano, mucho más rápido; al soltar, al punto exacto.
        player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        player.seekTo(target)
        mutable.update { it.copy(positionMs = target) }
    }

    fun seekBy(deltaMs: Long) = seekTo(player.currentPosition + deltaMs)

    /** Con tono 1.0, ExoPlayer cambia la velocidad sin alterar la altura de la voz. */
    fun setSpeed(speed: Float) { player.playbackParameters = PlaybackParameters(PlaybackSpeed.snap(speed), 1f) }

    fun setRepeatOne(value: Boolean) { player.repeatMode = if (value) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }

    fun setLoop(a: Long, b: Long) = mutable.update { it.copy(loop = AbLoop().withA(a).withB(b)) }

    /** Un solo botón: marca A, marca B y borra. */
    fun cycleLoop() = mutable.update {
        val now = player.currentPosition
        val next = when {
            it.loop.a == null -> it.loop.withA(now)
            it.loop.b == null -> it.loop.withB(now).let { l -> if (l.isActive) l else it.loop }
            else -> AbLoop()
        }
        it.copy(loop = next)
    }

    fun setSubtitleDelay(ms: Long) {
        player.subtitleDelayMilliseconds = ms
        mutable.update { it.copy(subtitleDelayMs = ms) }
        // Una búsqueda obliga a releer los subtítulos. ExoPlayer ignora las que van a la misma posición,
        // por eso se desplaza 1 ms; se alterna el sentido para no avanzar al ajustar muchas veces.
        refreshStep = -refreshStep
        seekTo(player.currentPosition + refreshStep)
    }

    fun select(option: TrackOption) {
        val group = player.currentTracks.groups.getOrNull(option.group) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(group.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.index))
            .build()
    }

    fun disableSubtitles() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    /** Carga un .srt, .ass, .ssa o .vtt externo y lo selecciona. Devuelve un mensaje si falla. */
    suspend fun addSubtitle(uri: Uri): String? {
        val current = item ?: return null
        val name = displayName(uri)
        val mime = when (name.substringAfterLast('.', "").lowercase()) {
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            "vtt" -> MimeTypes.TEXT_VTT
            else -> return "Formato no compatible. Usa .srt, .ass o .vtt"
        }
        val copy = try {
            withContext(Dispatchers.IO) {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException()
                val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
                File.createTempFile("sub", null, dir).apply { writeText(SubtitleText.decode(bytes)) }
            }
        } catch (_: IOException) {
            return "No se pudo leer el archivo de subtítulos"
        }
        val previous = current.localConfiguration?.subtitleConfigurations.orEmpty()
        val id = "externo-${previous.size}"
        val added = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(copy)).setId(id).setMimeType(mime).setLabel(name).build()
        item = current.buildUpon().setSubtitleConfigurations(previous + added).build()
        pendingSubtitleId = id
        load(player.currentPosition)
        return null
    }

    fun release() {
        player.removeListener(listener)
        player.release()
        File(context.cacheDir, "subtitles").deleteRecursively()
    }

    private fun selectPendingSubtitle(tracks: Tracks) {
        val id = pendingSubtitleId ?: return
        val group = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.getTrackFormat(0).id.orEmpty().endsWith(id) } ?: return
        pendingSubtitleId = null
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            .build()
    }

    private fun options(tracks: Tracks): List<TrackOption> = tracks.groups.flatMapIndexed { g, group ->
        val kind = when (group.type) {
            C.TRACK_TYPE_AUDIO -> TrackKind.AUDIO
            C.TRACK_TYPE_TEXT -> TrackKind.SUBTITLE
            else -> return@flatMapIndexed emptyList()
        }
        (0 until group.length).filter { group.isTrackSupported(it) }.map { i ->
            val f = group.getTrackFormat(i)
            val language = f.language?.takeIf { it != C.LANGUAGE_UNDETERMINED }?.let { Locale.forLanguageTag(it).displayLanguage }
            val channels = when {
                kind != TrackKind.AUDIO || f.channelCount <= 0 -> null
                f.channelCount == 1 -> "mono"
                f.channelCount == 2 -> "estéreo"
                else -> "${f.channelCount} canales"
            }
            val label = listOfNotNull(f.label, language, channels).distinct().joinToString(" · ").ifEmpty { "Pista ${g + 1}" }
            TrackOption(kind, g, i, label, group.isTrackSelected(i))
        }
    }

    private fun facts(tracks: Tracks): VideoFacts {
        fun format(type: Int) = tracks.groups.filter { it.type == type }.firstNotNullOfOrNull { g -> (0 until g.length).firstOrNull(g::isTrackSelected)?.let(g::getTrackFormat) }
        val video = format(C.TRACK_TYPE_VIDEO); val audio = format(C.TRACK_TYPE_AUDIO)
        val turned = video != null && video.rotationDegrees % 180 != 0
        return VideoFacts(
            width = (if (turned) video?.height else video?.width)?.takeIf { it > 0 }, height = (if (turned) video?.width else video?.height)?.takeIf { it > 0 },
            container = video?.containerMimeType ?: audio?.containerMimeType, // tipo MIME: el nombre depende también de la extensión
            videoCodec = codecName(video?.sampleMimeType), audioCodec = codecName(audio?.sampleMimeType),
            fps = video?.frameRate?.takeIf { it > 0 },
        )
    }

    private fun explain(e: PlaybackException): String = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "El archivo ya no está en su sitio. Puede que se haya movido o borrado."
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> DENIED
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
            "No se reconoce el formato. El archivo puede estar dañado o no ser un video."
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED, PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> UNDECODABLE
        else -> if (generateSequence<Throwable>(e) { it.cause }.any { it is SecurityException }) DENIED else "No se pudo reproducir el video (código ${e.errorCode})."
    }

    private companion object {
        const val DENIED = "Diamond no tiene permiso para abrir este archivo."
        const val UNDECODABLE = "Este dispositivo no puede decodificar el video."
    }

    private suspend fun displayName(uri: Uri): String = withContext(Dispatchers.IO) {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } ?: uri.lastPathSegment.orEmpty()
}
