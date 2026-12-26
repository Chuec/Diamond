package dev.galeria.media.library

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.library.mediaKindOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class TreeFolder(val id: String, val name: String, val entries: List<MediaEntry>)

/** Carpetas elegidas a mano con el selector del sistema (SAF). Android recuerda cuáles están autorizadas. */
class FolderRepository(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    /** Devuelve false si el sistema no permite conservar el acceso a esa carpeta. */
    fun add(tree: Uri): Boolean = try {
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        true
    } catch (_: SecurityException) {
        false
    }

    /** Solo retira el acceso; no toca los archivos. */
    fun remove(id: String) = try {
        resolver.releasePersistableUriPermission(Uri.parse(id), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (_: SecurityException) {
        // Ya se había retirado desde los ajustes del sistema.
    }

    /** Recorre las carpetas autorizadas con sus subcarpetas. Las que ya no existen salen vacías, para poder quitarlas. */
    suspend fun scan(): List<TreeFolder> = withContext(Dispatchers.IO) {
        resolver.persistedUriPermissions
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .sortedBy { it.persistedTime }
            .map { scan(it.uri) }
    }

    private suspend fun scan(tree: Uri): TreeFolder {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val name = read(DocumentsContract.buildDocumentUriUsingTree(tree, rootId), arrayOf(Document.COLUMN_DISPLAY_NAME)) { it.getString(0) }
            .firstOrNull() ?: rootId.substringAfterLast('/').substringAfterLast(':').ifEmpty { "Carpeta" }
        val entries = mutableListOf<MediaEntry>()
        val pending = ArrayDeque(listOf(rootId))
        val visited = hashSetOf(rootId)
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, pending.removeFirst())
            read(children, childColumns) { c ->
                val id = c.getString(0)
                val fileName = c.getString(1).orEmpty()
                val mime = c.getString(2).orEmpty()
                if (fileName.startsWith(".")) return@read // ocultos y papelera
                if (mime == Document.MIME_TYPE_DIR) {
                    if (visited.add(id)) pending += id
                    return@read
                }
                val kind = mediaKindOf(mime, fileName) ?: return@read
                val seconds = c.getLong(3) / 1000
                entries += MediaEntry(
                    kind, DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), fileName, tree.toString(), name, mime,
                    dateSeconds = seconds, modifiedSeconds = seconds, sizeBytes = c.getLong(4), durationMs = 0, fromTree = true,
                )
            }
        }
        return TreeFolder(tree.toString(), name, entries)
    }

    private fun <T> read(uri: Uri, columns: Array<String>, row: (Cursor) -> T): List<T> = try {
        resolver.query(uri, columns, null, null, null)?.use { c -> buildList { while (c.moveToNext()) add(row(c)) } }.orEmpty()
    } catch (_: SecurityException) {
        emptyList()
    } catch (_: IllegalArgumentException) { // la carpeta se borró o la tarjeta SD no está
        emptyList()
    }

    private companion object {
        val childColumns = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE,
        )
    }
}
