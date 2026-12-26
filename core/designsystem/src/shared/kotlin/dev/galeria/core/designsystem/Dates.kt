package dev.galeria.core.designsystem

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val spanish = Locale.forLanguageTag("es")
private val full = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy, HH:mm", spanish)
private val thisYear = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", spanish)
private val otherYear = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", spanish)

fun formatDate(seconds: Long): String = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).format(full)

fun LocalDate.dayLabel(today: LocalDate): String = when {
    this == today -> "Hoy"
    this == today.minusDays(1) -> "Ayer"
    year == today.year -> format(thisYear).replaceFirstChar { it.titlecase(spanish) }
    else -> format(otherYear)
}

fun formatTime(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60)
}

fun formatSize(bytes: Long): String = when {
    bytes < 1_048_576 -> "%.0f KB".format(bytes / 1024.0)
    bytes < 1L shl 30 -> "%.1f MB".format(bytes / 1_048_576.0)
    else -> "%.2f GB".format(bytes / 1_073_741_824.0)
}
