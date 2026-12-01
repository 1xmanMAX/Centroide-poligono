package com.scannerpromax.geo

import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Metadatos de una foto georreferenciada: EXIF (androidx.exifinterface) + XMP (segmento APP1 propio).
 * Orden: primero EXIF (ExifInterface copia los demás segmentos tal cual), después el XMP sustituye al anterior.
 * Nada recodifica la imagen: compartir el archivo tal cual conserva todo.
 */
object GeoMetadata {
    const val SOFTWARE = "ESCANER PRO MAX - Foto GPS"

    /** Etiquetas de cámara que se copian del original al recodificar con el sello. */
    private val CAMERA_TAGS = listOf(
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_APERTURE_VALUE, ExifInterface.TAG_EXPOSURE_BIAS_VALUE, ExifInterface.TAG_FLASH,
        ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_METERING_MODE, ExifInterface.TAG_LENS_MAKE, ExifInterface.TAG_LENS_MODEL,
    )

    /** EXIF ASCII: sin tildes ni eñes («Panel fotográfico» → «Panel fotografico»); el texto exacto va en el XMP. */
    fun ascii(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
            .map { c -> if (c.code in 32..126) c else if (c == '\n') ' ' else '?' }.joinToString("")
            .replace('¿', '?')

    fun exifDate(ms: Long, tz: TimeZone): String =
        SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply { timeZone = tz }.format(Date(ms))

    fun offsetString(minutes: Int): String {
        val sign = if (minutes < 0) "-" else "+"
        val m = abs(minutes)
        return "%s%02d:%02d".format(Locale.US, sign, m / 60, m % 60)
    }

    fun isoTime(ms: Long, tz: TimeZone): String {
        val off = tz.getOffset(ms) / 60_000
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US).apply { timeZone = tz }.format(Date(ms)) + offsetString(off)
    }

    /** Racional EXIF «num/den» con [den] fijo. */
    private fun rational(v: Double, den: Long) = "${(abs(v) * den).roundToLong()}/$den"

    /** Título visible de la foto: «F0012 · 02.01.03 · Eje A-3». */
    fun title(meta: GeoPhotoMeta, inc: Incidencia?): String = listOfNotNull(
        meta.codigo.takeIf { meta.numero > 0 }, meta.partida?.takeIf { it.isNotBlank() }, meta.ref.takeIf { it.isNotBlank() },
        inc?.let { i -> listOfNotNull(i.codigo, meta.fase?.label).joinToString(" ") },
    ).joinToString(" · ")

    fun xmpFor(meta: GeoPhotoMeta, inc: Incidencia? = null): GeoXmp {
        val tz = TimeZone.getTimeZone(meta.timeZoneId)
        val u = meta.fix?.utm
        return GeoXmp(
            title = title(meta, inc).ifBlank { meta.project },
            description = meta.descripcion,
            credit = meta.institution,
            creator = meta.institution,
            rights = if (meta.institution.isBlank()) "" else "© ${meta.institution}",
            utmZone = u?.let { "${it.zoneLabel} (${it.zoneHemisphere})" }.orEmpty(),
            utmEasting = u?.easting,
            utmNorthing = u?.northing,
            accuracyM = meta.fix?.accuracyM,
            project = meta.project,
            ref = meta.ref,
            partida = meta.partida.orEmpty(),
            photoNumber = if (meta.numero > 0) meta.codigo else "",
            incident = inc?.let { "${it.codigo} ${it.tipo.label}" }.orEmpty(),
            phase = meta.fase?.label.orEmpty(),
            progresiva = meta.progresiva,
            tags = meta.etiquetas.joinToString(", "),
            detailedDescription = meta.descripcion,
            captureTime = isoTime(meta.captureTimeMs, tz),
            gnssTime = meta.gnssTimeMs?.let { isoTime(it, TimeZone.getTimeZone("UTC")) }.orEmpty(),
            address = meta.address.orEmpty(),
            mapState = meta.mapState.name,
        )
    }

