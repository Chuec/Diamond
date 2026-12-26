package dev.galeria.core.model.library

import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

sealed interface DateFilter {
    data object Any : DateFilter
    /** Los últimos [days] días, contando hoy. */
    data class LastDays(val days: Int) : DateFilter
    /** Ambos días incluidos. */
    data class Range(val from: LocalDate, val to: LocalDate) : DateFilter
}

data class MediaFilter(
    val kind: MediaKind? = null,
    val folderId: String? = null,
    val date: DateFilter = DateFilter.Any,
    /** Texto que debe aparecer en el nombre. */
    val query: String = "",
)

data class MediaFolder(val id: String, val name: String, val count: Int, val cover: MediaEntry?, val isTree: Boolean, val videos: Int = 0) {
    val photos get() = count - videos
}

/** Filtra y ordena de más reciente a más antiguo. */
fun List<MediaEntry>.applyFilter(filter: MediaFilter, today: LocalDate, zone: ZoneId): List<MediaEntry> {
    val (from, to) = when (val d = filter.date) {
        DateFilter.Any -> null to null
        is DateFilter.LastDays -> today.minusDays(d.days - 1L) to null
        is DateFilter.Range -> minOf(d.from, d.to) to maxOf(d.from, d.to)
    }
    val start = from?.atStartOfDay(zone)?.toEpochSecond() ?: Long.MIN_VALUE
    val end = to?.plusDays(1)?.atStartOfDay(zone)?.toEpochSecond() ?: Long.MAX_VALUE
    val scope = if (filter.folderId == null) withoutTreeDuplicates() else filter { it.folderId == filter.folderId }
    return scope.filter { (filter.kind == null || it.kind == filter.kind) && it.dateSeconds >= start && it.dateSeconds < end && it.name.contains(filter.query.trim(), ignoreCase = true) }
        .sortedByDescending { it.dateSeconds }
}

/** Una carpeta añadida a mano puede contener archivos que MediaStore ya lista: se conserva la versión de MediaStore. */
private fun List<MediaEntry>.withoutTreeDuplicates(): List<MediaEntry> {
    if (none { it.fromTree }) return this
    val seen = HashSet<Triple<String, Long, Long>>()
    return sortedBy { it.fromTree }.filter { seen.add(Triple(it.name, it.sizeBytes, it.modifiedSeconds)) || !it.fromTree }
}

data class DayGroup(val day: LocalDate, val entries: List<MediaEntry>)

/** Agrupa una lista ya ordenada por fecha. */
fun List<MediaEntry>.byDay(zone: ZoneId): List<DayGroup> =
    groupBy { Instant.ofEpochSecond(it.dateSeconds).atZone(zone).toLocalDate() }.map { (day, list) -> DayGroup(day, list) }

/** Carpetas de MediaStore, por nombre. */
fun foldersOf(entries: List<MediaEntry>): List<MediaFolder> = entries.groupBy { it.folderId }
    .map { (id, list) -> MediaFolder(id, list.first().folder, list.size, list.maxBy { it.dateSeconds }, isTree = false, videos = list.count { it.kind == MediaKind.VIDEO }) }
    .sortedBy { it.name.lowercase() }

private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")
private val videoExtensions = setOf("mp4", "m4v", "mkv", "webm", "avi", "mov", "flv", "wmv", "3gp", "ts", "m2ts", "mts", "vob", "ogv", "mpg", "mpeg")

/** Muchos gestores de archivos no reconocen MKV o FLV, así que se recurre a la extensión si el tipo es genérico. */
fun mediaKindOf(mimeType: String, name: String): MediaKind? = when {
    mimeType.startsWith("image/") -> MediaKind.IMAGE
    mimeType.startsWith("video/") -> MediaKind.VIDEO
    mimeType.isNotEmpty() && mimeType != "application/octet-stream" -> null
    else -> when (name.substringAfterLast('.', "").lowercase()) {
        in imageExtensions -> MediaKind.IMAGE
        in videoExtensions -> MediaKind.VIDEO
        else -> null
    }
}
