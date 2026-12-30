package dev.galeria.app

import android.app.Application
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.request.crossfade
import coil3.video.VideoFrameDecoder
import dev.galeria.core.model.player.ResumeStore
import dev.galeria.core.settings.SettingsRepository
import dev.galeria.feature.files.PinStore
import dev.galeria.media.image.ImageExporter
import dev.galeria.media.image.Wallpaper
import dev.galeria.media.library.FileStore
import dev.galeria.media.library.FolderRepository
import dev.galeria.media.library.MediaRepository
import dev.galeria.media.library.ThumbnailFetcher
import dev.galeria.media.video.VideoTrimmer
import java.io.File

/** Dependencias compartidas. Con este tamaño de proyecto, un contenedor manual basta. */
class GaleriaApp : Application(), SingletonImageLoader.Factory {
    val settings by lazy { SettingsRepository(this) }
    val media by lazy { MediaRepository(this) }
    val folders by lazy { FolderRepository(this) }
    val exporter by lazy { ImageExporter(this) }
    val trimmer by lazy { VideoTrimmer(this) }
    val files by lazy { FileStore(this) }
    val wallpaper by lazy { Wallpaper(this, exporter) }
    val pin by lazy { PinStore(this) }
    val resume by lazy { ResumeStore(File(filesDir, "posiciones.json")) }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(ThumbnailFetcher.Key)
            add(ThumbnailFetcher.Factory)
            add(if (Build.VERSION.SDK_INT >= 28) AnimatedImageDecoder.Factory() else GifDecoder.Factory())
            add(VideoFrameDecoder.Factory())
        }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
        .crossfade(true)
        .build()
}
