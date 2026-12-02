package com.scannerpromax.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Matemática del recorte horizontal de proporción fija (JVM puro). */
class CropMathTest {
    private val eps = 1e-4f
    private fun near(a: Float, b: Float, e: Float = eps) = assertTrue("$a ≈ $b", abs(a - b) <= e)
    private fun near(a: Recorte, b: Recorte, e: Float = eps) {
        near(a.left, b.left, e); near(a.top, b.top, e); near(a.right, b.right, e); near(a.bottom, b.bottom, e)
    }

    @Test fun centradoVerticalA43() {
        // foto vertical 3000×4000 → 4:3 horizontal: todo el ancho, alto 3000·3/4 = 2250 px (56,25 %), centrado
        val r = CropMath.centered(3000, 4000, 4f / 3f)
        near(r, Recorte(0f, 0.21875f, 1f, 0.78125f))
        near(CropMath.pixelRatio(r, 3000, 4000), 4f / 3f)
        val px = r.toPixels(3000, 4000)
        assertEquals(3000, px[2] - px[0]); assertEquals(2250, px[3] - px[1]); assertEquals(875, px[1])
    }

    @Test fun centradoVerticalA169YHorizontalA169() {
        val v = CropMath.centered(3000, 4000, 16f / 9f)
        near(CropMath.pixelRatio(v, 3000, 4000), 16f / 9f)
        near(v.width, 1f); near(v.centerY, 0.5f)
        // horizontal 4:3 → 16:9: todo el ancho, se quitan franjas arriba y abajo
        val h = CropMath.centered(4000, 3000, 16f / 9f)
        near(h.width, 1f); near(h.height, (4000f / 3000f) / (16f / 9f)); near(h.centerY, 0.5f)
        // panorámica 4000×1000 → 4:3: todo el alto, se recorta a los lados
        val pano = CropMath.centered(4000, 1000, 4f / 3f)
        near(pano.height, 1f); near(pano.width, (4f / 3f) / 4f); near(pano.centerX, 0.5f)
    }

    @Test fun soloSeRecortaSiHaceFalta() {
        assertNull(CropMath.autoCrop(4000, 3000, FormatoFoto.HORIZONTAL_4_3)) // ya es 4:3 horizontal
        assertNull(CropMath.autoCrop(4032, 3024, FormatoFoto.HORIZONTAL_4_3))
        assertNull(CropMath.autoCrop(3000, 4000, FormatoFoto.ORIGINAL))
        assertNull(CropMath.autoCrop(3000, 4000, null)) // foto antigua: sin formato
        assertNull(CropMath.autoCrop(0, 0, FormatoFoto.HORIZONTAL_4_3))
        assertTrue(CropMath.needsCrop(3000, 4000, FormatoFoto.HORIZONTAL_4_3))
        assertTrue(CropMath.needsCrop(4000, 3000, FormatoFoto.HORIZONTAL_16_9))
        assertFalse(CropMath.needsCrop(1920, 1080, FormatoFoto.HORIZONTAL_16_9))
    }

    @Test fun clampMantieneProporcionYQuedaDentro() {
        val w = 3000; val h = 4000; val ra = 4f / 3f
        // demasiado grande y desplazado: se reduce al máximo y vuelve dentro
        val big = CropMath.clamp(Recorte(-0.3f, 0.6f, 1.5f, 1.4f), w, h, ra)
        near(big.width, 1f); near(CropMath.pixelRatio(big, w, h), ra)
        assertTrue(big.left >= 0f && big.top >= 0f && big.right <= 1f + eps && big.bottom <= 1f + eps)
        // diminuto: sube al mínimo
        val tiny = CropMath.clamp(Recorte(0.5f, 0.5f, 0.501f, 0.501f), w, h, ra)
        assertTrue(tiny.width >= CropMath.MIN_FRACTION * 0.99f * minOf(1f, ra / (w.toFloat() / h)))
        near(CropMath.pixelRatio(tiny, w, h), ra, 1e-3f)
        // un recuadro válido no cambia
        val ok = Recorte(0.1f, 0.2f, 0.7f, 0.2f + 0.6f * (3000f / 4000f) / ra)
        near(CropMath.clamp(ok, w, h, ra), ok)
    }

