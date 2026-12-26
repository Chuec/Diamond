package dev.galeria.feature.gallery

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import dev.galeria.core.model.library.DayGroup
import dev.galeria.core.model.library.MediaFilter
import dev.galeria.core.model.library.MediaFolder
import dev.galeria.core.model.library.applyFilter
import dev.galeria.core.model.library.byDay
import dev.galeria.core.model.library.foldersOf
import dev.galeria.media.library.FolderRepository
import dev.galeria.media.library.MediaRepository
import dev.galeria.media.library.TreeFolder
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class Totals(val photos: Int, val photoBytes: Long, val videos: Int, val videoBytes: Long, val albums: Int)

data class GalleryState(
    val photos: List<DayGroup>, val videos: List<DayGroup>, val albums: List<MediaFolder>,
    val album: MediaFolder?, val albumDays: List<DayGroup>, val totals: Totals,
    /** Filtro con el que se calculó: va un instante por detrás del que se acaba de elegir. */
    val filter: MediaFilter,
)

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryViewModel(media: MediaRepository, private val trees: FolderRepository) : ViewModel() {
    private val reload = MutableStateFlow(0)
    private val reloadTrees = MutableStateFlow(0)
    private val whileVisible = SharingStarted.WhileSubscribed(5_000)

    private val mutableFilter = MutableStateFlow(MediaFilter())
    val filter: StateFlow<MediaFilter> = mutableFilter.asStateFlow()

    private val mutableMessage = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = mutableMessage.asStateFlow()

    private val mediaEntries: StateFlow<List<MediaEntry>?> =
        reload.flatMapLatest { media.observeAll() }.stateIn(viewModelScope, whileVisible, null)

    // SAF no avisa de cambios: se recorre al volver a la app o al añadir carpetas, no con cada cambio de MediaStore.
    private val treeFolders: StateFlow<List<TreeFolder>?> =
        reloadTrees.flatMapLatest { flow { emit(trees.scan()) } }.stateIn(viewModelScope, whileVisible, null)

    /** null mientras se hace la primera lectura. */
    val state: StateFlow<GalleryState?> = combine(mediaEntries, treeFolders, mutableFilter) { all, added, filter ->
        if (all == null || (added == null && all.isEmpty())) return@combine null
        val trees = added.orEmpty()
        val entries = all + trees.flatMap { it.entries }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        fun days(f: MediaFilter) = entries.applyFilter(f, today, zone).byDay(zone)
        val albums = trees.map { t -> MediaFolder(t.id, t.name, t.entries.size, t.entries.maxByOrNull { it.dateSeconds }, isTree = true, videos = t.entries.count { it.kind == MediaKind.VIDEO }) } + foldersOf(all)
        val everything = entries.applyFilter(MediaFilter(), today, zone)
        val (photos, videos) = everything.partition { it.kind == MediaKind.IMAGE }
        val general = filter.copy(folderId = null)
        GalleryState(
            photos = days(general.copy(kind = MediaKind.IMAGE)), videos = days(general.copy(kind = MediaKind.VIDEO)),
            albums = albums.filter { it.name.contains(filter.query.trim(), ignoreCase = true) },
            album = filter.folderId?.let { id -> albums.firstOrNull { it.id == id } },
            albumDays = if (filter.folderId == null) emptyList() else days(filter),
            totals = Totals(photos.size, photos.sumOf { it.sizeBytes }, videos.size, videos.sumOf { it.sizeBytes }, albums.size), filter = filter,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, whileVisible, null)

    /** Direcciones de los archivos marcados. */
    var selection: Set<String> by mutableStateOf(emptySet())

    /** Lista desde la que se abrió el último archivo; el visor y el reproductor avanzan por ella. */
    var queue: List<MediaEntry> by mutableStateOf(emptyList())
        private set

    fun opened(from: List<DayGroup>) { queue = from.flatMap { it.entries } }

    /** El archivo se borró, se escondió o cambió de nombre ([replacement]) desde el visor. */
    fun changed(uri: String, replacement: MediaEntry? = null) {
        queue = queue.mapNotNull { if (it.uri == uri) replacement else it }
        rescan()
    }

    /** Se movieron a la papelera o a la zona segura. */
    fun removed(uris: List<String>) {
        val gone = uris.toSet()
        queue = queue.filter { it.uri !in gone }
        rescan()
    }

    fun rescan() { refresh(); reloadTrees.update { it + 1 } }

    private var lastAccess: Access? = null

    /** Tras conceder permisos hay que volver a consultar: MediaStore no avisa de ese cambio. */
    fun refresh() = reload.update { it + 1 }

    /** Se recuerda aquí y no en la pantalla porque el permiso puede cambiar con el visor o el reproductor abiertos. */
    internal fun onAccess(access: Access) {
        if (lastAccess != null && lastAccess != access) refresh()
        lastAccess = access
    }

    fun setFilter(filter: MediaFilter) { mutableFilter.value = filter }

    fun addFolder(tree: Uri) {
        if (trees.add(tree)) reloadTrees.update { it + 1 } else mutableMessage.value = "Android no permite conservar el acceso a esa carpeta"
    }

    fun removeFolder(id: String) {
        trees.remove(id)
        mutableFilter.update { if (it.folderId == id) it.copy(folderId = null) else it }
        reloadTrees.update { it + 1 }
    }

    fun noFolderPicker() { mutableMessage.value = "Este dispositivo no tiene selector de carpetas" }

    fun clearMessage() { mutableMessage.value = null }
}
