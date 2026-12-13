package com.scannerpromax.geo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Miniaturas cuadradas pequeñas de la galería (recortadas al centro, [LADO] px, JPEG) en una caché de disco. Se
 * generan UNA vez desde foto.jpg (o el original) decodificando con inSampleSize: la cuadrícula nunca decodifica la
 * foto grande. El nombre lleva la fecha de modificación y el tamaño del archivo: al re-estampar o recortar la foto
 * se genera otra y la antigua se borra.
 */
object GeoThumbs {
    const val LADO = 256
    /** Miniatura grande (celdas de > 300 px: 3 columnas en pantallas de 1440 px, tabletas). */
    const val LADO_GRANDE = 512

    /** Lado de miniatura adecuado para una celda de [celdaPx] píxeles. */
    fun ladoPara(celdaPx: Int): Int = if (celdaPx > 300) LADO_GRANDE else LADO

    /**
     * Carpeta de las miniaturas de [src]: por foto (`<carpeta de la foto>_<archivo>`, p. ej. `F1a2b3c4d_foto`; sin
     * colisiones de hash) y aparte, así limpiar las versiones viejas no recorre las miniaturas de todo el proyecto.
     */
    private fun carpeta(dir: File, src: File): File =
        File(dir, (src.parentFile?.name?.let { it + "_" } ?: "") + src.name.substringBeforeLast('.'))

    /** Archivo de la miniatura de [src] (exista o no aún). */
    fun archivo(dir: File, src: File, lado: Int = LADO): File =
        File(carpeta(dir, src), "${src.lastModified()}_${src.length()}_$lado.jpg")

    /** La miniatura si ya está hecha y al día (sin generar nada: se puede llamar desde la UI). */
    fun cacheada(dir: File, src: File, lado: Int = LADO): File? = archivo(dir, src, lado).takeIf { it.isFile && it.length() > 0 }

    /** Miniatura de [src] (la genera si no está). null si la foto no se puede leer. Llamar fuera del hilo principal. */
    fun obtener(dir: File, src: File, lado: Int = LADO): File? {
        if (!src.isFile) return null
        cacheada(dir, src, lado)?.let { return it }
        val out = archivo(dir, src, lado)
        out.parentFile?.mkdirs()
        val bmp = decodificar(src, lado) ?: return null
        val tmp = File(out.parentFile, out.name + ".tmp")
        return try {
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            if (!tmp.renameTo(out)) { tmp.copyTo(out, true); tmp.delete() }
            // las versiones antiguas de la misma foto (otra fecha/tamaño) sobran
            out.parentFile?.listFiles()?.filter { it.name != out.name && it.name.endsWith("_$lado.jpg") }?.forEach { it.delete() }
            out
        } catch (_: Throwable) {
            tmp.delete(); null
        } finally {
            bmp.recycle()
        }
    }

    /** inSampleSize: la mayor potencia de 2 que deja el lado CORTO en ≥ [lado]. */
    fun muestreo(w: Int, h: Int, lado: Int): Int {
        var s = 1
        while (min(w, h) / (s * 2) >= lado) s *= 2
        return s
    }

    /** Decodifica reducida (inSampleSize), aplica la orientación EXIF y recorta al centro a [lado]×[lado]. */
    internal fun decodificar(src: File, lado: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        val raw = BitmapFactory.decodeFile(src.absolutePath, BitmapFactory.Options().apply { inSampleSize = muestreo(o.outWidth, o.outHeight, lado) })
            ?: return null
        val rot = runCatching { ExifInterface(src.absolutePath).rotationDegrees }.getOrDefault(0)
        val side = min(raw.width, raw.height)
        val scale = lado.toFloat() / side
        val m = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rot != 0) postRotate(rot.toFloat())
        }
        val out = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side, m, true)
        if (out !== raw) raw.recycle()
        out
    }.getOrNull()

    /** Lado mayor de la miniatura generada (para comprobar en tests que no se cargó la foto entera). */
    internal fun ladoDe(f: File): Int {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        return max(o.outWidth, o.outHeight)
    }
}
