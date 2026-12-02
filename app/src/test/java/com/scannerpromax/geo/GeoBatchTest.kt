package com.scannerpromax.geo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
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

/**
 * Flujo «tomar ahora, datos después»: fotos registradas al instante como «Sin datos» con su lote, sello en segundo
 * plano, y el formulario del lote que aplica los MISMOS datos a todas (incidencia nueva, continuación y cierre).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class GeoBatchTest {
    private lateinit var store: GeoPhotoStore
    private lateinit var pid: String
    private val t0 = 1_793_800_000_000L // nov 2026
    private val fix = GeoFix(-12.045667, -77.030444, 150.0, 4f, fixTimeUtcMs = t0)

    @Before fun setUp() = runBlocking<Unit> {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        File(ctx.filesDir, "geofoto").deleteRecursively()
        store = GeoPhotoStore(ctx)
        store.tiles.offlineOnly = true
        val p = store.createProject("Obra de prueba")
        pid = p.id
        store.updateProject(pid) { it.copy(partidas = listOf(Partida("02.01", "Concreto en zapatas"), Partida("03.01", "Encofrado"))) }
    }

    private fun shotFile(): File = store.newShotFile().also { f ->
        val b = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        Canvas(b).drawColor(Color.rgb(120, 160, 90))
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        b.recycle()
    }

    /** Lo que hace la cámara al disparar: registrar «Sin datos» y lanzar el sello en segundo plano. */
    private suspend fun shoot(lote: String, n: Int, start: Long): List<GeoPhotoMeta> = (0 until n).map { i ->
        val m = store.registerPhoto(pid, shotFile(), CaptureContext(fix, null, null, start + i * 60_000L, fuente = FuenteFoto.INTERNA, loteId = lote, sinDatos = true))
        store.processInBackground(pid, m.id)
        m
    }

    private fun pixels(f: File): IntArray {
        val b = BitmapFactory.decodeFile(f.absolutePath)
        return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    }

    @Test fun loteAplicaLosMismosDatosANFotos() = runBlocking<Unit> {
        val lote = store.newLoteId()
        val fotos = shoot(lote, 4, t0)
        // registradas al instante, sin datos, en su lote; el número correlativo sigue
        assertEquals(listOf(1, 2, 3, 4), fotos.map { it.numero })
        val pend = store.db(pid)!!.lotesSinDatos()
        assertEquals(1, pend.size); assertEquals(lote, pend[0].first); assertEquals(4, pend[0].second.size)
        store.awaitProcessing(fotos.map { it.id })
        val stampedBefore = fotos.map { pixels(store.stampedFile(store.photo(pid, it.id)!!)) }

        val inc = store.applyBatch(pid, fotos.map { it.id }, DatosLote(
            partida = "02.01", ref = "Eje A-3", descripcion = "Vaciado de zapatas", progresiva = "0+120",
            etiquetas = listOf("vaciado", " concreto ", "vaciado"),
        ))
        assertNull(inc)
        val db = store.db(pid)!!
        assertTrue(db.lotesSinDatos().isEmpty())
        assertTrue(db.lotes.none { it.id == lote })
        assertEquals("02.01", db.proyecto.ultimaPartida)
        for ((i, f) in fotos.withIndex()) {
            val m = store.photo(pid, f.id)!!
            assertFalse(m.sinDatos)
            assertEquals("02.01", m.partida); assertEquals("Eje A-3", m.ref); assertEquals("0+120", m.progresiva)
            assertEquals(listOf("vaciado", "concreto"), m.etiquetas)
            // metadatos escritos en el original y en la copia con sello
            assertEquals("Vaciado de zapatas", GeoMetadata.readXmp(store.originalFile(m))!!.description)
            assertEquals("Vaciado de zapatas", GeoMetadata.readXmp(store.stampedFile(m))!!.description)
            assertEquals("02.01", GeoMetadata.readXmp(store.stampedFile(m))!!.partida)
            // el sello NO cambia (mismos píxeles)
            assertTrue("sello de ${m.codigo} cambiado", stampedBefore[i].contentEquals(pixels(store.stampedFile(m))))
        }
    }

    @Test fun problemaCreaContinuaYCierraIncidencia() = runBlocking<Unit> {
        // 1) lote con problema NUEVO (INICIO): la incidencia empieza con la primera foto
        val l1 = store.newLoteId()
        store.upsertLote(pid, Lote(l1, t0, problema = true))
        val f1 = shoot(l1, 2, t0)
        val inc = store.applyBatch(pid, f1.map { it.id }, DatosLote(
            partida = "02.01", ref = "Frente 1",
            problema = ProblemaLote(TipoIncidencia.LLUVIA, null, FaseIncidencia.INICIO, listOf("02.01"), "Lluvia intensa"),
        ))!!
        assertEquals("INC-001", inc.codigo); assertTrue(inc.abierta); assertEquals(t0, inc.inicioMs)
        assertEquals(TipoIncidencia.LLUVIA, inc.tipo)
        f1.forEach { val m = store.photo(pid, it.id)!!; assertEquals(inc.id, m.incidenciaId); assertEquals(FaseIncidencia.INICIO, m.fase) }
        assertEquals("INICIO", GeoMetadata.readXmp(store.originalFile(store.photo(pid, f1[0].id)!!))!!.phase)

        // 2) otro lote que CONTINÚA la misma incidencia (SEGUIMIENTO): misma incidencia, partidas y descripción ampliadas
        val l2 = store.newLoteId()
        val f2 = shoot(l2, 3, t0 + 86_400_000L)
        val inc2 = store.applyBatch(pid, f2.map { it.id }, DatosLote(
            problema = ProblemaLote(TipoIncidencia.OTRO, inc.id, FaseIncidencia.SEGUIMIENTO, listOf("03.01"), "Sigue lloviendo"),
        ))!!
        assertEquals(inc.id, inc2.id); assertTrue(inc2.abierta)
        assertEquals(TipoIncidencia.LLUVIA, inc2.tipo) // el tipo de la existente no cambia
        assertEquals(listOf("02.01", "03.01"), inc2.partidas)
        assertEquals("Lluvia intensa\nSigue lloviendo", inc2.descripcion)
        assertEquals(1, store.db(pid)!!.incidencias.size)

        // 3) FIN: la cierra con la hora de la última foto del lote
        val l3 = store.newLoteId()
        val f3 = shoot(l3, 2, t0 + 3 * 86_400_000L)
        val inc3 = store.applyBatch(pid, f3.map { it.id }, DatosLote(problema = ProblemaLote(incidenciaId = inc.id, fase = FaseIncidencia.FIN)))!!
        assertFalse(inc3.abierta)
        assertEquals(t0 + 3 * 86_400_000L + 60_000L, inc3.finMs)
        assertEquals(4L, inc3.dias(zone = java.time.ZoneId.of("America/Lima")))
        val fases = store.db(pid)!!.fotos.filter { it.incidenciaId == inc.id }.map { it.fase }
        assertEquals(listOf(FaseIncidencia.INICIO, FaseIncidencia.INICIO, FaseIncidencia.SEGUIMIENTO, FaseIncidencia.SEGUIMIENTO,
            FaseIncidencia.SEGUIMIENTO, FaseIncidencia.FIN, FaseIncidencia.FIN), fases)

        // 4) problema nuevo que se abre y cierra en el mismo lote (FIN directo)
        val l4 = store.newLoteId()
        val f4 = shoot(l4, 1, t0 + 5 * 86_400_000L)
        val inc4 = store.applyBatch(pid, f4.map { it.id }, DatosLote(problema = ProblemaLote(TipoIncidencia.ACCIDENTE, null, FaseIncidencia.FIN)))!!
        assertEquals("INC-002", inc4.codigo); assertFalse(inc4.abierta)

        // 5) lote normal: sin incidencia
        val l5 = store.newLoteId()
        val f5 = shoot(l5, 1, t0 + 6 * 86_400_000L)
        assertNull(store.applyBatch(pid, f5.map { it.id }, DatosLote(ref = "Todo bien")))
        assertNull(store.photo(pid, f5[0].id)!!.incidenciaId)
    }

    @Test fun sinDatosPendientesYExportados() = runBlocking<Unit> {
        val a = store.newLoteId(); val b = store.newLoteId()
        val fa = shoot(a, 2, t0)
        val fb = shoot(b, 3, t0 + 3_600_000L)
        store.upsertLote(pid, Lote(b, t0, problema = true))
        store.awaitProcessing((fa + fb).map { it.id })
        // se sale sin rellenar: quedan «Sin datos», agrupadas por lote (el más antiguo primero)
        val pend = store.db(pid)!!.lotesSinDatos()
        assertEquals(listOf(a, b), pend.map { it.first })
        assertEquals(listOf(2, 3), pend.map { it.second.size })
        assertTrue(store.db(pid)!!.lotes.first { it.id == b }.problema)
        // metadatos: lote y marca de pendiente
        val m = store.photo(pid, fa[0].id)!!
        assertNotNull(store.stampedFile(m).takeIf { it.isFile })
        // se relee igual tras reiniciar la app
        val again = GeoPhotoStore(ApplicationProvider.getApplicationContext<Application>())
        assertEquals(5, again.db(pid)!!.fotos.count { it.sinDatos })
        // ZIP: el manifiesto avisa a la IA de las fotos sin datos
        val zip = File.createTempFile("geo", ".zip")
        store.export(pid, ExportRange.ALL, ExportVariant.STAMPED, paraIa = false, out = zip)
        java.util.zip.ZipFile(zip).use { z ->
            val e = z.entries().toList().first { it.name.endsWith("manifiesto.json") }
            val man = String(z.getInputStream(e).readBytes(), Charsets.UTF_8)
            assertTrue(man, man.contains("\"sin_datos\": true") && man.contains("\"lote\": \"$a\""))
        }
        // completar uno de los lotes desde la galería: solo ese deja de estar pendiente
        store.applyBatch(pid, fb.map { it.id }, DatosLote(ref = "Completado luego"))
        assertEquals(listOf(a), store.db(pid)!!.lotesSinDatos().map { it.first })
        zip.delete()
    }

    @Test fun borrarFotoEnProcesoNoDejaRestos() = runBlocking<Unit> {
        val l = store.newLoteId()
        val f = shoot(l, 1, t0)[0]
        store.deletePhoto(pid, f.id)
        assertNull(store.photo(pid, f.id))
        assertFalse(store.photoDir(pid, f.id).exists())
    }
}
