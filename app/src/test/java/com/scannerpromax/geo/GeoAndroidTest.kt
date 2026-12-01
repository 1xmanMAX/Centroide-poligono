package com.scannerpromax.geo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import java.util.zip.ZipFile
import kotlin.math.abs

/** EXIF/XMP reales, sello en píxeles, almacén (cámara nativa → foto) y ZIP de exportación. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class GeoAndroidTest {
    @get:Rule val tmp = TemporaryFolder()
    private val lima = ZoneId.of("America/Lima")

    private fun photo(w: Int, h: Int, file: File? = null): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(120, 160, 90))
        c.drawRect(0f, 0f, w / 2f, h / 2f, Paint().apply { color = Color.rgb(200, 120, 60) })
        file?.outputStream()?.use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return b
    }

    private fun ms(y: Int, m: Int, d: Int, h: Int = 10) = java.time.ZonedDateTime.of(y, m, d, h, 0, 0, 0, lima).toInstant().toEpochMilli()

    private fun meta(desc: String = "Detalle oculto: vaciado de zapata Z-3, ñandú «bien»") = GeoPhotoMeta(
        id = "f", proyectoId = "p", numero = 7, captureTimeMs = ms(2026, 11, 3) + 456, timeZoneId = "America/Lima", tzOffsetMinutes = -300,
        gnssTimeMs = ms(2026, 11, 3) + 400, fix = GeoFix(-12.045667, -77.030444, 154.2, 3.6f, fixTimeUtcMs = ms(2026, 11, 3), satellitesUsed = 9),
        headingDeg = 245.5f, partida = "02.01.03", ref = "Eje A-3", descripcion = desc, institution = "Municipalidad de Ñuñoa", project = "Obra vial",
    )

    // ------------------------------------------------------------------ EXIF + XMP

    @Test fun exifYXmpIdaYVuelta() {
        val f = tmp.newFile("a.jpg")
        photo(640, 480, f).recycle()
        val m = meta()
        GeoMetadata.write(f, m, normalizeOrientation = true)
        val e = ExifInterface(f.absolutePath)
        val ll = e.latLong!!
        assertEquals(-12.045667, ll[0], 1e-6); assertEquals(-77.030444, ll[1], 1e-6)
        assertEquals(154.2, e.getAltitude(0.0), 0.01)
        assertEquals("2026:11:03 10:00:00", e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals("-05:00", e.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
        assertEquals("456", e.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL))
        assertEquals("WGS-84", e.getAttribute(ExifInterface.TAG_GPS_MAP_DATUM))
        assertEquals("2026:11:03", e.getAttribute(ExifInterface.TAG_GPS_DATESTAMP))
        assertEquals(245.5, e.getAttributeDouble(ExifInterface.TAG_GPS_IMG_DIRECTION, 0.0), 0.01)
        assertEquals("T", e.getAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF))
        assertEquals("F0007 · 02.01.03 · Eje A-3".let(GeoMetadata::ascii), e.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION))
        assertTrue(e.getAttribute(ExifInterface.TAG_USER_COMMENT)!!.contains("Detalle oculto"))
        assertEquals("Municipalidad de Nunoa", e.getAttribute(ExifInterface.TAG_ARTIST))
        assertEquals(3.6, e.getAttributeDouble(ExifInterface.TAG_GPS_H_POSITIONING_ERROR, 0.0), 0.01)
        val x = GeoMetadata.readXmp(f)!!
        assertEquals(m.descripcion, x.description)
        assertEquals(m.descripcion, x.detailedDescription)
        assertEquals("18L (18 Sur)", x.utmZone)
        assertEquals(278962.4667, x.utmEasting!!, 0.01)
        assertEquals("Municipalidad de Ñuñoa", x.credit)
        assertEquals("02.01.03", x.partida)
        // editar la descripción: se reescriben EXIF y XMP, sigue habiendo un solo XMP y el EXIF no se pierde
        GeoMetadata.write(f, m.copy(descripcion = "Nueva descripción"), normalizeOrientation = true)
        assertEquals("Nueva descripción", GeoMetadata.readXmp(f)!!.description)
        assertEquals(-12.045667, ExifInterface(f.absolutePath).latLong!![0], 1e-6)
        assertEquals(1, Regex("http://ns.adobe.com/xap/1.0/").findAll(String(f.readBytes(), Charsets.ISO_8859_1)).count())
        // la imagen sigue siendo legible
        assertEquals(640, android.graphics.BitmapFactory.decodeFile(f.absolutePath).width)
    }

    // ------------------------------------------------------------------ sello

    private val tileColor = Color.rgb(30, 90, 220)
    private val tiles = TileSource { Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(tileColor) } }

    private fun near(c: Int, r: Int, g: Int, b: Int, tol: Int = 40) =
        abs(Color.red(c) - r) < tol && abs(Color.green(c) - g) < tol && abs(Color.blue(c) - b) < tol

    @Test fun selloEnVariasResoluciones() {
        val logo = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val p = Proyecto("p", "Obra vial", logos = listOf("x"))
        for ((w, h) in listOf(640 to 480, 1200 to 1600, 4000 to 3000)) {
            val src = photo(w, h)
            val (out, state) = StampRenderer.render(src, meta(), p, listOf(logo), tiles)
            val lay = StampRenderer.layout(w, h, p.stamp, true, 2f)
            assertEquals(MapState.OK, state)
            assertEquals(w, out.width); assertEquals(h, out.height)
            // franja: ~22 % del lado corto
            assertEquals(StampRenderer.BAND_UNITS / 100f * minOf(w, h), lay.band.height().toFloat(), 2f)
            // arriba la foto no cambia
            assertTrue(near(out.getPixel(5, 5), 200, 120, 60, 3))
            // mapa con el color de las teselas (lejos del alfiler y de la atribución)
            val m = lay.map!!
            assertTrue(near(out.getPixel(m.left + m.width() / 8, m.top + m.height() / 8), 30, 90, 220))
            // alfiler rojo sobre el centro del mapa (cabeza del alfiler, por encima del punto)
            // (el mapa se dibuja con su propia unidad: 1 % de su lado corto)
            val mu = minOf(m.width(), m.height()) / 100f
            assertTrue(near(out.getPixel(m.centerX() + (mu * 3f).toInt(), m.centerY() - (mu * 11f).toInt()), 229, 57, 53, 60))
            val u = lay.unit
            // logo a la derecha
            val l = lay.logo!!
            assertTrue(l.right <= w && l.left > m.right)
            assertTrue(near(out.getPixel(l.centerX(), l.centerY()), 255, 0, 0))
            // texto legible: letra principal ≥ 3,3 % del lado corto (≥ 15 px en 480 px)
            assertTrue(3.3f * u >= 15f)
            // hay texto claro sobre el fondo oscuro de la franja
            var light = 0
            for (y in lay.text.top until lay.text.bottom step 2) for (x in lay.text.left until lay.text.right step 2) {
                if (Color.red(out.getPixel(x, y)) > 200) light++
            }
            assertTrue("texto en ${w}x$h: $light", light > 50)
            out.recycle(); src.recycle()
        }
    }

    @Test fun selloDebajoYSinConexion() {
        val src = photo(800, 600)
        val p = Proyecto("p", "Obra", stamp = StampConfig(placement = StampPlacement.BELOW))
        val (out, state) = StampRenderer.render(src, meta(), p, emptyList(), TileSource { null })
        assertEquals(MapState.OFFLINE, state)
        val band = (StampRenderer.BAND_UNITS / 100f * 600).toInt()
        assertTrue(abs(600 + band - out.height) <= 1)
        // la foto entera se conserva (la franja va debajo)
        assertTrue(near(out.getPixel(10, 590), 120, 160, 90, 3))
        // panel sin conexión (azul oscuro) en lugar del mapa
        val lay = StampRenderer.layout(800, 600, p.stamp, true, null)
        assertTrue(near(out.getPixel(lay.map!!.left + 4, lay.map!!.top + lay.map!!.height() / 3), 0x1F, 0x2A, 0x33, 25))
    }

    // ------------------------------------------------------------------ almacén + cámara nativa + ZIP

    @Test fun camaraNativaAlmacenYZip() = runBlocking {
        val prevTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Lima")) // el teléfono está en Perú
        try { almacenYZip() } finally { TimeZone.setDefault(prevTz) }
    }

    private suspend fun almacenYZip() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val store = GeoPhotoStore(ctx)
        store.tiles.offlineOnly = true // en los tests nunca se piden teselas a OSM
        val p = store.createProject("Mejoramiento del Jr. Lima")
        store.updateProject(p.id) {
            it.copy(entidad = "Municipalidad", cui = "2501234", partidas = listOf(Partida("02.01.03", "Concreto en zapatas"), Partida("03.01", "Encofrado")))
        }
        store.addMonth(p.id, java.time.YearMonth.of(2026, 11))

        // «foto de la cámara del teléfono» con su EXIF (hora local con desfase y GPS propio, peor que el de la app)
        val shot = store.newShotFile()
        photo(1600, 1200, shot).recycle()
        val t0 = ms(2026, 11, 3)
        ExifInterface(shot.absolutePath).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:11:03 10:00:05")
            setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "-05:00")
            setAttribute(ExifInterface.TAG_MAKE, "Fabricante")
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            setLatLong(-12.0458, -77.0305)
            saveAttributes()
        }
        val camExif = CaptureMerge.read(shot)
        val (time, src) = CaptureMerge.captureTime(camExif, t0 - 10_000, t0 + 30_000, TimeZone.getTimeZone("America/Lima"))
        assertEquals("exif", src); assertEquals(t0 + 5_000, time)
        val appFix = GeoFix(-12.045667, -77.030444, 150.0, 4f, fixTimeUtcMs = t0 + 4_000)
        val fix = CaptureMerge.chooseFix(listOf(CaptureMerge.exifFix(camExif), appFix), time)
        assertEquals(appFix, fix)
        val inc = store.createIncident(p.id, TipoIncidencia.LLUVIA, listOf("02.01.03"), "Lluvia intensa", t0)
        val m1 = store.addPhoto(p.id, shot, CaptureContext(fix, 245f, 120L, time, partida = "02.01.03", ref = "Eje A-3", descripcion = "Oculta 1"))
        assertEquals(1, m1.numero)
        assertFalse(shot.exists())
        val orig = store.originalFile(m1); val st = store.stampedFile(m1)
        assertTrue(orig.isFile && st.isFile)
        assertEquals(MapState.OFFLINE, m1.mapState)
        assertEquals("Fabricante", ExifInterface(st.absolutePath).getAttribute(ExifInterface.TAG_MAKE))
        assertEquals("Oculta 1", GeoMetadata.readXmp(orig)!!.description)
        assertEquals("Oculta 1", GeoMetadata.readXmp(st)!!.description)
        assertEquals(-12.045667, ExifInterface(orig.absolutePath).latLong!![0], 1e-6)

        // foto de la incidencia (INICIO) y otra sin partida
        val s2 = store.newShotFile(); photo(800, 600, s2).recycle()
        val m2 = store.addPhoto(p.id, s2, CaptureContext(fix, null, null, t0 + 3_600_000, incidenciaId = inc.id, fase = FaseIncidencia.INICIO, descripcion = "Charcos"))
        val s3 = store.newShotFile(); photo(800, 600, s3).recycle()
        store.addPhoto(p.id, s3, CaptureContext(null, null, null, ms(2026, 12, 2)))
        store.updateIncident(p.id, inc.id) { it.copy(finMs = t0 + 2 * 86_400_000L) }

        // edición posterior: descripción oculta + volver a estampar
        val edited = store.updatePhoto(p.id, m1.id, restampToo = true) { it.copy(descripcion = "Descripción detallada nueva", ref = "Eje B-1") }!!
        assertEquals("Descripción detallada nueva", GeoMetadata.readXmp(store.stampedFile(edited))!!.description)
        assertEquals("Eje B-1", GeoMetadata.readXmp(store.originalFile(edited))!!.ref)

        // base de datos persistida: se relee igual
        val again = GeoPhotoStore(ctx).db(p.id)!!
        assertEquals(3, again.fotos.size); assertEquals(1, again.incidencias.size)

        // ZIP de noviembre, ambas variantes
        val db = store.db(p.id)!!
        val nov = db.proyecto.periodos.single()
        val zipFile = tmp.newFile("x.zip")
        val rows = store.export(p.id, ExportRange.of(nov), ExportVariant.BOTH, paraIa = true, out = zipFile)
        assertEquals(2, rows.size) // la de diciembre queda fuera
        ZipFile(zipFile).use { z ->
            val names = z.entries().toList().map { it.name }
            val root = "Mejoramiento del Jr. Lima - Noviembre 2026/"
            assertTrue(names.toString(), names.contains(root + "Con etiqueta/Fotos/02.01.03 Concreto en zapatas/20261103_F0001_02.01.03.jpg"))
            assertTrue(names.toString(), names.contains(root + "Sin etiqueta/Fotos/02.01.03 Concreto en zapatas/20261103_F0001_02.01.03.jpg"))
            assertTrue(names.toString(), names.contains(root + "Con etiqueta/Incidencias/INC-001 Lluvia (2026-11-03 a 2026-11-05)/20261103_F0002_INC-001-INICIO.jpg"))
            listOf("indice_fotos.csv", "incidencias.csv", "indice.xlsx", "puntos.kmz", "manifiesto.json", "LEEME_PARA_IA.md", "para_ia/F0001.jpg", "para_ia/F0002.jpg")
                .forEach { assertTrue(it, names.contains(root + it)) }
            // copia para la IA: ≤ 1600 px y con los mismos metadatos
            val ia = tmp.newFile("ia.jpg"); ia.writeBytes(z.getInputStream(z.getEntry(root + "para_ia/F0001.jpg")).readBytes())
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(ia.absolutePath, o)
            assertEquals(1600, maxOf(o.outWidth, o.outHeight))
            assertEquals("Descripción detallada nueva", GeoMetadata.readXmp(ia)!!.description)
            assertEquals(-12.045667, ExifInterface(ia.absolutePath).latLong!![0], 1e-6)
            // manifiesto
            val man = kotlinx.serialization.json.Json.parseToJsonElement(String(z.getInputStream(z.getEntry(root + "manifiesto.json")).readBytes(), Charsets.UTF_8)) as kotlinx.serialization.json.JsonObject
            assertEquals("1", man["schema_version"].toString())
            val fotos = man["fotos"] as kotlinx.serialization.json.JsonArray
            assertEquals(2, fotos.size)
            val f1 = fotos[0].toString()
            assertTrue(f1, f1.contains("\"descripcion_detallada\":\"Descripción detallada nueva\"") && f1.contains("\"utm_zona\":\"18L\"") &&
                f1.contains("\"fecha_hora\":\"2026-11-03T10:00:05.000-05:00\"") && f1.contains("\"nombre\":\"Concreto en zapatas\"") &&
                f1.contains("\"para_ia\":\"para_ia/F0001.jpg\""))
            val incs = man["incidencias"].toString()
            assertTrue(incs, incs.contains("\"id\":\"INC-001\"") && incs.contains("\"dias\":3") && incs.contains("\"fase\":\"INICIO\""))
            val leeme = String(z.getInputStream(z.getEntry(root + "LEEME_PARA_IA.md")).readBytes(), Charsets.UTF_8)
            assertTrue(leeme.contains("NO inventes datos") && leeme.contains("manifiesto.json"))
            // KMZ = zip con doc.kml
            val kmzF = tmp.newFile("p.kmz"); kmzF.writeBytes(z.getInputStream(z.getEntry(root + "puntos.kmz")).readBytes())
            val kml = ZipFile(kmzF).use { k -> String(k.getInputStream(k.getEntry("doc.kml")).readBytes(), Charsets.UTF_8) }
            // los archivos van byte a byte (con metadatos)
            val e = z.getEntry(root + "Sin etiqueta/Fotos/02.01.03 Concreto en zapatas/20261103_F0001_02.01.03.jpg")
            assertTrue(z.getInputStream(e).readBytes().contentEquals(store.originalFile(edited).readBytes()))
            val csv = String(z.getInputStream(z.getEntry(root + "indice_fotos.csv")).readBytes(), Charsets.UTF_8)
            assertTrue(csv.startsWith("﻿N°;Archivo;Fecha y hora;Zona UTM"))
            assertTrue(csv.contains("Descripción detallada nueva"))
            assertTrue(csv.contains("18L (18 Sur);278962.47;8667578.98"))
            val incCsv = String(z.getInputStream(z.getEntry(root + "incidencias.csv")).readBytes(), Charsets.UTF_8)
            assertTrue(incCsv, incCsv.contains("INC-001;Lluvia;2026-11-03;2026-11-05;3;Cerrada;02.01.03;Lluvia intensa;F0002 (INICIO)"))
            assertTrue(kml.contains("<coordinates>-77.0304440,-12.0456670,150.0</coordinates>"))
            // .xlsx válido: zip con hoja de fotos y la descripción en una celda
            val xlsx = tmp.newFile("i.xlsx"); xlsx.writeBytes(z.getInputStream(z.getEntry(root + "indice.xlsx")).readBytes())
            ZipFile(xlsx).use { x ->
                val sheet = String(x.getInputStream(x.getEntry("xl/worksheets/sheet1.xml")).readBytes(), Charsets.UTF_8)
                assertTrue(sheet.contains("Descripción detallada nueva"))
                assertNotNull(x.getEntry("xl/workbook.xml")); assertNotNull(x.getEntry("[Content_Types].xml"))
                // el XML de las hojas está bien formado
                javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(x.getInputStream(x.getEntry("xl/worksheets/sheet2.xml")))
            }
        }
        val range = ExportRange("Diciembre", LocalDate.of(2026, 12, 1).toEpochDay(), LocalDate.of(2026, 12, 31).toEpochDay())
        assertEquals(1, GeoExport.photosIn(store.db(p.id)!!, range, lima).size)
        assertTrue(GeoExport.incidentsIn(store.db(p.id)!!, range, lima).isEmpty())
        store.deleteProject(p.id)
    }
}
