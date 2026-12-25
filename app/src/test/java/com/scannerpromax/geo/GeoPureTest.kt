package com.scannerpromax.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

/** Teselas, XMP en segmentos JPEG, fusión con la cámara nativa, incidencias y líneas del sello (JVM pura). */
class GeoPureTest {
    private val lima: ZoneId = ZoneId.of("America/Lima")

    // ------------------------------------------------------------------ teselas

    @Test fun teselaDeReferencia() {
        // referencias calculadas aparte (fórmula de la wiki de OSM en Python): Múnich z=12 y Lima z=17
        assertEquals(Tile(12, 2179, 1421), TileMath.tileOf(48.1372, 11.5756, 12))
        val t = TileMath.tileOf(-12.045667, -77.030444, 17)
        assertEquals(Tile(17, 37490, 69954), t)
        val (x, y) = TileMath.worldPixel(-12.045667, -77.030444, 17)
        val (la, lo) = TileMath.latLonOfWorldPixel(x, y, 17)
        assertEquals(-12.045667, la, 1e-9); assertEquals(-77.030444, lo, 1e-9)
    }

    @Test fun pocasTeselasYMarcadorAlCentro() {
        val tiles = TileMath.tilesFor(-12.045667, -77.030444, 17, 300, 240)
        assertTrue("como mucho 2×2 teselas por foto: ${tiles.size}", tiles.size in 1..4)
        // las teselas cubren todo el mapa
        assertTrue(tiles.minOf { it.left } <= 0.0 && tiles.maxOf { it.left + 256 } >= 300.0)
        assertTrue(tiles.minOf { it.top } <= 0.0 && tiles.maxOf { it.top + 256 } >= 240.0)
        val (mx, my) = TileMath.markerPosition(-12.045667, -77.030444, 17, 300, 240, -12.045667, -77.030444)
        assertEquals(150.0, mx, 1e-9); assertEquals(120.0, my, 1e-9)
        // un punto 100 m al norte queda encima del centro, a 100 / metros-por-píxel
        val north = -12.045667 + 100 / 111_320.0
        val (_, ny) = TileMath.markerPosition(-12.045667, -77.030444, 17, 300, 240, north, -77.030444)
        assertEquals(120.0 - 100 / TileMath.metersPerPixel(-12.045667, 17), ny, 0.5)
        // antimeridiano: x se envuelve
        val wrap = TileMath.tilesFor(0.0, 179.9999, 3, 300, 240)
        assertTrue(wrap.any { it.tile.x == 0 } && wrap.any { it.tile.x == 7 })
    }

    // ------------------------------------------------------------------ XMP

