package dev.galeria.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Image

/**
 * Miniatura del punto que se señala en la barra. Usa un segundo motor, sin sonido, que nace al primer uso y se apaga tras [idleMs] sin él.
 * Es un adorno: si algo falla, no hay imagen y ya está. Los métodos se llaman desde el hilo de la interfaz.
 */
class SeekPreview(private val scope: CoroutineScope, private val idleMs: Long = 10_000) : AutoCloseable {
    private data class Request(val path: String, val ms: Long, val width: Int, val height: Int)

    var frame by mutableStateOf<Image?>(null); private set
    val running get() = synchronized(lock) { engine != null }

    private val lock = Any()
    private var engine: Mpv? = null
    private var closed = false
    private var worker: Job? = null
    /** Solo importa la última petición: mientras se atiende una, las intermedias se descartan. */
    private var requests = Channel<Request>(Channel.CONFLATED)
    /** Cambia al soltar el archivo, para descartar fotogramas que ya venían de camino. */
    private var session = 0
    /** Antes de cargar el archivo, el motor pinta un fotograma negro. */
    @Volatile private var loaded = false

    fun show(path: String, ms: Long, aspect: Float) {
        if (closed) return
        val ratio = if (aspect > 0) aspect else 16f / 9
        val width = minOf(MAX_WIDTH, MAX_HEIGHT * ratio)
        requests.trySend(Request(path, ms, width.roundToInt().coerceAtLeast(2), (width / ratio).roundToInt().coerceAtLeast(2)))
        if (worker?.isActive != true) worker = scope.launch(Dispatchers.Main) { work(requests) }
    }

    private suspend fun work(requests: Channel<Request>) {
        var open: String? = null
        while (true) {
            val next = withTimeoutOrNull(idleMs) { requests.receive() } ?: run {
                open = null; session++; clear()
                withContext(Dispatchers.IO) { stop() }
                requests.tryReceive().getOrNull() // la que haya llegado mientras se apagaba
            } ?: return
            val now = session
            val mpv = withContext(Dispatchers.IO) { start(now) } ?: return
            if (next.path != open) { clear(); open = next.path }
            withContext(Dispatchers.IO) { seek(mpv, next) }
        }
    }

    private fun start(session: Int): Mpv? = synchronized(lock) {
        if (closed) return null
        engine ?: try {
            Mpv { image -> scope.launch(Dispatchers.Main) { if (closed || !loaded || session != this@SeekPreview.session) image.close() else replace(image) } }.also {
                for ((name, value) in listOf("aid" to "no", "sid" to "no", "pause" to "yes", "hwdec" to "no", "hr-seek" to "no")) it.set(name, value)
                engine = it
            }
        } catch (_: IOException) { null }
    }

    private suspend fun seek(mpv: Mpv, to: Request) {
        mpv.resize(to.width, to.height)
        if (mpv.get("path") != to.path) {
            mpv.load(to.path)
            wait { mpv.get("path") == to.path && mpv.get("time-pos") != null || mpv.failure() != null }
            if (mpv.failure() != null) return
        }
        loaded = true
        mpv.command("seek", "%.3f".format(java.util.Locale.ROOT, to.ms / 1000.0), "absolute+keyframes")
        delay(20)
        wait { mpv.get("seeking") != "yes" }
    }

    private suspend fun wait(done: () -> Boolean) { withTimeoutOrNull(3_000) { while (!done()) delay(15) } }

    private fun stop() = synchronized(lock) { engine?.close(); engine = null }

    private fun replace(image: Image?) { val old = frame; frame = image; old?.close() }
    private fun clear() { loaded = false; replace(null) }

    /** Cierra el motor para que Windows deje mover o borrar el archivo. La siguiente petición lo enciende de nuevo. */
    suspend fun unload() {
        session++
        requests = Channel(Channel.CONFLATED)
        worker?.cancelAndJoin()
        clear()
        withContext(Dispatchers.IO) { stop() }
    }

    override fun close() {
        worker?.cancel()
        synchronized(lock) { closed = true }
        stop()
        clear()
    }

    private companion object { const val MAX_WIDTH = 240f; const val MAX_HEIGHT = 160f }
}
