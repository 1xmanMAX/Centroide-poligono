package com.scannerpromax.geo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.scannerpromax.ui.geo.desplazamiento
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone
import java.util.zip.ZipFile

/**
 * «Editar fecha y hora» de Foto GPS: edición individual y en bloque (misma fecha / desplazar), periodo, orden e
 * incidencias recalculados, metadatos exportados (EXIF y sello con la fecha elegida, XMP con la real, GPS intacto),
 * original.jpg intacto, restaurar y db.json antiguos.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class GeoFechaTest {
    private lateinit var store: GeoPhotoStore
    private lateinit var pid: String
    private lateinit var prevTz: TimeZone
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val lima = ZoneId.of("America/Lima")
    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0, s: Int = 0, milli: Int = 0) =
        ZonedDateTime.of(y, mo, d, h, mi, s, milli * 1_000_000, lima).toInstant().toEpochMilli()

    /** 30/11/2026 22:00:05.123 (Lima): un día más cae en diciembre (otro periodo). */
    private val t0 = ms(2026, 11, 30, 22, 0, 5, 123)
    /** Hora de los satélites de la posición (no cambia nunca). */
    private val gpsTime = t0 - 1_500
    private val fix = GeoFix(-12.045667, -77.030444, 154.2, 3.6f, fixTimeUtcMs = gpsTime, satellitesUsed = 9)
    private val editadoEn = ms(2026, 12, 4, 9, 15)

    @Before fun setUp() = runBlocking<Unit> {
        prevTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Lima")) // el teléfono está en Perú
        File(ctx.filesDir, "geofoto").deleteRecursively()
        store = GeoPhotoStore(ctx)
        store.tiles.offlineOnly = true
        pid = store.createProject("Obra fechas").id
        store.updateProject(pid) { it.copy(distrito = "Miraflores", provincia = "Lima", region = "Lima", entidad = "Municipalidad") }
        store.addMonth(pid, YearMonth.of(2026, 11))
    }

    @After fun tearDown() { TimeZone.setDefault(prevTz) }

    // ------------------------------------------------------------------ utilidades

    private fun scene(w: Int = 800, h: Int = 600, seed: Int = 1): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(120, 160, 220))
        val p = Paint().apply { color = Color.rgb(130 + seed * 10, 100, 70) }
        c.drawRect(0f, h * 0.5f, w.toFloat(), h.toFloat(), p)
        p.color = Color.rgb(200, 30, 30); c.drawRect(w * 0.2f, h * 0.2f, w * 0.3f, h * 0.7f, p)
        return b
    }

    private suspend fun take(time: Long = t0, lote: String = "L1", seed: Int = 1): GeoPhotoMeta {
        val f = store.newShotFile()
        f.outputStream().use { scene(seed = seed).compress(Bitmap.CompressFormat.JPEG, 100, it) }
        ExifInterface(f.absolutePath).apply { setAttribute(ExifInterface.TAG_MAKE, "Fabricante"); setAttribute(ExifInterface.TAG_ORIENTATION, "1"); saveAttributes() }
        val m = store.registerPhoto(pid, f, CaptureContext(fix, 80f, null, time, fuente = FuenteFoto.INTERNA, loteId = lote, ref = "Eje A"))
        store.processInBackground(pid, m.id)
        store.awaitProcessing(listOf(m.id))
        return store.photo(pid, m.id)!!
    }

    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes())
    private fun exif(f: File, tag: String) = ExifInterface(f.absolutePath).getAttribute(tag)
    private fun xmp(f: File) = GeoMetadata.readXmp(f)!!
    private fun iso(ms: Long) = GeoMetadata.isoTime(ms, TimeZone.getTimeZone(lima))
    private fun root(z: ZipFile) = z.entries().toList().first { it.name.endsWith("manifiesto.json") }.name.substringBefore("/")
    private fun bytes(z: ZipFile, path: String) = z.getInputStream(z.getEntry(path) ?: error("falta $path")).readBytes()

    private fun extract(bytes: ByteArray, name: String) = File(ctx.cacheDir, name).apply { writeBytes(bytes) }

    // ------------------------------------------------------------------ edición individual

    @Test fun editarUnaFoto() = runBlocking<Unit> {
        val m = take()
        val orig0 = sha(store.originalFile(m))
        val origDate0 = exif(store.originalFile(m), ExifInterface.TAG_DATETIME_ORIGINAL)
        val st0 = sha(store.stampedFile(m))
        assertEquals("2026:11:30 22:00:05", exif(store.stampedFile(m), ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals("Noviembre 2026", FechaEdit.periodoDe(store.db(pid)!!.proyecto, m, lima)?.nombre)

        val out = store.editDates(pid, listOf(m.id), AjusteFecha.Fijar(LocalDateTime.of(2026, 12, 2, 8, 30)), lima, editadoEn).single()
        // segundos y milisegundos conservados
        assertEquals(ms(2026, 12, 2, 8, 30, 5, 123), out.captureTimeMs)
        assertTrue(out.fechaEditada)
        assertEquals(t0, out.capturaRealMs); assertEquals(t0, out.fechaRealMs)
        assertEquals(editadoEn, out.fechaEditadaEnMs)
        assertEquals(-300, out.tzOffsetMinutes)
        assertEquals(gpsTime, out.fix!!.fixTimeUtcMs) // la hora GNSS no cambia
        assertEquals(m.gnssTimeMs, out.gnssTimeMs)

        // original intacto: bytes y EXIF de la toma
        assertArrayEquals(orig0, sha(store.originalFile(out)))
        assertEquals(origDate0, exif(store.originalFile(out), ExifInterface.TAG_DATETIME_ORIGINAL))
        // vista previa con el sello regenerada, con la fecha nueva y SIN marca de edición
        assertFalse(st0.contentEquals(sha(store.stampedFile(out))))
        val lines = StampRenderer.lines(out, store.db(pid)!!.proyecto).map { it.text }
        assertTrue(lines.first(), lines.first().startsWith("02/12/2026 08:30:05"))
        assertTrue(lines.none { it.contains("edit", ignoreCase = true) || it.contains("30/11/2026") })
        assertEquals("2026:12:02 08:30:05", exif(store.stampedFile(out), ExifInterface.TAG_DATETIME_ORIGINAL))
        val x = xmp(store.stampedFile(out))
        assertEquals(iso(t0), x.extra[GeoMetadata.XMP_FECHA_REAL])
        assertEquals("true", x.extra[GeoMetadata.XMP_FECHA_EDITADA])
        assertEquals(iso(editadoEn), x.extra[GeoMetadata.XMP_FECHA_EDITADA_EN])
        assertEquals(iso(out.captureTimeMs), x.captureTime)

        // periodo recalculado: diciembre (el mes se añade porque el proyecto trabaja por meses)
        val p = store.db(pid)!!.proyecto
        assertEquals("Diciembre 2026", FechaEdit.periodoDe(p, out, lima)?.nombre)
        assertTrue(p.periodos.first { it.id == "M2026-11" }.let { !it.contiene(out.captureTimeMs, lima) })

        // persiste: otra carga lo lee igual
        val again = GeoPhotoStore(ctx).photo(pid, m.id)!!
        assertEquals(out, again)
        // reescribir los datos de la foto (descripción) no lleva la fecha editada al original
        store.updatePhoto(pid, m.id, restampToo = false) { it.copy(descripcion = "Vaciado de zapata") }
        assertEquals(origDate0, exif(store.originalFile(out), ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals("2026:12:02 08:30:05", exif(store.stampedFile(out), ExifInterface.TAG_DATETIME_ORIGINAL))
    }

    // ------------------------------------------------------------------ en bloque

    @Test fun bloqueDesplazar() = runBlocking<Unit> {
        val a = take(t0); val b = take(t0 + 10 * 60_000L, seed = 2); val c = take(t0 + 20 * 60_000L, seed = 3)
        val origs = listOf(a, b, c).map { sha(store.originalFile(it)) }
        val aj = AjusteFecha.Desplazar(dias = 1, horas = -3, minutos = 15)
        val (antes, despues) = FechaEdit.vistaPrevia(a, aj, lima)
        assertTrue(antes, antes.startsWith("30/11/2026 22:00:05"))
        assertTrue(despues, despues.startsWith("01/12/2026 19:15:05"))
        store.editDates(pid, listOf(a.id, b.id, c.id), aj, lima, editadoEn)
        val delta = 24 * 3_600_000L - 3 * 3_600_000L + 15 * 60_000L
        for ((old, o) in listOf(a, b, c).zip(origs)) {
            val n = store.photo(pid, old.id)!!
            assertEquals(old.captureTimeMs + delta, n.captureTimeMs)
            assertEquals(old.captureTimeMs, n.capturaRealMs)
            assertArrayEquals(o, sha(store.originalFile(n)))
        }
        // orden cronológico conservado y periodo nuevo
        val db = store.db(pid)!!
        assertEquals(listOf(a.id, b.id, c.id), GeoExport.photosIn(db, ExportRange.ALL, lima).map { it.id })
        assertEquals(3, GeoExport.photosIn(db, ExportRange.of(db.proyecto.periodos.first { it.id == "M2026-12" }), lima).size)
        assertEquals(0, GeoExport.photosIn(db, ExportRange.of(db.proyecto.periodos.first { it.id == "M2026-11" }), lima).size)
        // desplazar otra vez conserva la fecha REAL de la primera edición
        store.editDates(pid, listOf(a.id), AjusteFecha.Desplazar(minutos = -15), lima, editadoEn + 1)
        assertEquals(a.captureTimeMs, store.photo(pid, a.id)!!.capturaRealMs)
        assertEquals(a.captureTimeMs + delta - 15 * 60_000L, store.photo(pid, a.id)!!.captureTimeMs)
    }

    @Test fun bloqueMismaFechaYOrden() = runBlocking<Unit> {
        val a = take(ms(2026, 11, 3, 9, 10, 0))
        val b = take(ms(2026, 11, 20, 16, 45, 30), seed = 2)
        val c = take(ms(2026, 11, 25, 7, 5, 0), seed = 3)
        store.editDates(pid, listOf(b.id, c.id), AjusteFecha.MismaFecha(LocalDate.of(2026, 11, 2)), lima, editadoEn)
        assertEquals(ms(2026, 11, 2, 16, 45, 30), store.photo(pid, b.id)!!.captureTimeMs)
        assertEquals(ms(2026, 11, 2, 7, 5, 0), store.photo(pid, c.id)!!.captureTimeMs)
        assertFalse(store.photo(pid, a.id)!!.fechaEditada)
        // el orden cronológico cambia (c y b ahora son anteriores a a); el N° no
        val db = store.db(pid)!!
        assertEquals(listOf(c.id, b.id, a.id), GeoExport.photosIn(db, ExportRange.ALL, lima).map { it.id })
        assertEquals(listOf(1, 2, 3), listOf(a, b, c).map { store.photo(pid, it.id)!!.numero })
    }

    // ------------------------------------------------------------------ incidencias

    @Test fun incidenciasRecalculadas() = runBlocking<Unit> {
        val a = take(t0, lote = "LA"); val b = take(t0 + 60_000L, lote = "LA", seed = 2)
        val inc = store.applyBatch(pid, listOf(a.id, b.id), DatosLote(problema = ProblemaLote(TipoIncidencia.LLUVIA)))!!
        assertEquals(t0, inc.inicioMs)
        val f = take(t0 + 5 * 3_600_000L, lote = "LF", seed = 3)
        store.applyBatch(pid, listOf(f.id), DatosLote(problema = ProblemaLote(TipoIncidencia.LLUVIA, incidenciaId = inc.id, fase = FaseIncidencia.FIN)))
        assertEquals(t0 + 5 * 3_600_000L, store.db(pid)!!.incidencias.single().finMs)
        // incidencia puesta a mano (sin fotos): no se toca
        val manual = store.createIncident(pid, TipoIncidencia.OTRO, emptyList(), "", ms(2026, 11, 1, 8))

        store.editDates(pid, listOf(a.id, b.id), AjusteFecha.Desplazar(horas = -2), lima, editadoEn)
        assertEquals(t0 - 2 * 3_600_000L, store.db(pid)!!.incidencias.first { it.id == inc.id }.inicioMs)
        store.editDates(pid, listOf(f.id), AjusteFecha.Desplazar(dias = 1), lima, editadoEn)
        val i = store.db(pid)!!.incidencias.first { it.id == inc.id }
        assertEquals(t0 + 5 * 3_600_000L + 86_400_000L, i.finMs)
        assertEquals(manual, store.db(pid)!!.incidencias.first { it.id == manual.id })
        // los metadatos de la foto con sello citan el inicio nuevo
        assertEquals("2026-11-30", xmp(store.stampedFile(store.photo(pid, a.id)!!)).extra["IncidentStart"])
        assertEquals("2026-12-02", xmp(store.stampedFile(store.photo(pid, a.id)!!)).extra["IncidentEnd"])
        // restaurar todo devuelve inicio y fin
        store.restoreDates(pid, listOf(a.id, b.id, f.id))
        val r = store.db(pid)!!.incidencias.first { it.id == inc.id }
        assertEquals(t0, r.inicioMs); assertEquals(t0 + 5 * 3_600_000L, r.finMs)
    }

    // ------------------------------------------------------------------ exportación y metadatos

    @Test fun metadatosExportados() = runBlocking<Unit> {
        val m = take()
        val other = take(t0 + 60_000L, seed = 2)
        val orig0 = sha(store.originalFile(m))
        val gpsStamp0 = exif(store.stampedFile(m), ExifInterface.TAG_GPS_TIMESTAMP)
        val gpsDate0 = exif(store.stampedFile(m), ExifInterface.TAG_GPS_DATESTAMP)
        // hora de los satélites: 30/11 22:00:03.623 Lima = 01/12 03:00:03 UTC
        assertEquals("03:00:03", gpsStamp0); assertEquals("2026:12:01", gpsDate0)
        store.editDates(pid, listOf(m.id), AjusteFecha.Fijar(LocalDateTime.of(2026, 11, 29, 7, 0)), lima, editadoEn)
        val e = store.photo(pid, m.id)!!

        val zip = File(ctx.cacheDir, "fechas.zip")
        val rows = store.export(pid, ExportRange.ALL, ExportVariant.BOTH, paraIa = true, out = zip, compresion = CompresionExport.HD)
        // orden cronológico: la editada (29/11) va antes que la otra (30/11)
        assertEquals(listOf(m.id, other.id), rows.map { it.meta.id })
        ZipFile(zip).use { z ->
            val r = rows.first { it.meta.id == m.id }
            assertTrue(r.stampedPath!!, r.stampedPath!!.contains("20261129_F0001"))
            for ((i, path) in listOf(r.stampedPath!!, r.originalPath!!, r.aiPath!!).withIndex()) {
                val f = extract(bytes(z, "${root(z)}/$path"), "exp_$i.jpg")
                assertEquals(path, "2026:11:29 07:00:05", exif(f, ExifInterface.TAG_DATETIME_ORIGINAL))
                assertEquals("-05:00", exif(f, ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
                // GPS timestamp = hora de los satélites, intacta
                assertEquals(gpsStamp0, exif(f, ExifInterface.TAG_GPS_TIMESTAMP))
                assertEquals(gpsDate0, exif(f, ExifInterface.TAG_GPS_DATESTAMP))
                val x = xmp(f)
                assertEquals(iso(t0), x.extra[GeoMetadata.XMP_FECHA_REAL])
                assertEquals("true", x.extra[GeoMetadata.XMP_FECHA_EDITADA])
                assertEquals(iso(editadoEn), x.extra[GeoMetadata.XMP_FECHA_EDITADA_EN])
            }
            // la otra foto no lleva marcas de edición
            val o = rows.first { it.meta.id == other.id }
            val of = extract(bytes(z, "${root(z)}/${o.stampedPath}"), "exp_o.jpg")
            assertNull(xmp(of).extra[GeoMetadata.XMP_FECHA_EDITADA])

            val man = Json.parseToJsonElement(String(bytes(z, "${root(z)}/manifiesto.json"), Charsets.UTF_8)) as JsonObject
            val fotos = man["fotos"] as JsonArray
            val fm = fotos.first { (it as JsonObject)["id"]!!.jsonPrimitive.content == m.id } as JsonObject
            assertEquals("true", fm["fecha_editada"]!!.jsonPrimitive.content)
            assertEquals(iso(e.captureTimeMs), fm["fecha_hora"]!!.jsonPrimitive.content)
            assertEquals(iso(t0), fm["fecha_captura_real"]!!.jsonPrimitive.content)
            assertEquals(iso(editadoEn), fm["fecha_editada_en"]!!.jsonPrimitive.content)
            val fo = fotos.first { (it as JsonObject)["id"]!!.jsonPrimitive.content == other.id } as JsonObject
            assertEquals("false", fo["fecha_editada"]!!.jsonPrimitive.content)
            assertEquals(JsonNull, fo["fecha_captura_real"])
            val lista = man["fotos_con_fecha_editada"] as JsonArray
            assertEquals(1, lista.size)
            assertEquals("F0001", (lista[0] as JsonObject)["codigo"]!!.jsonPrimitive.content)

            val leeme = String(bytes(z, "${root(z)}/LEEME_PARA_IA.md"), Charsets.UTF_8)
            assertTrue(leeme.contains("Fechas editadas a mano (1)"))
            assertTrue(leeme.contains("F0001 → ${iso(e.captureTimeMs)} (captura real ${iso(t0)})"))
            val csv = String(bytes(z, "${root(z)}/indice_fotos.csv"), Charsets.UTF_8)
            assertTrue(csv.contains("Fecha de captura real (si se editó)"))
            assertTrue(csv.contains("29/11/2026 07:00:05 UTC-05:00"))
            assertTrue(csv.contains("30/11/2026 22:00:05 UTC-05:00"))
            val xlsx = bytes(z, "${root(z)}/indice.xlsx")
            assertTrue(ZipEntryText.of(xlsx, "xl/worksheets/sheet1.xml").contains("30/11/2026 22:00:05 UTC-05:00"))
        }
        // compartir: también con la fecha editada
        val sh = store.sharePhoto(pid, m.id, stamped = true, dst = File(ctx.cacheDir, "share/f.jpg"))
        assertEquals("2026:11:29 07:00:05", exif(sh, ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals(iso(t0), xmp(sh).extra[GeoMetadata.XMP_FECHA_REAL])
        // nada de esto toca el original
        assertArrayEquals(orig0, sha(store.originalFile(e)))
    }

    /** Sin hora de los satélites, el GPS timestamp usa la hora REAL de la toma (nunca la editada). */
    @Test fun gpsTimestampSinHoraGnss() {
        val m = GeoPhotoMeta(
            id = "x", numero = 1, captureTimeMs = t0, timeZoneId = "America/Lima", tzOffsetMinutes = -300,
            fix = fix.copy(fixTimeUtcMs = 0L),
        )
        val e = FechaEdit.ajustar(m, AjusteFecha.Desplazar(dias = 3), lima, editadoEn)
        val f = File(ctx.cacheDir, "gps.jpg")
        f.outputStream().use { scene(64, 48).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        GeoMetadata.write(f, e)
        val g = File(ctx.cacheDir, "gps0.jpg").apply { writeBytes(File(ctx.cacheDir, "gps.jpg").readBytes()) }
        GeoMetadata.write(g, m)
        assertEquals("2026:12:01", exif(f, ExifInterface.TAG_GPS_DATESTAMP)) // 30/11 22:00 Lima = 01/12 03:00 UTC
        assertEquals("03:00:05", exif(f, ExifInterface.TAG_GPS_TIMESTAMP))
        assertEquals(exif(g, ExifInterface.TAG_GPS_TIMESTAMP), exif(f, ExifInterface.TAG_GPS_TIMESTAMP))
        assertEquals("2026:12:03 22:00:05", exif(f, ExifInterface.TAG_DATETIME_ORIGINAL))
    }

    // ------------------------------------------------------------------ restaurar

    @Test fun restaurarFechaOriginal() = runBlocking<Unit> {
        val m = take()
        val orig0 = sha(store.originalFile(m))
        val exif0 = exif(store.stampedFile(m), ExifInterface.TAG_DATETIME_ORIGINAL)
        store.editDates(pid, listOf(m.id), AjusteFecha.Desplazar(horas = 5), lima, editadoEn)
        assertTrue(store.photo(pid, m.id)!!.fechaEditada)
        val r = store.restoreDates(pid, listOf(m.id)).single()
        assertFalse(r.fechaEditada)
        assertNull(r.fechaRealMs); assertNull(r.fechaEditadaEnMs)
        assertEquals(t0, r.captureTimeMs); assertEquals("America/Lima", r.timeZoneId)
        assertEquals(exif0, exif(store.stampedFile(r), ExifInterface.TAG_DATETIME_ORIGINAL))
        assertNull(xmp(store.stampedFile(r)).extra[GeoMetadata.XMP_FECHA_EDITADA])
        assertNull(xmp(store.stampedFile(r)).extra[GeoMetadata.XMP_FECHA_REAL])
        assertArrayEquals(orig0, sha(store.originalFile(r)))
        // elegir a mano la misma fecha real también cuenta como restaurar
        store.editDates(pid, listOf(m.id), AjusteFecha.Desplazar(minutos = 7), lima, editadoEn)
        store.editDates(pid, listOf(m.id), AjusteFecha.Fijar(LocalDateTime.of(2026, 11, 30, 22, 0)), lima, editadoEn)
        assertFalse(store.photo(pid, m.id)!!.fechaEditada)
        // restaurar una que no se editó no hace nada
        assertTrue(store.restoreDates(pid, listOf(m.id)).isEmpty())
        assertArrayEquals(orig0, sha(store.originalFile(m)))
    }

    // ------------------------------------------------------------------ migración

    @Test fun dbJsonAntiguo() = runBlocking<Unit> {
        val m = take()
        val dbFile = File(store.projectDir(pid), "db.json")
        // db.json de la versión anterior: sin los campos de la fecha editada
        val txt = dbFile.readText()
        assertTrue(txt.contains("\"fechaRealMs\":null"))
        val old = txt.replace(",\"fechaRealMs\":null", "").replace(",\"fechaRealZona\":null", "")
            .replace(",\"fechaRealOffsetMin\":null", "").replace(",\"fechaEditadaEnMs\":null", "")
        assertFalse(old.contains("fechaReal") || old.contains("fechaEditada"))
        dbFile.writeText(old)
        val again = GeoPhotoStore(ctx).also { it.tiles.offlineOnly = true }
        val mm = again.photo(pid, m.id)!!
        assertFalse(mm.fechaEditada)
        assertEquals(m.captureTimeMs, mm.capturaRealMs)
        assertEquals(m.timeZoneId, mm.capturaRealZona)
        assertEquals(m.copy(), mm)
        // se puede editar y queda guardado
        again.editDates(pid, listOf(m.id), AjusteFecha.Desplazar(dias = -1), lima, editadoEn)
        val third = GeoPhotoStore(ctx).photo(pid, m.id)!!
        assertTrue(third.fechaEditada)
        assertEquals(t0, third.fechaRealMs)
        assertEquals("America/Lima", third.fechaRealZona)
        assertEquals(-300, third.fechaRealOffsetMin)
    }

    // ------------------------------------------------------------------ lógica pura

    @Test fun logicaPura() {
        val m = GeoPhotoMeta(id = "a", numero = 1, captureTimeMs = t0, timeZoneId = "America/Lima", tzOffsetMinutes = -300)
        // sin cambio = la misma foto (no consta como editada)
        assertEquals(m, FechaEdit.ajustar(m, AjusteFecha.Desplazar(), lima, editadoEn))
        val e = FechaEdit.ajustar(m, AjusteFecha.MismaFecha(LocalDate.of(2026, 10, 5)), lima, editadoEn)
        assertEquals(ms(2026, 10, 5, 22, 0, 5, 123), e.captureTimeMs)
        assertEquals(m, FechaEdit.restaurar(e))
        assertEquals(m, e.comoCapturada())
        assertEquals(-300, FechaEdit.offsetMin(e.captureTimeMs, lima))
        // incidencias: solo se mueven las que dependían de la foto
        val inc1 = Incidencia("i1", 1, TipoIncidencia.LLUVIA, inicioMs = t0)
        val inc2 = Incidencia("i2", 2, TipoIncidencia.OTRO, inicioMs = t0 - 1000)
        val a = m.copy(incidenciaId = "i1", fase = FaseIncidencia.INICIO)
        val b = m.copy(id = "b", incidenciaId = "i2", fase = FaseIncidencia.SEGUIMIENTO)
        val out = FechaEdit.recalcularIncidencias(listOf(inc1, inc2), listOf(a, b), listOf(a.copy(captureTimeMs = t0 + 5), b.copy(captureTimeMs = t0 + 5)))
        assertEquals(t0 + 5, out[0].inicioMs)
        assertEquals(inc2, out[1])
        // periodos a medida: no se inventa ninguno
        val p = Proyecto("p", "Obra", periodos = listOf(Periodo("R1", "Val. 1", LocalDate.of(2026, 11, 1).toEpochDay(), LocalDate.of(2026, 11, 30).toEpochDay())))
        assertEquals(p.periodos, FechaEdit.periodosCon(p, listOf(ms(2027, 1, 5, 10)), lima) { it.toString() })
        // desplazamiento escrito
        assertEquals(AjusteFecha.Desplazar(-1, -2, -30), desplazamiento(true, "1", "2", "30"))
        assertEquals(AjusteFecha.Desplazar(0, 5, 0), desplazamiento(false, "", "5", " "))
        assertNull(desplazamiento(false, "x", "", ""))
        // XMP con claves con guion bajo (ida y vuelta)
        val x = Xmp.parse(Xmp.build(GeoXmp(extra = mapOf(GeoMetadata.XMP_FECHA_REAL to "2026-11-30T22:00:05.123-05:00", GeoMetadata.XMP_FECHA_EDITADA to "true"))))
        assertEquals("2026-11-30T22:00:05.123-05:00", x.extra[GeoMetadata.XMP_FECHA_REAL])
        assertEquals("true", x.extra[GeoMetadata.XMP_FECHA_EDITADA])
        assertNotNull(x)
    }
}

/** Texto de una entrada de un ZIP en memoria (xlsx). */
private object ZipEntryText {
    fun of(zip: ByteArray, name: String): String = java.util.zip.ZipInputStream(zip.inputStream()).use { z ->
        while (true) {
            val e = z.nextEntry ?: error("falta $name")
            if (e.name == name) return String(z.readBytes(), Charsets.UTF_8)
        }
        @Suppress("UNREACHABLE_CODE") ""
    }
}
