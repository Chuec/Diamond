package dev.galeria.media.library

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class MediaRepository(context: Context) {
    private val resolver: ContentResolver = context.applicationContext.contentResolver
    private val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private val videos = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    /** Todo el contenido visible, sin ordenar. Se vuelve a emitir cuando MediaStore cambia. */
    fun observeAll(): Flow<List<MediaEntry>> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        resolver.registerContentObserver(images, true, observer)
        resolver.registerContentObserver(videos, true, observer)
        trySend(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate().map { queryAll() }.flowOn(Dispatchers.IO)

    /** Sirve tanto para MediaStore como para archivos de carpetas añadidas a mano. */
    suspend fun displayName(uri: String): String = withContext(Dispatchers.IO) {
        val parsed = Uri.parse(uri)
        if (parsed.scheme == ContentResolver.SCHEME_FILE) return@withContext parsed.lastPathSegment.orEmpty()
        try {
            resolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
        } catch (_: SecurityException) {
            ""
        }
    }

    private fun queryAll() = try {
        query(MediaKind.IMAGE) + query(MediaKind.VIDEO)
    } catch (_: SecurityException) { // Android 9 o anterior sin permiso
        emptyList()
    }

    private fun query(kind: MediaKind): List<MediaEntry> {
        val isVideo = kind == MediaKind.VIDEO
        val base = if (isVideo) videos else images
        val columns = listOfNotNull(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.Images.ImageColumns.BUCKET_ID, MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE, MediaStore.Images.ImageColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE, MediaStore.Video.VideoColumns.DURATION.takeIf { isVideo },
        ).toTypedArray()
        return resolver.query(base, columns, null, null, null)?.use { c ->
            buildList(c.count) {
                while (c.moveToNext()) {
                    val modified = c.getLong(6)
                    add(
                        MediaEntry(
                            kind, ContentUris.withAppendedId(base, c.getLong(0)).toString(), c.getString(1).orEmpty(),
                            folderId = c.getString(2).orEmpty(), folder = c.getString(3) ?: "Almacenamiento",
                            mimeType = c.getString(4).orEmpty(),
                            dateSeconds = (c.getLong(5) / 1000).takeIf { it > 0 } ?: modified, modifiedSeconds = modified,
                            sizeBytes = c.getLong(7), durationMs = if (isVideo) c.getLong(8) else 0,
                        )
                    )
                }
            }
        }.orEmpty()
    }
}
