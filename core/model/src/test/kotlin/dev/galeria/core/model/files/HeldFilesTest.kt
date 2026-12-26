package dev.galeria.core.model.files

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HeldFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val photos by lazy { tmp.newFolder("fotos") }
    private val held by lazy { HeldFiles(File(tmp.root, "papelera")) }
    private val fallback by lazy { File(tmp.root, "recuperadas") }

    private fun photo(name: String = "playa.jpg", text: String = "contenido") = File(photos, name).apply { writeText(text); setLastModified(1_600_000_000_000) }
    private fun info(f: File) = HeldInfo(f.path, "image/jpeg", 5)

    @Test fun `mover y restaurar devuelve el mismo archivo a su sitio`() {
        val original = photo()
        held.moveIn(original, info(original))
        assertFalse(original.exists())
        val item = held.list().single()
        assertEquals("playa.jpg" to "contenido", item.file.name to item.file.readText())
        assertEquals(original, held.giveBack(item, fallback))
        assertEquals("contenido" to 1_600_000_000_000, original.readText() to original.lastModified())
        assertEquals(0, File(tmp.root, "papelera").listFiles()!!.size)
    }

    @Test fun `restaurar no pisa otra foto con el mismo nombre`() {
        val original = photo()
        held.moveIn(original, info(original))
        photo(text = "otra")
        assertEquals("playa (1).jpg", held.giveBack(held.list().single(), fallback).name)
        assertEquals("otra", original.readText())
    }

    @Test fun `dos archivos con el mismo nombre conviven`() {
        repeat(2) { photo(text = "$it").let { f -> held.moveIn(f, info(f)) } }
        assertEquals(setOf("0", "1"), held.list().map { it.file.readText() }.toSet())
    }

    @Test fun `copiar conserva contenido y fecha y quita el original`() {
        val original = photo(text = "x".repeat(700_000))
        val item = held.copyIn(original, info(original))
        assertFalse(original.exists())
        assertEquals(700_000L to 1_600_000_000_000, item.file.length() to item.file.lastModified())
        assertEquals(1, held.list().size)
    }

    @Test fun `si falla el movimiento el original queda intacto y no hay restos`() {
        val original = photo()
        assertThrows(IOException::class.java) { held.moveIn(File(photos, "no existe.jpg"), info(original)) }
        assertTrue(original.exists())
        assertTrue(held.list().isEmpty())
    }

    @Test fun `sin ficha el archivo sigue visible y va a la carpeta de recuperadas`() {
        val original = photo()
        File(held.moveIn(original, info(original)).file.parentFile, "procedencia.json").writeText("{roto")
        assertEquals(File(fallback, "playa.jpg"), held.giveBack(held.list().single(), fallback))
    }

    @Test fun `limpiar copias a medias no toca los archivos completos`() {
        val original = photo()
        held.moveIn(original, info(original))
        val half = File(tmp.root, "papelera/medio").apply { mkdirs() }
        File(half, ".video.mp4.part").writeText("a"); File(half, "procedencia.json").writeText("{}")
        assertEquals(1, held.list().size)
        held.removeUnfinished()
        assertFalse(half.exists())
        assertEquals(1, held.list().size)
    }

    @Test fun `eliminar para siempre solo borra ese elemento`() {
        for (n in listOf("a.jpg", "b.jpg")) photo(n).let { held.moveIn(it, info(it)) }
        held.deleteForever(held.list().first { it.file.name == "a.jpg" })
        assertEquals(listOf("b.jpg"), held.list().map { it.file.name })
    }

    @Test fun `renombrar conserva la extension y rechaza nombres no validos`() {
        assertEquals("gato v1.2.JPG", renamed("a.JPG", " gato v1.2 "))
        for (bad in listOf("", "  ", ".oculto", "a/b", "a:b", "a\nb", "ñ".repeat(130))) assertNull(bad, renamed("a.jpg", bad))
    }

    @Test fun `raiz de cada memoria`() {
        assertEquals("/storage/emulated/0", volumeRoot("/storage/emulated/0/DCIM/a.jpg"))
        assertEquals("/storage/12AB-34CD", volumeRoot("/storage/12AB-34CD/a.jpg"))
        assertNull(volumeRoot("/data/user/0/x"))
    }

    @Test fun `pin`() {
        val stored = Pin.hash("2580")
        assertTrue(Pin.matches("2580", stored)); assertFalse(Pin.matches("2581", stored)); assertFalse("2580" in stored)
        assertTrue(Pin.isValid("0000")); assertFalse(Pin.isValid("123")); assertFalse(Pin.isValid("12a4"))
        assertEquals(listOf(0L, 30L, 60L, 900L, 900L), listOf(4, 5, 6, 10, 500).map(Pin::waitSeconds))
    }
}
