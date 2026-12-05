package com.scannerpromax.geo

import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** Lo que dejó la cámara del teléfono en el EXIF de su foto. */
data class CameraExif(
    val dateTimeOriginal: String? = null,
    val offsetTimeOriginal: String? = null,
    val subSecTimeOriginal: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val altitude: Double? = null,
    val gpsTimeMs: Long? = null,
    val gpsAccuracyM: Float? = null,
)

/**
 * Une la foto de la cámara nativa con la ubicación de la app: hora de la toma (la del EXIF de la cámara si es
 * coherente con el intervalo en que la cámara estuvo abierta) y la mejor posición entre la del EXIF de la cámara,
 * la obtenida al abrir la cámara y la obtenida al volver.
 */
object CaptureMerge {
    /** Margen alrededor del intervalo [abrir cámara, volver] dentro del cual la hora EXIF se acepta. */
    const val TIME_MARGIN_MS = 120_000L

    fun read(file: File): CameraExif = runCatching {
        val e = ExifInterface(file.absolutePath)
        val ll = e.latLong
        val gpsMs = runCatching {
            val d = e.getAttribute(ExifInterface.TAG_GPS_DATESTAMP)
            val t = e.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP)
            if (d != null && t != null) parseGpsTime(d, t) else null
        }.getOrNull()
        CameraExif(
            dateTimeOriginal = e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_DATETIME),
            offsetTimeOriginal = e.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_OFFSET_TIME),
            subSecTimeOriginal = e.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL),
            lat = ll?.get(0), lon = ll?.get(1),
            altitude = e.getAltitude(Double.NaN).takeIf { !it.isNaN() },
            gpsTimeMs = gpsMs,
            gpsAccuracyM = e.getAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR)?.let(::rational)?.toFloat(),
        )
    }.getOrDefault(CameraExif())

    private fun rational(s: String): Double? {
        val p = s.split('/')
        val n = p[0].trim().toDoubleOrNull() ?: return null
        val d = p.getOrNull(1)?.trim()?.toDoubleOrNull() ?: 1.0
        return if (d == 0.0) null else n / d
    }

    /** «2026:12:01» + «15/1,4/1,32500/1000» (UTC) → ms. */
    fun parseGpsTime(date: String, time: String): Long? {
        val parts = time.split(',').mapNotNull(::rational)
        if (parts.size != 3) return null
        val day = SimpleDateFormat("yyyy:MM:dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(date)?.time ?: return null
        return day + ((parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000).toLong()
    }

    /** «+05:30» / «-05:00» → minutos. */
    fun parseOffset(s: String?): Int? {
        val m = Regex("""^([+-])(\d{2}):?(\d{2})$""").find(s?.trim() ?: return null) ?: return null
        val v = m.groupValues[2].toInt() * 60 + m.groupValues[3].toInt()
        return if (m.groupValues[1] == "-") -v else v
    }

    /** Hora EXIF «yyyy:MM:dd HH:mm:ss» + desfase (o la zona del teléfono) + subsegundos → ms UTC. */
    fun parseExifTime(dt: String?, offset: String?, subSec: String?, fallbackTz: TimeZone): Long? {
        if (dt.isNullOrBlank()) return null
        val off = parseOffset(offset)
        val tz = if (off != null) TimeZone.getTimeZone("GMT" + GeoMetadata.offsetString(off)) else fallbackTz
        val base = runCatching { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply { timeZone = tz; isLenient = false }.parse(dt.trim())?.time }
            .getOrNull() ?: return null
        val ms = subSec?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.let { ("0." + it).toDouble() * 1000 }?.toLong() ?: 0L
        return base + ms
    }

    /** Hora de la toma y su origen ("exif" o "app"). */
    fun captureTime(exif: CameraExif, launchMs: Long, returnMs: Long, tz: TimeZone): Pair<Long, String> {
        val t = parseExifTime(exif.dateTimeOriginal, exif.offsetTimeOriginal, exif.subSecTimeOriginal, tz)
        if (t != null && t >= launchMs - TIME_MARGIN_MS && t <= returnMs + TIME_MARGIN_MS) return t to "exif"
        return returnMs to "app"
    }

    fun exifFix(exif: CameraExif): GeoFix? {
        val lat = exif.lat ?: return null
        val lon = exif.lon ?: return null
        if (lat == 0.0 && lon == 0.0) return null
        return GeoFix(lat, lon, exif.altitude, exif.gpsAccuracyM, provider = "exif", fixTimeUtcMs = exif.gpsTimeMs ?: 0L)
    }

    /**
     * La mejor posición para una foto tomada en [captureMs]: menor «coste» = precisión (m; 50 si no se sabe) +
     * 0,5 m por segundo de distancia temporal + 100 si es una «última conocida». Así gana el GPS fresco de la app,
     * salvo que la cámara traiga uno mejor.
     */
    fun chooseFix(candidates: List<GeoFix?>, captureMs: Long): GeoFix? = candidates.filterNotNull().minByOrNull { f ->
        val acc = (f.accuracyM ?: 50f).toDouble()
        val dt = if (f.fixTimeUtcMs > 0) abs(captureMs - f.fixTimeUtcMs) / 1000.0 else 30.0
        acc + 0.5 * dt + if (f.lastKnown) 100.0 else 0.0
    }

    /** Antigüedad máxima del GPS que escribió la cámara del teléfono respecto a la hora de la foto (si la trae). */
    const val EXIF_GPS_MAX_MS = 10 * 60_000L

    /**
     * Foto de la cámara nativa ya devuelta: hora (DateTimeOriginal del EXIF si es coherente; si no, la de retorno) y
     * posición (la del EXIF si es válida y reciente, la de la app al abrir la cámara o al volver, o la última conocida
     * ≤ 5 min: gana la de mejor precisión/frescura, [chooseFix]). [Ingesta.origenGps]: "camara" (EXIF del teléfono),
     * "app" (GPS de la app) o "ninguno".
     */
    fun ingestaNativa(
        exif: CameraExif, launchMs: Long, returnMs: Long, tz: TimeZone,
        launchFix: GeoFix?, backFix: GeoFix?, lastKnown: GeoFix? = null,
    ): Ingesta {
        val (time, src) = captureTime(exif, launchMs, returnMs, tz)
        val ef = exifFix(exif)?.takeIf { f -> f.fixTimeUtcMs <= 0 || abs(f.fixTimeUtcMs - time) <= EXIF_GPS_MAX_MS }
        val fix = chooseFix(listOf(backFix, launchFix, ef, lastKnown?.takeIf { it.ageMs <= 5 * 60_000L }), time)
        return Ingesta(time, src, fix, when { fix == null -> "ninguno"; fix.provider == "exif" -> "camara"; else -> "app" })
    }

    data class Ingesta(val captureMs: Long, val fuenteHora: String, val fix: GeoFix?, val origenGps: String)
}
