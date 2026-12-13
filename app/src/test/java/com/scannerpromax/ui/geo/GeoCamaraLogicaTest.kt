package com.scannerpromax.ui.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Modo noche automático (entra, sale, sin parpadeos) y giro de los controles respecto a la pantalla. */
class GeoCamaraLogicaTest {
    private fun pasos(n: NocheAuto, desde: Long, hasta: Long, oscuro: Boolean, emitiendoDesde: Long? = 0L, forzada: Boolean = false, disponible: Boolean = true): Boolean {
        var t = desde; var r = n.noche
        while (t <= hasta) { r = n.paso(t, oscuro, emitiendoDesde, forzada, disponible); t += 500 }
        return r
    }

    @Test fun entraConOscuridadSostenidaYSaleConLuz() {
        val n = NocheAuto()
        assertTrue(pasos(n, 2_000, 6_000, oscuro = true))
        assertTrue(pasos(n, 6_500, 9_000, oscuro = false)) // aún no: 6 s de luz
        assertFalse(pasos(n, 9_500, 14_000, oscuro = false))
    }

    @Test fun noEntraConLosPrimerosCuadrosNiSinImagen() {
        val n = NocheAuto()
        assertFalse(pasos(n, 0, 10_000, oscuro = true, emitiendoDesde = null))
        assertFalse(pasos(n, 10_000, 11_500, oscuro = true, emitiendoDesde = 10_000))
    }

    @Test fun pausaTrasSalirYMaximoDeEntradas() {
        val n = NocheAuto()
        pasos(n, 2_000, 6_000, oscuro = true)
        pasos(n, 6_500, 14_000, oscuro = false)
        assertFalse(n.noche)
        assertFalse(pasos(n, 14_500, 30_000, oscuro = true)) // en pausa (30 s)
        assertTrue(pasos(n, 30_500, 50_000, oscuro = true))
    }

    @Test fun forzadaYNoDisponible() {
        assertTrue(NocheAuto().paso(0, false, null, forzada = true, disponible = true))
        assertFalse(NocheAuto().paso(0, true, 0, forzada = true, disponible = false))
    }

    @Test fun giroDeControlesRespectoALaPantalla() {
        // teléfono con la ventana en vertical: el giro del teléfono
        assertEquals(0, uiRotation(0, 0)); assertEquals(90, uiRotation(90, 0)); assertEquals(270, uiRotation(270, 0))
        // la ventana giró con el teléfono (Android 16 ignora el bloqueo): nada que girar
        assertEquals(0, uiRotation(90, 3)); assertEquals(0, uiRotation(270, 1)); assertEquals(0, uiRotation(180, 2))
        // tableta de natural horizontal forzada a vertical (ventana ROTATION_90 o 270) sostenida en horizontal natural
        assertEquals(90, uiRotation(0, 1)); assertEquals(270, uiRotation(0, 3))
    }
}
