package com.scannerpromax.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Filtro de posiciones: ventana, saltos, promedio con el teléfono quieto y ubicación simulada. */
class FiltroGpsTest {
    private val lat0 = -12.045667
    private val lon0 = -77.030444
    /** [dn] metros al norte. */
    private fun gps(t: Long, acc: Float, dn: Double = 0.0, mock: Boolean = false, provider: String = "gps") =
        MuestraGps(lat0 + dn / 111_320.0, lon0, acc, t, provider, mock)

    @Test fun ventanaEligeLaMasPrecisaAunqueNoSeaLaUltima() {
        val f = FiltroGps()
        f.add(gps(1_000, 4f))
        f.add(gps(2_000, 45f, dn = 3.0))
        val p = f.mejor(3_000)!!
        assertEquals(4f, p.base.acc)
    }

    @Test fun laAntiguedadPesa() {
        val f = FiltroGps()
        f.add(gps(0, 5f))
        f.add(gps(9_000, 8f, dn = 2.0))
        // la de ±5 m tiene 9,5 s (5+9,5) frente a ±8 m de 0,5 s (8+0,5)
        assertEquals(8f, f.mejor(9_500)!!.base.acc)
    }

    @Test fun descartaUnSaltoAisladoYAceptaUnDesplazamientoConfirmado() {
        val f = FiltroGps()
        f.add(gps(0, 5f)); f.add(gps(1_000, 5f, dn = 1.0))
        // 2 km en 1 s: salto
        assertFalse(f.add(gps(2_000, 5f, dn = 2_000.0)))
        assertEquals(1, f.descartadas)
        assertTrue(FiltroGps.distanciaM(lat0, lon0, f.mejor(2_500)!!.lat, lon0) < 10)
        // otra lejos del salto, coherente con él: ahora sí (p. ej. tras salir de un túnel con un fix malo antes)
        val f2 = FiltroGps()
        f2.add(gps(0, 5f))
        assertFalse(f2.add(gps(1_000, 5f, dn = 500.0)))
        assertTrue(f2.add(gps(2_000, 5f, dn = 502.0)))
        assertTrue(FiltroGps.distanciaM(lat0, lon0, f2.mejor(2_500)!!.lat, lon0) > 490)
    }

    @Test fun unMovimientoNormalNoEsSalto() {
        val f = FiltroGps()
        f.add(gps(0, 5f))
        assertTrue(f.add(gps(10_000, 5f, dn = 150.0))) // 15 m/s en coche
    }

    @Test fun quietoPromediaYMejoraLaPrecision() {
        val f = FiltroGps()
        f.add(gps(0, 6f, dn = 1.5)); f.add(gps(1_000, 6f, dn = -1.5)); f.add(gps(2_000, 6f, dn = 0.5)); f.add(gps(3_000, 6f, dn = -0.5))
        val p = f.mejor(3_500)!!
        assertEquals(4, p.promediadas)
        assertTrue(p.accuracyM!! < 6f)
        assertTrue(FiltroGps.distanciaM(lat0, lon0, p.lat, p.lon) < 1.0)
    }

    @Test fun enMovimientoNoPromedia() {
        val f = FiltroGps()
        f.add(gps(0, 3f)); f.add(gps(1_000, 3f, dn = 10.0)); f.add(gps(2_000, 3f, dn = 20.0))
        assertEquals(1, f.mejor(2_200)!!.promediadas)
    }

    @Test fun simuladaQuedaMarcada() {
        val f = FiltroGps()
        f.add(gps(0, 3f, mock = true))
        assertTrue(f.mejor(500)!!.mock)
    }

    @Test fun gpsAntiguoCedeALaRedYSinNadaNull() {
        val f = FiltroGps()
        f.add(gps(0, 5f))
        f.add(gps(1_000, 30f, provider = "network"))
        assertEquals("network", f.mejor(12_000)!!.base.provider)
        assertNull(f.mejor(60_000))
        assertNotNull(FiltroGps().apply { add(gps(0, 5f)) }.mejor(0))
    }
}
