package dev.galeria.core.model.library

import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.MediaKind
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaFilterTest {
    private val zone = ZoneId.of("America/Mexico_City")
    private val today = LocalDate.of(2026, 12, 24)

    private fun entry(name: String, at: String = "2026-12-24T10:00", folder: String = "1", kind: MediaKind = MediaKind.IMAGE, tree: Boolean = false): MediaEntry {
        val s = LocalDateTime.parse(at).atZone(zone).toEpochSecond()
        return MediaEntry(kind, "$folder/$name", name, folder, "Fotos", "", s, s, 10, 0, tree)
    }

    private fun List<MediaEntry>.names(f: MediaFilter) = applyFilter(f, today, zone).map { it.name }

    @Test fun `combina tipo y carpeta`() {
        val all = listOf(entry("a"), entry("b", kind = MediaKind.VIDEO), entry("c", folder = "2", kind = MediaKind.VIDEO))
        assertEquals(listOf("b"), all.names(MediaFilter(MediaKind.VIDEO, "1")))
    }

    @Test fun `ordena de reciente a antiguo`() =
        assertEquals(listOf("nuevo", "viejo"), listOf(entry("viejo", "2020-01-01T00:00"), entry("nuevo")).names(MediaFilter()))

    @Test fun `el rango incluye completos el primer y el ultimo dia`() {
        val all = listOf(
            entry("antes", "2026-12-09T23:59"), entry("inicio", "2026-12-10T00:00"),
            entry("fin", "2026-12-12T23:59"), entry("despues", "2026-12-13T00:00"),
        )
        val range = DateFilter.Range(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12))
        assertEquals(listOf("fin", "inicio"), all.names(MediaFilter(date = range)))
        assertEquals(listOf("fin", "inicio"), all.names(MediaFilter(date = DateFilter.Range(range.to, range.from))))
    }

    @Test fun `ultimos 7 dias cuenta hoy`() {
        val all = listOf(entry("dentro", "2026-12-18T00:00"), entry("fuera", "2026-12-17T23:59"))
        assertEquals(listOf("dentro"), all.names(MediaFilter(date = DateFilter.LastDays(7))))
    }

    @Test fun `los duplicados de una carpeta añadida solo se ocultan en la vista general`() {
        val all = listOf(entry("a", folder = "tree", tree = true), entry("a"), entry("b", folder = "tree", tree = true))
        assertEquals(setOf("1/a", "tree/b"), all.applyFilter(MediaFilter(), today, zone).map { it.uri }.toSet())
        assertEquals(setOf("a", "b"), all.names(MediaFilter(folderId = "tree")).toSet())
    }

    @Test fun `copias iguales en MediaStore se conservan`() =
        assertEquals(2, listOf(entry("a"), entry("a", folder = "2"), entry("a", folder = "t", tree = true)).applyFilter(MediaFilter(), today, zone).size)

    @Test fun `busca por nombre sin distinguir mayusculas`() =
        assertEquals(listOf("Playa.JPG"), listOf(entry("Playa.JPG"), entry("gato.png")).names(MediaFilter(query = " playa ")))

    @Test fun `agrupa por dia local y conserva el orden`() {
        val groups = listOf(entry("b", "2026-12-24T00:00"), entry("a", "2026-12-23T23:59")).byDay(zone)
        assertEquals(listOf(today to listOf("b"), today.minusDays(1) to listOf("a")), groups.map { g -> g.day to g.entries.map { it.name } })
    }

    @Test fun `carpetas con el mismo nombre son distintas`() {
        val folders = foldersOf(listOf(entry("a"), entry("b", "2026-12-24T11:00"), entry("c", folder = "2")))
        assertEquals(listOf(2, 1), folders.map { it.count })
        assertEquals("b", folders[0].cover?.name)
    }

    @Test fun `la extension solo decide si el tipo es generico`() {
        assertEquals(MediaKind.VIDEO, mediaKindOf("application/octet-stream", "peli.MKV"))
        assertEquals(MediaKind.IMAGE, mediaKindOf("image/heic", "sin_extension"))
        assertNull(mediaKindOf("text/plain", "codigo.ts"))
        assertNull(mediaKindOf("", "notas.pdf"))
    }
}
