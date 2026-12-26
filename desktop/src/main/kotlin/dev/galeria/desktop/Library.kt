package dev.galeria.desktop

import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import dev.galeria.core.model.library.mediaKindOf
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.DosFileAttributes

/** Archivos multimedia de las carpetas elegidas. La dirección (`uri`) de cada uno es su ruta. */
object Library {
    fun scan(folders: List<String>): List<MediaEntry> {
        val found = LinkedHashMap<String, MediaEntry>()
        for (folder in folders) {
            val root = File(folder).toPath()
            if (!Files.isDirectory(root)) continue
            Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
                    if (dir != root && (dir.fileName.toString().startsWith(".") || (attrs as? DosFileAttributes)?.isHidden == true)) FileVisitResult.SKIP_SUBTREE
                    else FileVisitResult.CONTINUE

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    // La clave sin mayúsculas evita repetir archivos si una carpeta está dentro de otra.
                    if ((attrs as? DosFileAttributes)?.isHidden != true) entry(file.toFile(), attrs)?.let { found.putIfAbsent(it.uri.lowercase(), it) }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, e: IOException) = FileVisitResult.CONTINUE
            })
        }
        return found.values.toList()
    }

    fun entry(file: File): MediaEntry? = try { entry(file, Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)) } catch (_: IOException) { null }

    private fun entry(file: File, attrs: BasicFileAttributes): MediaEntry? {
        if (!attrs.isRegularFile) return null
        val kind = mediaKindOf("", file.name) ?: return null
        // En un PC, .ts suele ser código TypeScript. El video empieza siempre por el byte 0x47.
        if (file.extension.equals("ts", true) && !isOnlineOnly(file) && firstByte(file) != 0x47) return null
        val time = attrs.lastModifiedTime().toMillis() / 1000
        val dir = file.absoluteFile.parentFile
        return MediaEntry(kind, file.absolutePath, file.name, dir.path, dir.name.ifEmpty { dir.path }, "", time, time, attrs.size(), 0)
    }

    private fun firstByte(file: File) = try { file.inputStream().use { it.read() } } catch (_: IOException) { -1 }

    /** Archivo de OneDrive o similar que solo está en la nube: leerlo lo descargaría entero. */
    fun isOnlineOnly(file: File): Boolean = try {
        (Files.getAttribute(file.toPath(), "dos:attributes") as Int) and (RECALL_ON_DATA_ACCESS or OFFLINE) != 0
    } catch (_: IOException) { false } catch (_: IllegalArgumentException) { false } catch (_: UnsupportedOperationException) { false }

    private const val RECALL_ON_DATA_ACCESS = 0x400000
    private const val OFFLINE = 0x1000
}

val MediaEntry.file get() = File(uri)
val MediaEntry.isVideo get() = kind == MediaKind.VIDEO
