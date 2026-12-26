package dev.galeria.media.image

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import dev.galeria.core.model.image.FitMode
import dev.galeria.core.model.image.PixelSize
import dev.galeria.core.model.image.ResizePlanner
import dev.galeria.core.model.image.ScaleTarget
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class WallpaperPlace(internal val flags: Int) {
    HOME(WallpaperManager.FLAG_SYSTEM), LOCK(WallpaperManager.FLAG_LOCK), BOTH(WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
}

/** Lleva la imagen exactamente al tamaño de la pantalla (ampliándola si es pequeña) y la pone de fondo. */
class Wallpaper(context: Context, private val exporter: ImageExporter) {
    private val context = context.applicationContext

    fun screen(): PixelSize {
        val windows = context.getSystemService(WindowManager::class.java)
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) windows.maximumWindowMetrics.bounds.let { it.width() to it.height() } else {
            @Suppress("DEPRECATION")
            DisplayMetrics().also { windows.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels to it.heightPixels }
        }
        return PixelSize(minOf(w, h), maxOf(w, h)) // el fondo se ve casi siempre en vertical
    }

    /** [fill] recorta lo que sobra; si no, se ve la imagen entera con bordes negros. */
    suspend fun set(uri: Uri, fill: Boolean, place: WallpaperPlace) = withContext(Dispatchers.IO) {
        val manager = WallpaperManager.getInstance(context)
        if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) throw IOException("Este dispositivo no permite cambiar el fondo")
        val screen = screen()
        val image = exporter.render(uri, ScaleTarget.Custom(screen.width, screen.height), if (fill) FitMode.CROP else FitMode.FIT)
        val canvas = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(canvas).apply {
                drawColor(Color.BLACK)
                drawBitmap(image, (screen.width - image.width) / 2f, (screen.height - image.height) / 2f, null)
            }
            if (manager.setBitmap(canvas, null, true, place.flags) == 0) throw IOException("Android no aceptó el fondo")
        } finally {
            image.recycle()
            canvas.recycle()
        }
    }
}
