package com.scannerpromax.ui.album

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** B31: la caché de recortes del álbum no pasa de su presupuesto y nunca quita los de la hoja visible. */
class StickerCachePolicyTest {
    @Test fun underBudgetKeepsAll() {
        assertTrue(StickerCachePolicy.evict(mapOf("a" to 10L, "b" to 10L), emptySet(), 100).isEmpty())
    }

    @Test fun evictsOldestNotVisible() {
        val sizes = linkedMapOf("old" to 40L, "visible" to 40L, "mid" to 40L, "new" to 40L)
        assertEquals(listOf("old", "mid"), StickerCachePolicy.evict(sizes, setOf("visible"), 80))
    }

    @Test fun visibleAloneMayExceed() {
        assertTrue(StickerCachePolicy.evict(mapOf("v" to 500L), setOf("v"), 100).isEmpty())
    }

    @Test fun budgetScalesWithHeap() {
        assertEquals(64L shl 20, StickerCachePolicy.budgetBytes(512L shl 20, false))
        assertTrue(StickerCachePolicy.budgetBytes(512L shl 20, true) < 64L shl 20)
        assertEquals(16L shl 20, StickerCachePolicy.budgetBytes(64L shl 20, true))
    }
}
