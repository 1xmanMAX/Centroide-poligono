package com.scannerpromax.geo

import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Datos técnicos de una foto para el panel de detalles del visor (estilo Galería de Samsung): archivo, tamaño,
 * resolución, dispositivo y exposición, leídos del EXIF del ORIGINAL (solo lectura: nunca se escribe en él aquí).
 */
data class DatosTecnicos(
    val archivo: String,
    val ruta: String,
    val bytes: Long,
    val ancho: Int,
    val alto: Int,
    val fabricante: String? = null,
    val modelo: String? = null,
    val iso: Int? = null,
    val focalMm: Double? = null,
    val focal35Mm: Int? = null,
    val ev: Double? = null,
    val apertura: Double? = null,
    val exposicionS: Double? = null,
) {
    /** «Samsung SM-S928B» (sin repetir la marca si el modelo ya la lleva). */
    val dispositivo: String? get() {
        val mk = fabricante?.trim().orEmpty(); val md = modelo?.trim().orEmpty()
        return when {
            md.isEmpty() && mk.isEmpty() -> null
            md.isEmpty() -> mk
            mk.isEmpty() || md.lowercase(Locale.ROOT).startsWith(mk.lowercase(Locale.ROOT)) -> md
            else -> "${mk.replaceFirstChar { it.titlecase(Locale.ROOT) }} $md"
        }
    }

    /** «4,65 MB | 3000x4000 | 12 MP». */
    val lineaTamano: String get() = listOfNotNull(
        mb(bytes),
        if (ancho > 0 && alto > 0) "${ancho}x$alto" else null,
        if (ancho > 0 && alto > 0) mp(ancho.toLong() * alto) else null,
    ).joinToString(" | ")

    /** «ISO 250 | 23 mm | 0,0 ev | F1.7 | 1/120 s» (solo lo que haya). null si no hay nada. */
    val lineaExposicion: String? get() = listOfNotNull(
        iso?.let { "ISO $it" },
        (focal35Mm?.takeIf { it > 0 }?.toDouble() ?: focalMm)?.let { "${fmt1(it).removeSuffix(",0")} mm" },
        ev?.let { "${fmt1(it)} ev" },
        apertura?.let { "F" + String.format(Locale.US, "%.1f", it) },
        exposicionS?.let { exposicion(it) },
    ).joinToString(" | ").ifEmpty { null }

    companion object {
        private val ES = Locale.forLanguageTag("es")

        fun mb(bytes: Long): String = String.format(ES, "%.2f MB", bytes / 1_048_576.0)

        /** Megapíxeles redondeados («12 MP»; menos de 10 con un decimal: «2,1 MP»). */
        fun mp(px: Long): String {
            val m = px / 1_000_000.0
            return if (m >= 10) "${m.roundToInt()} MP" else String.format(ES, "%.1f MP", m)
        }

        private fun fmt1(v: Double) = String.format(ES, "%.1f", v)

        /** Tiempo de exposición: «1/120 s» si es menor de 1 s, «2 s» / «0,5 s» si no. */
        fun exposicion(s: Double): String = when {
            s <= 0.0 -> "—"
            s < 1.0 -> "1/${(1.0 / s).roundToInt()} s"
            abs(s - s.roundToInt()) < 0.05 -> "${s.roundToInt()} s"
            else -> "${fmt1(s)} s"
        }

        /** Lee el EXIF de [f] (no lo modifica). */
        fun leer(f: File): DatosTecnicos {
            val e = runCatching { ExifInterface(f.absolutePath) }.getOrNull()
            var w = e?.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0) ?: 0
            var h = e?.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0) ?: 0
            if (w <= 0 || h <= 0) {
                val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(f.absolutePath, o)
                w = o.outWidth.coerceAtLeast(0); h = o.outHeight.coerceAtLeast(0)
            }
            // tal como se ve (girada por la orientación EXIF)
            if (e != null && (e.rotationDegrees == 90 || e.rotationDegrees == 270)) { val t = w; w = h; h = t }
            fun d(tag: String) = e?.getAttributeDouble(tag, Double.NaN)?.takeIf { !it.isNaN() }
            return DatosTecnicos(
                archivo = f.name, ruta = f.parent.orEmpty(), bytes = f.length(), ancho = w, alto = h,
                fabricante = e?.getAttribute(ExifInterface.TAG_MAKE)?.takeIf { it.isNotBlank() },
                modelo = e?.getAttribute(ExifInterface.TAG_MODEL)?.takeIf { it.isNotBlank() },
                iso = (e?.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0) ?: 0).takeIf { it > 0 },
                focalMm = d(ExifInterface.TAG_FOCAL_LENGTH)?.takeIf { it > 0 },
                focal35Mm = (e?.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0) ?: 0).takeIf { it > 0 },
                ev = d(ExifInterface.TAG_EXPOSURE_BIAS_VALUE),
                apertura = d(ExifInterface.TAG_F_NUMBER)?.takeIf { it > 0 },
                exposicionS = d(ExifInterface.TAG_EXPOSURE_TIME)?.takeIf { it > 0 },
            )
        }
    }
}

/** Fecha grande del panel: «sábado, 5 de diciembre de 2026 · 1:07 p. m.» (en la zona horaria de la foto). */
fun fechaLarga(ms: Long, zona: String): String {
    val z = runCatching { ZoneId.of(zona) }.getOrDefault(ZoneId.systemDefault())
    val d = Instant.ofEpochMilli(ms).atZone(z)
    val es = Locale.forLanguageTag("es")
    val dia = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", es).format(d)
    val h = d.hour % 12
    val hora = "${if (h == 0) 12 else h}:%02d %s".format(d.minute, if (d.hour < 12) "a. m." else "p. m.")
    return "$dia · $hora"
}
