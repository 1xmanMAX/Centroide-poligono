package com.scannerpromax.imaging

import org.junit.Assert.assertEquals
import org.junit.Test

/** B42: con el teléfono caliente se reparten menos hilos. */
class ThermalThreadsTest {
    @Test fun mitadDeHilosEnCaliente() {
        assertEquals(8, DevicePerf.thermalThreads(8, 0))
        assertEquals(8, DevicePerf.thermalThreads(8, 2))
        assertEquals(4, DevicePerf.thermalThreads(8, 3))
        assertEquals(2, DevicePerf.thermalThreads(3, 4))
        assertEquals(1, DevicePerf.thermalThreads(1, 5))
    }
}
