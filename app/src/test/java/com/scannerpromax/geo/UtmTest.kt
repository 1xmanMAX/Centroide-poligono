package com.scannerpromax.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos

/**
 * UTM contra PROJ 9.8.1 (pyproj, «+proj=utm +zone=Z [+south] +datum=WGS84», algoritmo exacto de Poder/Engsager):
 * referencias generadas con scratchpad/utmref.py. Tolerancia 1 cm (lo pedido); en la práctica < 1 mm.
 */
class UtmTest {
    private data class P(val name: String, val lat: Double, val lon: Double, val zone: Int, val e: Double, val n: Double)

    private val refs = listOf(
        P("Lima Plaza de Armas", -12.045667, -77.030444, 18, 278962.4667, 8667578.9845),
        P("Cusco Plaza de Armas", -13.516667, -71.978333, 19, 177576.4479, 8503766.9194),
        P("Arequipa", -16.398889, -71.536944, 19, 229038.4878, 8185246.5211),
        P("Iquitos", -3.749167, -73.253611, 18, 693946.2342, 9585405.1457),
        P("Piura", -5.19449, -80.63282, 17, 540691.5341, 9425825.2053),
        P("Tumbes", -3.566944, -80.451389, 17, 560930.1279, 9605722.2558),
        P("Borde 17/18 lado 17", -6.5, -78.000001, 17, 831841.9004, 9280539.6849),
        P("Borde 17/18 lado 18", -6.5, -77.999999, 18, 168158.0996, 9280539.6849),
        P("Puno", -15.840221, -70.021881, 19, 390575.9132, 8248471.9850),
        P("Tacna", -18.013737, -70.251247, 19, 367541.4005, 8007847.3243),
        P("Huancayo", -12.065, -75.204853, 18, 477705.2024, 8666250.4441),
        P("Borde 18/19 lado 19", -12.0, -71.999999, 19, 173285.5176, 8671666.8177),
        P("Greenwich", 51.4778, -0.0015, 30, 708213.9506, 5707224.5426),
        P("Nueva York", 40.7128, -74.006, 18, 583959.3723, 4507350.9982),
        P("Sidney", -33.8688, 151.2093, 56, 334368.6336, 6250948.3454),
        P("Ecuador mer central", 0.0, -75.0, 18, 500000.0000, 0.0000),
        P("Tokio", 35.6762, 139.6503, 54, 377855.7760, 3948874.3922),
        P("Ushuaia", -54.8019, -68.303, 19, 544805.0975, 3927029.8847),
        P("Reikiavik", 64.1466, -21.9426, 27, 454138.3765, 7113689.8690),
        P("Bergen (zona 32V)", 60.39, 5.32, 32, 297230.2202, 6700510.1753),
        P("Svalbard (33X)", 78.22, 15.65, 33, 514813.5273, 8683004.1533),
    )

    @Test fun contraProjMenosDeUnCentimetro() {
        var worst = 0.0
        for (p in refs) {
            val u = Utm.fromLatLon(p.lat, p.lon)
            assertEquals(p.name, p.zone, u.zone)
            val err = maxOf(abs(u.easting - p.e), abs(u.northing - p.n))
            worst = maxOf(worst, err)
            assertTrue("${p.name}: error ${err * 1000} mm", err < 0.01)
        }
        println("UTM: error máximo frente a PROJ = %.3f mm".format(worst * 1000))
        // lo esperado de la serie de Krüger de 6.º orden: muy por debajo del milímetro
        assertTrue(worst < 0.001)
    }

    @Test fun zonasYBandasDelPeru() {
        assertEquals("18L", Utm.fromLatLon(-12.045667, -77.030444).zoneLabel)
        assertEquals("19L", Utm.fromLatLon(-13.516667, -71.978333).zoneLabel)
        assertEquals("17M", Utm.fromLatLon(-5.19449, -80.63282).zoneLabel)
        assertEquals("18M", Utm.fromLatLon(-3.749167, -73.253611).zoneLabel)
        assertEquals("19K", Utm.fromLatLon(-18.013737, -70.251247).zoneLabel)
        assertTrue(Utm.fromLatLon(-12.0, -77.0).south)
        assertEquals("18 Sur", Utm.fromLatLon(-12.0, -77.0).zoneHemisphere)
        assertEquals('C', Utm.bandOf(-80.0)); assertEquals('X', Utm.bandOf(84.0)); assertEquals('N', Utm.bandOf(0.0))
    }

    @Test fun zonaForzadaEnElBorde() {
        // un punto de la zona 17 expresado en la 18 (obra que cruza el borde)
        val u = Utm.fromLatLon(-6.5, -78.000001, forceZone = 18)
        assertEquals(18, u.zone)
        assertEquals(168158.0996, u.easting, 0.3) // el punto de la zona 18 está a 2e-6° (≈ 0,22 m) al este
        val (lat, lon) = Utm.toLatLon(18, true, u.easting, u.northing)
        assertEquals(-6.5, lat, 1e-9); assertEquals(-78.000001, lon, 1e-9)
    }

    @Test fun idaYVueltaSubmilimetrica() {
        var worst = 0.0
        var lat = -18.5
        while (lat <= 0.0) {
            var lon = -81.5
            while (lon <= -68.5) {
                val u = Utm.fromLatLon(lat, lon)
                val (la, lo) = Utm.toLatLon(u.zone, u.south, u.easting, u.northing)
                val dy = (la - lat) * 111_320.0
                val dx = (lo - lon) * 111_320.0 * cos(Math.toRadians(lat))
                worst = maxOf(worst, abs(dx), abs(dy))
                lon += 0.37
            }
            lat += 0.41
        }
        assertTrue("ida y vuelta: ${worst * 1000} mm", worst < 1e-4)
    }

    @Test fun lineaDelSello() {
        val u = UtmCoord(18, 'L', true, 279123.4, 8664321.49)
        assertEquals("UTM 18 Sur  E 279 123  N 8 664 321", u.stampLine())
        assertEquals("-12.046822, -77.042755  ·  12°02'48.6\"S 077°02'33.9\"W", LatLonFormat.stampCoords(-12.046822, -77.042755))
        assertEquals("0.000000, 1.500000  ·  00°00'00.0\"N 001°30'00.0\"E", LatLonFormat.stampCoords(0.0, 1.5))
        assertEquals("1 000 000", UtmCoord.groupThousands(1_000_000))
        assertEquals("999", UtmCoord.groupThousands(999))
    }

    @Test fun formatosLatLon() {
        assertEquals("-12.045667", LatLonFormat.decimal(-12.045667))
        assertEquals("12°02'44.4\"S", LatLonFormat.dms(-12.045667, isLat = true))
        assertEquals("77°01'49.6\"O", LatLonFormat.dms(-77.030444, isLat = false))
        assertEquals("0°00'00.0\"N", LatLonFormat.dms(0.0, isLat = true))
        // redondeo que arrastra a minutos: 59,99" → 1'00.0"
        assertEquals("1°01'00.0\"E", LatLonFormat.dms(1 + 0.999999 / 60.0, isLat = false))
    }
}
