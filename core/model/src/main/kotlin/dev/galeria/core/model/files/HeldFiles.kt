package dev.galeria.core.model.files

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class HeldInfo(val originalPath: String, val mimeType: String = "", val dateSeconds: Long = 0, val durationMs: Long = 0, val heldAtSeconds: Long = 0)

data class HeldFile(val file: File, val info: HeldInfo)

/**
 * Archivos apartados (papelera o zona segura). Cada uno vive en su propia carpeta con su nombre original
 * y una ficha con su procedencia. Regla: en todo momento existe al menos una copia completa del archivo.
 */
class HeldFiles(private val root: File) {
    fun list(): List<HeldFile> = root.listFiles().orEmpty().filter { it.isDirectory }.mapNotNull { dir ->
        val file = dir.listFiles().orEmpty().firstOrNull { it.isFile && it.name != INFO && !it.name.endsWith(PART) } ?: return@mapNotNull null
        // Sin ficha legible el archivo sigue apareciendo: nunca debe quedar perdido.
        HeldFile(file, readInfo(dir) ?: HeldInfo("", dateSeconds = file.lastModified() / 1000))
    }.sortedByDescending { it.info.heldAtSeconds }

    /** Misma memoria: un único `rename`, sin copiar. */
    fun moveIn(file: File, info: HeldInfo): HeldFile = hold(file, info) { target ->
        if (!file.renameTo(target)) throw IOException("No se pudo mover el archivo")
    }

    /** Otra memoria: copia, comprueba la copia y solo entonces borra el original. */
    fun copyIn(file: File, info: HeldInfo): HeldFile = hold(file, info) { target -> moveByCopy(file, target) }

    /** Devuelve el archivo a su carpeta, o a [fallback] si ya no se puede escribir en ella. */
    fun giveBack(item: HeldFile, fallback: File): File {
        val wanted = item.info.originalPath.takeIf { it.isNotEmpty() }?.let { File(it).parentFile }
        val dir = listOfNotNull(wanted, fallback).firstOrNull { it.isDirectory || it.mkdirs() } ?: throw IOException("No se pudo crear la carpeta de destino")
        val target = freeFile(dir, item.file.name)
        if (!item.file.renameTo(target)) moveByCopy(item.file, target)
        clean(item.file.parentFile!!)
        return target
    }

    fun deleteForever(item: HeldFile) {
        val dir = item.file.parentFile!!
        require(dir.parentFile == root) { "El archivo no está aquí" }
        if (!item.file.delete()) throw IOException("No se pudo eliminar ${item.file.name}")
        clean(dir)
    }

    /** Quita copias a medias de un cierre inesperado; su original sigue en su sitio. */
    fun removeUnfinished() = root.listFiles().orEmpty().filter { it.isDirectory }.forEach { dir ->
        dir.listFiles().orEmpty().filter { it.name.endsWith(PART) }.forEach { it.delete() }
        if (dir.listFiles().orEmpty().all { it.name == INFO }) clean(dir)
    }

    private fun hold(file: File, info: HeldInfo, move: (File) -> Unit): HeldFile {
        if (!file.isFile) throw IOException("El archivo ya no existe")
        val dir = File(root, UUID.randomUUID().toString())
        if (!dir.mkdirs()) throw IOException("No se pudo preparar la carpeta")
        val target = File(dir, file.name)
        try {
            File(dir, INFO).writeText(Json.encodeToString(HeldInfo.serializer(), info))
            move(target)
        } catch (e: IOException) {
            clean(dir)
            throw e
        }
        return HeldFile(target, info)
    }

    private fun moveByCopy(from: File, to: File) {
        val part = File(to.parentFile, ".${to.name}$PART")
        try {
            val written = MessageDigest.getInstance("SHA-256")
            from.inputStream().use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(1 shl 18)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        written.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                    output.fd.sync()
                }
            }
            if (part.length() != from.length() || !written.digest().contentEquals(sha256(part))) throw IOException("La copia no salió bien; el original sigue en su sitio")
            part.setLastModified(from.lastModified())
            if (!part.renameTo(to)) throw IOException("No se pudo guardar la copia")
        } finally {
            part.delete()
        }
        if (!from.delete() && from.exists()) {
            to.delete()
            throw IOException("No se pudo quitar el archivo de su carpeta; sigue en su sitio")
        }
    }

    private fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 18)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        return digest.digest()
    }

    private fun readInfo(dir: File): HeldInfo? = try {
        Json { ignoreUnknownKeys = true }.decodeFromString(HeldInfo.serializer(), File(dir, INFO).readText())
    } catch (_: IOException) { null } catch (_: SerializationException) { null }

    /** `delete` no borra carpetas con contenido, así que un archivo que siga dentro está a salvo. */
    private fun clean(dir: File) {
        if (dir.listFiles().orEmpty().any { it.name != INFO }) return
        File(dir, INFO).delete()
        dir.delete()
    }

    private companion object { const val INFO = "procedencia.json"; const val PART = ".part" }
}
