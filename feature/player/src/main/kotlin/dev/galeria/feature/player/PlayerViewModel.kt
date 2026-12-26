package dev.galeria.feature.player

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.galeria.core.model.player.RepeatMode
import dev.galeria.core.model.player.followedIndex
import dev.galeria.core.model.player.indexAfterEnd
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.core.model.settings.SubtitleStyle
import dev.galeria.core.settings.SettingsRepository
import dev.galeria.media.library.MediaRepository
import dev.galeria.media.player.PlayerEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lista por la que avanza el reproductor y posición en ella. */
data class Playlist(val videos: List<String> = emptyList(), val index: Int = -1) {
    val current get() = videos.getOrNull(index)
    val hasPrevious get() = index > 0
    val hasNext get() = index in 0 until videos.lastIndex
}

/** Conserva el reproductor y el bloqueo aunque la pantalla se recree. */
class PlayerViewModel(context: Context, private val media: MediaRepository, private val settingsRepository: SettingsRepository) : ViewModel() {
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

    init { engine.onEnded = ::ended }

    fun cycleRepeat() {
        val next = RepeatMode.entries[(mutableRepeat.value.ordinal + 1) % RepeatMode.entries.size]
        mutableRepeat.value = next
        engine.setRepeatOne(next == RepeatMode.ONE)
    }

    private fun ended() {
        val list = playlist.value
        val next = indexAfterEnd(list.index, list.videos.size, mutableRepeat.value) ?: return
        if (next == list.index) engine.play() else play(list.copy(index = next))
    }

    /** Falso si se abrió un video suelto o Android cerró la app en segundo plano: no hay lista que seguir. */
    private var listed = false
    private var renamedTo: String? = null
    private var titleJob: Job? = null

    /**
     * Se llama al entrar y cada vez que cambia la lista. Si la pantalla se recrea, sigue el video al que se había llegado.
     * Devuelve false si ya no queda nada que ver.
     */
    fun follow(uri: String, videos: List<String>): Boolean {
        val old = mutablePlaylist.value
        if (old.index < 0) {
            listed = uri in videos
            val list = if (listed) videos else listOf(uri)
            play(Playlist(list, list.indexOf(uri)))
            return true
        }
        if (!listed || videos == old.videos) return true
        val new = Playlist(videos, followedIndex(old.videos, old.index, videos) ?: return false)
        when (new.current) {
            old.current -> mutablePlaylist.value = new
            renamedTo -> { mutablePlaylist.value = new; engine.moved(new.current!!) }
            else -> play(new)
        }
        return true
    }

    /** Avisa antes de que cambie la lista: un cambio de nombre no debe empezar el video desde el principio. */
    fun renamed(uri: String) { renamedTo = uri }

    fun next() = playlist.value.let { if (it.hasNext) play(it.copy(index = it.index + 1)) }
    fun previous() = playlist.value.let { if (it.hasPrevious) play(it.copy(index = it.index - 1)) }

    private fun play(target: Playlist) {
        val uri = target.current ?: return
        mutablePlaylist.value = target
        engine.open(uri)
        titleJob?.cancel()
        titleJob = viewModelScope.launch { mutableTitle.value = media.displayName(uri) }
    }

    fun setLocked(value: Boolean) { mutableLocked.value = value }

    fun addSubtitle(uri: Uri) { viewModelScope.launch { mutableMessage.value = engine.addSubtitle(uri) } }

    fun setSubtitleStyle(style: SubtitleStyle) {
        viewModelScope.launch { settingsRepository.update { it.copy(player = it.player.copy(subtitles = style)) } }
    }

    fun clearMessage() { mutableMessage.value = null }

    override fun onCleared() = engine.release()
}
