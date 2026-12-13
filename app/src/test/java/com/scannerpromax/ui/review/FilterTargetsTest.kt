package com.scannerpromax.ui.review

import com.scannerpromax.domain.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** B13: la hoja de filtro nunca reutiliza una selección anterior. */
class FilterTargetsTest {
    private val pages = List(4) { Page(id = "p$it", originalFile = "p$it.jpg", width = 100, height = 140) }

    @Test fun menuAppliesToAllEvenWithOldSelection() {
        assertNull(PageSelection.filterTargets(fromMenu = true, selectionMode = true, pages = pages, selected = listOf("p1")))
        assertNull(PageSelection.filterTargets(fromMenu = true, selectionMode = false, pages = pages, selected = listOf("p1", "p2")))
    }

    @Test fun barOutsideSelectionAppliesToAll() {
        assertNull(PageSelection.filterTargets(fromMenu = false, selectionMode = false, pages = pages, selected = listOf("p3")))
    }

    @Test fun barInSelectionUsesMarkedPagesInDocumentOrder() {
        assertEquals(listOf("p0", "p2"), PageSelection.filterTargets(false, true, pages, listOf("p2", "p0", "gone")))
    }
}
