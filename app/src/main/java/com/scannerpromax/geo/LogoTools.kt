package com.scannerpromax.geo

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Recorte del logo: manual (fracciones de la imagen) y automático (quita márgenes vacíos). */
object LogoTools {
    /** Aplica [crop] y luego, si [autoTrim], recorta los márgenes vacíos. Puede devolver otro Bitmap (recicla [src]). */
    fun process(src: Bitmap, crop: RectF?, autoTrim: Boolean): Bitmap {
        var b = src
        fun cut(r: Rect) {
            if (r.width() >= b.width && r.height() >= b.height) return
            val n = Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height())
            if (n !== b) { b.recycle(); b = n }
        }
        if (crop != null) cut(cropRect(b.width, b.height, crop))
        if (autoTrim) trimBounds(b)?.let(::cut)
        return b
    }

    /** Rectángulo en px de las fracciones [f] (ordenadas, dentro de la imagen y con al menos 8 px de lado). */
    fun cropRect(w: Int, h: Int, f: RectF): Rect {
        val l = (min(f.left, f.right).coerceIn(0f, 1f) * w).roundToInt().coerceAtMost(max(0, w - 8))
        val t = (min(f.top, f.bottom).coerceIn(0f, 1f) * h).roundToInt().coerceAtMost(max(0, h - 8))
        val r = (max(f.left, f.right).coerceIn(0f, 1f) * w).roundToInt().coerceIn(min(w, l + 8), w)
        val b = (max(f.top, f.bottom).coerceIn(0f, 1f) * h).roundToInt().coerceIn(min(h, t + 8), h)
        return Rect(l, t, r, b)
    }

    /**
     * Caja del contenido: píxeles no transparentes que se distinguen del color de fondo (el más repetido en las
     * esquinas), con un pequeño margen. null si la imagen está vacía.
     */
    fun trimBounds(b: Bitmap): Rect? {
        val w = b.width; val h = b.height
        val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        val corners = intArrayOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1])
        val bg = corners.groupBy { it }.maxByOrNull { it.value.size }!!.key
        fun empty(c: Int): Boolean {
            if (Color.alpha(c) < 24) return true
            if (Color.alpha(bg) < 24) return false
            return abs(Color.red(c) - Color.red(bg)) + abs(Color.green(c) - Color.green(bg)) + abs(Color.blue(c) - Color.blue(bg)) < 36
        }
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (!empty(px[y * w + x])) {
            if (x < x0) x0 = x
            if (x > x1) x1 = x
            if (y < y0) y0 = y
            if (y > y1) y1 = y
        }
        if (x1 < 0) return null
        val pad = max(1, (max(x1 - x0, y1 - y0) * 0.03f).roundToInt())
        return Rect(max(0, x0 - pad), max(0, y0 - pad), min(w, x1 + 1 + pad), min(h, y1 + 1 + pad))
    }
}
