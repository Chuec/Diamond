package dev.galeria.feature.player

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.galeria.core.designsystem.CropShape
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.video.CropRect
import dev.galeria.core.model.video.TrimRange
import dev.galeria.media.player.PlayerEngine
import dev.galeria.media.video.TrimRequest
import dev.galeria.media.video.VideoTrimmer
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrimState(
    val durationMs: Long = 0, val range: TrimRange = TrimRange(0, 0), val shape: CropShape = CropShape.WHOLE, val crop: CropRect = CropRect(),
    val frames: List<Bitmap> = emptyList(), val progress: Float? = null, val message: String? = null, val saved: Boolean = false,
) {
    val canSave get() = durationMs > 0 && (!range.isWhole(durationMs) || !crop.isWhole)
}

class TrimViewModel(context: Context, private val trimmer: VideoTrimmer, val item: MediaEntry) : ViewModel() {
    val engine = PlayerEngine(context, viewModelScope)
    private val mutable = MutableStateFlow(TrimState())
    val state: StateFlow<TrimState> = mutable.asStateFlow()
    private var job: Job? = null

    init {
        engine.onEnded = { engine.seekTo(mutable.value.range.startMs); engine.play() } // si el tramo llega al final del video
        engine.open(item.uri)
        engine.pause()
        viewModelScope.launch {
            val duration = engine.state.first { it.durationMs > 0 }.durationMs
            mutable.update { it.copy(durationMs = duration, range = TrimRange(0, duration)) }
            trimmer.frames(Uri.parse(item.uri), duration, FRAMES).collect { f -> mutable.update { it.copy(frames = it.frames + f) } }
        }
    }

    fun togglePlay() {
        if (engine.state.value.isPlaying) { engine.pause(); return }
        val range = mutable.value.range
        if (engine.player.currentPosition !in range.startMs until range.endMs - 100) engine.seekTo(range.startMs)
        engine.play()
    }

    fun seek(ms: Long, exact: Boolean) { engine.pause(); engine.seekTo(ms, exact) }

    /** Mueve el inicio o el final y enseña ese fotograma. */
    fun setEdge(start: Boolean, ms: Long, exact: Boolean) {
        val s = mutable.value
        if (s.durationMs <= 0) return
        val range = if (start) s.range.withStart(ms) else s.range.withEnd(ms, s.durationMs)
        mutable.update { it.copy(range = range) }
        engine.setLoop(range.startMs, range.endMs)
        seek(if (start) range.startMs else range.endMs, exact)
    }

    fun setShape(shape: CropShape) = mutable.update { it.copy(shape = shape, crop = shape.startingCrop(it.crop, engine.state.value.videoAspect)) }

    fun setCrop(crop: CropRect) = mutable.update { it.copy(crop = crop) }

    fun save() {
        val s = mutable.value
        if (job?.isActive == true || !s.canSave) return
        val video = engine.state.value
        val crop = s.crop.takeUnless { it.isWhole }?.onEvenPixels(video.videoWidth, video.videoHeight)
        val request = TrimRequest(item, s.range.takeUnless { it.isWhole(s.durationMs) }, crop, s.durationMs)
        mutable.update { it.copy(progress = 0f) }
        engine.sleep() // deja libres los códecs del móvil: suele haber muy pocos
        job = viewModelScope.launch {
            try {
                trimmer.export(request) { p -> mutable.update { it.copy(progress = p) } }
                mutable.update { it.copy(message = "Copia guardada en el álbum Diamond. El video original no ha cambiado.", saved = true) }
            } catch (e: IOException) {
                mutable.update { it.copy(message = e.message ?: "No se pudo recortar el video") }
            } finally {
                mutable.update { it.copy(progress = null) }
                engine.wake()
            }
        }
    }

    fun cancel() { job?.cancel() }
    fun clearMessage() = mutable.update { it.copy(message = null, saved = false) }

    override fun onCleared() = engine.release()

    private companion object { const val FRAMES = 8 }
}
