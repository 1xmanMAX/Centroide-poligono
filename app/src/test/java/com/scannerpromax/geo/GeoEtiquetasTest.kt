package com.scannerpromax.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** Etiquetas de una palabra (normalización, validación, archivar/renombrar/eliminar), ediciones del panel e ingesta nativa. */
class GeoEtiquetasTest {
    @Test fun normalizaAUnaPalabra() {
        assertEquals("MovTierras", Etiquetas.normalizar("mov tierras"))
        assertEquals("Nivelación", Etiquetas.normalizar("  nivelación "))
        assertEquals("Encofrado", Etiquetas.normalizar("#encofrado,"))
        assertEquals("Sub-base", Etiquetas.normalizar("sub-base"))
        assertEquals("MovimientoDeTierras", Etiquetas.normalizar("Movimiento de   tierras"))
        assertNull(Etiquetas.normalizar("   "))
        assertNull(Etiquetas.normalizar("#!?"))
        assertEquals(Etiquetas.MAX_LARGO, Etiquetas.normalizar("a".repeat(60))!!.length)
    }

    @Test fun claveIgnoraMayusculasYAcentos() {
        assertEquals(Etiquetas.clave("Nivelación"), Etiquetas.clave("NIVELACION"))
        assertTrue(Etiquetas.tiene(listOf("nivelacion"), "Nivelación"))
        assertFalse(Etiquetas.tiene(listOf("Encofrado"), "Nivelación"))
    }

    @Test fun validaSinRepetirNiVacia() {
        val lista = listOf(Etiqueta("Nivelación"), Etiqueta("Encofrado", archivada = true))
        assertTrue(Etiquetas.validar("nivelacion", lista) is Etiquetas.Validacion.Error)
        val arch = Etiquetas.validar("encofrado", lista) as Etiquetas.Validacion.Error
        assertTrue(arch.mensaje, arch.mensaje.contains("archivada"))
        assertTrue(Etiquetas.validar(" ", lista) is Etiquetas.Validacion.Error)
        assertEquals(Etiquetas.Validacion.Ok("MovTierras"), Etiquetas.validar("mov tierras", lista))
        // renombrar a sí misma (solo mayúsculas/acentos) se permite
        assertEquals(Etiquetas.Validacion.Ok("Nivelacion"), Etiquetas.validar("nivelacion", lista, excepto = "Nivelación"))
    }

    @Test fun crearArchivarRenombrarEliminarYOrdenar() {
        var l = Etiquetas.crear(emptyList(), "mov tierras")
        l = Etiquetas.crear(l, "Nivelación")
        l = Etiquetas.crear(l, "movtierras") // repetida: no se duplica
        assertEquals(listOf("MovTierras", "Nivelación"), l.map { it.nombre })
        l = Etiquetas.archivar(l, "movtierras", true)
        assertEquals(listOf("Nivelación"), Etiquetas.activas(l).map { it.nombre })
        l = Etiquetas.crear(l, "MovTierras") // crear una archivada la desarchiva
        assertEquals(2, Etiquetas.activas(l).size)
        l = Etiquetas.mover(l, "Nivelación", -1)
        assertEquals(listOf("Nivelación", "MovTierras"), l.map { it.nombre })
        assertEquals(l, Etiquetas.mover(l, "Nivelación", -1)) // ya es la primera
        l = Etiquetas.renombrar(l, "movtierras", "Excavación")
        assertEquals(listOf("Nivelación", "Excavación"), l.map { it.nombre })
        l = Etiquetas.eliminar(l, "NIVELACION")
        assertEquals(listOf("Excavación"), l.map { it.nombre })
    }

    @Test fun etiquetasDeLaFoto() {
        assertEquals(listOf("Excavación", "Otra"), Etiquetas.renombrarEnFoto(listOf("movtierras", "Otra", "Excavación"), "MovTierras", "Excavación"))
        assertEquals(listOf("Otra"), Etiquetas.quitarDeFoto(listOf("MovTierras", "Otra"), "movtierras"))
        assertEquals(listOf("A", "B"), Etiquetas.cambiarEnFoto(listOf("A", "C"), poner = listOf("b", "B"), quitar = listOf("c")).map { it.replaceFirstChar(Char::uppercase) })
    }

    @Test fun desdePartidasSoloLasNuevas() {
        val partidas = listOf(Partida("01.01", "Movimiento de tierras"), Partida("02.01", "Encofrado"), Partida("03"))
        assertEquals(listOf("MovimientoDeTierras", "03"), Etiquetas.desdePartidas(partidas, listOf(Etiqueta("encofrado"))))
    }

    private fun foto(etqs: List<String> = emptyList()) = GeoPhotoMeta(id = "F1", captureTimeMs = 0L, timeZoneId = "UTC", tzOffsetMinutes = 0, etiquetas = etqs, sinDatos = true)

