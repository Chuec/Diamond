package dev.galeria.core.model.player

/** Volumen de 0 a 100; 0 es silencio. [last] es el nivel al que se vuelve al quitarlo. */
data class VolumeLevel(val level: Int = 100, val last: Int = 100) {
    /** Mientras se arrastra el control. No toca [last]: al llegar a cero hay que recordar dónde se empezó. */
    fun changed(value: Int) = copy(level = value.coerceIn(0, 100))

    /** Al soltar el control o tras un cambio suelto. */
    fun settled() = if (level > 0) copy(last = level) else this

    fun toggled() = if (level > 0) VolumeLevel(0, level) else copy(level = if (last > 0) last else 100)
}
