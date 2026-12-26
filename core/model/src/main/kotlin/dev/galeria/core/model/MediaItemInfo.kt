package dev.galeria.core.model

enum class MediaKind { IMAGE, VIDEO }

data class MediaEntry(
    val kind: MediaKind,
    val uri: String,
    val name: String,
    val folderId: String,
    val folder: String,
    val mimeType: String,
    /** Fecha de captura; si no se conoce, la de modificación. */
    val dateSeconds: Long,
    val modifiedSeconds: Long,
    val sizeBytes: Long,
    val durationMs: Long,
    /** Viene de una carpeta que el usuario añadió a mano, no de MediaStore. */
    val fromTree: Boolean = false,
)