    @Test fun cambiosDelPanelDejanLaFotoConDatos() {
        val m = foto(listOf("A"))
        val t = CambioFoto.Textos("  Eje 3 ", "detalle ", "0+120").aplicar(m)
        assertEquals("Eje 3", t.ref); assertEquals("detalle", t.descripcion); assertFalse(t.sinDatos)
        assertTrue(textosCambiados(m, "Eje 3", "", ""))
        assertFalse(textosCambiados(t, "Eje 3 ", " detalle", "0+120"))
        val inc = CambioFoto.Estado("I1").aplicar(m)
        assertEquals("I1", inc.incidenciaId); assertEquals(FaseIncidencia.SEGUIMIENTO, inc.fase)
        val normal = CambioFoto.Estado(null).aplicar(inc)
        assertNull(normal.incidenciaId); assertNull(normal.fase)
        assertEquals(FaseIncidencia.FIN, CambioFoto.Estado("I1", FaseIncidencia.FIN).aplicar(m).fase)
        assertEquals(listOf("A", "B"), CambioFoto.EtiquetasFoto(poner = listOf("B")).aplicar(m).etiquetas)
        assertNull(CambioFoto.Partida(" ").aplicar(m).partida)
    }

    @Test fun datosTecnicosFormateados() {
        val d = DatosTecnicos(
            "original.jpg", "/x", bytes = 4_876_000, ancho = 3000, alto = 4000, fabricante = "samsung", modelo = "SM-S928B",
            iso = 250, focalMm = 6.3, focal35Mm = 23, ev = 0.0, apertura = 1.7, exposicionS = 1 / 120.0,
        )
        assertEquals("4,65 MB | 3000x4000 | 12 MP", d.lineaTamano)
        assertEquals("ISO 250 | 23 mm | 0,0 ev | F1.7 | 1/120 s", d.lineaExposicion)
        assertEquals("Samsung SM-S928B", d.dispositivo)
        assertEquals("Galaxy S24", d.copy(fabricante = "Galaxy", modelo = "Galaxy S24").dispositivo)
        assertNull(DatosTecnicos("a.jpg", "", 10, 0, 0).lineaExposicion)
        assertEquals("2 s", DatosTecnicos.exposicion(2.0))
        assertEquals("2,1 MP", DatosTecnicos.mp(2_100_000))
    }

    @Test fun fechaLargaEnEspanol() {
        // 5/12/2026 13:07 en Lima (UTC−5)
        val ms = java.time.ZonedDateTime.of(2026, 12, 5, 13, 7, 0, 0, java.time.ZoneId.of("America/Lima")).toInstant().toEpochMilli()
        assertEquals("sábado, 5 de diciembre de 2026 · 1:07 p. m.", fechaLarga(ms, "America/Lima"))
    }

    private val tz = TimeZone.getTimeZone("America/Lima")
    private val t0 = 1_796_400_000_000L

    @Test fun ingestaNativaFechaDelExifOLaDeRetorno() {
        val launch = t0; val ret = t0 + 30_000
        // DateTimeOriginal coherente (dentro del intervalo) → se usa
        val dt = java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", java.util.Locale.US).apply { timeZone = tz }.format(java.util.Date(t0 + 10_000))
        val conExif = CaptureMerge.ingestaNativa(CameraExif(dateTimeOriginal = dt), launch, ret, tz, null, null)
        assertEquals(t0 + 10_000, conExif.captureMs); assertEquals("exif", conExif.fuenteHora)
        // sin EXIF → hora de retorno
        val sinExif = CaptureMerge.ingestaNativa(CameraExif(), launch, ret, tz, null, null)
        assertEquals(ret, sinExif.captureMs); assertEquals("app", sinExif.fuenteHora)
        assertNull(sinExif.fix); assertEquals("ninguno", sinExif.origenGps)
    }

    @Test fun ingestaNativaEligeLaMejorPosicion() {
        val ret = t0 + 20_000
        val app = GeoFix(-12.0, -77.0, accuracyM = 4f, provider = "gps", fixTimeUtcMs = ret)
        val camaraBuena = CameraExif(lat = -12.1, lon = -77.1, gpsAccuracyM = 2f, gpsTimeMs = ret)
        val r1 = CaptureMerge.ingestaNativa(camaraBuena, t0, ret, tz, launchFix = null, backFix = app)
        assertEquals("camara", r1.origenGps); assertEquals(-12.1, r1.fix!!.lat, 1e-9)
        // GPS del EXIF antiguo (de hace una hora) → no vale: se usa el de la app
        val camaraVieja = camaraBuena.copy(gpsTimeMs = ret - 3_600_000)
        val r2 = CaptureMerge.ingestaNativa(camaraVieja, t0, ret, tz, launchFix = app, backFix = null)
        assertEquals("app", r2.origenGps); assertEquals(-12.0, r2.fix!!.lat, 1e-9)
        // al abrir (±25 m) frente a al volver (±5 m): gana la más precisa
        val abrir = app.copy(accuracyM = 25f, fixTimeUtcMs = t0); val volver = app.copy(lat = -12.5, accuracyM = 5f)
        assertEquals(-12.5, CaptureMerge.ingestaNativa(CameraExif(), t0, ret, tz, abrir, volver).fix!!.lat, 1e-9)
    }
}
