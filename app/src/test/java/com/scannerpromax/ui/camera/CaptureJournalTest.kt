package com.scannerpromax.ui.camera

import com.scannerpromax.domain.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** B10: el diario de capturas se lee bien y solo recupera lo de procesos muertos. */
class CaptureJournalTest {
    @Test fun roundTrip() {
        val e = CaptureJournal.Entry(123, ScanMode.BOOK, "doc1", listOf("/a/cap_1.jpg", "/a/cap_2.jpg"))
        assertEquals(e, CaptureJournal.Entry.parse(e.line()))
        val noDoc = CaptureJournal.Entry(5, ScanMode.DOCUMENT, null, listOf("/x.jpg"))
        assertEquals(noDoc, CaptureJournal.Entry.parse(noDoc.line()))
    }

    @Test fun rejectsGarbage() {
        assertNull(CaptureJournal.Entry.parse(""))
        assertNull(CaptureJournal.Entry.parse("1|NOPE|d|/x.jpg"))
        assertNull(CaptureJournal.Entry.parse("1|DOCUMENT|d|"))
    }

    @Test fun onlyOtherProcessesAreOrphans() {
        val mine = CaptureJournal.Entry(10, ScanMode.DOCUMENT, "d", listOf("/1.jpg"))
        val dead = CaptureJournal.Entry(9, ScanMode.DOCUMENT, "d", listOf("/2.jpg"))
        assertEquals(listOf(dead), CaptureJournal.orphans(listOf(mine, dead), currentPid = 10))
    }
}
