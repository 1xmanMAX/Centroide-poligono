package com.scannerpromax.geo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import java.util.zip.ZipFile

/**
 * Robustez de Foto GPS: registro AL INSTANTE con la posición pendiente, recuperación tras la muerte del proceso
 * (fotos sin sello re-encoladas, disparos huérfanos registrados) y exportar que espera al procesado.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class GeoRecuperacionTest {
    private lateinit var ctx: Application
    private lateinit var store: GeoPhotoStore
    private lateinit var pid: String
    private val t0 = 1_793_800_000_000L
    private val fix = GeoFix(-12.045667, -77.030444, 150.0, 4f, fixTimeUtcMs = t0)

    @Before fun setUp() = runBlocking<Unit> {
        ctx = ApplicationProvider.getApplicationContext()
        File(ctx.filesDir, "geofoto").deleteRecursively()
        File(ctx.cacheDir, "geo_shots").deleteRecursively()
        store = GeoPhotoStore(ctx)
        store.tiles.offlineOnly = true
        pid = store.createProject("Obra de prueba").id
    }

    private fun shotFile(f: File = store.newShotFile(pid)): File = f.also {
        val b = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        Canvas(b).drawColor(Color.rgb(120, 160, 90))
        it.parentFile?.mkdirs()
        it.outputStream().use { o -> b.compress(Bitmap.CompressFormat.JPEG, 90, o) }
        b.recycle()
    }

    @Test fun registroInmediatoConPosicionPendiente() = runBlocking<Unit> {
        val m = store.registerPhoto(pid, shotFile(), CaptureContext(null, null, 1_000L, t0, fuente = FuenteFoto.INTERNA, loteId = "L1", sinDatos = true, gpsPendiente = true))
        // ya está en la galería, sin posición y marcada como pendiente
        val reg = store.photo(pid, m.id)!!
        assertNull(reg.fix); assertTrue(reg.gpsPendiente)
        store.processInBackground(pid, m.id, fixPendiente = { delay(200); fix }, gnssOffsetMs = 1_000L)
        assertTrue(m.id in store.processing.value)
        store.awaitProcessing(listOf(m.id))
        val done = store.photo(pid, m.id)!!
        assertEquals(fix.lat, done.fix!!.lat, 1e-9)
        assertFalse(done.gpsPendiente)
        assertEquals(t0 + 1_000L, done.gnssTimeMs)
        assertTrue(store.stampedFile(done).isFile)
    }

    @Test fun posicionQueNoLlegaQuedaSinGpsYSinMarca() = runBlocking<Unit> {
        val m = store.registerPhoto(pid, shotFile(), CaptureContext(null, null, null, t0, fuente = FuenteFoto.INTERNA, gpsPendiente = true))
        store.processInBackground(pid, m.id, fixPendiente = { null })
        store.awaitProcessing(listOf(m.id))
        val done = store.photo(pid, m.id)!!
        assertNull(done.fix); assertFalse(done.gpsPendiente)
    }

    @Test fun trasMorirElProcesoReencolaYRecuperaHuerfanos() = runBlocking<Unit> {
        // foto registrada cuyo sello no llegó a hacerse (el proceso murió) y con la posición pendiente
        val m = store.registerPhoto(pid, shotFile(), CaptureContext(null, null, null, t0, fuente = FuenteFoto.INTERNA, gpsPendiente = true))
        assertFalse(store.stampedFile(store.photo(pid, m.id)!!).isFile)
        // disparo que no llegó a registrarse
        val orphan = shotFile()
        orphan.setLastModified(System.currentTimeMillis() - 60_000)
        // «nuevo proceso»: otro almacén sobre los mismos archivos
        val s2 = GeoPhotoStore(ctx).apply { tiles.offlineOnly = true }
        val job = s2.recoverPending(processStartWallMs = System.currentTimeMillis())
        assertNotNull(job)
        job!!.join()
        s2.awaitProcessing(s2.db(pid)!!.fotos.map { it.id })
        val fotos = s2.db(pid)!!.fotos
        assertEquals(2, fotos.size)
        assertTrue(fotos.all { s2.stampedFile(it).isFile })
        assertTrue(fotos.none { it.gpsPendiente })
        val rec = fotos.first { it.id != m.id }
        assertTrue(rec.sinDatos); assertNotNull(rec.loteId)
        assertFalse(orphan.exists())
        // una sola vez por proceso
        assertNull(s2.recoverPending(processStartWallMs = System.currentTimeMillis()))
    }

    @Test fun losDisparosDeEsteProcesoNoSeTocan() = runBlocking<Unit> {
        val f = shotFile()
        val s2 = GeoPhotoStore(ctx)
        s2.recoverPending(processStartWallMs = System.currentTimeMillis() - 3_600_000L)!!.join()
        assertTrue(f.exists())
        assertTrue(s2.db(pid)!!.fotos.isEmpty())
    }

    @Test fun exportarEsperaAlProcesadoYNoPierdeFotos() = runBlocking<Unit> {
        val ids = (0 until 3).map { i ->
            val m = store.registerPhoto(pid, shotFile(), CaptureContext(fix, null, null, t0 + i * 60_000L, fuente = FuenteFoto.INTERNA))
            m.id
        }
        // una en proceso (con espera), otra sin proceso alguno (proceso cortado), otra normal
        store.processInBackground(pid, ids[0], fixPendiente = { delay(300); fix })
        store.processInBackground(pid, ids[2])
        val zip = File(ctx.cacheDir, "exp_test.zip")
        val rows = store.export(pid, AlcanceExport.Todo, ExportVariant.STAMPED, paraIa = false, out = zip)
        assertEquals(3, rows.size)
        ZipFile(zip).use { z -> assertEquals(3, z.entries().toList().count { it.name.endsWith(".jpg") }) }
    }

    @Test fun exportarCanceladoNoDejaZipYLosJpegVanSinRecomprimir() = runBlocking<Unit> {
        repeat(3) { i -> store.registerPhoto(pid, shotFile(), CaptureContext(fix, null, null, t0 + i * 60_000L, fuente = FuenteFoto.INTERNA)).also { store.finishPhoto(pid, it.id) } }
        // completo: JPEG en STORED con CRC correcto (ZipFile lo comprueba al leer)
        val ok = File(ctx.cacheDir, "share/ok.zip").apply { parentFile?.mkdirs() }
        store.export(pid, AlcanceExport.Todo, ExportVariant.STAMPED, paraIa = false, out = ok)
        ZipFile(ok).use { z ->
            val jpgs = z.entries().toList().filter { it.name.endsWith(".jpg") }
            assertEquals(3, jpgs.size)
            assertTrue(jpgs.all { it.method == java.util.zip.ZipEntry.STORED })
            jpgs.forEach { e -> assertEquals(e.size, z.getInputStream(e).readBytes().size.toLong()) }
        }
        // cancelado a mitad: excepción de cancelación y sin ZIP a medias
        val zip = File(ctx.cacheDir, "share/cancelado.zip")
        val job = kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            store.export(pid, AlcanceExport.Todo, ExportVariant.STAMPED, paraIa = false, out = zip) { d, _ -> if (d >= 1) Thread.sleep(400) }
        }
        delay(150)
        while (!zip.exists() && job.isActive) delay(20)
        job.cancel(); job.join()
        assertFalse(zip.exists())
    }

    @Test fun limpiaExportacionesDeMasDeUnDia() {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val viejo = File(dir, "viejo.zip").apply { writeText("x"); setLastModified(System.currentTimeMillis() - 2 * 86_400_000L) }
        val nuevo = File(dir, "nuevo.zip").apply { writeText("x") }
        assertEquals(1, store.limpiarExportacionesViejas())
        assertFalse(viejo.exists()); assertTrue(nuevo.exists())
    }
}
