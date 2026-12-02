package com.scannerpromax.geo

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Formato de salida de las fotos del proyecto. En los informes las fotos van en HORIZONTAL: una foto tomada en
 * vertical se recorta (por defecto centrada, ajustable con «Ajustar encuadre») a la proporción elegida. [ratio] =
 * ancho / alto; null = «Original» (sin recorte).
 */
@Serializable
enum class FormatoFoto(val label: String, val corto: String, val ratio: Float?) {
    HORIZONTAL_4_3("Horizontal 4:3", "4:3", 4f / 3f),
    HORIZONTAL_16_9("Horizontal 16:9", "16:9", 16f / 9f),
    ORIGINAL("Original", "Original", null),
    ;

    fun next(): FormatoFoto = entries[(ordinal + 1) % entries.size]
}

/**
 * Recorte de una foto, en FRACCIONES (0..1) de la foto tal como se ve (orientación EXIF ya aplicada). El original no
 * se toca nunca: el recorte se guarda aparte y se aplica al dibujar la foto final (y el sello va DESPUÉS, sobre ella).
 */
@Serializable
data class Recorte(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    /** Rectángulo en píxeles de una foto [w]×[h] (derecha), dentro de la imagen y de al menos 1 px. */
    fun toPixels(w: Int, h: Int): IntArray {
        val l = (left * w).roundToInt().coerceIn(0, w - 1)
        val t = (top * h).roundToInt().coerceIn(0, h - 1)
        val r = (right * w).roundToInt().coerceIn(l + 1, w)
        val b = (bottom * h).roundToInt().coerceIn(t + 1, h)
        return intArrayOf(l, t, r, b)
    }

    /** ¿Es (casi) la foto entera? */
    val isFull: Boolean get() = left <= EPS && top <= EPS && right >= 1f - EPS && bottom >= 1f - EPS

    companion object {
        const val EPS = 0.002f
        val FULL = Recorte(0f, 0f, 1f, 1f)
    }
}

/** Esquina que se arrastra para cambiar el tamaño del recuadro. */
enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

/**
 * Matemática del recorte de proporción fija (sin Android: probada en la JVM). Todas las funciones trabajan en
 * fracciones de una foto de [w]×[h] píxeles; la proporción [ratio] es la de los PÍXELES (ancho/alto) del recorte.
 */
object CropMath {
    /** Lado mínimo del recorte (fracción del lado corto de la foto). */
    const val MIN_FRACTION = 0.15f

    /** Tolerancia: si la foto ya tiene (casi) la proporción pedida no se recorta. */
    const val RATIO_TOLERANCE = 0.01f

    /** ¿Hace falta recortar una foto [w]×[h] para el formato [f]? */
    fun needsCrop(w: Int, h: Int, f: FormatoFoto?): Boolean {
        val ratio = f?.ratio ?: return false
        if (w <= 0 || h <= 0) return false
        return abs(w.toFloat() / h - ratio) / ratio > RATIO_TOLERANCE
    }

    /** Recorte por defecto (automático, centrado) para el formato [f], o null si no hace falta. */
    fun autoCrop(w: Int, h: Int, f: FormatoFoto?): Recorte? =
        if (needsCrop(w, h, f)) centered(w, h, f!!.ratio!!) else null

    /** El mayor rectángulo de proporción [ratio] dentro de la foto, centrado. */
    fun centered(w: Int, h: Int, ratio: Float): Recorte {
        val (fw, fh) = maxSize(w, h, ratio)
        return Recorte((1f - fw) / 2f, (1f - fh) / 2f, (1f + fw) / 2f, (1f + fh) / 2f)
    }

    /** Tamaño máximo (fracciones de ancho y alto) de un recorte de proporción [ratio]. */
    fun maxSize(w: Int, h: Int, ratio: Float): Pair<Float, Float> {
        val imgRatio = w.toFloat() / h
        return if (imgRatio > ratio) (ratio / imgRatio) to 1f else 1f to (imgRatio / ratio)
    }

    /**
     * Ajusta [r] a la foto: misma proporción [ratio] (se conserva el centro y, si hay que cambiar, el ancho), tamaño
     * entre el mínimo y el máximo posible, y dentro de la imagen (se desplaza, no se deforma).
     */
    fun clamp(r: Recorte, w: Int, h: Int, ratio: Float): Recorte {
        val imgRatio = w.toFloat() / h
        val (maxW, _) = maxSize(w, h, ratio)
        val minW = (MIN_FRACTION * min(1f, ratio / imgRatio)).coerceAtLeast(0.02f).coerceAtMost(maxW)
        val fw = r.width.coerceIn(minW, maxW)
        val fh = fw * imgRatio / ratio
        var l = r.centerX - fw / 2f
        var t = r.centerY - fh / 2f
        l = l.coerceIn(0f, 1f - fw)
        t = t.coerceIn(0f, 1f - fh)
        return Recorte(l, t, l + fw, t + fh)
    }

