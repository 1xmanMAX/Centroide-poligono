package com.scannerpromax.geo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.scannerpromax.imaging.BitmapIO
import kotlinx.coroutines.runBlocking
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
import java.util.zip.ZipFile

/**
 * Fotos en HORIZONTAL: orientación (EXIF de la cámara) aplicada ANTES del sello, recorte automático centrado de las
 * fotos verticales al formato del proyecto (4:3 / 16:9), «Ajustar encuadre», re-estampado que respeta el recorte,
 * original intacto y ZIP con la foto recortada (y el recorte en el manifiesto). Deja imágenes de ejemplo en
 * app/build/geo-samples/ (sello sobre foto horizontal y recorte).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class GeoCropStoreTest {
    private lateinit var store: GeoPhotoStore
    private lateinit var pid: String
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val t0 = 1_793_800_000_000L // nov 2026
    private val fix = GeoFix(-15.840221, -70.021881, 3825.0, 4f, fixTimeUtcMs = t0)
    private val samples = File("build/geo-samples").apply { mkdirs() }

    @Before fun setUp() = runBlocking<Unit> {
        File(ctx.filesDir, "geofoto").deleteRecursively()
        store = GeoPhotoStore(ctx)
        store.tiles.offlineOnly = true
        val p = store.createProject("Proyecto Z")
        pid = p.id
        store.updateProject(pid) { it.copy(distrito = "Puno", provincia = "Puno", region = "Puno") }
        // logo de ejemplo (círculo azul con letras)
        val logo = Bitmap.createBitmap(240, 120, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            val c = Canvas(this)
            c.drawCircle(60f, 60f, 55f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 70, 160) })
            c.drawText("OBRA", 125f, 75f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 70, 160); textSize = 44f; isFakeBoldText = true })
        }
        val lf = File(ctx.cacheDir, "logo_test.png").also { f -> f.outputStream().use { logo.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        store.addLogoFile(pid, lf)
    }

    /**
     * «Foto» de obra DERECHA [w]×[h]: cielo arriba (azul), terreno abajo (marrón), una caseta gris y un poste rojo a
     * la izquierda (para ver la orientación). Marca: franja AZUL PURO en la parte de arriba.
     */
    private fun scene(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val horizon = h * 0.55f
        for (y in 0 until horizon.toInt()) {
            val t = y / horizon
            c.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), Paint().apply { color = Color.rgb((120 + 80 * t).toInt(), (170 + 50 * t).toInt(), 235) })
        }
        c.drawRect(0f, 0f, w.toFloat(), h * 0.06f, Paint().apply { color = Color.rgb(0, 0, 255) })
        c.drawRect(0f, horizon, w.toFloat(), h.toFloat(), Paint().apply { color = Color.rgb(130, 100, 70) })
        c.drawRect(w * 0.45f, horizon - h * 0.22f, w * 0.75f, horizon + h * 0.05f, Paint().apply { color = Color.rgb(150, 150, 150) })
        c.drawRect(w * 0.12f, horizon - h * 0.35f, w * 0.15f, horizon + h * 0.02f, Paint().apply { color = Color.rgb(200, 30, 30) })
        for (i in 0..6) c.drawCircle(w * (0.1f + i * 0.13f), h * 0.85f, h * 0.02f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(90, 70, 50) })
        return b
    }

    /**
     * JPEG «del sensor» que, con la etiqueta EXIF de [rotationDeg] (lo que escribe CameraX según targetRotation), se
     * ve como [upright].
     */
    private fun sensorJpeg(upright: Bitmap, rotationDeg: Int): File {
        val sensor = if (rotationDeg == 0) upright else Bitmap.createBitmap(upright, 0, 0, upright.width, upright.height, Matrix().apply { postRotate(-rotationDeg.toFloat()) }, true)
        val f = store.newShotFile()
        f.outputStream().use { sensor.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        val tag = when (rotationDeg) { 90 -> ExifInterface.ORIENTATION_ROTATE_90; 180 -> ExifInterface.ORIENTATION_ROTATE_180; 270 -> ExifInterface.ORIENTATION_ROTATE_270; else -> ExifInterface.ORIENTATION_NORMAL }
        ExifInterface(f.absolutePath).apply { setAttribute(ExifInterface.TAG_ORIENTATION, tag.toString()); setAttribute(ExifInterface.TAG_MAKE, "Fabricante"); saveAttributes() }
        return f
    }

    private suspend fun take(upright: Bitmap, rotationDeg: Int, minutes: Int = 0): GeoPhotoMeta {
        val m = store.registerPhoto(pid, sensorJpeg(upright, rotationDeg), CaptureContext(fix, 80f, null, t0 + minutes * 60_000L, fuente = FuenteFoto.INTERNA, loteId = "L1", sinDatos = true))
        store.processInBackground(pid, m.id)
        store.awaitProcessing(listOf(m.id))
        return store.photo(pid, m.id)!!
    }

    /** Foto final SIN sello tal como sale del teléfono a resolución completa (ya no se guarda recorte.jpg). */
    private fun clean(m: GeoPhotoMeta): File =
        File(ctx.cacheDir, "clean_${m.id}.jpg").also { store.panelPhoto(m, stamped = false, modo = CompresionExport.ORIGINAL, dst = it) }

    private fun size(f: File): Pair<Int, Int> = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(f.absolutePath, it) }.let { it.outWidth to it.outHeight }
    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes())
    private fun pixelsOfOriginal(f: File): IntArray = BitmapFactory.decodeFile(f.absolutePath).let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } }
    private fun isBlue(c: Int) = Color.blue(c) > 200 && Color.red(c) < 60 && Color.green(c) < 60

    private fun save(name: String, f: File) = f.copyTo(File(samples, name), overwrite = true)
    private fun savePng(name: String, b: Bitmap) = File(samples, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    // ------------------------------------------------------------------ orientación + sello en horizontal

    /** Teléfono de lado (sensor 90/180/270 + EXIF): la foto final es horizontal, derecha, y el sello va abajo a la izquierda. */
    @Test fun horizontalConGiroDelSensor() = runBlocking<Unit> {
        for (rot in listOf(0, 90, 180, 270)) {
            val up = scene(800, 600)
            val m = take(up, rot)
            // landscape 4:3 = el formato por defecto: sin recorte
            assertNull("rot=$rot", m.recorte)
            assertEquals(FormatoFoto.HORIZONTAL_4_3, m.formato)
            val st = store.stampedFile(m)
            assertEquals("rot=$rot", 800 to 600, size(st))
            // la foto con sello está DERECHA: franja azul arriba, terreno abajo
            val b = BitmapFactory.decodeFile(st.absolutePath)
            assertTrue("rot=$rot arriba azul", isBlue(b.getPixel(400, 10)))
            assertFalse("rot=$rot abajo no azul", isBlue(b.getPixel(400, 590)))
            // sello: texto blanco abajo a la izquierda de la foto derecha (no en un lado)
            val white = { x0: Int, y0: Int, x1: Int, y1: Int ->
                var n = 0
                for (y in y0 until y1 step 2) for (x in x0 until x1 step 2) { val c = b.getPixel(x, y); if (Color.red(c) > 235 && Color.green(c) > 235 && Color.blue(c) > 235) n++ }
                n
            }
            assertTrue("rot=$rot sello abajo", white(0, 480, 500, 600) > 30)
            assertEquals("rot=$rot sin sello en el lado derecho medio", 0, white(700, 200, 800, 400))
            // EXIF de la foto con sello: ya derecha
            assertEquals(ExifInterface.ORIENTATION_NORMAL, ExifInterface(st.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, -1))
            // el original conserva la orientación que puso la cámara
            val expectedTag = when (rot) { 90 -> ExifInterface.ORIENTATION_ROTATE_90; 180 -> ExifInterface.ORIENTATION_ROTATE_180; 270 -> ExifInterface.ORIENTATION_ROTATE_270; else -> ExifInterface.ORIENTATION_NORMAL }
            assertEquals(expectedTag, ExifInterface(store.originalFile(m).absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, -1))
            if (rot == 90) save("1_horizontal_sello_sensor90.jpg", st)
        }
    }

    // ------------------------------------------------------------------ recorte automático de una foto vertical

    @Test fun verticalSeRecortaCentradoA43ConOriginalIntacto() = runBlocking<Unit> {
        val up = scene(900, 1200)
        val m = take(up, 90) // vertical: sensor de lado + EXIF 90 (lo normal con el teléfono en vertical)
        val r = m.recorte
        assertNotNull(r)
        assertEquals(0.21875f, r!!.top, 1e-4f); assertEquals(1f, r.width, 1e-4f); assertEquals(0.5625f, r.height, 1e-4f)
        assertFalse(m.recorteManual)
        val orig = store.originalFile(m); val clean = clean(m); val st = store.stampedFile(m)
        // en el teléfono NO se guarda copia recortada: el recorte es un parámetro y se aplica al salir
        assertFalse(File(store.photoDir(pid, m.id), "recorte.jpg").exists())
        assertEquals(900 to 675, size(clean))
        assertEquals(900 to 675, size(st))
        // el original sigue siendo el JPEG de la cámara (píxeles intactos; solo se le añadieron metadatos)
        assertEquals(1200 to 900, size(orig)) // en el sensor
        // la foto final = el centro de la foto derecha (no la parte de arriba)
        val b = BitmapFactory.decodeFile(clean.absolutePath)
        assertFalse("la franja azul de arriba quedó fuera", isBlue(b.getPixel(450, 5)))
        // metadatos: GPS, cámara y recorte en la foto final; el recorte también en el XMP
        val ex = ExifInterface(clean.absolutePath)
        assertEquals(-15.840221, ex.latLong!![0], 1e-6)
        assertEquals("Fabricante", ex.getAttribute(ExifInterface.TAG_MAKE))
        assertEquals(ExifInterface.ORIENTATION_NORMAL, ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, -1))
        val x = GeoMetadata.readXmp(clean)!!
        assertEquals("4:3", x.extra["OutputFormat"]); assertEquals("auto", x.extra["CropMode"]); assertNotNull(x.extra["Crop"])
        assertEquals("4:3", GeoMetadata.readXmp(st)!!.extra["OutputFormat"])
        save("2_vertical_recorte_auto_43_sello.jpg", st)

        // visualización: original derecho con el recuadro del recorte
        val vis = BitmapIO.decode(orig.absolutePath, 4_000_000).copy(Bitmap.Config.ARGB_8888, true)
        val (l, t, rr, bb) = r.toPixels(vis.width, vis.height).toList()
        val cv = Canvas(vis)
        val shade = Paint().apply { color = Color.argb(140, 0, 0, 0) }
        cv.drawRect(0f, 0f, vis.width.toFloat(), t.toFloat(), shade); cv.drawRect(0f, bb.toFloat(), vis.width.toFloat(), vis.height.toFloat(), shade)
        cv.drawRect(RectF(l.toFloat(), t.toFloat(), rr.toFloat(), bb.toFloat()), Paint().apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 4f })
        savePng("2_vertical_original_con_recuadro.png", vis)
    }

    @Test fun ajustarEncuadreYReestamparRespetanElRecorte() = runBlocking<Unit> {
        val m = take(scene(900, 1200), 90)
        val origSha = sha(store.originalFile(m))
        val origPx = pixelsOfOriginal(store.originalFile(m))
        // «Ajustar encuadre»: 16:9 arriba del todo
        val r169 = CropMath.move(CropMath.centered(900, 1200, 16f / 9f), 0f, -1f)
        val m2 = store.setCrop(pid, m.id, r169, FormatoFoto.HORIZONTAL_16_9)!!
        assertTrue(m2.recorteManual); assertEquals(FormatoFoto.HORIZONTAL_16_9, m2.formato)
        assertEquals(0f, m2.recorte!!.top, 1e-4f)
        val (cw, ch) = size(clean(m2))
        assertEquals(900, cw); assertEquals(16f / 9f, cw.toFloat() / ch, 0.01f)
        assertEquals(cw to ch, size(store.stampedFile(m2)))
        // ahora SÍ se ve la franja azul de arriba
        assertTrue(isBlue(BitmapFactory.decodeFile(clean(m2).absolutePath).getPixel(450, 3)))
        save("3_vertical_ajustado_169_sello.jpg", store.stampedFile(m2))
        // el original no se tocó (ni bytes: setCrop no reescribe sus metadatos)
        assertArrayEquals(origSha, sha(store.originalFile(m2)))

        // «Volver a estampar» (logo/sello nuevos) respeta el recorte guardado
        store.updateProject(pid) { it.copy(stamp = it.stamp.copy(textCorner = StampCorner.BOTTOM_RIGHT)) }
        assertEquals(1, store.restampAll(pid, listOf(m.id)))
        val m3 = store.photo(pid, m.id)!!
        assertEquals(m2.recorte, m3.recorte)
        assertEquals(cw to ch, size(store.stampedFile(m3)))
        assertArrayEquals(origPx, pixelsOfOriginal(store.originalFile(m3)))

        // «Original» = sin recorte: la foto final vuelve a ser el original (vertical) y el archivo recortado se borra
        val m4 = store.setCrop(pid, m.id, null, FormatoFoto.ORIGINAL)!!
        assertNull(m4.recorte)
        assertEquals(900 to 1200, size(clean(m4)))
        assertFalse(File(store.photoDir(pid, m.id), m4.cleanFile).exists())
        assertEquals(900 to 1200, size(store.stampedFile(m4)))
    }

    @Test fun formatoOriginalNoRecortaYFormatoSeRecuerda() = runBlocking<Unit> {
        store.setFormato(pid, FormatoFoto.ORIGINAL)
        assertEquals(FormatoFoto.ORIGINAL, store.db(pid)!!.proyecto.formato)
        val m = take(scene(600, 800), 0)
        assertNull(m.recorte); assertEquals(FormatoFoto.ORIGINAL, m.formato)
        assertEquals(600 to 800, size(store.stampedFile(m)))
        // 16:9: también recorta una foto horizontal 4:3 (franjas arriba y abajo)
        store.setFormato(pid, FormatoFoto.HORIZONTAL_16_9)
        val h = take(scene(800, 600), 0, minutes = 1)
        assertNotNull(h.recorte)
        val (w2, h2) = size(store.stampedFile(h))
        assertEquals(800, w2); assertEquals(16f / 9f, w2.toFloat() / h2, 0.01f)
        // un proyecto guardado sin formato (versión anterior) = horizontal 4:3
        assertEquals(FormatoFoto.HORIZONTAL_4_3, Proyecto("X", "X").formato)
    }

    // ------------------------------------------------------------------ ZIP con recorte

    @Test fun zipUsaLaFotoRecortadaYDocumentaElRecorte() = runBlocking<Unit> {
        val v = take(scene(900, 1200), 90)          // vertical → recortada 4:3
        val h = take(scene(800, 600), 0, minutes = 2) // horizontal → entera
        store.applyBatch(pid, listOf(v.id, h.id), DatosLote(ref = "Vaciado de losa"))
        val zip = File(ctx.cacheDir, "z.zip")
        val rows = store.export(pid, ExportRange.ALL, ExportVariant.BOTH, paraIa = true, out = zip)
        assertEquals(2, rows.size)
        val rv = rows.first { it.meta.id == v.id }
        ZipFile(zip).use { z ->
            fun dims(path: String): Pair<Int, Int> {
                val e = z.getEntry(path) ?: error("falta $path")
                val bytes = z.getInputStream(e).readBytes()
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                return o.outWidth to o.outHeight
            }
            val root = z.entries().toList().first { it.name.endsWith("manifiesto.json") }.name.substringBefore("/")
            // con y sin etiqueta: la foto recortada (900×675), no el original vertical
            assertEquals(900 to 675, dims("$root/${rv.stampedPath}"))
            assertEquals(900 to 675, dims("$root/${rv.originalPath}"))
            val ai = dims("$root/${rv.aiPath}")
            assertEquals(4f / 3f, ai.first.toFloat() / ai.second, 0.01f)
            val rh = rows.first { it.meta.id == h.id }
            assertEquals(800 to 600, dims("$root/${rh.originalPath}"))
            // manifiesto: recorte documentado (fracciones, proporción, modo) y null en la foto entera
            val man = String(z.getInputStream(z.getEntry("$root/manifiesto.json")).readBytes(), Charsets.UTF_8)
            val json = kotlinx.serialization.json.Json.parseToJsonElement(man) as kotlinx.serialization.json.JsonObject
            val fotos = json["fotos"] as kotlinx.serialization.json.JsonArray
            val fv = fotos.first { (it as kotlinx.serialization.json.JsonObject)["id"].toString().contains(v.id) } as kotlinx.serialization.json.JsonObject
            val rec = fv["recorte"] as kotlinx.serialization.json.JsonObject
            assertEquals("\"4:3\"", rec["proporcion"].toString())
            assertEquals("\"automatico_centrado\"", rec["modo"].toString())
            assertEquals(0.5625, rec["alto"].toString().toDouble(), 1e-3)
            val fh = fotos.first { (it as kotlinx.serialization.json.JsonObject)["id"].toString().contains(h.id) } as kotlinx.serialization.json.JsonObject
            assertEquals(kotlinx.serialization.json.JsonNull, fh["recorte"])
            // la copia sin etiqueta conserva los metadatos (GPS y XMP con la descripción)
            val tmp = File(ctx.cacheDir, "sin.jpg").apply { writeBytes(z.getInputStream(z.getEntry("$root/${rv.originalPath}")).readBytes()) }
            assertEquals(-15.840221, ExifInterface(tmp.absolutePath).latLong!![0], 1e-6)
            assertEquals("Vaciado de losa", GeoMetadata.readXmp(tmp)!!.ref)
            val leeme = String(z.getInputStream(z.getEntry("$root/LEEME_PARA_IA.md")).readBytes(), Charsets.UTF_8)
            assertTrue(leeme.contains("recorte"))
        }
    }

    /** Proyecto rápido para «Tomar foto» sin proyectos: «Obra 1», «Obra 2»…, con su mes y como último usado. */
    @Test fun proyectoRapido() = runBlocking<Unit> {
        val a = store.createQuickProject(t0)
        assertEquals("Obra 1", a.nombre)
        assertEquals(a.id, store.settings.value.proyectoActivo)
        assertEquals(1, a.periodos.size)
        assertEquals("Obra 2", store.createQuickProject(t0).nombre)
        store.markUsed(pid, t0 + 5)
        assertEquals(pid, store.settings.value.proyectoActivo)
        assertEquals(t0 + 5, store.db(pid)!!.proyecto.usadoMs)
    }
}
