package com.scannerpromax.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B9: la autocaptura tarda lo mismo en gama alta (70 ms/cuadro) que en gama baja (300-600 ms/cuadro). */
class AutoCaptureGateTest {
    /** Milisegundos hasta disparar con detecciones quietas cada [interval] ms. */
    private fun timeToFire(interval: Long, blurryUntil: Long = -1): Long? {
        val g = AutoCaptureGate()
        var t = 0L
        while (t < 10_000L) {
            if (g.submit(true, if (t == 0L) null else 0.002f, 0.4f, t < blurryUntil, t)) return t
            t += interval
        }
        return null
    }

    @Test fun sameWaitAcrossDeviceSpeeds() {
        val fast = timeToFire(70)!!
        val mid = timeToFire(150)!!
        val slow = timeToFire(300)!!
        assertTrue("rápido $fast", fast in 750..830)
        assertTrue("medio $mid", mid in 750..900)
        assertTrue("lento $slow", slow in 750..1000)
        // Antes (14 cuadros a 70 ms ≈ 0,98 s; 8 cuadros a 600 ms con capturas en curso ≈ 4,8 s)
        val verySlow = timeToFire(600)!!
        assertTrue("muy lento $verySlow", verySlow <= 1300)
    }

    @Test fun needsAtLeastThreeDetections() {
        val g = AutoCaptureGate()
        assertFalse(g.submit(true, null, 0.4f, false, 0))
        assertFalse(g.submit(true, 0f, 0.4f, false, 2000))
        assertTrue(g.submit(true, 0f, 0.4f, false, 2100))
    }

    @Test fun movementRestarts() {
        val g = AutoCaptureGate()
        g.submit(true, null, 0.4f, false, 0)
        g.submit(true, 0.001f, 0.4f, false, 500)
        assertFalse(g.submit(true, 0.2f, 0.4f, false, 700)) // se movió
        assertFalse(g.submit(true, 0.001f, 0.4f, false, 1000))
        assertTrue(g.progress < 0.5f)
    }

    @Test fun blurryNeverCompletes() {
        assertEquals(null, timeToFire(100, blurryUntil = 20_000))
        val t = timeToFire(100, blurryUntil = 2000)!!
        assertTrue(t in 2000..2100)
    }

    @Test fun ineligibleResets() {
        val g = AutoCaptureGate()
        g.submit(true, null, 0.4f, false, 0)
        g.submit(true, 0f, 0.4f, false, 600)
        assertFalse(g.submit(false, 0f, 0.4f, false, 700))
        assertEquals(0f, g.progress, 0f)
    }

    @Test fun toleranceScalesWithSize() {
        assertTrue(AutoCaptureGate.tolerance(0.8f) > AutoCaptureGate.tolerance(0.12f))
        assertEquals(0.012f, AutoCaptureGate.tolerance(0f), 1e-6f)
    }
}
