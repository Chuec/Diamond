package dev.galeria.desktop

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.io.File
import java.io.IOException
import java.util.concurrent.Semaphore
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.thread
import kotlin.concurrent.write
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.impl.use

private interface MpvLib : Library {
    fun interface Update : Callback { fun invoke(data: Pointer?) }

    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_set_option_string(ctx: Pointer, name: String, value: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, value: String): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_free(data: Pointer)
    fun mpv_wait_event(ctx: Pointer, timeout: Double): Pointer
    fun mpv_render_context_create(out: PointerByReference, ctx: Pointer, params: Pointer): Int
    fun mpv_render_context_set_update_callback(render: Pointer, callback: Update?, data: Pointer?)
    fun mpv_render_context_update(render: Pointer): Long
    fun mpv_render_context_render(render: Pointer, params: Pointer): Int
    fun mpv_render_context_free(render: Pointer)
}

/**
 * Reproductor libmpv. Pinta cada fotograma en memoria y lo entrega como imagen, de modo que los controles
 * y menús de Compose siempre quedan por encima.
 */
class Mpv(private val onFrame: (Image) -> Unit) : AutoCloseable {
    private val lib: MpvLib = Native.load(File(nativeDir, "libmpv-2.dll").path, MpvLib::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8"))
    private val ctx: Pointer = lib.mpv_create() ?: throw IOException("No se pudo iniciar el reproductor")
    private val render: Pointer
    private val wake = Semaphore(0)
    private val update = MpvLib.Update { wake.release() } // se guarda para que el recolector no lo libere
    @Volatile private var running = true
    @Volatile private var width = 0
    @Volatile private var height = 0
    @Volatile private var dirty = false
    private val painter: Thread
    /** Las órdenes comparten el paso; [close] espera a las que estén en curso y deja sin efecto las siguientes. */
    private val life = ReentrantReadWriteLock()
    private var destroyed = false

    init {
        for ((k, v) in mapOf(
            "config" to "no", "terminal" to "no", "load-scripts" to "no", "ytdl" to "no", "input-default-bindings" to "no", "osc" to "no", "osd-level" to "0",
            "vo" to "libmpv", "hwdec" to "auto-copy", "keep-open" to "yes", "idle" to "yes", "sub-auto" to "exact", "audio-client-name" to "Diamond",
            // Solo archivos locales: una lista o un subtítulo no debe poder abrir direcciones de Internet.
            "access-references" to "no",
        )) lib.mpv_set_option_string(ctx, k, v)
        if (lib.mpv_initialize(ctx) < 0) { lib.mpv_terminate_destroy(ctx); throw IOException("No se pudo iniciar el reproductor") }
        val out = PointerByReference()
        val api = text("sw")
        val code = lib.mpv_render_context_create(out, ctx, params(API_TYPE to api))
        if (code < 0) { lib.mpv_terminate_destroy(ctx); throw IOException("No se pudo preparar la imagen del video ($code)") }
        render = out.value
        lib.mpv_render_context_set_update_callback(render, update, null)
        painter = thread(name = "mpv-imagen", isDaemon = true) { paint() }
    }

    // Tras cerrar, [set] y [command] devuelven falso y [get] nulo: libmpv ya no existe.
    fun set(name: String, value: String) = life.read { !destroyed && lib.mpv_set_property_string(ctx, name, value) >= 0 }
    fun get(name: String): String? = life.read {
        if (destroyed) null else lib.mpv_get_property_string(ctx, name)?.let { p -> try { p.getString(0, "UTF-8") } finally { lib.mpv_free(p) } }
    }
    fun command(vararg args: String) = life.read { !destroyed && lib.mpv_command(ctx, arrayOf(*args, null)) >= 0 }

    private val events = Any()
    private var failure: Int? = null

    fun load(path: String): Boolean = synchronized(events) {
        failure() // se vacían los avisos del archivo anterior
        failure = null
        command("loadfile", path)
    }

    /** Código de error si el último archivo no se pudo reproducir. El motor solo admite que un hilo a la vez lea sus avisos. */
    fun failure(): Int? = synchronized(events) {
        life.read {
            while (!destroyed) {
                val event = lib.mpv_wait_event(ctx, 0.0) // mpv_event {int event_id; int error; uint64 userdata; void* data}
                when (event.getInt(0)) {
                    0 -> break
                    START_FILE -> failure = null
                    END_FILE -> event.getPointer(16)?.let { if (it.getInt(0) == END_BY_ERROR) failure = it.getInt(4) }
                }
            }
        }
        failure
    }

    /** Medida en píxeles de la zona donde se verá el video. */
    fun resize(w: Int, h: Int) {
        if (w == width && h == height) return
        width = w; height = h; dirty = true
        wake.release()
    }

    private fun paint() {
        val format = text("rgb0")
        val size = Memory(8)
        val stride = Memory(8)
        while (running) {
            wake.acquire(); wake.drainPermits()
            if (!running) break
            val fresh = lib.mpv_render_context_update(render) and UPDATE_FRAME != 0L
            val w = width; val h = height
            if (w <= 0 || h <= 0 || !(fresh || dirty)) continue
            dirty = false
            val row = (w * 4 + 63) / 64 * 64
            size.setInt(0, w); size.setInt(4, h); stride.setLong(0, row.toLong())
            // 888X y no 8888: el cuarto byte es basura y se vería como transparencia.
            val info = ImageInfo(w, h, ColorType.RGB_888X, ColorAlphaType.OPAQUE)
            // Memoria propia para cada fotograma: si se reutilizara, el siguiente pisaría al que se está pintando.
            Bitmap().use { bitmap ->
                if (!bitmap.allocPixels(info, row)) return@use
                val pixels = bitmap.peekPixels()?.use { Pointer(it.addr) } ?: return@use
                if (lib.mpv_render_context_render(render, params(SW_SIZE to size, SW_FORMAT to format, SW_STRIDE to stride, SW_POINTER to pixels)) < 0) return@use
                onFrame(Image.makeFromBitmap(bitmap.setImmutable())) // inmutable: la imagen se queda con la memoria sin copiarla
            }
        }
    }

    override fun close() {
        if (!running) return
        lib.mpv_render_context_set_update_callback(render, null, null)
        running = false
        wake.release()
        painter.join()
        life.write {
            destroyed = true
            lib.mpv_render_context_free(render)
            lib.mpv_terminate_destroy(ctx)
        }
    }

    private fun text(s: String) = Memory(s.length + 1L).apply { setString(0, s) }

    /** Lista de mpv_render_param {int tipo; void* dato}, terminada en cero. */
    private fun params(vararg items: Pair<Int, Pointer>) = Memory((items.size + 1) * 16L).apply {
        clear()
        items.forEachIndexed { i, (type, data) -> setInt(i * 16L, type); setPointer(i * 16L + 8, data) }
    }

    companion object {
        const val ERROR_LOADING = -13; const val ERROR_NOTHING_TO_PLAY = -16; const val ERROR_UNKNOWN_FORMAT = -17
        private const val START_FILE = 6; private const val END_FILE = 7; private const val END_BY_ERROR = 4
        private const val API_TYPE = 1; private const val SW_SIZE = 17; private const val SW_FORMAT = 18; private const val SW_STRIDE = 19; private const val SW_POINTER = 20
        private const val UPDATE_FRAME = 1L
    }
}
