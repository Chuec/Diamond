package dev.galeria.core.model.player

import org.junit.Assert.*
import org.junit.Test

class PlayerLogicTest {
    @Test fun `bucle AB salta al llegar a B`() {
        val l = AbLoop().withA(1000).withB(5000)
        assertNull(l.seekTarget(4999)); assertEquals(1000L, l.seekTarget(5000))
    }
    @Test fun `B anterior a A se reordena`() {
        val l = AbLoop().withA(5000).withB(1000)
        assertEquals(1000L, l.a); assertEquals(5000L, l.b)
    }
    @Test fun `tramo demasiado corto no se activa`() = assertFalse(AbLoop().withA(1000).withB(1100).isActive)
    @Test fun `solo A no salta`() = assertNull(AbLoop().withA(1000).seekTarget(9000))

    @Test fun `clasifica arrastres`() {
        assertEquals(DragKind.NONE, GestureMath.classify(3f, 3f, 10f))
        assertEquals(DragKind.HORIZONTAL, GestureMath.classify(20f, 5f, 10f))
        assertEquals(DragKind.VERTICAL, GestureMath.classify(5f, -20f, 10f))
    }
    @Test fun `zonas`() {
        assertEquals(Zone.LEFT, GestureMath.zone(100f, 1000f)); assertEquals(Zone.CENTER, GestureMath.zone(500f, 1000f))
        assertEquals(Zone.RIGHT, GestureMath.zone(900f, 1000f))
    }
    @Test fun `busqueda proporcional con tope`() {
        assertEquals(90_000L, GestureMath.seekDelta(1000f, 1000f, 7_200_000)); assertEquals(-5000L, GestureMath.seekDelta(-500f, 1000f, 10_000))
    }
    @Test fun `velocidad ajustada a pasos de 005`() {
        assertEquals(1.25f, PlaybackSpeed.snap(1.26f), 1e-4f); assertEquals(4f, PlaybackSpeed.snap(9f), 0f); assertEquals(0.25f, PlaybackSpeed.snap(0f), 0f)
    }

    @Test fun `al cambiar la lista se sigue el mismo video o el que ocupa su sitio`() {
        val list = listOf("a", "b", "c")
        assertEquals(0, followedIndex(list, 1, listOf("b", "c"))) // se borró otro
        assertEquals(1, followedIndex(list, 1, listOf("a", "c"))) // se borró el actual
        assertEquals(1, followedIndex(list, 2, listOf("a", "b"))) // era el último
        assertEquals(1, followedIndex(list, 1, listOf("a", "b2", "c"))) // cambió de nombre
        assertEquals(null, followedIndex(listOf("a"), 0, emptyList()))
    }

    @Test fun `al terminar un video`() {
        assertNull(indexAfterEnd(0, 3, RepeatMode.OFF)); assertEquals(1, indexAfterEnd(1, 3, RepeatMode.ONE))
        assertEquals(2, indexAfterEnd(1, 3, RepeatMode.LIST)); assertEquals(0, indexAfterEnd(2, 3, RepeatMode.LIST))
        assertEquals(0, indexAfterEnd(0, 1, RepeatMode.LIST))
    }

    @Test fun `el siguiente video empieza solo y se detiene en el ultimo`() {
        assertEquals(1, indexAfterEnd(0, 3, RepeatMode.OFF, autoplay = true)); assertNull(indexAfterEnd(2, 3, RepeatMode.OFF, autoplay = true))
        assertNull(indexAfterEnd(0, 0, RepeatMode.OFF, autoplay = true)); assertNull(indexAfterEnd(-1, 3, RepeatMode.OFF, autoplay = true))
        assertEquals(1, indexAfterEnd(1, 3, RepeatMode.ONE, autoplay = true))
        assertEquals(0, indexAfterEnd(2, 3, RepeatMode.LIST, autoplay = false)); assertEquals(0, indexAfterEnd(2, 3, RepeatMode.LIST, autoplay = true))
    }

    @Test fun `velocidades rapidas`() = assertEquals(listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f), PlaybackSpeed.shortcuts)
}