    /**
     * Escribe EXIF + XMP en [file] (JPEG). [cameraSource] = JPEG del que copiar las etiquetas de cámara (el original
     * cuando [file] es la versión con sello, recodificada).
     */
    fun write(file: File, meta: GeoPhotoMeta, inc: Incidencia? = null, cameraSource: File? = null, normalizeOrientation: Boolean = cameraSource != null) {
        val exif = ExifInterface(file.absolutePath)
        cameraSource?.takeIf { it.isFile && it != file }?.let { src ->
            runCatching {
                val o = ExifInterface(src.absolutePath)
                for (t in CAMERA_TAGS) o.getAttribute(t)?.let { exif.setAttribute(t, it) }
            }
        }
        val tz = TimeZone.getTimeZone(meta.timeZoneId)
        val date = exifDate(meta.captureTimeMs, tz)
        val offset = offsetString(meta.tzOffsetMinutes)
        val subSec = "%03d".format(Locale.US, meta.captureTimeMs.mod(1000L))
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, date)
        exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, date)
        exif.setAttribute(ExifInterface.TAG_DATETIME, date)
        exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, offset)
        exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, offset)
        exif.setAttribute(ExifInterface.TAG_OFFSET_TIME, offset)
        exif.setAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, subSec)
        exif.setAttribute(ExifInterface.TAG_SUBSEC_TIME_DIGITIZED, subSec)
        exif.setAttribute(ExifInterface.TAG_SOFTWARE, SOFTWARE)

        // ImageDescription = referencias (N°, partida, ref); UserComment = descripción detallada oculta + proyecto
        val desc = ascii(title(meta, inc))
        exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, desc.ifEmpty { null })
        val comment = listOf(meta.descripcion, meta.project).filter { it.isNotBlank() }.joinToString(" | ")
        // UserComment: código de juego de caracteres de 8 bytes + texto (ASCII)
        exif.setAttribute(ExifInterface.TAG_USER_COMMENT, if (comment.isBlank()) null else "ASCII\u0000\u0000\u0000" + ascii(comment))
        if (meta.institution.isNotBlank()) {
            exif.setAttribute(ExifInterface.TAG_ARTIST, ascii(meta.institution))
            exif.setAttribute(ExifInterface.TAG_COPYRIGHT, "(c) " + ascii(meta.institution))
        }

        val f = meta.fix
        if (f != null) {
            exif.setLatLong(f.lat, f.lon)
            f.altitude?.let { exif.setAltitude(it) }
            val gpsMs = f.fixTimeUtcMs.takeIf { it > 0 } ?: meta.captureTimeMs
            val utc = TimeZone.getTimeZone("UTC")
            exif.setAttribute(ExifInterface.TAG_GPS_DATESTAMP, SimpleDateFormat("yyyy:MM:dd", Locale.US).apply { timeZone = utc }.format(Date(gpsMs)))
            val c = java.util.Calendar.getInstance(utc).apply { timeInMillis = gpsMs }
            exif.setAttribute(
                ExifInterface.TAG_GPS_TIMESTAMP,
                "${c.get(java.util.Calendar.HOUR_OF_DAY)}/1,${c.get(java.util.Calendar.MINUTE)}/1,${c.get(java.util.Calendar.SECOND) * 1000 + c.get(java.util.Calendar.MILLISECOND)}/1000",
            )
            exif.setAttribute(ExifInterface.TAG_GPS_MAP_DATUM, "WGS-84")
            exif.setAttribute(ExifInterface.TAG_GPS_PROCESSING_METHOD, "ASCII\u0000\u0000\u0000" + (if (f.provider == "gps") "GPS" else f.provider.uppercase(Locale.US)))
            f.accuracyM?.let { exif.setAttribute(ExifInterface.TAG_GPS_H_POSITIONING_ERROR, rational(it.toDouble(), 100)) }
            f.satellitesUsed?.let { exif.setAttribute(ExifInterface.TAG_GPS_SATELLITES, it.toString()) }
        }
        meta.headingDeg?.let { h ->
            exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF, "T")
            exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION, rational(((h % 360) + 360) % 360.0, 100))
        }
        // la versión con sello se dibuja ya derecha; el original conserva la orientación que puso la cámara
        if (normalizeOrientation) exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        exif.saveAttributes()
        writeXmp(file, Xmp.build(xmpFor(meta, inc)))
    }

    fun writeXmp(file: File, xmp: String) {
        val bytes = JpegXmp.write(file.readBytes(), xmp)
        val tmp = File(file.parentFile, ".${file.name}.xmp.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
    }

    fun readXmp(file: File): GeoXmp? = JpegXmp.read(file.readBytes())?.let(Xmp::parse)
}
