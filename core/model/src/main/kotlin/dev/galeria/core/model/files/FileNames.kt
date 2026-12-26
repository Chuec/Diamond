package dev.galeria.core.model.files

import java.io.File

private const val FORBIDDEN = "/\\:*?\"<>|"

/** Nombre completo con la extensión original, o null si Android no lo admitiría. */
fun renamed(oldName: String, newBase: String): String? {
    val base = newBase.trim()
    val extension = oldName.substringAfterLast('.', "")
    val name = if (extension.isEmpty()) base else "$base.$extension"
    val valid = base.isNotEmpty() && !base.startsWith(".") && base.none { it in FORBIDDEN || it.isISOControl() } &&
        name.toByteArray().size <= 255
    return name.takeIf { valid }
}

/** Primer nombre libre: `foto.jpg`, `foto (1).jpg`... `renameTo` sobrescribe sin avisar, así que hay que mirar antes. */
fun freeFile(dir: File, name: String): File {
    val base = name.substringBeforeLast('.')
    val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
    return generateSequence(0) { it + 1 }.map { File(dir, if (it == 0) name else "$base ($it)$extension") }.first { !it.exists() }
}

/** Raíz de la memoria (interna o SD) donde está el archivo; null si no es almacenamiento compartido. */
fun volumeRoot(path: String): String? {
    val parts = path.split('/').filter { it.isNotEmpty() }
    if (parts.size < 2 || parts[0] != "storage") return null
    val size = if (parts[1] == "emulated") 3 else 2
    return if (parts.size < size) null else parts.take(size).joinToString("/", prefix = "/")
}
