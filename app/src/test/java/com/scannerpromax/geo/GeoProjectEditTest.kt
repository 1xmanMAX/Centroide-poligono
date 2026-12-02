package com.scannerpromax.geo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

/**
 * «Configurar proyecto»: datos que se releen igual, logo versionado (las fotos ya tomadas conservan el suyo),
 * «Volver a estampar» (originales intactos, metadatos iguales salvo la versión del logo), partidas (renombrar/borrar
 * actualiza las fotos), periodos y archivar.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class GeoProjectEditTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val lima = ZoneId.of("America/Lima")
    private fun ms(y: Int, m: Int, d: Int, h: Int = 10) = java.time.ZonedDateTime.of(y, m, d, h, 0, 0, 0, lima).toInstant().toEpochMilli()

    private fun png(color: Int, w: Int = 200, h: Int = 100, margin: Int = 0): File {
        val b = Bitmap.createBitmap(w + 2 * margin, h + 2 * margin, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.TRANSPARENT)
        Canvas(b).drawRect(margin.toFloat(), margin.toFloat(), (margin + w).toFloat(), (margin + h).toFloat(), Paint().apply { this.color = color })
        val f = File(ctx.cacheDir, "logo_${System.nanoTime()}.png")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    private fun shot(store: GeoPhotoStore): File {
        val f = store.newShotFile()
        val b = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(90, 110, 80)) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return f
    }

    /** ¿Hay (cerca de la esquina superior derecha, donde va el logo) píxeles de ese color? */
    private fun logoColorIn(file: File, r: Int, g: Int, b: Int): Boolean {
        val bmp = BitmapFactory.decodeFile(file.absolutePath)
        var n = 0
        for (y in 0 until bmp.height / 5) for (x in bmp.width * 3 / 4 until bmp.width) {
            val c = bmp.getPixel(x, y)
            if (kotlin.math.abs(Color.red(c) - r) < 40 && kotlin.math.abs(Color.green(c) - g) < 40 && kotlin.math.abs(Color.blue(c) - b) < 40) n++
        }
        return n > 200
    }

    private fun <T> withLima(block: suspend () -> T): T {
        val prev = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Lima"))
        return try { runBlocking { block() } } finally { TimeZone.setDefault(prev) }
    }

    @Test fun datosDelProyectoIdaYVuelta() = withLima {
        val store = GeoPhotoStore(ctx).also { it.tiles.offlineOnly = true }
        val p = store.createProject("Obra antigua")
        store.updateProject(p.id) { it.copy(ubicacion = "Miraflores, Lima, Lima") }
        store.updateProject(p.id) {
            it.copy(
                nombre = "Mejoramiento del Jr. Lima", entidad = "Municipalidad", contratista = "Consorcio A", supervision = "Supervisora B",
                cui = "2501234", distrito = "Miraflores", provincia = "Lima", region = "Lima", ubicacion = Proyecto.joinLugar("Miraflores", "Lima", "Lima"),
                descripcionesFrecuentes = listOf("Vaciado de concreto", "Encofrado"),
            )
        }
        val again = GeoPhotoStore(ctx).db(p.id)!!.proyecto
        assertEquals("Mejoramiento del Jr. Lima", again.nombre)
        assertEquals("Supervisora B", again.supervision)
        assertEquals("Miraflores, Lima", again.lugar) // sin repetir «Lima»
        assertEquals(listOf("Vaciado de concreto", "Encofrado"), again.descripcionesFrecuentes)
        // archivar
        store.setArchived(p.id, true)
        assertTrue(GeoPhotoStore(ctx).db(p.id)!!.proyecto.archivado)
        store.setArchived(p.id, false)
        assertFalse(store.db(p.id)!!.proyecto.archivado)
    }

    @Test fun logoVersionadoYVolverAEstampar() = withLima {
        val store = GeoPhotoStore(ctx).also { it.tiles.offlineOnly = true }
        val p = store.createProject("Obra con logo")
        store.updateProject(p.id) { it.copy(partidas = listOf(Partida("01", "Obras provisionales"))) }
        assertEquals(1, store.db(p.id)!!.proyecto.logoVersion)
        // logo A (rojo) con márgenes transparentes: «quitar márgenes» los recorta
        val relA = store.addLogoFile(p.id, png(Color.RED, margin = 60), autoTrim = true)!!
        val trimmed = BitmapFactory.decodeFile(File(store.projectDir(p.id), relA).absolutePath)
        assertTrue("recortado: ${trimmed.width}x${trimmed.height}", trimmed.width < 240 && trimmed.height < 140)
        assertEquals(2, store.db(p.id)!!.proyecto.logoVersion)

        val fix = GeoFix(-12.045667, -77.030444, 150.0, 4f)
        val m1 = store.addPhoto(p.id, shot(store), CaptureContext(fix, null, null, ms(2026, 11, 3), partida = "01", descripcion = "Detalle oculto"))
        assertEquals(listOf(relA), m1.stampLogos); assertEquals(2, m1.logoVersion)
        val st = store.stampedFile(m1); val orig = store.originalFile(m1)
        assertTrue(logoColorIn(st, 255, 0, 0))
        assertEquals("2", GeoMetadata.readXmp(st)!!.extra["StampLogoVersion"])

        // cambiar el logo por B (azul): versión nueva; la foto conserva A (y su archivo)
        val relB = store.addLogoFile(p.id, png(Color.BLUE), replace = relA)!!
        val p2 = store.db(p.id)!!.proyecto
        assertEquals(listOf(relB), p2.logos); assertEquals(3, p2.logoVersion)
        assertTrue(File(store.projectDir(p.id), relA).isFile)
        val before = store.photo(p.id, m1.id)!!
        assertEquals(listOf(relA), before.stampLogos)
        // re-estampar por el mapa (sin «aplicar») sigue con el logo A
        store.restamp(p.id, m1.id)
        assertTrue(logoColorIn(st, 255, 0, 0)); assertFalse(logoColorIn(st, 0, 0, 255))

        // «Volver a estampar todas»: logo B; original intacto byte a byte; datos iguales salvo el sello usado
        val origBytes = orig.readBytes(); val stBytes = st.readBytes()
        val xmpBefore = GeoMetadata.readXmp(st)!!
        assertEquals(1, store.restampAll(p.id, listOf(m1.id)))
        assertArrayEquals(origBytes, orig.readBytes())
        assertFalse(stBytes.contentEquals(st.readBytes()))
        assertTrue(logoColorIn(st, 0, 0, 255)); assertFalse(logoColorIn(st, 255, 0, 0))
        val after = store.photo(p.id, m1.id)!!
        assertEquals(listOf(relB), after.stampLogos); assertEquals(3, after.logoVersion)
        assertEquals(before.copy(stampLogos = null, stampCfg = null, logoVersion = null), after.copy(stampLogos = null, stampCfg = null, logoVersion = null))
        val xmpAfter = GeoMetadata.readXmp(st)!!
        assertEquals("3", xmpAfter.extra["StampLogoVersion"])
        assertEquals(xmpBefore.copy(extra = xmpBefore.extra - "StampLogoVersion"), xmpAfter.copy(extra = xmpAfter.extra - "StampLogoVersion"))
        assertEquals("Detalle oculto", xmpAfter.description)
        val prog = store.restampProgress.value!!
        assertTrue(prog.finished && prog.done == 1 && prog.failed == 0)

        // A ya no lo usa nadie: al quitar B, B se borra (no lo usa ninguna foto… salvo m1, que ahora usa B: se conserva)
        store.removeLogo(p.id, relB)
        assertTrue(File(store.projectDir(p.id), relB).isFile)
        assertEquals(4, store.db(p.id)!!.proyecto.logoVersion)
        // un logo que nadie usa se borra al quitarlo
        val relC = store.addLogoFile(p.id, png(Color.GREEN))!!
        store.removeLogo(p.id, relC)
        assertFalse(File(store.projectDir(p.id), relC).isFile)
    }

    @Test fun fotosAntiguasConservanSuSello() = withLima {
        val store = GeoPhotoStore(ctx).also { it.tiles.offlineOnly = true }
        val p = store.createProject("Obra antigua")
        val relA = store.addLogoFile(p.id, png(Color.RED))!!
        val m = store.addPhoto(p.id, shot(store), CaptureContext(null, null, null, ms(2026, 11, 3)))
        // simula una foto de una versión anterior de la app (sin sello guardado)
        store.updatePhoto(p.id, m.id, restampToo = false) { it.copy(stampLogos = null, stampCfg = null, logoVersion = null) }
        // cambiar el sello (esquina) y el logo: la foto antigua se queda con lo anterior
        store.updateProject(p.id) { it.copy(stamp = it.stamp.copy(textCorner = StampCorner.TOP_LEFT)) }
        val frozen = store.photo(p.id, m.id)!!
        assertEquals(listOf(relA), frozen.stampLogos)
        assertEquals(StampCorner.BOTTOM_LEFT, frozen.stampCfg!!.textCorner)
        assertEquals(2, frozen.logoVersion)
        // la foto nueva usa el sello actual
        val n = store.addPhoto(p.id, shot(store), CaptureContext(null, null, null, ms(2026, 11, 4)))
        assertEquals(StampCorner.TOP_LEFT, n.stampCfg!!.textCorner)
    }

    @Test fun partidasRenombrarYBorrar() = withLima {
        val store = GeoPhotoStore(ctx).also { it.tiles.offlineOnly = true }
        val p = store.createProject("Obra partidas")
        assertEquals(2, store.addPartidas(p.id, "02.01 Concreto en zapatas\n03.01\tEncofrado\n02.01 repetida"))
        assertTrue(store.addPartida(p.id, Partida("04", "Acero")))
        assertFalse(store.addPartida(p.id, Partida("04", "Otra")))
        store.movePartida(p.id, "04", -2)
        assertEquals(listOf("04", "02.01", "03.01"), store.db(p.id)!!.proyecto.partidas.map { it.codigo })

        val m = store.addPhoto(p.id, shot(store), CaptureContext(null, null, null, ms(2026, 11, 3), partida = "02.01"))
        val inc = store.createIncident(p.id, TipoIncidencia.LLUVIA, listOf("02.01", "03.01"), "Lluvia", ms(2026, 11, 3))
        store.applyBatch(p.id, listOf(m.id), DatosLote(partida = "02.01"))
        assertEquals(1 to 1, store.partidaUsage(p.id, "02.01"))

        // renombrar: código y nombre nuevos en fotos, incidencias, última usada y metadatos
        assertFalse(store.renamePartida(p.id, "02.01", Partida("03.01", "choca")))
        assertTrue(store.renamePartida(p.id, "02.01", Partida("02.01.01", "Concreto f'c=210 en zapatas")))
        val db = store.db(p.id)!!
        assertEquals("02.01.01", db.fotos.single().partida)
        assertEquals(listOf("02.01.01", "03.01"), db.incidencias.single { it.id == inc.id }.partidas)
        assertEquals("02.01.01", db.proyecto.ultimaPartida)
        val x = GeoMetadata.readXmp(store.stampedFile(m))!!
        assertEquals("02.01.01", x.partida)
        assertEquals("Concreto f'c=210 en zapatas", x.extra["PartidaName"])
        assertEquals("02.01.01", GeoMetadata.readXmp(store.originalFile(m))!!.partida)

        // borrar una partida usada: las fotos quedan sin partida
        store.deletePartida(p.id, "02.01.01")
        val db2 = store.db(p.id)!!
        assertNull(db2.fotos.single().partida)
        assertEquals(listOf("03.01"), db2.incidencias.single().partidas)
        assertEquals(listOf("04", "03.01"), db2.proyecto.partidas.map { it.codigo })
        assertNull(db2.proyecto.ultimaPartida)
        assertEquals("", GeoMetadata.readXmp(store.stampedFile(m))!!.partida)
    }

    @Test fun periodosEditar() = runBlocking {
        val store = GeoPhotoStore(ctx)
        val p = store.createProject("Obra periodos")
        store.addMonth(p.id, java.time.YearMonth.of(2026, 11))
        val id = store.newPeriodoId()
        val d1 = LocalDate.of(2026, 12, 1).toEpochDay(); val d2 = LocalDate.of(2026, 12, 15).toEpochDay()
        assertTrue(store.upsertPeriodo(p.id, Periodo(id, "Valorización N° 2", d1, d2)))
        assertFalse(store.upsertPeriodo(p.id, Periodo(id, "Al revés", d2, d1)))
        assertFalse(store.upsertPeriodo(p.id, Periodo(id, " ", d1, d2)))
        // editar (mismo id): cambia nombre y fin
        assertTrue(store.upsertPeriodo(p.id, Periodo(id, "Valorización N° 2 (ampliada)", d1, d2 + 16)))
        val per = GeoPhotoStore(ctx).db(p.id)!!.proyecto.periodos
        assertEquals(listOf("M2026-11", id), per.map { it.id })
        assertEquals("Valorización N° 2 (ampliada)", per[1].nombre)
        assertEquals(LocalDate.of(2026, 12, 31), per[1].hasta)
        store.deletePeriodo(p.id, "M2026-11")
        assertEquals(listOf(id), store.db(p.id)!!.proyecto.periodos.map { it.id })
    }

    @Test fun recorteDelLogo() {
        val b = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        Canvas(b).drawRect(100f, 50f, 300f, 150f, Paint().apply { color = Color.BLACK })
        val r = LogoTools.trimBounds(b)!!
        assertTrue(r.left in 90..100 && r.right in 300..310 && r.top in 40..50 && r.bottom in 150..160)
        val c = LogoTools.process(b.copy(Bitmap.Config.ARGB_8888, true), RectF(0.25f, 0f, 0.75f, 1f), autoTrim = false)
        assertEquals(200, c.width); assertEquals(200, c.height)
        assertNotEquals(null, LogoTools.cropRect(10, 10, RectF(0.9f, 0.9f, 0.95f, 0.95f)))
        assertEquals(8, LogoTools.cropRect(100, 100, RectF(0.5f, 0.5f, 0.5f, 0.5f)).width())
        assertEquals(listOf(Partida("01.02", "Trazo y replanteo"), Partida("05")), parsePartidas(" 01.02  Trazo y replanteo\n\n05\n05 dup"))
    }
}
