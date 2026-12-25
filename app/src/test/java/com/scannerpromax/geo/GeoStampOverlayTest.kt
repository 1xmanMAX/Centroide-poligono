package com.scannerpromax.geo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import kotlin.math.abs
import kotlin.random.Random

/**
 * Sello ENCIMA de la foto: mismo tamaño que el original, nada fuera de los recuadros del sello, texto blanco legible
 * (≥ 4,5:1 contra el fondo bajo el texto) sobre blanco, negro y fondos recargados, y los interruptores del sello.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class GeoStampOverlayTest {
    private val lima = ZoneId.of("America/Lima")
    private fun ms(y: Int, m: Int, d: Int, h: Int = 10) = java.time.ZonedDateTime.of(y, m, d, h, 0, 0, 0, lima).toInstant().toEpochMilli()

    private fun meta() = GeoPhotoMeta(
        id = "f", proyectoId = "p", numero = 7, captureTimeMs = ms(2026, 11, 3), timeZoneId = "America/Lima", tzOffsetMinutes = -300,
        fix = GeoFix(-12.045667, -77.030444, 154.2, 3.6f), headingDeg = 245.5f, address = "Jr. de la Unión 300, Cercado de Lima",
    )

    private val tileColor = Color.rgb(30, 90, 220)
    private val tiles = TileSource { Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(tileColor) } }
    private val logo = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }

    private fun solid(w: Int, h: Int, c: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }

    /** Foto «de obra»: dos colores medios. */
    private fun scene(w: Int, h: Int): Bitmap {
        val b = solid(w, h, Color.rgb(120, 160, 90))
        Canvas(b).drawRect(0f, 0f, w / 2f, h / 2f, Paint().apply { color = Color.rgb(200, 120, 60) })
        return b
    }

    /** Fondo recargado: bloques blancos y negros al azar (lo peor para leer). */
    private fun busy(w: Int, h: Int): Bitmap {
        val b = solid(w, h, Color.BLACK)
        val c = Canvas(b); val r = Random(7); val p = Paint()
        val s = maxOf(2, minOf(w, h) / 120)
        var y = 0
        while (y < h) { var x = 0; while (x < w) { p.color = if (r.nextBoolean()) Color.WHITE else Color.rgb(r.nextInt(256), r.nextInt(256), r.nextInt(256)); c.drawRect(x.toFloat(), y.toFloat(), (x + s).toFloat(), (y + s).toFloat(), p); x += s }; y += s }
        return b
    }

    private fun near(c: Int, r: Int, g: Int, b: Int, tol: Int = 40) =
        abs(Color.red(c) - r) < tol && abs(Color.green(c) - g) < tol && abs(Color.blue(c) - b) < tol

    private fun grow(r: Rect, d: Int) = Rect(r.left - d, r.top - d, r.right + d, r.bottom + d)

    /** Contraste del blanco del texto contra la luminancia mediana de la caja del texto (el fondo bajo las letras). */
    private fun textContrast(out: Bitmap, box: Rect): Pair<Float, Int> {
        val lums = ArrayList<Float>()
        var white = 0
        for (y in box.top until box.bottom) for (x in box.left until box.right) {
            val l = StampRenderer.luminance(out.getPixel(x, y))
            lums += l
            if (l > 0.9f) white++
        }
        lums.sort()
        val median = lums[lums.size / 2]
        return StampRenderer.contrastRatio(1f, median) to white
    }

    @Test fun selloEncimaMismoTamanoYDentroDeLaImagen() {
        val p = Proyecto("p", "Obra vial", logos = listOf("x"))
        for ((w, h) in listOf(640 to 480, 480 to 640, 1200 to 1600, 4000 to 3000)) {
            val src = scene(w, h)
            val res = StampRenderer.render(src, meta(), p, listOf(logo), tiles)
            val out = res.bitmap; val lay = res.layout
            // la foto NO crece: ni franja debajo ni encima
            assertEquals(w, out.width); assertEquals(h, out.height)
            assertEquals(MapState.OK, res.mapState)
            val img = Rect(0, 0, w, h)
            for (r in listOfNotNull(lay.text, lay.map, lay.logo, lay.scrim)) assertTrue("$r fuera de ${w}x$h", img.contains(r))
            // abajo a la izquierda por defecto: mapa en la esquina y el texto a su derecha, alineados abajo
            val m = lay.map!!
            assertTrue(m.left < w * 0.1 && m.bottom > h * 0.85)
            assertTrue(lay.text.left >= m.right && abs(lay.text.bottom - m.bottom) <= 2)
            // logo arriba a la derecha
            val l = lay.logo!!
            assertTrue(l.top < h * 0.15 && l.right > w * 0.85)
            assertTrue(near(out.getPixel(l.centerX(), l.centerY()), 255, 0, 0))
            // mapa con el color de las teselas (esquina superior izquierda del mapa, dentro del borde redondeado)
            assertTrue(near(out.getPixel(m.left + m.width() / 6, m.top + m.height() / 5), 30, 90, 220))
            // fuera de los recuadros del sello (con su contorno/sombra) la foto queda idéntica
            val u = lay.unit.toInt() + 2
            val zones = listOfNotNull(grow(lay.text, u * 2), lay.map?.let { grow(it, u) }, lay.logo?.let { grow(it, u) }, lay.scrim?.let { grow(it, u * 3) })
            var changedOutside = 0
            val step = maxOf(1, minOf(w, h) / 300)
            for (y in 0 until h step step) for (x in 0 until w step step) {
                if (zones.any { it.contains(x, y) }) continue
                if (out.getPixel(x, y) != src.getPixel(x, y)) changedOutside++
            }
            assertEquals("píxeles cambiados fuera del sello en ${w}x$h", 0, changedOutside)
            // texto: letra principal ≥ 3,2 % del lado corto y blanco presente
            assertTrue(3.2f * lay.unit >= 15f)
            val (_, white) = textContrast(out, lay.text)
            assertTrue("texto blanco en ${w}x$h: $white", white > 50)
            out.recycle(); src.recycle()
        }
    }

    @Test fun legibleSobreBlancoNegroYRecargado() {
        val p = Proyecto("p", "Obra", stamp = StampConfig(fields = StampFields(map = false, logos = false)))
        val cases = listOf(
            "blanco" to solid(1600, 1200, Color.WHITE),
            "negro" to solid(1600, 1200, Color.BLACK),
            "cielo" to solid(1600, 1200, Color.rgb(170, 205, 235)),
            "recargado" to busy(1600, 1200),
            "pequeña blanca" to solid(640, 480, Color.WHITE),
        )
        for ((name, src) in cases) {
            val res = StampRenderer.render(src, meta(), p, emptyList(), null)
            val (ratio, white) = textContrast(res.bitmap, res.layout.text)
            assertTrue("$name: contraste $ratio (fondo ${res.contrast})", ratio >= 4.5f)
            assertTrue("$name: sin texto blanco", white > 30)
            // sin franja opaca: el degradado nunca pasa del máximo y solo cubre el texto (≤ 1/3 de la foto)
            assertTrue(res.contrast.scrimAlpha <= StampRenderer.MAX_SCRIM_ALPHA)
            res.layout.scrim?.let { s -> assertTrue(s.width().toLong() * s.height() < src.width.toLong() * src.height / 3) }
            when (name) {
                "negro" -> { assertEquals(0f, res.contrast.scrimAlpha); assertNull(res.layout.scrim) }
                "blanco", "recargado" -> { assertTrue(res.contrast.scrimAlpha > 0.4f); assertTrue(res.contrast.strongOutline) }
            }
            res.bitmap.recycle(); src.recycle()
        }
        // el degradado «siempre» del usuario aparece aunque el fondo sea oscuro, pero suave
        val dark = solid(800, 600, Color.BLACK)
        val r2 = StampRenderer.render(dark, meta(), p.copy(stamp = p.stamp.copy(scrim = true)), emptyList(), null)
        assertTrue(r2.contrast.scrimAlpha in 0.29f..0.31f)
        assertNotNull(r2.layout.scrim)
    }

    @Test fun interruptoresYEsquinas() {
        val base = Proyecto("p", "Obra", logos = listOf("x"))
        val w = 1200; val h = 900
        fun render(cfg: StampConfig, m: GeoPhotoMeta = meta()) = StampRenderer.render(scene(w, h), m, base.copy(stamp = cfg), listOf(logo), tiles)

        val noMap = render(StampConfig(fields = StampFields(map = false)))
        assertNull(noMap.layout.map); assertEquals(MapState.OFF, noMap.mapState)
        assertNull(render(StampConfig(fields = StampFields(logos = false))).layout.logo)
        // sin GPS no hay mapa
        assertNull(render(StampConfig(), meta().copy(fix = null)).layout.map)
        // solo el mapa: sin texto
        val onlyMap = render(StampConfig(fields = StampFields(utm = false, coords = false, dateTime = false, location = false, logos = false)))
        assertEquals(0, onlyMap.layout.text.height())
        // tamaño del mapa
        val small = render(StampConfig(mapSize = MapSize.SMALL)).layout.map!!
        val large = render(StampConfig(mapSize = MapSize.LARGE)).layout.map!!
        assertTrue(large.height() > small.height() * 1.4)
        // tamaño del texto
        assertTrue(render(StampConfig(size = StampSize.LARGE)).layout.text.height() > render(StampConfig(size = StampSize.SMALL)).layout.text.height())
        // texto arriba a la derecha: mapa en la esquina, texto a su izquierda; logo por defecto (arriba dcha.) pasa abajo
        val tr = render(StampConfig(textCorner = StampCorner.TOP_RIGHT)).layout
        assertTrue(tr.map!!.right > w * 0.9 && tr.map!!.top < h * 0.1)
        assertTrue(tr.text.right <= tr.map!!.left && tr.text.top < h * 0.2)
        assertTrue(tr.logo!!.bottom > h * 0.85 && tr.logo!!.right > w * 0.85)
        // logo abajo a la derecha con el texto abajo a la izquierda: no se pisan
        val br = render(StampConfig(logoCorner = StampCorner.BOTTOM_RIGHT)).layout
        assertTrue(!Rect.intersects(br.text, br.logo!!))
        assertEquals(StampCorner.BOTTOM_LEFT, StampConfig(textCorner = StampCorner.TOP_LEFT, logoCorner = StampCorner.TOP_LEFT).effectiveLogoCorner)
        // vista previa: solo el sello, fondo transparente fuera de él
        val ov = StampRenderer.render(scene(w, h), meta(), base, listOf(logo), tiles, overlayOnly = true)
        assertEquals(0, Color.alpha(ov.bitmap.getPixel(w / 2, h / 2)))
        assertTrue(Color.alpha(ov.bitmap.getPixel(ov.layout.logo!!.centerX(), ov.layout.logo!!.centerY())) > 200)
    }

    @Test fun contrasteAdaptativoPuro() {
        // fondo oscuro: nada; blanco: ≈ 0,57 (deja el fondo en ≈ 0,16 de luminancia); el usuario puede forzarlo
        assertEquals(0f, StampRenderer.scrimAlphaFor(0.05f, 0.02f, false))
        val a = StampRenderer.scrimAlphaFor(1f, 0f, false)
        assertTrue(a in 0.5f..StampRenderer.MAX_SCRIM_ALPHA)
        assertTrue(StampRenderer.scrimAlphaFor(0.05f, 0f, true) >= 0.3f)
        assertTrue(StampRenderer.scrimAlphaFor(0.3f, 0.3f, false) > StampRenderer.scrimAlphaFor(0.3f, 0f, false))
        assertEquals(21f, StampRenderer.contrastRatio(1f, 0f), 0.01f)
    }
}
