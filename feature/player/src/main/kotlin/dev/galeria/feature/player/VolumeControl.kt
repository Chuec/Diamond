package dev.galeria.feature.player

import android.content.Context
import android.media.AudioManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.galeria.core.model.player.MediaVolume
import dev.galeria.media.player.PlayerEngine

/** Une las reglas de [MediaVolume] con el volumen multimedia del sistema y el silencio del reproductor. */
@Stable
internal class VolumeControl(context: Context, private val engine: PlayerEngine) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var dragging = false
    var now by mutableStateOf(read().let { MediaVolume(it, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), it, engine.state.value.muted) })
        private set

    /** Las teclas del móvil y otras apps también cambian el volumen. */
    fun refresh() { if (!dragging) set(now.observed(read())) }
    fun drag(fraction: Float) { dragging = true; set(now.dragged(fraction)) }
    fun settle() { dragging = false; now = now.settled() }
    fun toggle() = set(now.toggled())

    private fun read() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    private fun set(next: MediaVolume) {
        if (next.system != now.system && next.system != read()) audio.setStreamVolume(AudioManager.STREAM_MUSIC, next.system, 0)
        if (next.muted != now.muted) engine.setMuted(next.muted)
        now = next
    }
}