    /** Mueve el recuadro [dx], [dy] (fracciones) sin salirse de la foto. */
    fun move(r: Recorte, dx: Float, dy: Float): Recorte {
        val l = (r.left + dx).coerceIn(0f, 1f - r.width)
        val t = (r.top + dy).coerceIn(0f, 1f - r.height)
        return Recorte(l, t, l + r.width, t + r.height)
    }

    /**
     * Cambia el tamaño arrastrando la esquina [handle] [dx], [dy] (fracciones); la esquina opuesta queda fija y la
     * proporción se mantiene (manda el eje con más movimiento relativo).
     */
    fun resize(r: Recorte, handle: CropHandle, dx: Float, dy: Float, w: Int, h: Int, ratio: Float): Recorte {
        val imgRatio = w.toFloat() / h
        val k = imgRatio / ratio // alto (fracción) = ancho (fracción) × k
        val sx = if (handle == CropHandle.TOP_LEFT || handle == CropHandle.BOTTOM_LEFT) -1f else 1f
        val sy = if (handle == CropHandle.TOP_LEFT || handle == CropHandle.TOP_RIGHT) -1f else 1f
        // crecimiento del ancho pedido por cada eje
        val byX = sx * dx
        val byY = sy * dy / k
        var fw = r.width + (if (abs(byX) >= abs(byY)) byX else byY)
        // límites: mínimo y lo que cabe desde la esquina fija
        val ax = if (sx > 0) r.left else r.right // esquina fija
        val ay = if (sy > 0) r.top else r.bottom
        val roomW = if (sx > 0) 1f - ax else ax
        val roomH = if (sy > 0) 1f - ay else ay
        val minW = (MIN_FRACTION * min(1f, ratio / imgRatio)).coerceAtLeast(0.02f)
        val hi = min(roomW, roomH / k)
        fw = fw.coerceIn(min(minW, hi), hi)
        val fh = fw * k
        val l = if (sx > 0) ax else ax - fw
        val t = if (sy > 0) ay else ay - fh
        return Recorte(l, t, l + fw, t + fh)
    }

    /** Dimensiones de la foto derecha a partir de las del sensor y la rotación (grados, horario). */
    fun uprightSize(w: Int, h: Int, rotationDeg: Int): Pair<Int, Int> =
        if (norm(rotationDeg) % 180 == 90) h to w else w to h

    /**
     * El mismo recorte expresado en la imagen GIRADA [deg] grados en sentido horario (0/90/180/270). Sirve para pasar
     * del encuadre de la foto derecha al de la pantalla (que puede estar de lado) y al revés (−deg).
     */
    fun rotate(r: Recorte, deg: Int): Recorte = when (norm(deg)) {
        90 -> Recorte(1f - r.bottom, r.left, 1f - r.top, r.right)
        180 -> Recorte(1f - r.right, 1f - r.bottom, 1f - r.left, 1f - r.top)
        270 -> Recorte(r.top, 1f - r.right, r.bottom, 1f - r.left)
        else -> r
    }

    fun norm(deg: Int): Int = ((deg % 360) + 360) % 360

    /** Proporción real (ancho/alto en píxeles) de un recorte en una foto [w]×[h]. */
    fun pixelRatio(r: Recorte, w: Int, h: Int): Float = (r.width * w) / (r.height * h)

    /**
     * Rotación de la interfaz (múltiplo de 90°: cuánto está girado el teléfono en sentido horario respecto a su
     * vertical natural) a partir del ángulo del sensor ([OrientationEventListener], 0..359; −1 = plano/desconocido),
     * con histéresis: solo cambia cuando el ángulo se aleja más de 45° + [hysteresis] de la orientación actual.
     */
    fun deviceRotation(orientation: Int, current: Int, hysteresis: Int = 10): Int {
        if (orientation < 0) return current
        val o = norm(orientation)
        val cur = norm(current)
        var diff = abs(o - cur)
        diff = min(diff, 360 - diff)
        if (diff <= 45 + hysteresis) return cur
        return norm(((o + 45) / 90) * 90)
    }

    /**
     * Valor de `targetRotation` de CameraX (Surface.ROTATION_0/90/180/270 = 0/1/2/3) para el teléfono girado
     * [deviceDeg] grados en sentido horario (la pantalla queda fija en vertical).
     */
    fun surfaceRotation(deviceDeg: Int): Int = when (norm(deviceDeg)) {
        90 -> 3 // ROTATION_270
        180 -> 2
        270 -> 1 // ROTATION_90
        else -> 0
    }
}
