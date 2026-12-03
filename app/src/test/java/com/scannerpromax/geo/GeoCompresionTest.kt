package com.scannerpromax.geo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.MessageDigest
import java.util.Random
import java.util.zip.ZipFile

/**
 * Compresión al SALIR del teléfono (como Telegram: HD 2560 px / JPEG 99, Estándar 1280 px / JPEG 80) y almacenamiento
 * no destructivo: en el teléfono el original (fuente de verdad) y la vista previa con sello a calidad 100; recorte y
 * sello como parámetros; ZIP y «Compartir» con todo listo para el panel (recorte 4:3, reducción, sello a la
 * resolución de salida y metadatos). Banco con imágenes sintéticas de 12–50 MP: -PgeoCompBench=salida.md.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class GeoCompresionTest {
    private lateinit var store: GeoPhotoStore
    private lateinit var pid: String
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val t0 = 1_793_800_000_000L // nov 2026
    private val fix = GeoFix(-12.045667, -77.030444, 154.2, 3.6f, fixTimeUtcMs = t0, satellitesUsed = 9)

    @Before fun setUp() = runBlocking<Unit> {
        File(ctx.filesDir, "geofoto").deleteRecursively()
        store = GeoPhotoStore(ctx)
        store.tiles.offlineOnly = true
        pid = store.createProject("Obra compresión").id
        store.updateProject(pid) { it.copy(distrito = "Miraflores", provincia = "Lima", region = "Lima", entidad = "Municipalidad") }
    }

    // ------------------------------------------------------------------ utilidades

    /** «Foto de obra» con textura (ruido a varias escalas, como una foto real para el JPEG), cielo, terreno y formas. */
    private fun scene(w: Int, h: Int, seed: Long = 7): Bitmap {
        val rnd = Random(seed)
        val tileS = 512
        val px = IntArray(tileS * tileS)
        val coarse = Array(tileS / 32 + 2) { FloatArray(tileS / 32 + 2) { rnd.nextFloat() } }
        for (y in 0 until tileS) for (x in 0 until tileS) {
            val cx = x / 32f; val cy = y / 32f
            val ix = cx.toInt(); val iy = cy.toInt(); val fx = cx - ix; val fy = cy - iy
            val c = coarse[iy][ix] * (1 - fx) * (1 - fy) + coarse[iy][ix + 1] * fx * (1 - fy) + coarse[iy + 1][ix] * (1 - fx) * fy + coarse[iy + 1][ix + 1] * fx * fy
            val v = (c * 70 + rnd.nextGaussian() * 9).toInt()
            px[y * tileS + x] = Color.argb(70, (v + 40).coerceIn(0, 255), (v + 30).coerceIn(0, 255), (v + 20).coerceIn(0, 255))
        }
        val tile = Bitmap.createBitmap(px, tileS, tileS, Bitmap.Config.ARGB_8888)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val horizon = h * 0.5f
        val p = Paint()
        for (i in 0 until 32) {
            val y0 = horizon * i / 32; val t = i / 32f
            p.color = Color.rgb((110 + 90 * t).toInt(), (160 + 60 * t).toInt(), 235)
            c.drawRect(0f, y0, w.toFloat(), horizon * (i + 1) / 32 + 1, p)
        }
        p.color = Color.rgb(0, 0, 255); c.drawRect(0f, 0f, w.toFloat(), h * 0.05f, p)
        p.color = Color.rgb(130, 100, 70); c.drawRect(0f, horizon, w.toFloat(), h.toFloat(), p)
        p.color = Color.rgb(150, 150, 150); c.drawRect(w * 0.45f, horizon - h * 0.22f, w * 0.75f, horizon + h * 0.05f, p)
        p.color = Color.rgb(200, 30, 30); c.drawRect(w * 0.12f, horizon - h * 0.35f, w * 0.15f, horizon + h * 0.02f, p)
        var yy = 0
        while (yy < h) { var xx = (yy / tileS % 2) * 173; while (xx < w) { c.drawBitmap(tile, xx.toFloat() - 173, yy.toFloat(), null); xx += tileS }; yy += tileS }
        tile.recycle()
        return b
    }

    /** Foto «de la cámara de la app» (JPEG 100, como CameraX con setJpegQuality(100)). */
    private suspend fun take(upright: Bitmap, minutes: Int = 0, quality: Int = 100): GeoPhotoMeta {
        val f = store.newShotFile()
        f.outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        ExifInterface(f.absolutePath).apply { setAttribute(ExifInterface.TAG_MAKE, "Fabricante"); setAttribute(ExifInterface.TAG_ORIENTATION, "1"); saveAttributes() }
        val m = store.registerPhoto(pid, f, CaptureContext(fix, 80f, null, t0 + minutes * 60_000L, fuente = FuenteFoto.INTERNA, loteId = "L1", descripcion = "Detalle oculto Z-3", ref = "Eje A"))
        store.processInBackground(pid, m.id)
        store.awaitProcessing(listOf(m.id))
        return store.photo(pid, m.id)!!
    }

    private fun dims(bytes: ByteArray): Pair<Int, Int> =
        BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }.let { it.outWidth to it.outHeight }

    private fun dims(f: File) = dims(f.readBytes())
    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes())

    /** Tabla de cuantización de luminancia (DQT, id 0) del JPEG. */
    private fun lumaTable(b: ByteArray): IntArray {
        var i = 2
        while (i + 4 < b.size) {
            if (b[i].toInt() and 0xFF != 0xFF) { i++; continue }
            val marker = b[i + 1].toInt() and 0xFF
            val len = ((b[i + 2].toInt() and 0xFF) shl 8) or (b[i + 3].toInt() and 0xFF)
            if (marker == 0xDB) {
                var j = i + 4
                while (j < i + 2 + len) {
                    val pq = (b[j].toInt() and 0xFF) shr 4; val tq = b[j].toInt() and 0x0F
                    val n = if (pq == 0) 1 else 2
                    val t = IntArray(64) { k -> if (n == 1) b[j + 1 + k].toInt() and 0xFF else ((b[j + 1 + 2 * k].toInt() and 0xFF) shl 8) or (b[j + 2 + 2 * k].toInt() and 0xFF) }
                    if (tq == 0) return t
                    j += 1 + 64 * n
                }
            }
            if (marker == 0xDA) break
            i += 2 + len
        }
        error("sin DQT")
    }

    /** Calidad IJG estimada (1–100) a partir de la tabla de luminancia (suma: no depende del orden zigzag). */
    private fun quality(b: ByteArray): Double {
        val std = intArrayOf(
            16, 11, 10, 16, 24, 40, 51, 61, 12, 12, 14, 19, 26, 58, 60, 55, 14, 13, 16, 24, 40, 57, 69, 56, 14, 17, 22, 29, 51, 87, 80, 62,
            18, 22, 37, 56, 68, 109, 103, 77, 24, 35, 55, 64, 81, 104, 113, 92, 49, 64, 78, 87, 103, 121, 120, 101, 72, 92, 95, 98, 112, 100, 103, 99,
        )
        val t = lumaTable(b)
        if (t.all { it == 1 }) return 100.0
        val scale = t.sum() * 100.0 / std.sum()
        return if (scale <= 100) (200 - scale) / 2 else 5000 / scale
    }

    private fun root(z: ZipFile) = z.entries().toList().first { it.name.endsWith("manifiesto.json") }.name.substringBefore("/")
    private fun bytes(z: ZipFile, path: String) = z.getInputStream(z.getEntry(path) ?: error("falta $path")).readBytes()
    private fun manifest(z: ZipFile) = Json.parseToJsonElement(String(bytes(z, "${root(z)}/manifiesto.json"), Charsets.UTF_8)) as JsonObject

    private suspend fun exportZip(modo: CompresionExport, name: String = modo.clave): Pair<File, List<IndexRow>> {
        val zip = File(ctx.cacheDir, "exp_$name.zip")
        return zip to store.export(pid, ExportRange.ALL, ExportVariant.BOTH, paraIa = true, out = zip, compresion = modo)
    }

    // ------------------------------------------------------------------ tests

    /** Almacenamiento a calidad máxima: la vista previa con sello es JPEG 100 a resolución completa y no hay recorte.jpg. */
    @Test fun guardadoACalidad100() = runBlocking<Unit> {
        val m = take(scene(2000, 1500))
        val st = store.stampedFile(m)
        assertEquals(100.0, quality(st.readBytes()), 0.01)
        assertEquals(2000 to 1500, dims(st))
        assertEquals(100, GeoPhotoStore.CALIDAD_ALMACEN)
        assertFalse(File(store.photoDir(pid, m.id), "recorte.jpg").exists())
    }

    /** HD = 2560 px / JPEG 99; Estándar = 1280 px / JPEG 80, en las copias con y sin sello; metadatos conservados. */
    @Test fun hdYEstandarDimensionesCalidadYMetadatos() = runBlocking<Unit> {
        val m = take(scene(3200, 2400))
        val sizes = HashMap<String, Long>()
        for ((modo, expW, expQ) in listOf(Triple(CompresionExport.HD, 2560, 99.0), Triple(CompresionExport.ESTANDAR, 1280, 80.0))) {
            val (zip, rows) = exportZip(modo)
            val r = rows.single()
            ZipFile(zip).use { z ->
                val root = root(z)
                for ((path, comp) in listOf(r.stampedPath!! to r.stampedComp!!, r.originalPath!! to r.originalComp!!)) {
                    val b = bytes(z, "$root/$path")
                    assertEquals("$modo $path", expW to expW * 3 / 4, dims(b))
                    assertEquals("$modo $path", expQ, quality(b), 1.5)
                    assertTrue(comp.procesada); assertEquals(expW, comp.ancho); assertEquals(b.size.toLong(), comp.bytesExportado)
                    assertTrue("$modo más pequeña que en la app", comp.bytesExportado < comp.bytesOriginal)
                    sizes["$modo/$path"] = b.size.toLong()
                    // metadatos: GPS, fecha, cámara, descripción oculta (XMP), dimensiones nuevas, sin miniatura, derecha
                    val f = File(ctx.cacheDir, "m.jpg").apply { writeBytes(b) }
                    val e = ExifInterface(f.absolutePath)
                    assertEquals(-12.045667, e.latLong!![0], 1e-6)
                    assertNotNull(e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
                    assertEquals("Fabricante", e.getAttribute(ExifInterface.TAG_MAKE))
                    assertEquals(expW, e.getAttributeInt(ExifInterface.TAG_PIXEL_X_DIMENSION, -1))
                    assertEquals(expW * 3 / 4, e.getAttributeInt(ExifInterface.TAG_PIXEL_Y_DIMENSION, -1))
                    assertEquals(ExifInterface.ORIENTATION_NORMAL, e.getAttributeInt(ExifInterface.TAG_ORIENTATION, -1))
                    assertFalse(e.hasThumbnail())
                    assertTrue(e.getAttribute(ExifInterface.TAG_USER_COMMENT)!!.contains("Detalle oculto Z-3"))
                    val x = GeoMetadata.readXmp(f)!!
                    assertEquals("Detalle oculto Z-3", x.description); assertEquals("Eje A", x.ref); assertEquals("4:3", x.extra["OutputFormat"])
                }
                assertTrue("sello redibujado a la resolución de salida", r.stampedComp!!.reestampada)
                // para_ia sigue a 1600 px
                assertEquals(1600 to 1200, dims(bytes(z, "$root/${r.aiPath}")))
                // manifiesto
                val man = manifest(z)
                val c = man["compresion"] as JsonObject
                assertEquals(modo.clave, c["modo"]!!.jsonPrimitive.content)
                assertEquals(expW, c["lado_largo_max_px"]!!.jsonPrimitive.content.toInt())
                assertEquals(expQ.toInt(), c["calidad_jpeg"]!!.jsonPrimitive.content.toInt())
                val tot = ResumenCompresion.of(rows)
                assertEquals(tot.bytesExportado, c["bytes_exportado_total"]!!.jsonPrimitive.content.toLong())
                assertEquals(tot.bytesOriginal, c["bytes_original_total"]!!.jsonPrimitive.content.toLong())
                assertTrue(tot.texto(), tot.texto().contains("→"))
                val fc = ((man["fotos"] as JsonArray)[0] as JsonObject)["compresion"] as JsonObject
                val ce = fc["con_etiqueta"] as JsonObject
                assertEquals(r.stampedComp!!.bytesExportado, ce["bytes_exportado"]!!.jsonPrimitive.content.toLong())
                assertEquals(expW, ce["ancho"]!!.jsonPrimitive.content.toInt())
                val leeme = String(bytes(z, "$root/LEEME_PARA_IA.md"), Charsets.UTF_8)
                assertTrue(leeme, leeme.contains("Compresión de las fotos: **${modo.label}**") && leeme.contains("Telegram"))
            }
        }
        // Estándar bastante más liviano que HD
        assertTrue(sizes.toString(), sizes.filterKeys { it.startsWith("ESTANDAR") }.values.sum() * 2 < sizes.filterKeys { it.startsWith("HD") }.values.sum())
    }

    /** La exportación aplica el formato 4:3 por defecto: una foto vertical sale recortada (con y sin sello). */
    @Test fun exportacionAplica43PorDefecto() = runBlocking<Unit> {
        assertEquals(FormatoFoto.HORIZONTAL_4_3, store.db(pid)!!.proyecto.formato)
        val m = take(scene(2400, 3200))
        assertNotNull(m.recorte)
        // en el teléfono el original sigue vertical y completo
        assertEquals(2400 to 3200, dims(store.originalFile(m)))
        for (modo in CompresionExport.entries) {
            val (zip, rows) = exportZip(modo)
            val r = rows.single()
            val exp = when (modo) { CompresionExport.ESTANDAR -> 1280 to 960; else -> 2400 to 1800 }
            ZipFile(zip).use { z ->
                assertEquals("$modo con sello", exp, dims(bytes(z, "${root(z)}/${r.stampedPath}")))
                assertEquals("$modo sin sello", exp, dims(bytes(z, "${root(z)}/${r.originalPath}")))
                assertTrue(r.originalComp!!.recortada && r.originalComp!!.procesada)
                val rec = ((manifest(z)["fotos"] as JsonArray)[0] as JsonObject)["recorte"]
                assertTrue(rec !is JsonNull)
            }
        }
    }

    /** Ni exportar (en los tres modos) ni compartir ni editar el encuadre cambian el original; la vista previa se regenera. */
    @Test fun lasFotosDeLaAppNoCambian() = runBlocking<Unit> {
        val m = take(scene(2400, 3200))
        val orig = store.originalFile(m); val st = store.stampedFile(m)
        val o0 = sha(orig); val s0 = sha(st)
        for (modo in CompresionExport.entries) exportZip(modo)
        store.sharePhoto(pid, m.id, stamped = true, dst = File(ctx.cacheDir, "share/a.jpg"))
        store.sharePhoto(pid, m.id, stamped = false, dst = File(ctx.cacheDir, "share/b.jpg"))
        assertArrayEquals(o0, sha(orig)); assertArrayEquals(s0, sha(st))
        // compartir = lista para el panel con la compresión de Ajustes (HD por defecto)
        assertEquals(CompresionExport.HD, store.settings.value.compresionExport)
        assertEquals(2400 to 1800, dims(File(ctx.cacheDir, "share/a.jpg")))
        store.updateSettings { it.copy(compresionExport = CompresionExport.ESTANDAR) }
        store.sharePhoto(pid, m.id, stamped = true, dst = File(ctx.cacheDir, "share/c.jpg"))
        assertEquals(1280 to 960, dims(File(ctx.cacheDir, "share/c.jpg")))
        // editar el encuadre (16:9 arriba) y volver a 4:3: el original no cambia ni un byte, y nada se pierde
        val m2 = store.setCrop(pid, m.id, CropMath.move(CropMath.centered(2400, 3200, 16f / 9f), 0f, -1f), FormatoFoto.HORIZONTAL_16_9)!!
        assertArrayEquals(o0, sha(orig))
        assertEquals(16f / 9f, dims(st).let { it.first.toFloat() / it.second }, 0.01f)
        store.setCrop(pid, m.id, CropMath.centered(2400, 3200, 4f / 3f), FormatoFoto.HORIZONTAL_4_3)
        assertArrayEquals(o0, sha(orig))
        assertEquals(2400 to 1800, dims(st))
        assertEquals(FormatoFoto.HORIZONTAL_16_9, m2.formato)
    }

    /** «Original (sin comprimir)»: con sello = foto.jpg y sin sello sin recorte = original.jpg, byte a byte. */
    @Test fun originalSinComprimirVaByteAByte() = runBlocking<Unit> {
        val m = take(scene(2000, 1500))
        val (zip, rows) = exportZip(CompresionExport.ORIGINAL)
        val r = rows.single()
        ZipFile(zip).use { z ->
            assertArrayEquals(store.stampedFile(m).readBytes(), bytes(z, "${root(z)}/${r.stampedPath}"))
            assertArrayEquals(store.originalFile(m).readBytes(), bytes(z, "${root(z)}/${r.originalPath}"))
            assertFalse(r.stampedComp!!.procesada)
            assertEquals("original", (manifest(z)["compresion"] as JsonObject)["modo"]!!.jsonPrimitive.content)
        }
    }

    /**
     * Proyectos y fotos de versiones anteriores: foto sin formato (sin recorte) con `foto.jpg` de franja y un
     * `recorte.jpg` sobrante → formato «Original», recorte.jpg borrado, nada más cambia; al exportar la copia con
     * sello sale de su foto.jpg (reducida) y la de sin sello del original.
     */
    @Test fun migracionDeFotosAntiguas() = runBlocking<Unit> {
        val m = take(scene(1600, 1200))
        // simular una foto antigua: sin formato/recorte, foto.jpg con franja (más alta que la foto), recorte.jpg sobrante
        val dbFile = File(store.projectDir(pid), "db.json")
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val db = json.decodeFromString(ProyectoDb.serializer(), dbFile.readText())
        val old = db.copy(
            proyecto = db.proyecto,
            fotos = db.fotos.map { it.copy(formato = null, recorte = null, stampCfg = null, stampLogos = null, logoVersion = null) },
        )
        dbFile.writeText(json.encodeToString(ProyectoDb.serializer(), old).replace("\"formato\":null,", ""))
        val franja = Bitmap.createBitmap(1600, 1500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.DKGRAY) }
        Canvas(franja).drawBitmap(BitmapFactory.decodeFile(store.originalFile(m).absolutePath), 0f, 0f, null)
        store.stampedFile(m).outputStream().use { franja.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        val legacyClean = File(store.photoDir(pid, m.id), "recorte.jpg").apply { writeBytes(store.originalFile(m).readBytes()) }
        val o0 = sha(store.originalFile(m)); val s0 = sha(store.stampedFile(m))

        val again = GeoPhotoStore(ctx).also { it.tiles.offlineOnly = true }
        val mm = again.photo(pid, m.id)!!
        assertEquals(FormatoFoto.ORIGINAL, mm.formato); assertNull(mm.recorte)
        assertEquals(FormatoFoto.HORIZONTAL_4_3, again.db(pid)!!.proyecto.formato)
        assertFalse(legacyClean.exists())
        assertArrayEquals(o0, sha(again.originalFile(mm))); assertArrayEquals(s0, sha(again.stampedFile(mm)))
        // persistido: una tercera carga ya lo lee migrado
        assertEquals(FormatoFoto.ORIGINAL, GeoPhotoStore(ctx).photo(pid, m.id)!!.formato)

        val zip = File(ctx.cacheDir, "legacy.zip")
        val rows = again.export(pid, ExportRange.ALL, ExportVariant.BOTH, paraIa = false, out = zip, compresion = CompresionExport.ESTANDAR)
        val r = rows.single()
        ZipFile(zip).use { z ->
            assertEquals(1280 to 1200, dims(bytes(z, "${root(z)}/${r.stampedPath}"))) // la franja se conserva
            assertFalse(r.stampedComp!!.reestampada)
            assertEquals(1280 to 960, dims(bytes(z, "${root(z)}/${r.originalPath}")))
        }
        assertArrayEquals(o0, sha(again.originalFile(mm))); assertArrayEquals(s0, sha(again.stampedFile(mm)))
    }

    /** Totales legibles: «48 MB → 9 MB (−81 %)». */
    @Test fun resumenLegible() {
        val mb = 1024L * 1024
        val row = IndexRow(
            GeoPhotoMeta(id = "a", captureTimeMs = 0, timeZoneId = "UTC", tzOffsetMinutes = 0), "x", null,
            stampedComp = FotoComprimida(30 * mb, 5 * mb, procesada = true), originalComp = FotoComprimida(18 * mb, 4 * mb, procesada = true),
        )
        val s = ResumenCompresion.of(listOf(row))
        assertEquals(2, s.archivos)
        assertEquals("48 MB → 9,0 MB (−81 %)", s.texto())
        assertEquals("850 KB", ResumenCompresion.mb(850 * 1024))
    }

    // ------------------------------------------------------------------ banco (opcional)

    /** Tamaños y tiempos con fotos sintéticas de 12, 24 y 50 MP: -PgeoCompBench=salida.md [-PgeoCompSamples=DIR]. */
    @Test fun bancoCompresion() = runBlocking<Unit> {
        val out = System.getProperty("geo.comp.bench")
        assumeTrue("banco: -PgeoCompBench=salida.md", out != null)
        val samples = System.getProperty("geo.comp.samples")?.let { File(it).apply { mkdirs() } }
        val sb = StringBuilder("| MP | original | foto.jpg (q100) | modo | con sello | sin sello | tiempo con+sin |\n|---|---|---|---|---|---|---|\n")
        for ((i, wh) in listOf(4000 to 3000, 5656 to 4242, 8160 to 6120).withIndex()) {
            val bmp = scene(wh.first, wh.second, seed = 11L + i)
            val m = take(bmp, minutes = i)
            bmp.recycle()
            val o = store.originalFile(m).length(); val s = store.stampedFile(m).length()
            for (modo in listOf(CompresionExport.HD, CompresionExport.ESTANDAR)) {
                val a = File(ctx.cacheDir, "b_s.jpg"); val b = File(ctx.cacheDir, "b_o.jpg")
                val t = System.nanoTime()
                val rs = store.compressForExport(m, true, store.stampedFile(m), a, modo)
                val ro = store.compressForExport(m, false, store.originalFile(m), b, modo)
                val ms = (System.nanoTime() - t) / 1_000_000
                sb.append("| ${"%.0f".format(wh.first * wh.second / 1e6)} | ${ResumenCompresion.mb(o)} | ${ResumenCompresion.mb(s)} | ${modo.clave} | ")
                    .append("${ResumenCompresion.mb(rs.bytesExportado)} (${rs.ancho}×${rs.alto}) | ${ResumenCompresion.mb(ro.bytesExportado)} | $ms ms |\n")
                if (samples != null && i == 0) {
                    a.copyTo(File(samples, "compresion_${modo.clave}_con_sello.jpg"), true)
                    b.copyTo(File(samples, "compresion_${modo.clave}_sin_sello.jpg"), true)
                }
            }
            if (samples != null && i == 0) store.stampedFile(m).copyTo(File(samples, "compresion_app_foto_q100.jpg"), true)
            store.deletePhoto(pid, m.id)
        }
        File(out).writeText(sb.toString())
        println(sb)
    }
}
