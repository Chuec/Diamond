package dev.galeria.media.library

import android.net.Uri
import android.os.Build
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.toCoilUri
import dev.galeria.core.model.MediaEntry
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Petición de miniatura. [version] cambia si el archivo se modifica, para no mostrar una vieja. */
data class Thumbnail(val uri: String, val version: Long, val large: Boolean = false)

/** [large] para celdas de media pantalla o más; el tamaño normal es el que Android ya guarda hecho. */
fun MediaEntry.thumbnail(large: Boolean = false) = Thumbnail(uri, modifiedSeconds, large)

/**
 * Coil solo guarda en disco lo que descarga de la red. Para archivos locales usamos las miniaturas
 * que MediaStore ya mantiene en disco (Android 10+); si no hay, se decodifica el original.
 */
class ThumbnailFetcher(private val data: Thumbnail, private val options: Options, private val loader: ImageLoader) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val uri = Uri.parse(data.uri)
        if (Build.VERSION.SDK_INT >= 29 && uri.scheme == "content") {
            try {
                val bitmap = runInterruptible(Dispatchers.IO) { options.context.contentResolver.loadThumbnail(uri, if (data.large) Size(768, 768) else Size(384, 384), null) }
                return ImageFetchResult(bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
            } catch (_: IOException) {
                // Sin miniatura del sistema: se usa el original.
            } catch (_: UnsupportedOperationException) {
                // Algunos proveedores de carpetas no crean miniaturas.
            } catch (_: IllegalArgumentException) {
                // Archivo que el proveedor ya no encuentra: que decida el lector normal.
            }
        }
        return loader.components.newFetcher(uri.toCoilUri(), options, loader)?.first?.fetch()
    }

    object Factory : Fetcher.Factory<Thumbnail> {
        override fun create(data: Thumbnail, options: Options, imageLoader: ImageLoader) = ThumbnailFetcher(data, options, imageLoader)
    }

    object Key : Keyer<Thumbnail> { override fun key(data: Thumbnail, options: Options) = "${data.uri}#${data.version}#${data.large}" }
}
