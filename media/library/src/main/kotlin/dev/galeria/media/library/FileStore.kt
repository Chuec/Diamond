package dev.galeria.media.library

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.files.HeldFile
import dev.galeria.core.model.files.HeldFiles
import dev.galeria.core.model.files.HeldInfo
import dev.galeria.core.model.files.renamed
import dev.galeria.core.model.files.volumeRoot
import dev.galeria.core.model.library.mediaKindOf
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Renombrar, papelera y zona segura. Las operaciones van de una en una. */
class FileStore(context: Context) {
    private val context = context.applicationContext
    private val resolver = this.context.contentResolver
    private val vault = HeldFiles(File(this.context.filesDir, "zona_segura"))
    private val mutex = Mutex()
    private val fallback get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Recuperadas")

    /** Mover fotos creadas por otras apps exige este permiso especial desde Android 11. */
    fun canManage(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    suspend fun pathOf(entry: MediaEntry): String? = withContext(Dispatchers.IO) { locate(Uri.parse(entry.uri))?.path }

    suspend fun rename(entry: MediaEntry, newBase: String): MediaEntry = exclusive {
        val file = fileOf(entry)
        val name = renamed(file.name, newBase) ?: throw IOException("Ese nombre no es válido")
        if (name == file.name) return@exclusive entry
        val target = File(file.parentFile, name)
        if (target.exists() && !name.equals(file.name, ignoreCase = true)) throw IOException("Ya hay un archivo con ese nombre")
        if (!file.renameTo(target)) throw IOException("Android no permitió cambiar el nombre")
        scan(file)
        val scanned = scan(target)
        val old = Uri.parse(entry.uri)
        val uri = when {
            entry.fromTree -> DocumentsContract.buildDocumentUriUsingTree(old, DocumentsContract.getDocumentId(old).removeSuffix(file.name) + name)
            locate(old) == target -> old
            else -> scanned ?: Uri.fromFile(target)
        }
        entry.copy(name = name, uri = uri.toString())
    }

    suspend fun trash(entry: MediaEntry) = exclusive {
        val file = fileOf(entry)
        val root = volumeRoot(file.path) ?: throw IOException("Este archivo no se puede mover a la papelera")
        trashIn(root).moveIn(file, info(entry, file))
        scan(file)
        Unit
    }

    suspend fun trashed(): List<HeldFile> = exclusive { trashes().flatMap { it.list() }.sortedByDescending { it.info.heldAtSeconds } }

    suspend fun restore(items: List<HeldFile>) = exclusive {
        items.forEach { item -> scan(ownerOf(item).giveBack(item, fallback)) }
    }

    suspend fun deleteForever(items: List<HeldFile>) = exclusive { items.forEach { ownerOf(it).deleteForever(it) } }

    suspend fun hide(entry: MediaEntry) = exclusive {
        val file = fileOf(entry)
        if (context.filesDir.usableSpace < file.length() + SPACE_MARGIN) throw IOException("No hay espacio suficiente para mover el archivo")
        vault.copyIn(file, info(entry, file))
        scan(file)
        Unit
    }

    suspend fun hidden(): List<HeldFile> = exclusive { vault.removeUnfinished(); vault.list() }

    suspend fun reveal(item: HeldFile): File = exclusive { vault.giveBack(item, fallback).also { scan(it) } }

    private suspend fun <T> exclusive(block: suspend () -> T): T = withContext(Dispatchers.IO) { mutex.withLock { block() } }

    private fun info(entry: MediaEntry, file: File) =
        HeldInfo(file.path, entry.mimeType, entry.dateSeconds, entry.durationMs, System.currentTimeMillis() / 1000)

    private fun trashIn(root: String): HeldFiles = HeldFiles(File(root, TRASH))

    private fun trashes(): List<HeldFiles> =
        context.getExternalFilesDirs(null).filterNotNull().mapNotNull { volumeRoot(it.path) }.distinct().map(::trashIn)

    private fun ownerOf(item: HeldFile) = HeldFiles(item.file.parentFile!!.parentFile!!)

    private fun fileOf(entry: MediaEntry): File =
        locate(Uri.parse(entry.uri))?.takeIf { it.isFile } ?: throw IOException("No se encontró el archivo, o su carpeta no permite cambios")

    /** Ruta real de un archivo de MediaStore o de una carpeta añadida a mano. */
    private fun locate(uri: Uri): File? = when {
        uri.scheme == ContentResolver.SCHEME_FILE -> uri.path?.let(::File)
        uri.authority == "com.android.externalstorage.documents" -> {
            val (volume, path) = DocumentsContract.getDocumentId(uri).split(':', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            when (volume) {
                "primary" -> File(Environment.getExternalStorageDirectory(), path)
                "home" -> File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), path)
                else -> File("/storage/$volume", path)
            }
        }
        uri.authority == MediaStore.AUTHORITY -> {
            @Suppress("DEPRECATION")
            resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }?.let(::File)
        }
        else -> null
    }

    /** Avisa a MediaStore de que esa ruta cambió, para que la galería se actualice. */
    private suspend fun scan(file: File): Uri? = suspendCancellableCoroutine { c ->
        MediaScannerConnection.scanFile(context, arrayOf(file.path), null) { _, uri -> if (c.isActive) c.resume(uri) }
    }

    private companion object {
        const val TRASH = ".GaleriaUniversal/papelera"
        const val SPACE_MARGIN = 50L * 1024 * 1024
    }
}

fun HeldFile.toEntry(): MediaEntry? {
    val kind = mediaKindOf(info.mimeType, file.name) ?: return null
    return MediaEntry(
        kind, Uri.fromFile(file).toString(), file.name, "", "", info.mimeType,
        info.dateSeconds, file.lastModified() / 1000, file.length(), info.durationMs,
    )
}
