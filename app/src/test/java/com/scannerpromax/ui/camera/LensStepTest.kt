package com.scannerpromax.ui.camera

import com.scannerpromax.imaging.DeviceTier
import org.junit.Assert.assertEquals
import org.junit.Test

/** B43: la corrección de lente cubre las fotos de 50 MP en gama alta y mantiene el tope en el resto. */
class LensStepTest {
    @Test fun topesPorGama() {
        assertEquals(LensStep.HIGH_RES_MAX_PIXELS, LensStep.maxPixels(DeviceTier(isLowRam = false, maxWorkingPixels = 20_000_000, cores = 8)))
        assertEquals(50_000_000 <= LensStep.HIGH_RES_MAX_PIXELS, true)
        assertEquals(20_000_000, LensStep.maxPixels(DeviceTier(isLowRam = false, maxWorkingPixels = 16_000_000, cores = 8)))
        assertEquals(16_800_000, LensStep.maxPixels(DeviceTier(isLowRam = false, maxWorkingPixels = 12_600_000, cores = 4)))
        assertEquals(10_666_666, LensStep.maxPixels(DeviceTier(isLowRam = true, maxWorkingPixels = 8_000_000, cores = 4)))
    }
}
