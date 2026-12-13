package com.scannerpromax.ui.editor

import com.scannerpromax.domain.FilterType
import com.scannerpromax.domain.PageEdits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** B23: los cambios sin guardar del editor sobreviven a la muerte del proceso. */
class EditorDraftStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun recuperaSoloSobreLaMismaBase() {
        val store = EditorDraftStore(tmp.newFolder("d"))
        val base = PageEdits()
        val changed = base.copy(filter = FilterType.BLACK_WHITE, rotation = 90)
        store.write("doc", "p1", base, changed, now = 1_000)
        assertEquals(changed, store.take("doc", "p1", base, now = 2_000))
        // La página cambió por otro camino: el borrador ya no vale (y se borra).
        store.write("doc", "p1", base, changed, now = 1_000)
        assertNull(store.take("doc", "p1", base.copy(rotation = 180), now = 2_000))
        assertNull(store.take("doc", "p1", base, now = 2_000))
    }

    @Test fun caducaYSeBorra() {
        val store = EditorDraftStore(tmp.newFolder("d"))
        val base = PageEdits()
        store.write("doc", "p1", base, base.copy(rotation = 90), now = 0)
        assertNull(store.take("doc", "p1", base, now = EditorDraftStore.MAX_AGE_MS + 1))
        store.write("doc", "p1", base, base.copy(rotation = 90), now = 0)
        store.clear("doc", "p1")
        assertNull(store.take("doc", "p1", base, now = 1))
    }
}
