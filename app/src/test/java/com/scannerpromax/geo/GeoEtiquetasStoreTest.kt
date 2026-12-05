package com.scannerpromax.geo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Etiquetas en el almacén (crear, etiquetar, renombrar, archivar, eliminar, persistencia y db.json antiguos), en el
 * ZIP (manifiesto y CSV), ediciones del panel sin tocar el original, ingesta de la cámara nativa y miniaturas.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class GeoEtiquetasStoreTest {
    private lateinit var ctx: Application
    private lateinit var store: GeoPhotoStore
    private lateinit var pid: String
    private val t0 = 1_793_800_000_000L

    @Before fun setUp() = runBlocking<Unit> {
        ctx = ApplicationProvider.getApplicationContext()
        File(ctx.filesDir, "geofoto").deleteRecursively()
        store = GeoPhotoStore(ctx)
        store.tiles.offlineOnly = true
        pid = store.createProject("Obra de prueba").id
    }

    private fun shotFile(w: Int = 400, h: Int = 300): File = store.newShotFile().also { f ->
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(b).drawColor(Color.rgb(120, 160, 90))
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        b.recycle()
    }

    private fun pixels(f: File): IntArray {
        val b = android.graphics.BitmapFactory.decodeFile(f.absolutePath)
        return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    }

    private suspend fun foto(i: Int, fuente: FuenteFoto = FuenteFoto.INTERNA, fix: GeoFix? = null): GeoPhotoMeta {
        val m = store.registerPhoto(pid, shotFile(), CaptureContext(fix, null, null, t0 + i * 60_000L, fuente = fuente))
        store.processInBackground(pid, m.id)
        store.awaitProcessing(listOf(m.id))
        return store.photo(pid, m.id)!!
    }

    @Test fun crearEtiquetarRenombrarArchivarEliminar() = runBlocking<Unit> {
        val a = foto(1); val b = foto(2); val c = foto(3)
        assertTrue(store.createEtiqueta(pid, "mov tierras") is Etiquetas.Validacion.Ok)
        assertTrue(store.createEtiqueta(pid, "MOVTIERRAS") is Etiquetas.Validacion.Error)
        assertEquals(2, store.tagPhotos(pid, listOf(a.id, b.id), listOf("MovTierras")))
        store.tagPhotos(pid, listOf(c.id), listOf("nivelación")) // nueva: queda en la lista del proyecto
        assertEquals(listOf("MovTierras", "Nivelación"), store.db(pid)!!.proyecto.etiquetas.map { it.nombre })
        assertEquals(2, store.etiquetaUsage(pid, "movtierras"))

        // renombrar: proyecto y fotos (y sus metadatos)
        assertTrue(store.renameEtiqueta(pid, "MovTierras", "excavación") is Etiquetas.Validacion.Ok)
        assertEquals(listOf("Excavación"), store.photo(pid, a.id)!!.etiquetas)
        assertTrue(store.renameEtiqueta(pid, "Excavación", "Nivelacion") is Etiquetas.Validacion.Error) // ya existe
        assertEquals("Excavación", GeoMetadata.readXmp(store.stampedFile(store.photo(pid, a.id)!!))!!.tags)

        // archivar: sale de las activas, las fotos la conservan
        store.archiveEtiqueta(pid, "excavacion", true)
        assertEquals(listOf("Nivelación"), Etiquetas.activas(store.db(pid)!!.proyecto.etiquetas).map { it.nombre })
        assertEquals(listOf("Excavación"), store.photo(pid, b.id)!!.etiquetas)

        // eliminar: se quita de las fotos
        store.deleteEtiqueta(pid, "Excavación")
        assertTrue(store.photo(pid, a.id)!!.etiquetas.isEmpty())
        assertEquals(listOf("Nivelación"), store.db(pid)!!.proyecto.etiquetas.map { it.nombre })

        // persistencia: otro almacén lee lo mismo del db.json
        val otro = GeoPhotoStore(ctx)
        assertEquals(listOf("Nivelación"), otro.db(pid)!!.proyecto.etiquetas.map { it.nombre })
        assertEquals(listOf("Nivelación"), otro.photo(pid, c.id)!!.etiquetas)
    }

    @Test fun dbJsonAntiguoSinEtiquetas() {
        val viejo = """{"proyecto":{"id":"P1","nombre":"Obra"},"fotos":[{"id":"F1","captureTimeMs":1,"timeZoneId":"UTC","tzOffsetMinutes":0,"etiquetas":["vaciado de concreto"]}]}"""
        val db = Json { ignoreUnknownKeys = true }.decodeFromString(ProyectoDb.serializer(), viejo)
        assertTrue(db.proyecto.etiquetas.isEmpty()); assertNull(db.proyecto.ultimaEtiqueta)
        assertEquals(listOf("vaciado de concreto"), db.fotos[0].etiquetas)
        val s = Json { ignoreUnknownKeys = true }.decodeFromString(GeoSettings.serializer(), """{"camaraTelefono":true}""")
        assertEquals(4, s.columnasGaleria); assertTrue(s.pestanaGaleria.isEmpty()); assertFalse(s.nocheForzada); assertFalse(s.selloEnCamara)
    }

    @Test fun loteRecuerdaLaUltimaEtiqueta() = runBlocking<Unit> {
        val a = foto(1)
        store.applyBatch(pid, listOf(a.id), DatosLote(ref = "Zanja", etiquetas = listOf("Nivelación")))
        val p = store.db(pid)!!.proyecto
        assertEquals("Nivelación", p.ultimaEtiqueta)
        assertEquals(listOf("Nivelación"), p.etiquetas.map { it.nombre })
    }

    @Test fun etiquetasEnManifiestoYCsvYCamara() = runBlocking<Unit> {
        val fix = GeoFix(-12.045667, -77.030444, 150.0, 4f, fixTimeUtcMs = t0)
        val a = foto(1, FuenteFoto.NATIVA, fix.copy(provider = "exif"))
        val b = foto(2, FuenteFoto.INTERNA, fix)
        store.tagPhotos(pid, listOf(a.id), listOf("MovTierras"))
        store.createEtiqueta(pid, "Archivada"); store.archiveEtiqueta(pid, "Archivada", true)
        val zip = File(ctx.cacheDir, "e.zip")
        store.export(pid, ExportRange.ALL, ExportVariant.BOTH, paraIa = false, out = zip)
        ZipFile(zip).use { z ->
            val root = z.entries().toList().first { it.name.endsWith("manifiesto.json") }.name.substringBefore("/")
            fun txt(n: String) = String(z.getInputStream(z.getEntry("$root/$n")).readBytes(), Charsets.UTF_8)
            val man = Json.parseToJsonElement(txt("manifiesto.json")) as JsonObject
            val etq = man["etiquetas"] as JsonArray
            assertEquals(listOf("MovTierras", "Archivada"), etq.map { (it as JsonObject)["nombre"]!!.jsonPrimitive.content })
            assertEquals("1", (etq[0] as JsonObject)["fotos"]!!.jsonPrimitive.content)
            assertEquals("true", (etq[1] as JsonObject)["archivada"]!!.jsonPrimitive.content)
            val fotos = (man["fotos"] as JsonArray).map { it as JsonObject }.associateBy { it["id"]!!.jsonPrimitive.content }
            assertEquals("MovTierras", (fotos.getValue(a.id)["etiquetas"] as JsonArray)[0].jsonPrimitive.content)
            assertEquals("nativa", fotos.getValue(a.id)["camara"]!!.jsonPrimitive.content)
            assertEquals("camara", fotos.getValue(a.id)["origen_gps"]!!.jsonPrimitive.content)
            assertEquals("app", fotos.getValue(b.id)["camara"]!!.jsonPrimitive.content)
            assertEquals("app", fotos.getValue(b.id)["origen_gps"]!!.jsonPrimitive.content)
            assertTrue(txt("indice_fotos.csv").contains(";MovTierras;"))
            assertTrue(txt("LEEME_PARA_IA.md").contains("`etiquetas[]`"))
        }
    }

    @Test fun ingestaNativaOriginalByteAByteYEdicionSinTocarlo() = runBlocking<Unit> {
        val shot = shotFile(640, 480)
        // el JPEG del teléfono con su EXIF (fecha y GPS propios)
        ExifInterface(shot.absolutePath).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:11:05 10:00:00")
            setAttribute(ExifInterface.TAG_MAKE, "samsung"); setAttribute(ExifInterface.TAG_MODEL, "SM-S928B")
            saveAttributes()
        }
        val bytes = shot.readBytes()
        val pixAntes = pixels(shot)
        val exif = CaptureMerge.read(shot)
        val tz = java.util.TimeZone.getTimeZone("America/Lima")
        val launch = CaptureMerge.parseExifTime("2026:11:05 09:59:50", null, null, tz)!!
        val ing = CaptureMerge.ingestaNativa(exif, launch, launch + 30_000, tz, launchFix = GeoFix(-12.0, -77.0, accuracyM = 6f, fixTimeUtcMs = launch), backFix = null)
        assertEquals("exif", ing.fuenteHora); assertEquals("app", ing.origenGps)
        val m = store.registerPhoto(pid, shot, CaptureContext(ing.fix, null, null, ing.captureMs, fuente = FuenteFoto.NATIVA, sinDatos = true))
        store.processInBackground(pid, m.id); store.awaitProcessing(listOf(m.id))
        val orig = store.originalFile(m)
        // original.jpg = el JPEG del teléfono SIN recodificar (mismos píxeles) y con su EXIF (marca, modelo, fecha);
        // la app solo le añade sus etiquetas EXIF/XMP, como a cualquier original
        assertArrayEquals("mismos píxeles", pixAntes, pixels(orig))
        assertEquals("SM-S928B", ExifInterface(orig.absolutePath).getAttribute(ExifInterface.TAG_MODEL))
        assertEquals("samsung", ExifInterface(orig.absolutePath).getAttribute(ExifInterface.TAG_MAKE))
        assertEquals(CaptureMerge.parseExifTime("2026:11:05 10:00:00", null, null, tz), ing.captureMs) // hora del EXIF, no la de retorno
        val origAntes = orig.readBytes()
        assertEquals(FuenteFoto.NATIVA, store.photo(pid, m.id)!!.fuente)
        assertEquals(ing.captureMs, store.photo(pid, m.id)!!.captureTimeMs)
        val tec = DatosTecnicos.leer(orig)
        assertEquals("Samsung SM-S928B", tec.dispositivo); assertEquals(640, tec.ancho)

        // ediciones del panel: se guardan al momento y el original no cambia
        store.editPhoto(pid, m.id, CambioFoto.Textos("Eje 3", "", ""))
        store.editPhoto(pid, m.id, CambioFoto.EtiquetasFoto(poner = listOf("Encofrado")))
        store.editPhoto(pid, m.id, CambioFoto.Estado(null))
        val e = store.photo(pid, m.id)!!
        assertEquals("Eje 3", e.ref); assertEquals(listOf("Encofrado"), e.etiquetas); assertFalse(e.sinDatos)
        assertEquals(listOf("Encofrado"), store.db(pid)!!.proyecto.etiquetas.map { it.nombre })
        assertArrayEquals("las ediciones del panel no tocan original.jpg", origAntes, orig.readBytes())
        assertTrue(GeoPhotoStore(ctx).photo(pid, m.id)!!.ref == "Eje 3")
    }

    @Test fun miniaturaPequenaYCacheada() {
        val src = shotFile(2000, 1500)
        val dir = File(ctx.cacheDir, "thumbs_test").apply { deleteRecursively() }
        assertEquals(8, GeoThumbs.muestreo(4000, 3000, 256)) // 3000/8 = 375 ≥ 256 > 3000/16
        val t = GeoThumbs.obtener(dir, src)!!
        assertEquals(GeoThumbs.LADO, GeoThumbs.ladoDe(t))
        assertEquals(t, GeoThumbs.cacheada(dir, src))
        // la foto cambia (re-estampada): otra miniatura y la antigua se borra
        src.setLastModified(src.lastModified() + 5_000)
        val t2 = GeoThumbs.obtener(dir, src)!!
        assertFalse(t == t2); assertFalse(t.exists())
    }

    /** Exportar una lista explícita de fotos desde el almacén (Exportar (n) de la galería) y la estimación de tamaño. */
    @Test fun exportarSeleccionadasYEstimarTamano() = runBlocking<Unit> {
        val a = foto(1); foto(2); val c = foto(3)
        val zip = File(ctx.cacheDir, "sel.zip")
        val rows = store.export(pid, AlcanceExport.Seleccion(listOf(c.id, a.id)), ExportVariant.BOTH, paraIa = false, out = zip, compresion = CompresionExport.HD)
        assertEquals(listOf(a.id, c.id), rows.map { it.meta.id })
        ZipFile(zip).use { z ->
            val names = z.entries().toList().map { it.name }
            assertEquals(4, names.count { it.endsWith(".jpg") })
            assertTrue(names.any { "/con_sello/" in it }); assertTrue(names.any { "/sin_sello/" in it })
            val man = Json.parseToJsonElement(String(z.getInputStream(z.getEntry(names.first { it.endsWith("manifiesto.json") })).readBytes(), Charsets.UTF_8)) as JsonObject
            assertEquals("seleccion", (man["alcance"] as JsonObject)["tipo"]!!.jsonPrimitive.content)
        }
        // estimación: tamaños y dimensiones de los archivos de la app, sin comprimir nada
        val fuentes = store.fuentesEstimacion(listOf(a, c))
        assertEquals(2, fuentes.size)
        fuentes.forEach { (st, or) ->
            assertTrue(st!!.bytes > 0 && st.ancho > 0 && st.alto > 0)
            assertTrue(or!!.bytes > 0 && or.ancho > 0)
        }
        val (antes, despues) = EstimacionTamano.total(fuentes, ExportVariant.BOTH, CompresionExport.HD, paraIa = false)
        assertEquals(fuentes.sumOf { it.first!!.bytes + it.second!!.bytes }, antes)
        assertTrue(despues in 1..antes)
    }
}
