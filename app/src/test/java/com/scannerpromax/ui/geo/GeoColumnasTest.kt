package com.scannerpromax.ui.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Columnas de la galería según el ANCHO real (teléfono, horizontal, tableta) y panel del visor al lado o debajo. */
class GeoColumnasTest {
    @Test fun enUnTelefonoNormalLaPreferenciaEsLiteral() {
        for (pref in GaleriaColumnas.MIN..GaleriaColumnas.MAX) assertEquals(pref, GaleriaColumnas.porAncho(400f, pref))
        assertEquals(4, GaleriaColumnas.porAncho(411f, 4))
    }

    @Test fun enHorizontalYTabletaHayMasColumnasDelMismoTamano() {
        assertEquals(8, GaleriaColumnas.porAncho(800f, 4)) // teléfono en horizontal
        assertEquals(12, GaleriaColumnas.porAncho(1200f, 4)) // tableta en horizontal
        // tope en pantallas muy anchas
        assertEquals(GaleriaColumnas.MAX_ANCHO, GaleriaColumnas.porAncho(3000f, 9))
        // nunca menos del mínimo (pantalla dividida estrecha)
        assertEquals(GaleriaColumnas.MIN, GaleriaColumnas.porAncho(200f, 3))
    }

    @Test fun anchosRarosYPreferenciasFueraDeRango() {
        assertEquals(4, GaleriaColumnas.porAncho(0f, 4))
        assertEquals(4, GaleriaColumnas.porAncho(Float.NaN, 4))
        assertEquals(GaleriaColumnas.MAX, GaleriaColumnas.porAncho(400f, 40))
        assertEquals(GaleriaColumnas.MIN, GaleriaColumnas.porAncho(400f, -2))
    }

    @Test fun panelDelVisorAlLadoEnHorizontalOTableta() {
        assertFalse(visorPanelLateral(411f, 890f)) // teléfono vertical: debajo
        assertTrue(visorPanelLateral(890f, 411f)) // teléfono horizontal: al lado
        assertTrue(visorPanelLateral(700f, 1000f)) // tableta vertical: al lado
    }
}
