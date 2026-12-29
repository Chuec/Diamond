package dev.galeria.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sun.jna.Native
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.files.HeldFile
import dev.galeria.core.model.files.HeldFiles
import dev.galeria.core.model.files.HeldInfo
import dev.galeria.core.model.files.renamed
import dev.galeria.core.model.image.FitMode
import dev.galeria.core.model.image.PixelSize
import dev.galeria.core.model.image.ResizePlanner
import dev.galeria.core.model.image.ScaleTarget
import dev.galeria.core.model.player.ResumeStore
import dev.galeria.core.model.settings.AppSettings
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Gallery : Screen
    data object Trash : Screen
    data object Settings : Screen
    /** Foto o video abierto. Su sitio en la lista está en [AppModel.queue]. */
    data class Viewing(val uri: String) : Screen
    data class Trim(val item: MediaEntry) : Screen
}

private interface User32 : StdCallLibrary {
    fun SystemParametersInfo(action: Int, param: Int, value: String, flags: Int): Boolean
}

/** Lista de archivos tal como la entienden el portapapeles y el arrastre de Windows. */
fun fileTransfer(items: List<MediaEntry>) = object : Transferable {
    override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
    override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor
    override fun getTransferData(flavor: DataFlavor): Any = if (isDataFlavorSupported(flavor)) items.map { it.file } else throw UnsupportedFlavorException(flavor)
}

