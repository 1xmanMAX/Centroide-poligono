package com.scannerpromax.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B20/B21: deshacer y rehacer general del editor, con cambios seguidos agrupados. */
class EditHistoryTest {
    @Test fun undoRedoRoundTrip() {
        val h = EditHistory<String>()
        h.record("a", "filter", 0); h.record("b", "rotate", 1000)
        assertEquals("b", h.undo("c"))
        assertEquals("a", h.undo("b"))
        assertNull(h.undo("a"))
        assertEquals("b", h.redo("a"))
        assertEquals("c", h.redo("b"))
        assertFalse(h.canRedo)
    }

    @Test fun sliderDragIsOneStep() {
        val h = EditHistory<Int>()
        for (i in 0 until 50) h.record(i, "adjust", i * 16L)   // 50 cambios en 0,8 s
        assertEquals(1, h.undoSize)
        assertEquals(0, h.undo(50))
    }

    @Test fun differentKindsOrPausesSplit() {
        val h = EditHistory<Int>()
        h.record(0, "adjust", 0); h.record(1, "filter", 10); h.record(2, "filter", 2000)
        assertEquals(3, h.undoSize)
    }

    @Test fun newChangeClearsRedo() {
        val h = EditHistory<Int>()
        h.record(0, "a", 0)
        h.undo(1)
        assertTrue(h.canRedo)
        h.record(0, "b", 5000)
        assertFalse(h.canRedo)
    }

    @Test fun clearAllStrokesIsUndoable() {
        val h = EditHistory<List<Int>>()
        h.record(emptyList(), "strokes", 0)
        h.record(listOf(1), "strokes", 5000)
        h.record(listOf(1, 2), "clearStrokes", 5100) // «Borrar todo»
        assertEquals(listOf(1, 2), h.undo(emptyList()))
    }

    @Test fun capacityDropsOldest() {
        val h = EditHistory<Int>(capacity = 3)
        for (i in 0 until 10) h.record(i, "k$i", i * 1000L)
        assertEquals(3, h.undoSize)
        assertEquals(9, h.undo(10))
    }
}
