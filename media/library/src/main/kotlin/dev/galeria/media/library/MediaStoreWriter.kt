package dev.galeria.media.library

import android.annotation.TargetApi
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** Crea siempre un archivo nuevo en Pictures/Diamond. Si [write] falla, no deja restos. */
class MediaStoreWriter(private val context: Context) {
    suspend fun save(baseName: String, extension: String, mimeType: String, write: suspend (OutputStream) -> Unit): Uri =
        if (Build.VERSION.SDK_INT >= 29) saveScoped("$baseName.$extension", mimeType, write) else saveLegacy(baseName, extension, mimeType, write)

    @TargetApi(29)
    private suspend fun saveScoped(name: String, mimeType: String, write: suspend (OutputStream) -> Unit): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(
            if (mimeType.startsWith("video/")) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            values,
        )
            ?: throw IOException("MediaStore no aceptó el archivo")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("No se pudo abrir el destino")).use { write(it) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun saveLegacy(base: String, extension: String, mimeType: String, write: suspend (OutputStream) -> Unit): Uri {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), FOLDER)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("No se pudo crear ${dir.path}")
        val file = generateSequence(0) { it + 1 }
            .map { File(dir, if (it == 0) "$base.$extension" else "$base ($it).$extension") }
            .first { it.createNewFile() }
        try {
            file.outputStream().use { write(it) }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        MediaScannerConnection.scanFile(context, arrayOf(file.path), arrayOf(mimeType), null)
        return Uri.fromFile(file)
    }

    private companion object { const val FOLDER = "Diamond" }
}
