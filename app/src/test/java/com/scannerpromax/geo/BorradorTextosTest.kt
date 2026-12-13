package com.scannerpromax.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Visor: lo escrito y aún sin guardar se guarda al cambiar de foto o salir (antes se perdía). */
class BorradorTextosTest {
    private val m = GeoPhotoMeta(id = "F1", captureTimeMs = 0L, timeZoneId = "UTC", tzOffsetMinutes = 0, ref = "Eje A")

    @Test fun alSalirDevuelveLoPendiente() {
        val b = BorradorTextos("F1", m.ref, m.descripcion, m.progresiva)
        b.poner(ref = "Eje A zapata 3", descripcion = "vaciado")
        assertEquals(CambioFoto.Textos("Eje A zapata 3", "vaciado", ""), b.alSalir(m))
    }

    @Test fun nadaPendienteSiYaSeGuardoOEsOtraFoto() {
        val b = BorradorTextos("F1", m.ref, m.descripcion, m.progresiva)
        b.poner(ref = "Eje A  ")
        assertNull(b.alSalir(m)) // solo espacios: igual
        b.poner(ref = "Eje B")
        assertNull(b.alSalir(m.copy(ref = "Eje B")))
        assertNull(b.alSalir(m.copy(id = "F2")))
        assertNull(b.alSalir(null))
    }
}
