package dev.galeria.feature.player

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.player.RepeatMode
import dev.galeria.core.model.player.ResumeStore
import dev.galeria.core.model.player.ResumeTracker
import dev.galeria.core.model.player.VideoId
import dev.galeria.core.model.player.followedIndex
import dev.galeria.core.model.player.indexAfterEnd
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.core.model.settings.SubtitleStyle
import dev.galeria.core.settings.SettingsRepository
import dev.galeria.media.library.MediaRepository
import dev.galeria.media.player.PlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lista por la que avanza el reproductor y posición en ella. */
data class Playlist(val videos: List<String> = emptyList(), val index: Int = -1) {
    val current get() = videos.getOrNull(index)
    val hasPrevious get() = index > 0
    val hasNext get() = index in 0 until videos.lastIndex
}

/** Conserva el reproductor y el bloqueo aunque la pantalla se recree. */
class PlayerViewModel(context: Context, private val media: MediaRepository, private val settingsRepository: SettingsRepository, resume: ResumeStore) : ViewModel() {
    val engine = PlayerEngine(context, viewModelScope)
    val settings: StateFlow<AppSettings> = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val mutableTitle = MutableStateFlow("")
    val title: StateFlow<String> = mutableTitle.asStateFlow()

    private val mutableLocked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = mutableLocked.asStateFlow()

    private val mutableMessage = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = mutableMessage.asStateFlow()

    private val mutablePlaylist = MutableStateFlow(Playlist())
    val playlist: StateFlow<Playlist> = mutablePlaylist.asStateFlow()

    private val mutableRepeat = MutableStateFlow(RepeatMode.OFF)
    val repeat: StateFlow<RepeatMode> = mutableRepeat.asStateFlow()

    /** Dónde se ha retomado el video, mientras se ofrece empezar de nuevo. */
    private val mutableResumedAt = MutableStateFlow<Long?>(null)
    val resumedAt: StateFlow<Long?> = mutableResumedAt.asStateFlow()

    /** Un solo hilo, para que se escriba en orden; no se corta al salir del reproductor. */
    private val disk = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val tracker = ResumeTracker(resume) { write -> disk.launch { write() } }

    init {
        engine.onEnded = ::ended
        viewModelScope.launch { while (true) { delay(5_000); if (engine.state.value.isPlaying) savePosition() } }
        // Al pausar y, ya en pausa, al buscar. La espera evita escribir en cada paso de un arrastre.
        viewModelScope.launch {
            engine.state.map { if (it.isPlaying) null else it.positionMs }.distinctUntilChanged().collectLatest { at -> if (at != null) { delay(500); savePosition() } }
        }
    }

    fun savePosition() = engine.state.value.let { tracker.save(it.positionMs, it.durationMs, it.ready) }

    fun dismissResume() { mutableResumedAt.value = null }
    fun restart() { dismissResume(); engine.seekTo(0); savePosition() }

    fun setAutoplay(value: Boolean) { viewModelScope.launch { settingsRepository.update { it.copy(player = it.player.copy(autoplayNext = value)) } } }

    fun cycleRepeat() {
        val next = RepeatMode.entries[(mutableRepeat.value.ordinal + 1) % RepeatMode.entries.size]
        mutableRepeat.value = next
        engine.setRepeatOne(next == RepeatMode.ONE)
    }

    private fun ended() {
        val list = playlist.value
        val state = engine.state.value
        if (state.problem != null) return
        // Con la marca B en el final del video, el tramo se repite en vez de pasar al siguiente.
        state.loop.a?.takeIf { state.loop.isActive }?.let { engine.seekTo(it); engine.play(); return }
        val next = indexAfterEnd(list.index, list.videos.size, mutableRepeat.value, settings.value.player.autoplayNext) ?: return
        if (next == list.index) engine.play() else play(list.copy(index = next))
    }

    /** Falso si se abrió un video suelto o Android cerró la app en segundo plano: no hay lista que seguir. */
    private var listed = false
    private var renamedTo: String? = null
    private var known: Map<String, MediaEntry> = emptyMap()
    private fun id(uri: String) = known[uri].let { VideoId(uri, it?.sizeBytes ?: 0, it?.modifiedSeconds ?: 0) }
    private var titleJob: Job? = null

    /**
     * Se llama al entrar y cada vez que cambia la lista. Si la pantalla se recrea, sigue el video al que se había llegado.
     * Devuelve false si ya no queda nada que ver.
     */
    fun follow(uri: String, entries: List<MediaEntry>): Boolean {
        val videos = entries.map { it.uri }
        known = entries.associateBy { it.uri }
        val old = mutablePlaylist.value
        if (old.index < 0) {
            listed = uri in videos
            val list = if (listed) videos else listOf(uri)
            play(Playlist(list, list.indexOf(uri)))
            return true
        }
        if (!listed || videos == old.videos) {
            old.current?.let { tracker.follow(id(it)) }
            return true
        }
        val new = Playlist(videos, followedIndex(old.videos, old.index, videos) ?: run { tracker.gone(); return false })
        when (new.current) {
            old.current -> { mutablePlaylist.value = new; tracker.follow(id(new.current!!)) }
            renamedTo -> { mutablePlaylist.value = new; tracker.follow(id(new.current!!)); engine.moved(new.current!!) }
            else -> { tracker.gone(); play(new) } // se borró o se escondió
        }
        return true
    }

    /** Avisa antes de que cambie la lista: un cambio de nombre no debe empezar el video desde el principio. */
    fun renamed(uri: String) { renamedTo = uri }

    fun next() = playlist.value.let { if (it.hasNext) play(it.copy(index = it.index + 1)) }
    fun previous() = playlist.value.let { if (it.hasPrevious) play(it.copy(index = it.index - 1)) }

    private fun play(target: Playlist) {
        val uri = target.current ?: return
        savePosition() // la del que se deja
        mutablePlaylist.value = target
        val start = tracker.open(id(uri))
        mutableResumedAt.value = start.takeIf { it > 0 }
        engine.open(uri, start)
        titleJob?.cancel()
        titleJob = viewModelScope.launch { mutableTitle.value = media.displayName(uri) }
    }

    fun setLocked(value: Boolean) { mutableLocked.value = value }

    fun addSubtitle(uri: Uri) { viewModelScope.launch { mutableMessage.value = engine.addSubtitle(uri) } }

    fun setSubtitleStyle(style: SubtitleStyle) {
        viewModelScope.launch { settingsRepository.update { it.copy(player = it.player.copy(subtitles = style)) } }
    }

    fun clearMessage() { mutableMessage.value = null }

    override fun onCleared() { savePosition(); engine.release() }
}
