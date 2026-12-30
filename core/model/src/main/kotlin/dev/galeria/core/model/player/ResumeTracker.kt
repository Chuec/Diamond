package dev.galeria.core.model.player

/**
 * Lleva la marca del video que está abierto. [write] recibe lo que toca el disco: debe ejecutarlo en orden y puede hacerlo en otro hilo.
 * Los archivos de la zona segura, los únicos con dirección «file:», no dejan rastro.
 */
class ResumeTracker(private val store: ResumeStore, private val write: (() -> Unit) -> Unit) {
    private var current: VideoId? = null

    /** Dónde empezar, en milisegundos. */
    fun open(video: VideoId): Long {
        current = video.takeUnless { it.isSecret }
        return current?.let(store::startFor) ?: 0
    }

    /** [ready] falso mientras el motor no haya dado una posición real de este video. */
    fun save(positionMs: Long, durationMs: Long, ready: Boolean) {
        val video = current ?: return
        if (ready && durationMs > 0) write { store.record(video, positionMs, durationMs) }
    }

    /** El mismo video, con otro nombre o con datos que antes no se conocían. */
    fun follow(video: VideoId) {
        val old = current ?: return
        if (video.isSecret) return gone()
        current = video
        if (old.key != video.key) write { store.moved(old.key, video.key) }
    }

    /** Se borró o se escondió: se olvida, y lo que estuviera por guardarse también. */
    fun gone() {
        val old = current ?: return
        current = null
        write { store.forget(old.key) }
    }

    private val VideoId.isSecret get() = key.startsWith("file:")
}
