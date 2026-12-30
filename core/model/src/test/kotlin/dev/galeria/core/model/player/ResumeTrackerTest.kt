package dev.galeria.core.model.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResumeTrackerTest {
    @get:Rule val temp = TemporaryFolder()
    private val file by lazy { File(temp.root, "posiciones.json") }
    private lateinit var store: ResumeStore
    private lateinit var t: ResumeTracker
    /** Lo que espera su turno para escribirse, como en la app, donde va por otro hilo. */
    private val pending = ArrayDeque<() -> Unit>()
    private fun flush() { while (pending.isNotEmpty()) pending.removeFirst()() }
    private val a = VideoId("content://a", 9, 50)
    private val b = VideoId("content://b", 8, 40)

    @Before fun start() { store = ResumeStore(file); t = ResumeTracker(store) { pending += it } }

    @Test fun `guarda el video abierto y retoma ahi`() {
        assertEquals(0, t.open(a)); t.save(120_000, 600_000, ready = true)
        assertEquals(0, t.open(b)); t.save(30_000, 600_000, ready = true); flush()
        assertEquals(120_000, t.open(a)); assertEquals(30_000, t.open(b))
    }

    @Test fun `sin una posicion real no se pisa la marca`() {
        store.record(a, 120_000, 600_000)
        t.open(a); t.save(0, 600_000, ready = false); t.save(0, 0, ready = true); flush()
        assertEquals(120_000, store.startFor(a))
    }

    @Test fun `la zona segura nunca se guarda ni se retoma`() {
        val secret = VideoId("file:///data/zona/x.mp4", 9, 50)
        store.record(secret, 120_000, 600_000)
        assertEquals(0, t.open(secret)); store.forget(secret.key)
        t.save(130_000, 600_000, ready = true); flush()
        assertFalse("content" in file.readText() || "zona" in file.readText())
        t.open(a); t.open(secret); t.save(130_000, 600_000, ready = true); flush()
        assertEquals("tampoco a nombre del anterior", 0, store.startFor(a))
    }

    /** Al esconder un video, un guardado pendiente no debe devolver la marca. */
    @Test fun `el que se esconde o se borra se olvida, aunque hubiera un guardado pendiente`() {
        t.open(a); t.save(120_000, 600_000, ready = true)
        t.gone(); t.save(125_000, 600_000, ready = true); flush()
        assertEquals(0, store.startFor(a)); assertFalse(a.key in file.readText())
    }

    @Test fun `al renombrar la marca sigue al archivo`() {
        val new = a.copy(key = "content://nuevo")
        t.open(a); t.save(120_000, 600_000, ready = true); t.follow(new); t.save(125_000, 600_000, ready = true); flush()
        assertEquals(125_000, store.startFor(new)); assertEquals(0, store.startFor(a))
    }

    @Test fun `los datos que llegan tarde completan la marca`() {
        t.open(VideoId(a.key)); t.follow(a); t.save(120_000, 600_000, ready = true); flush()
        assertEquals(120_000, store.startFor(a)); assertEquals("ya se nota si lo reemplazan", 0, store.startFor(a.copy(sizeBytes = 7)))
        assertTrue(file.isFile)
    }
}
