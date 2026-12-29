package dev.galeria.core.model.player

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Identifica un video sin leer su contenido. [key] es su dirección o ruta. El tamaño y la fecha delatan que se ha
 * reemplazado por otro; 0 significa que no se conocen, y entonces no se comparan.
 */
data class VideoId(val key: String, val sizeBytes: Long = 0, val modifiedSeconds: Long = 0)

/** Posiciones para retomar los videos. Se puede usar desde varios hilos; [record] escribe en disco. */
class ResumeStore(private val file: File, private val limit: Int = 500) {
    @Serializable
    private data class Mark(val key: String, val size: Long = 0, val modified: Long = 0, val position: Long)

    /** Del más antiguo al más reciente. */
    private val marks: LinkedHashMap<String, Mark> by lazy {
        val saved = try { if (file.isFile) json.decodeFromString<List<Mark>>(file.readText()) else emptyList() }
        catch (_: IOException) { emptyList() } catch (_: IllegalArgumentException) { emptyList() } // dañado: se empieza de nuevo
        saved.associateByTo(LinkedHashMap()) { it.key }
    }

    /** Dónde retomar, en milisegundos; 0 para empezar desde el principio. */
    @Synchronized fun startFor(video: VideoId): Long =
        marks[video.key]?.takeIf { same(it.size, video.sizeBytes) && same(it.modified, video.modifiedSeconds) }?.position ?: 0

    /** Con [durationMs] 0 el video aún no ha cargado y no se toca nada. Si ya no merece la pena retomarlo, borra la marca. */
    @Synchronized fun record(video: VideoId, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0) return
        if (!worthResuming(positionMs, durationMs)) return forget(video.key)
        val mark = Mark(video.key, video.sizeBytes, video.modifiedSeconds, positionMs)
        if (marks.values.lastOrNull() == mark) return // sin cambios y ya es el más reciente
        marks.remove(video.key) // vuelve a entrar como el más reciente
        marks[video.key] = mark
        while (marks.size > limit) marks.remove(marks.keys.first())
        save()
    }

    @Synchronized fun forget(key: String) { if (marks.remove(key) != null) save() }

    /** El archivo cambió de nombre. */
    @Synchronized fun moved(old: String, new: String) {
        if (old == new) return
        marks[new] = marks.remove(old)?.copy(key = new) ?: return
        save()
    }

    /** Se escribe aparte y se sustituye de una vez: un corte de luz no deja el archivo a medias. */
    private fun save() {
        val part = File(file.path + ".part")
        try {
            file.absoluteFile.parentFile.mkdirs()
            FileOutputStream(part).use { it.write(json.encodeToString(marks.values.toList()).encodeToByteArray()); it.fd.sync() }
            Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: IOException) { part.delete() } // disco lleno o archivo retenido: no debe cortar el video; se reintenta al siguiente guardado
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        fun same(a: Long, b: Long) = a <= 0 || b <= 0 || a == b

        fun worthResuming(position: Long, duration: Long): Boolean {
            val left = duration - position
            return duration >= 60_000 && position >= 10_000 && left > 15_000 && left > duration / 20
        }
    }
}