    private fun fakeJpeg(withExif: Boolean): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        // APP0 JFIF
        val jfif = "JFIF\u0000\u0001\u0001\u0000\u0000\u0001\u0000\u0001\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
        out.write(byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0, (jfif.size + 2).toByte())); out.write(jfif)
        if (withExif) {
            val exif = "Exif\u0000\u0000MM\u0000*".toByteArray(Charsets.ISO_8859_1)
            out.write(byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, (exif.size + 2).toByte())); out.write(exif)
        }
        // DQT ficticio + SOS + datos + EOI
        out.write(byteArrayOf(0xFF.toByte(), 0xDB.toByte(), 0, 4, 1, 2))
        out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0, 2, 9, 8, 7, 6, 0xFF.toByte(), 0xD9.toByte()))
        return out.toByteArray()
    }

    @Test fun xmpIdaYVueltaConAcentosYSinTocarLaImagen() {
        val x = GeoXmp(
            title = "F0012 · 02.01.03", description = "Vaciado de concreto en zapata Z-3; «lluvia» & barro\nSegunda línea",
            credit = "Municipalidad Distrital de Ñuñoa", utmZone = "18L (18 Sur)", utmEasting = 278962.4667, utmNorthing = 8667578.9845,
            accuracyM = 3.5f, project = "Mejoramiento vial <Jr. Lima>", ref = "Eje A-3", partida = "02.01.03",
            photoNumber = "F0012", incident = "INC-001 Lluvia", phase = "INICIO", progresiva = "0+120",
            detailedDescription = "Vaciado de concreto en zapata Z-3; «lluvia» & barro\nSegunda línea",
        )
        val jpeg = fakeJpeg(withExif = true)
        val w1 = JpegXmp.write(jpeg, Xmp.build(x))
        val back = Xmp.parse(JpegXmp.read(w1)!!)
        assertEquals(x.copy(datum = "WGS84"), back.copy(captureTime = "", gnssTime = "", address = "", mapState = "", tags = ""))
        // sustituir: un solo XMP
        val w2 = JpegXmp.write(w1, Xmp.build(x.copy(description = "otra")))
        assertEquals("otra", Xmp.parse(JpegXmp.read(w2)!!).description)
        assertEquals(1, Regex("http://ns.adobe.com/xap/1.0/").findAll(String(w2, Charsets.ISO_8859_1)).count())
        // los datos de la imagen (desde SOS) intactos, el XMP va tras el EXIF
        val sos = { b: ByteArray -> b.copyOfRange(b.size - 10, b.size) }
        assertTrue(sos(jpeg).contentEquals(sos(w2)))
        val s = String(w2, Charsets.ISO_8859_1)
        assertTrue(s.indexOf("Exif") < s.indexOf("http://ns.adobe.com/xap"))
        assertNull(JpegXmp.read(jpeg))
    }

    // ------------------------------------------------------------------ cámara nativa

    @Test fun horaDeLaCamaraSiEsCoherente() {
        val tz = TimeZone.getTimeZone("America/Lima")
        val t = CaptureMerge.parseExifTime("2026:12:01 10:15:32", "-05:00", "123", tz)!!
        assertEquals(java.time.ZonedDateTime.of(2026, 12, 1, 15, 15, 32, 123_000_000, ZoneId.of("UTC")).toInstant().toEpochMilli(), t)
        // sin OffsetTime: zona del teléfono
        assertEquals(t - 123, CaptureMerge.parseExifTime("2026:12:01 10:15:32", null, null, tz))
        val exif = CameraExif(dateTimeOriginal = "2026:12:01 10:15:32", offsetTimeOriginal = "-05:00", subSecTimeOriginal = "123")
        assertEquals(t to "exif", CaptureMerge.captureTime(exif, launchMs = t - 20_000, returnMs = t + 5_000, tz = tz))
        // reloj de la cámara desfasado (fuera del intervalo ± 2 min): manda la hora de regreso
        assertEquals(t + 600_000L to "app", CaptureMerge.captureTime(exif, launchMs = t + 590_000, returnMs = t + 600_000, tz = tz))
        assertEquals(t to "app", CaptureMerge.captureTime(CameraExif(), t - 1000, t, tz))
        assertEquals(-300, CaptureMerge.parseOffset("-05:00")); assertEquals(330, CaptureMerge.parseOffset("+05:30"))
        assertEquals(
            java.time.ZonedDateTime.of(2026, 12, 1, 15, 4, 32, 500_000_000, ZoneId.of("UTC")).toInstant().toEpochMilli(),
            CaptureMerge.parseGpsTime("2026:12:01", "15/1,4/1,32500/1000"),
        )
    }

    @Test fun mejorPosicion() {
        val now = 1_800_000_000_000L
        val app = GeoFix(-12.0, -77.0, accuracyM = 4f, fixTimeUtcMs = now - 3_000)
        val camExif = CaptureMerge.exifFix(CameraExif(lat = -12.0001, lon = -77.0001, gpsTimeMs = now))!!
        val stale = GeoFix(-12.1, -77.1, accuracyM = 3f, fixTimeUtcMs = now - 3_600_000, lastKnown = true)
        assertEquals(app, CaptureMerge.chooseFix(listOf(camExif, app, stale), now))
        // sin la de la app: la de la cámara (sin precisión conocida) antes que una vieja
        assertEquals(camExif, CaptureMerge.chooseFix(listOf(null, camExif, stale), now))
        assertEquals("exif", camExif.provider)
        assertNull(CaptureMerge.exifFix(CameraExif(lat = 0.0, lon = 0.0)))
        assertNull(CaptureMerge.chooseFix(listOf(null, null), now))
    }

    // ------------------------------------------------------------------ incidencias y periodos

    private fun ms(y: Int, m: Int, d: Int, h: Int = 10) = java.time.ZonedDateTime.of(y, m, d, h, 0, 0, 0, lima).toInstant().toEpochMilli()

    @Test fun duracionDeIncidencias() {
        val i = Incidencia("a", 1, TipoIncidencia.LLUVIA, listOf("02.01"), "Lluvia intensa", ms(2026, 11, 3), ms(2026, 11, 5, 18))
        assertEquals("INC-001", i.codigo)
        assertEquals(3L, i.dias(zone = lima))
        assertFalse(i.abierta)
        val open = i.copy(finMs = null)
        assertTrue(open.abierta)
        assertEquals(10L, open.dias(ms(2026, 11, 12), lima))
        assertEquals(1L, i.copy(finMs = ms(2026, 11, 3, 11)).dias(zone = lima))
        val nov = Periodo("M2026-11", "Noviembre 2026", LocalDate.of(2026, 11, 1).toEpochDay(), LocalDate.of(2026, 11, 30).toEpochDay())
        assertTrue(i.solapa(nov.desdeDia, nov.hastaDia, lima))
        assertFalse(i.solapa(LocalDate.of(2026, 12, 1).toEpochDay(), LocalDate.of(2026, 12, 31).toEpochDay(), lima))
        assertTrue(open.solapa(LocalDate.of(2027, 1, 1).toEpochDay(), LocalDate.of(2027, 1, 31).toEpochDay(), lima))
        assertTrue(nov.contiene(ms(2026, 11, 30, 23), lima)); assertFalse(nov.contiene(ms(2026, 12, 1, 0), lima))
    }

    // ------------------------------------------------------------------ sello

    private fun meta(desc: String) = GeoPhotoMeta(
        id = "f", proyectoId = "p", numero = 12, captureTimeMs = ms(2026, 11, 3), timeZoneId = "America/Lima", tzOffsetMinutes = -300,
        fix = GeoFix(-12.045667, -77.030444, 154.0, 3.6f), partida = "02.01.03", ref = "Eje A-3", descripcion = desc,
        progresiva = "0+120", incidenciaId = "i", fase = FaseIncidencia.INICIO,
    )

    @Test fun selloSoloMapaUtmFechaYLugar() {
        val p = Proyecto("p", "Mejoramiento Jr. Lima", entidad = "Municipalidad de Lima", ubicacion = "Cercado de Lima, Lima")
        val secret = "DESCRIPCION-OCULTA-123"
        val lines = StampRenderer.lines(meta(secret), p)
        val text = lines.joinToString("\n") { it.text }
        assertEquals(listOf("03/11/2026 10:00:00 (UTC−05:00)", "UTM 18 Sur  E 278 962  N 8 667 579  WGS84", "-12.045667, -77.030444  ·  12°02'44.4\"S 077°01'49.6\"W", "Cercado de Lima, Lima"), lines.map { it.text })
        // nada de la obra en la foto: ni descripción, ni proyecto, ni partida, ni N°, ni incidencia, ni progresiva
        for (hidden in listOf(secret, "Mejoramiento", "02.01.03", "F0012", "INC-", "Eje A-3", "0+120", "Municipalidad")) assertFalse(hidden, text.contains(hidden))
        // con dirección del geocodificador, se usa esa
        assertEquals("Jr. de la Unión 300, Lima", StampRenderer.lines(meta(secret).copy(address = "Jr. de la Unión 300, Lima"), p).last().text)
        // campos configurables
        val off = p.copy(stamp = StampConfig(fields = StampFields(utm = false, coords = false, location = false)))
        assertEquals(listOf("03/11/2026 10:00:00 (UTC−05:00)"), StampRenderer.lines(meta(secret), off).map { it.text })
        assertEquals("Sin ubicación GPS", StampRenderer.lines(meta(secret).copy(fix = null), null)[1].text)
        assertEquals("SO", StampRenderer.cardinal(225f)); assertEquals("N", StampRenderer.cardinal(359f))
    }

    @Test fun metadatosLlevanLaDescripcionOculta() {
        val inc = Incidencia("i", 1, TipoIncidencia.LLUVIA, inicioMs = ms(2026, 11, 3))
        val x = GeoMetadata.xmpFor(meta("Descripción detallada ñ"), inc)
        assertEquals("Descripción detallada ñ", x.description)
        assertEquals("F0012 · 02.01.03 · Eje A-3 · INC-001 INICIO", x.title)
        assertEquals("18L (18 Sur)", x.utmZone)
        assertEquals("Descripcion detallada n", GeoMetadata.ascii("Descripción detallada ñ"))
        assertNotNull(x.utmEasting)
        val p = Proyecto("p", "Obra", cui = "2501234", partidas = listOf(Partida("02.01.03", "Concreto en zapatas")))
        val full = GeoMetadata.xmpFor(meta("d"), inc.copy(partidas = listOf("02.01.03"), descripcion = "Lluvia"), p)
        assertEquals("Concreto en zapatas", full.extra["PartidaName"]); assertEquals("12", full.extra["Sequence"])
        assertEquals("2026-11-03", full.extra["IncidentStart"]); assertEquals("en curso", full.extra["IncidentEnd"])
        assertEquals("2501234", full.extra["Cui"])
        // el mapa extra sobrevive a la ida y vuelta del XMP
        assertEquals(full.extra, Xmp.parse(Xmp.build(full)).extra)
        val uc = GeoMetadata.userComment(meta("Detalle"), inc, p)
        assertTrue(uc, uc.contains("Partida: 02.01.03 Concreto en zapatas") && uc.contains("Incidencia: INC-001 Lluvia INICIO") && uc.contains("Descripcion: Detalle"))
    }
}
