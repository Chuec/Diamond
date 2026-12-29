package dev.galeria.core.model.player

import java.io.File
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResumeStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val file by lazy { File(temp.root, "datos/posiciones.json") }
    private lateinit var s: ResumeStore
    private val a = VideoId("a", 9, 50)

    @Before fun start() { s = ResumeStore(file) }

    @Test fun `la posicion sobrevive a reabrir la app`() {
        s.record(a, 120_000, 600_000)
        assertEquals(120_000, ResumeStore(file).startFor(a))
        assertEquals(0, s.startFor(VideoId("otro", 9, 50)))
    }

    @Test fun `un archivo reemplazado empieza de cero`() {
        s.record(a, 120_000, 600_000)
        assertEquals(0, s.startFor(a.copy(sizeBytes = 8)))
        assertEquals("mismo tamaño, otra fecha", 0, s.startFor(a.copy(modifiedSeconds = 51)))
        assertEquals(120_000, s.startFor(a))
    }

    @Test fun `lo que no se conoce no se compara`() {
        s.record(a, 120_000, 600_000)
        assertEquals(120_000, s.startFor(VideoId("a")))
        s.record(VideoId("b"), 130_000, 600_000)
        assertEquals(130_000, s.startFor(VideoId("b", 9, 50)))
    }

    @Test fun `antes de cargar no se pisa la marca`() {
        s.record(a, 120_000, 600_000)
        s.record(a, 0, 0)
        assertEquals(120_000, s.startFor(a))
    }

    @Test fun `solo se recuerda lo que merece la pena retomar`() {
        fun kept(position: Long, duration: Long): Boolean {
            s.record(a, 120_000, 600_000) // una marca anterior debe desaparecer
            s.record(a, position, duration)
            return s.startFor(a) == position
        }
        assertFalse("menos de 10 s", kept(9_999, 600_000)); assertEquals(0, s.startFor(a))
        assertEquals(true, kept(10_000, 600_000))
        assertFalse("queda menos del 5 %", kept(575_000, 600_000)); assertEquals(0, s.startFor(a))
        assertFalse("video corto", kept(30_000, 59_000)); assertEquals(0, s.startFor(a))
        assertFalse("quedan menos de 15 s", kept(46_000, 60_000)); assertEquals(0, s.startFor(a))
        assertEquals(true, kept(44_000, 60_000))
    }

    @Test fun `renombrar conserva y olvidar borra`() {
        s.record(a, 120_000, 600_000)
        s.moved("a", "nuevo")
        assertEquals(0, s.startFor(a)); assertEquals(120_000, ResumeStore(file).startFor(a.copy(key = "nuevo")))
        s.moved("nuevo", "nuevo"); assertEquals(120_000, s.startFor(a.copy(key = "nuevo")))
        s.forget("nuevo")
        assertEquals(0, ResumeStore(file).startFor(a.copy(key = "nuevo")))
    }

    @Test fun `al llenarse sale el mas antiguo`() {
        s = ResumeStore(file, limit = 2)
        for (k in listOf("a", "b", "a", "c")) s.record(VideoId(k), 120_000, 600_000)
        assertEquals(listOf(120_000L, 0L, 120_000L), listOf("a", "b", "c").map { ResumeStore(file).startFor(VideoId(it)) })
    }

    @Test fun `un archivo dañado empieza vacio y vuelve a servir`() {
        file.parentFile.mkdirs(); file.writeText("{roto")
        assertEquals(0, s.startFor(a))
        s.record(a, 120_000, 600_000)
        assertEquals(120_000, ResumeStore(file).startFor(a))
    }

    @Test fun `si no se puede escribir se sigue recordando en memoria`() {
        temp.newFile("datos") // ocupa el sitio de la carpeta
        s.record(a, 120_000, 600_000)
        assertEquals(120_000, s.startFor(a))
    }

    @Test fun `dos hilos a la vez no dañan el archivo ni dejan restos`() {
        val writers = List(2) { n -> thread { repeat(25) { s.record(VideoId("$n-$it"), 120_000, 600_000) } } }
        writers.forEach { it.join() }
        val again = ResumeStore(file)
        assertEquals(50, (0..1).sumOf { n -> (0 until 25).count { again.startFor(VideoId("$n-$it")) > 0 } })
        assertEquals(listOf("posiciones.json"), file.parentFile.list()!!.toList())
    }
}
