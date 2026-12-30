package dev.galeria.core.model.player

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Volumen en Android: el nivel, en pasos, es el multimedia del sistema; el silencio es solo del reproductor.
 * [last] es el nivel al que se vuelve si el del sistema está a cero.
 */
data class MediaVolume(val system: Int, val top: Int, val last: Int = 0, val muted: Boolean = false) {
    val isSilent get() = muted || system <= 0
    /** De 0 a 1, lo que se oye. */
    val shown get() = if (isSilent || top <= 0) 0f else system.toFloat() / top

    /** El sistema informa de su nivel. */
    fun observed(value: Int): MediaVolume =
        if (value == system) this else copy(system = value, last = if (value > 0) value else last, muted = muted && value < system)
    /** Mientras se arrastra. No toca [last]. */
    fun dragged(fraction: Float): MediaVolume = (fraction.coerceIn(0f, 1f) * top).roundToInt().let { copy(system = it, muted = muted && it == 0) }
    fun settled(): MediaVolume = if (system > 0) copy(last = system) else this
    fun toggled(): MediaVolume =
        if (!isSilent) copy(muted = true) else copy(system = if (system > 0) system else if (last > 0) last else max(1, top / 3), muted = false)
}