    @Test fun moverNoSaleDeLaFoto() {
        val r = CropMath.centered(3000, 4000, 4f / 3f)
        val down = CropMath.move(r, 0f, 0.9f)
        near(down.bottom, 1f); near(down.height, r.height); near(down.width, r.width)
        val up = CropMath.move(r, 0.3f, -0.9f)
        near(up.top, 0f); near(up.left, 0f) // ya ocupaba todo el ancho: no se mueve en x
        val mid = CropMath.move(r, 0f, 0.05f)
        near(mid.top, r.top + 0.05f)
    }

    @Test fun redimensionarConservaProporcionYEsquinaOpuesta() {
        val w = 3000; val h = 4000; val ra = 4f / 3f
        val r = CropMath.clamp(Recorte(0.2f, 0.3f, 0.8f, 0.3f + 0.6f * 0.5625f), w, h, ra)
        for (hd in CropHandle.entries) {
            for ((dx, dy) in listOf(0.1f to 0.02f, -0.15f to -0.01f, 0.5f to 0.5f, -0.9f to 0.9f)) {
                val n = CropMath.resize(r, hd, dx, dy, w, h, ra)
                near(CropMath.pixelRatio(n, w, h), ra, 1e-3f)
                assertTrue("$hd $dx $dy → $n", n.left >= -eps && n.top >= -eps && n.right <= 1f + eps && n.bottom <= 1f + eps)
                when (hd) { // la esquina opuesta no se mueve
                    CropHandle.BOTTOM_RIGHT -> { near(n.left, r.left); near(n.top, r.top) }
                    CropHandle.TOP_LEFT -> { near(n.right, r.right); near(n.bottom, r.bottom) }
                    CropHandle.TOP_RIGHT -> { near(n.left, r.left); near(n.bottom, r.bottom) }
                    CropHandle.BOTTOM_LEFT -> { near(n.right, r.right); near(n.top, r.top) }
                }
            }
        }
        // agrandar desde abajo a la derecha: crece
        assertTrue(CropMath.resize(r, CropHandle.BOTTOM_RIGHT, 0.1f, 0f, w, h, ra).width > r.width)
    }

    /** Rotación de un recorte: coincide con girar los píxeles (0/90/180/270) y −g deshace +g. */
    @Test fun rotaciones() {
        val r = Recorte(0.1f, 0.2f, 0.4f, 0.9f)
        near(CropMath.rotate(r, 0), r)
        near(CropMath.rotate(r, 360), r)
        for (g in listOf(90, 180, 270, -90)) near(CropMath.rotate(CropMath.rotate(r, g), -g), r)
        near(CropMath.rotate(CropMath.rotate(r, 90), 90), CropMath.rotate(r, 180))
        // comprobación con píxeles: imagen W×H, punto (x, y); girada 90° horaria → (H−1−y, x) en una imagen H×W
        val w = 40; val h = 30
        fun inside(rr: Recorte, x: Int, y: Int, iw: Int, ih: Int) = (x + 0.5f) / iw in rr.left..rr.right && (y + 0.5f) / ih in rr.top..rr.bottom
        for (g in listOf(90, 180, 270)) {
            val rr = CropMath.rotate(r, g)
            for (y in 0 until h step 3) for (x in 0 until w step 3) {
                val (nx, ny, nw, nh) = when (g) {
                    90 -> listOf(h - 1 - y, x, h, w)
                    180 -> listOf(w - 1 - x, h - 1 - y, w, h)
                    else -> listOf(y, w - 1 - x, h, w)
                }
                assertEquals("g=$g ($x,$y)", inside(r, x, y, w, h), inside(rr, nx, ny, nw, nh))
            }
        }
        assertEquals(3000 to 4000, CropMath.uprightSize(4000, 3000, 90))
        assertEquals(3000 to 4000, CropMath.uprightSize(4000, 3000, 270))
        assertEquals(4000 to 3000, CropMath.uprightSize(4000, 3000, 180))
        assertEquals(4000 to 3000, CropMath.uprightSize(4000, 3000, 0))
    }

