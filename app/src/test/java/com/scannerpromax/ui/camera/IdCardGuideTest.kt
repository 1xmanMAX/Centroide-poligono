package com.scannerpromax.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** B5: el marco del DNI cabe entero en vertical y en horizontal, con la proporción ID-1. */
class IdCardGuideTest {
    private fun check(w: Float, h: Float) {
        val r = idCardGuideRect(w, h)
        assertTrue("dentro en $w x $h: $r", r.left >= 0f && r.top >= 0f && r.right <= w + 0.01f && r.bottom <= h + 0.01f)
        assertEquals(1.586f, r.width / r.height, 0.01f)
    }

    @Test fun portraitKeeps86PercentWidth() {
        val r = idCardGuideRect(1080f, 1440f)
        assertEquals(1080f * 0.86f, r.width, 0.5f)
        check(1080f, 1440f)
    }

    @Test fun landscapeFitsHeight() {
        check(2400f, 1080f)   // teléfono en horizontal, vista a pantalla completa
        check(1600f, 700f)
        val r = idCardGuideRect(2400f, 1080f)
        assertTrue(r.height <= 1080f * 0.62f + 0.5f)
    }

    @Test fun squareAndTinyViews() {
        check(1000f, 1000f)
        check(300f, 120f)
    }
}

class IdCardGalleryNoticeTest {
    @org.junit.Test fun avisos() {
        org.junit.Assert.assertTrue(idCardGalleryNotice(1).contains("una cara"))
        org.junit.Assert.assertTrue(idCardGalleryNotice(2).contains("anverso"))
        org.junit.Assert.assertTrue(idCardGalleryNotice(4).contains("2 tarjetas"))
        org.junit.Assert.assertTrue(idCardGalleryNotice(5).contains("queda sola"))
    }
}
