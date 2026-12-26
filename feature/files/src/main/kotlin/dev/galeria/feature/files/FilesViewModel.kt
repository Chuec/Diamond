package dev.galeria.feature.files

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import dev.galeria.core.model.files.HeldFile
import dev.galeria.media.image.ImageExporter
import dev.galeria.media.image.Wallpaper
import dev.galeria.media.image.WallpaperPlace
import dev.galeria.media.library.FileStore
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VaultState(
    val hasPin: Boolean, val unlocked: Boolean = false, val items: List<HeldFile> = emptyList(),
    /** Se está eligiendo un PIN nuevo. */
    val choosingPin: Boolean = false, val error: String? = null,
)

class FilesViewModel(
    private val store: FileStore, private val pin: PinStore, private val exporter: ImageExporter, private val wallpaper: Wallpaper,
) : ViewModel() {
    private val mutableTrash = MutableStateFlow<List<HeldFile>?>(null)
    val trash: StateFlow<List<HeldFile>?> = mutableTrash.asStateFlow()
    private val mutableVault = MutableStateFlow(VaultState(pin.exists))
    val vault: StateFlow<VaultState> = mutableVault.asStateFlow()
    private val mutableMessage = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = mutableMessage.asStateFlow()
    private val mutableBusy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = mutableBusy.asStateFlow()

    val phoneRecovery get() = pin.phoneRecovery
    fun canManage() = store.canManage()
    fun clearMessage() { mutableMessage.value = null }

    fun trash(items: List<MediaEntry>, onMoved: (List<MediaEntry>) -> Unit) = move(items, "papelera", store::trash, onMoved)
    fun hide(items: List<MediaEntry>, onMoved: (List<MediaEntry>) -> Unit) = move(items, "zona segura", store::hide, onMoved)

    /** Si uno falla se detiene, pero [onMoved] recibe los que sí se movieron. */
    private fun move(items: List<MediaEntry>, place: String, action: suspend (MediaEntry) -> Unit, onMoved: (List<MediaEntry>) -> Unit) {
        val moved = mutableListOf<MediaEntry>()
        run("Moviendo a la $place…", { if (moved.isNotEmpty()) onMoved(moved) }) {
            items.forEach { action(it); moved += it }
            say(if (items.size == 1) "Ya está en la $place" else "${items.size} archivos ya están en la $place")
        }
    }

    fun askForPin() = say("Primero elige un PIN; después vuelve a mover el archivo")
    fun rename(item: MediaEntry, name: String, onDone: (MediaEntry) -> Unit) = run("Renombrando…") { onDone(store.rename(item, name)) }
    fun setWallpaper(item: MediaEntry, fill: Boolean, place: WallpaperPlace) =
        run("Preparando el fondo…") { wallpaper.set(Uri.parse(item.uri), fill, place); say("Fondo de pantalla cambiado") }

    fun loadTrash() { viewModelScope.launch { mutableTrash.value = store.trashed() } }
    fun restore(items: List<HeldFile>, onDone: () -> Unit) = run("Restaurando…", { mutableTrash.value = store.trashed(); onDone() }) {
        store.restore(items); say(if (items.size == 1) "1 archivo restaurado" else "${items.size} archivos restaurados")
    }
    fun deleteForever(items: List<HeldFile>) = run("Eliminando…", { mutableTrash.value = store.trashed() }) { store.deleteForever(items) }

    fun takeOut(item: MediaEntry, onDone: () -> Unit) = run("Sacando de la zona segura…") {
        val held = mutableVault.value.items.firstOrNull { Uri.fromFile(it.file).toString() == item.uri } ?: return@run
        val target = store.reveal(held)
        mutableVault.update { v -> v.copy(items = v.items - held) }
        say("De vuelta en ${target.parentFile?.name}")
        onDone()
    }

    fun unlock(entered: String) = run("Comprobando…") {
        val wait = pin.secondsToWait()
        if (wait > 0) { fail("Demasiados intentos. Espera $wait s."); return@run }
        if (withContext(Dispatchers.Default) { pin.check(entered) }) open()
        else fail(pin.secondsToWait().let { if (it > 0) "Demasiados intentos. Espera $it s." else "PIN incorrecto" })
    }

    fun savePin(value: String, phoneRecovery: Boolean) = run("Guardando…") {
        withContext(Dispatchers.Default) { pin.set(value, phoneRecovery) }
        open()
    }

    /** Solo tras confirmar el bloqueo del teléfono, o con la zona ya abierta. */
    fun chooseNewPin() = mutableVault.update { it.copy(choosingPin = true, error = null) }
    fun cancelNewPin() = mutableVault.update { it.copy(choosingPin = false) }

    fun lock() { mutableVault.value = VaultState(pin.exists) }

    private suspend fun open() { mutableVault.value = VaultState(hasPin = true, unlocked = true, items = store.hidden()) }
    private fun fail(text: String) = mutableVault.update { it.copy(error = text) }
    private fun say(text: String) { mutableMessage.value = text }

    suspend fun details(item: MediaEntry): List<Pair<String, String>> = buildList {
        val uri = Uri.parse(item.uri)
        if (item.kind == MediaKind.IMAGE) try {
            val size = exporter.inspect(uri).size
            add("Medidas" to String.format(Locale.getDefault(), "%d × %d (%.1f MP)", size.width, size.height, size.pixelCount / 1e6))
        } catch (_: IOException) {
            // Formato que el dispositivo no sabe medir: se muestran los demás datos.
        }
        if (item.durationMs > 0) add("Duración" to (item.durationMs / 1000).let { String.format(Locale.ROOT, "%d:%02d", it / 60, it % 60) })
        add("Tamaño" to String.format(Locale.getDefault(), if (item.sizeBytes < 1_048_576) "%.0f KB" else "%.1f MB", item.sizeBytes / if (item.sizeBytes < 1_048_576) 1024.0 else 1_048_576.0))
        if (item.mimeType.isNotEmpty()) add("Tipo" to item.mimeType)
        val held = mutableVault.value.items.firstOrNull { Uri.fromFile(it.file).toString() == item.uri }
        val path = held?.info?.originalPath ?: store.pathOf(item)
        if (!path.isNullOrEmpty()) add((if (held != null) "Carpeta de origen" else "Carpeta") to path.substringBeforeLast('/'))
        if (item.kind == MediaKind.IMAGE) addAll(exporter.cameraDetails(uri))
    }

    /** Una operación cada vez; [after] se ejecuta también si falla, para reflejar lo que sí se hizo. */
    private fun run(label: String, after: suspend () -> Unit = {}, block: suspend () -> Unit) {
        if (!mutableBusy.compareAndSet(null, label)) return
        viewModelScope.launch {
            try {
                try { block() } finally { after() }
            } catch (e: IOException) {
                say(e.message ?: "No se pudo completar")
            } catch (e: SecurityException) {
                say("Android no dio permiso para hacerlo")
            } finally {
                mutableBusy.value = null
            }
        }
    }
}