/** Estado de la aplicación y operaciones sobre archivos. Se usa desde el hilo de la interfaz. */
class AppModel(val files: AppFiles, private val scope: CoroutineScope) {
    var settings by mutableStateOf(files.loadSettings()); private set
    var config by mutableStateOf(files.loadConfig()); private set
    /** null mientras se hace la primera lectura. */
    var entries by mutableStateOf<List<MediaEntry>?>(null); private set
    var queue by mutableStateOf(emptyList<MediaEntry>()); private set
    var trash by mutableStateOf(emptyList<HeldFile>()); private set
    var busy by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null)
    val thumbnails = Thumbnails(files.thumbnails)
    val gallery = GalleryMemory()
    val resume = ResumeStore(files.positions)
    private val held = HeldFiles(files.trash)
    private val stack = mutableStateListOf<Screen>(Screen.Gallery)
    val screen get() = stack.last()

    /** El reproductor abierto, para que suelte el archivo antes de moverlo: Windows no deja mover archivos en uso. */
    var releaseFile: (suspend () -> Unit)? = null
    /** Cambia si una operación falla después de soltar el archivo, para volver a abrirlo. */
    var reopen by mutableStateOf(0); private set

    fun update(change: (AppSettings) -> AppSettings) { settings = change(settings); save { files.saveSettings(settings) } }
    fun configure(change: (DesktopConfig) -> DesktopConfig) { config = change(config); save { files.saveConfig(config) } }
    /** Mientras se arrastra el control; se guarda al soltar. */
    fun previewThumbSize(value: Int) { config = config.copy(thumbSize = value) }
    private fun save(write: () -> Unit) = try { write() } catch (e: IOException) { message = "No se pudieron guardar los ajustes: ${e.message}" }

    fun go(to: Screen) { if (screen != to) stack += to }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    /** Cambia de apartado desde la barra lateral: no se acumulan pasos atrás. */
    fun switchTo(to: Screen) { stack.clear(); stack += Screen.Gallery; if (to != Screen.Gallery) stack += to }

    fun open(item: MediaEntry, from: List<MediaEntry>) { queue = from; go(Screen.Viewing(item.uri)) }
    /** Cambia de foto o video sin añadir pasos al botón «volver». */
    fun show(item: MediaEntry) { if (screen is Screen.Viewing) { stack[stack.lastIndex] = Screen.Viewing(item.uri); gallery.only(item.uri) } }

    /** Abre un archivo recibido de Windows («Abrir con»), junto a los demás de su carpeta. */
    fun openFile(path: String) {
        val item = Library.entry(File(path)) ?: run { message = "No se puede abrir ${File(path).name}"; return }
        val siblings = item.file.parentFile.listFiles().orEmpty().mapNotNull(Library::entry).sortedBy { it.name.lowercase() }
        open(siblings.firstOrNull { it.uri.equals(item.uri, true) } ?: item, siblings.ifEmpty { listOf(item) })
    }

    /** Soltados sobre la ventana: las carpetas se añaden a la galería y los archivos se abren. Nada se copia ni se mueve. */
    fun dropped(paths: List<File>) {
        val (folders, others) = paths.partition { it.isDirectory }
        if (folders.isNotEmpty()) addFolders(folders.map { it.path })
        val media = others.mapNotNull(Library::entry)
        if (media.size == 1) openFile(media[0].uri) else if (media.isNotEmpty()) open(media[0], media)
        if (folders.isEmpty() && media.isEmpty()) message = "Aquí se pueden soltar carpetas, fotos y videos"
    }

    fun addFolders(paths: List<String>) {
        val new = paths.filter { p -> config.folders.none { it.equals(p, true) } }
        message = if (new.isEmpty()) "Esa carpeta ya está en la galería" else if (new.size == 1) "Carpeta añadida: ${File(new[0]).name.ifEmpty { new[0] }}" else "${new.size} carpetas añadidas"
        if (new.isNotEmpty()) { configure { it.copy(folders = it.folders + new) }; rescan() }
    }

    private var scanning: Job? = null
    fun rescan() {
        scanning?.cancel()
        scanning = scope.launch { entries = withContext(Dispatchers.IO) { Library.scan(config.folders + files.exports.path) } }
    }

    fun loadTrash() { scope.launch { trash = withContext(Dispatchers.IO) { held.list() } } }

    fun moveToTrash(item: MediaEntry) = moveToTrash(listOf(item))

    fun moveToTrash(items: List<MediaEntry>) {
        if (items.isEmpty()) return
        run("Moviendo a la papelera…") {
            releaseFile?.invoke()
            for (item in items) {
                withContext(Dispatchers.IO) {
                    val info = HeldInfo(item.uri, "", item.dateSeconds, item.durationMs, System.currentTimeMillis() / 1000)
                    files.trash.mkdirs()
                    val sameDisk = item.file.toPath().root == files.trash.toPath().root
                    retry { if (sameDisk) held.moveIn(item.file, info) else held.copyIn(item.file, info) }
                }
                replace(item, null)
            }
            message = if (items.size == 1) "Ya está en la papelera" else "${items.size} archivos ya están en la papelera"
        }
    }

    fun rename(item: MediaEntry, base: String) = run("Renombrando…") {
        val name = renamed(item.name, base) ?: throw IOException("Ese nombre no es válido")
        if (name == item.name) return@run
        releaseFile?.invoke()
        val target = File(item.file.parentFile, name)
        withContext(Dispatchers.IO) {
            if (target.exists() && !name.equals(item.name, ignoreCase = true)) throw IOException("Ya hay un archivo con ese nombre")
            retry { if (!item.file.renameTo(target)) throw IOException("Windows no permitió cambiar el nombre. ¿Está abierto en otro programa?") }
        }
        withContext(Dispatchers.IO) { resume.moved(item.uri, target.path) }
        replace(item, Library.entry(target))
    }

    /** Actualiza las listas tras borrar o renombrar, y decide qué se ve a continuación. */
    private fun replace(item: MediaEntry, by: MediaEntry?) {
        val index = queue.indexOfFirst { it.uri == item.uri }
        queue = queue.mapNotNull { if (it.uri == item.uri) by else it }
        entries = entries?.mapNotNull { if (it.uri == item.uri) by else it }
        gallery.replaced(item.uri, by?.uri)
        val now = screen
        if (now is Screen.Viewing && now.uri == item.uri) (by ?: queue.getOrNull(index.coerceAtMost(queue.lastIndex)))?.let(::show) ?: back()
        rescan()
    }

    fun restore(items: List<HeldFile>) = run("Restaurando…", ::afterTrash) {
        withContext(Dispatchers.IO) { items.forEach { held.giveBack(it, File(files.pictures, "Recuperadas")) } }
        message = if (items.size == 1) "1 archivo restaurado" else "${items.size} archivos restaurados"
    }
    fun deleteForever(items: List<HeldFile>) = run("Eliminando…", ::afterTrash) { withContext(Dispatchers.IO) { items.forEach(held::deleteForever) } }
    private fun afterTrash() { loadTrash(); rescan() }

    fun setWallpaper(item: MediaEntry, fill: Boolean) = run("Preparando el fondo…") {
        val screen = Toolkit.getDefaultToolkit().screenSize.let { s ->
            val scale = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX
            PixelSize((s.width * scale).toInt(), (s.height * scale).toInt())
        }
        val size = Images.decode(item.file).let { b -> PixelSize(b.width, b.height).also { b.close() } }
        val plan = ResizePlanner.plan(size, ScaleTarget.Custom(screen.width, screen.height), if (fill) FitMode.CROP else FitMode.FIT) ?: throw IOException("Medida no válida")
        // Nombre nuevo cada vez: Windows ignora el cambio si la ruta es la misma.
        val target = File(files.home, "fondo_${System.currentTimeMillis()}.jpg")
        Images.render(item.file, plan, target)
        val ok = withContext(Dispatchers.IO) {
            Native.load("user32", User32::class.java, W32APIOptions.DEFAULT_OPTIONS).SystemParametersInfo(SET_WALLPAPER, 0, target.path, SAVE_AND_NOTIFY)
        }
        if (!ok) { target.delete(); throw IOException("Windows no permitió cambiar el fondo") }
        files.home.listFiles().orEmpty().filter { it.name.startsWith("fondo_") && it != target }.forEach { it.delete() }
        message = "Fondo de pantalla cambiado"
    }

    /** Deja los archivos listos para pegarlos en un chat, un correo o una carpeta. */
    fun copy(items: List<MediaEntry>) {
        if (items.isEmpty()) return
        Toolkit.getDefaultToolkit().systemClipboard.setContents(fileTransfer(items), null)
        message = if (items.size == 1) "Copiado. Pégalo con Ctrl+V donde quieras compartirlo" else "${items.size} archivos copiados. Pégalos con Ctrl+V donde quieras"
    }

    fun copy(item: MediaEntry) = copy(listOf(item))

    fun reveal(item: MediaEntry) {
        try { ProcessBuilder("explorer.exe", "/select,\"${item.uri}\"").start() } catch (_: IOException) { message = "No se pudo abrir la carpeta" }
    }

    /** Una operación cada vez. */
    private fun run(label: String, after: () -> Unit = {}, block: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        scope.launch {
            try { block() } catch (e: IOException) { message = e.message ?: "No se pudo completar"; reopen++ } finally { busy = null; after() }
        }
    }

    /** El antivirus o el propio reproductor pueden retener el archivo un instante. */
    private suspend fun retry(action: () -> Unit) {
        repeat(8) { try { action(); return } catch (_: IOException) { delay(150) } }
        action()
    }

    private companion object { const val SET_WALLPAPER = 0x14; const val SAVE_AND_NOTIFY = 3 }
}