    /** El marco guía de la cámara: con el teléfono de lado el recorte en pantalla es el de la foto derecha girado. */
    @Test fun marcoGuiaConTelefonoGirado() {
        // pantalla vertical 300×400 (la imagen de la cámara), teléfono girado 90°: la foto derecha es 400×300 → 4:3 sin recorte
        val (uw, uh) = CropMath.uprightSize(300, 400, 90)
        assertNull(CropMath.autoCrop(uw, uh, FormatoFoto.HORIZONTAL_4_3))
        // con 16:9 se recorta arriba y abajo DE LA FOTO derecha = a los lados de la pantalla vertical
        val up = CropMath.autoCrop(uw, uh, FormatoFoto.HORIZONTAL_16_9)!!
        near(up.width, 1f)
        val scr = CropMath.rotate(up, -90)
        near(scr.height, 1f); assertTrue(scr.width < 1f); near(scr.centerX, 0.5f)
    }

    @Test fun giroDelTelefonoConHisteresis() {
        assertEquals(0, CropMath.deviceRotation(30, 0))
        assertEquals(0, CropMath.deviceRotation(50, 0)) // dentro de la histéresis
        assertEquals(90, CropMath.deviceRotation(70, 0))
        assertEquals(90, CropMath.deviceRotation(50, 90)) // vuelve poco: sigue de lado
        assertEquals(0, CropMath.deviceRotation(20, 90))
        assertEquals(270, CropMath.deviceRotation(260, 0))
        assertEquals(0, CropMath.deviceRotation(350, 0))
        assertEquals(180, CropMath.deviceRotation(185, 90))
        assertEquals(90, CropMath.deviceRotation(-1, 90)) // plano: no cambia
        // targetRotation de CameraX (Surface.ROTATION_*): teléfono girado a la derecha (90°) = ROTATION_270
        assertEquals(0, CropMath.surfaceRotation(0))
        assertEquals(3, CropMath.surfaceRotation(90))
        assertEquals(2, CropMath.surfaceRotation(180))
        assertEquals(1, CropMath.surfaceRotation(270))
    }

    @Test fun formatoCiclaYEsSerializable() {
        assertEquals(FormatoFoto.HORIZONTAL_16_9, FormatoFoto.HORIZONTAL_4_3.next())
        assertEquals(FormatoFoto.ORIGINAL, FormatoFoto.HORIZONTAL_16_9.next())
        assertEquals(FormatoFoto.HORIZONTAL_4_3, FormatoFoto.ORIGINAL.next())
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }
        // un proyecto guardado antes (sin «formato») se lee con el formato por defecto: horizontal 4:3
        val old = json.decodeFromString(Proyecto.serializer(), """{"id":"P1","nombre":"Obra"}""")
        assertEquals(FormatoFoto.HORIZONTAL_4_3, old.formato)
        // y una foto antigua, sin formato ni recorte
        val f = json.decodeFromString(GeoPhotoMeta.serializer(), """{"id":"F1","captureTimeMs":1,"timeZoneId":"UTC","tzOffsetMinutes":0}""")
        assertNull(f.formato); assertNull(f.recorte)
        val m = f.copy(formato = FormatoFoto.HORIZONTAL_16_9, recorte = Recorte(0f, 0.1f, 1f, 0.9f))
        assertEquals(m, json.decodeFromString(GeoPhotoMeta.serializer(), json.encodeToString(GeoPhotoMeta.serializer(), m)))
    }
}
