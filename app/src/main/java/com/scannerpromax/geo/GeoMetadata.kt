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

    /** Claves `geofoto:` de una foto con la fecha editada: fecha de captura real, marca y cuándo se editó. */
    const val XMP_FECHA_REAL = "fecha_captura_real"
    const val XMP_FECHA_EDITADA = "fecha_editada"
    const val XMP_FECHA_EDITADA_EN = "fecha_editada_en"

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

    private fun isoDay(ms: Long, tz: TimeZone) = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }.format(Date(ms))

    /** Campos adicionales `geofoto:` (para la IA que redacta el panel fotográfico). */
    fun extraFor(meta: GeoPhotoMeta, inc: Incidencia?, p: Proyecto?): Map<String, String> {
        val tz = TimeZone.getTimeZone(meta.timeZoneId)
        val m = LinkedHashMap<String, String>()
        fun put(k: String, v: Any?) { v?.toString()?.takeIf { it.isNotBlank() }?.let { m[k] = it } }
        put("PhotoId", meta.id)
        put("Sequence", meta.numero.takeIf { it > 0 })
        put("PartidaName", p?.partida(meta.partida)?.nombre)
        put("Entidad", p?.entidad); put("Contratista", p?.contratista); put("Supervision", p?.supervision); put("Cui", p?.cui)
        put("ProjectLocation", p?.lugar)
        // versión del logo con la que se estampó la copia con sello (sube al cambiar el logo del proyecto)
        put("StampLogoVersion", meta.logoVersion ?: p?.logoVersion)
        meta.fix?.let { f ->
            put("Latitude", String.format(Locale.US, "%.7f", f.lat)); put("Longitude", String.format(Locale.US, "%.7f", f.lon))
            put("Altitude", f.altitude?.let { String.format(Locale.US, "%.1f", it) })
            put("LocationSource", f.provider + if (f.lastKnown) " (última conocida)" else "")
            put("Satellites", f.satellitesUsed)
        }
        put("HeadingDeg", meta.headingDeg?.let { String.format(Locale.US, "%.0f", it) })
        put("CameraSource", meta.fuente.name)
        // formato de salida y recorte de la foto final (fracciones de la foto derecha; el original no se recorta)
        put("OutputFormat", meta.formato?.corto)
        meta.recorte?.let { r ->
            put("Crop", String.format(Locale.US, "%.4f,%.4f,%.4f,%.4f", r.left, r.top, r.right, r.bottom))
            put("CropMode", if (meta.recorteManual) "manual" else "auto")
        }
        put("Batch", meta.loteId)
        if (meta.sinDatos) put("PendingData", "true")
        // fecha editada a mano: CaptureTime / EXIF / sello llevan la fecha elegida; aquí la de captura REAL (no se oculta)
        if (meta.fechaEditada) {
            put(XMP_FECHA_REAL, isoTime(meta.capturaRealMs, TimeZone.getTimeZone(meta.capturaRealZona)))
            put(XMP_FECHA_EDITADA, "true")
            put(XMP_FECHA_EDITADA_EN, meta.fechaEditadaEnMs?.let { isoTime(it, tz) })
        }
        if (inc != null) {
            put("IncidentId", inc.codigo); put("IncidentType", inc.tipo.label)
            put("IncidentStart", isoDay(inc.inicioMs, tz)); put("IncidentEnd", inc.finMs?.let { isoDay(it, tz) } ?: "en curso")
            put("IncidentPartidas", inc.partidas.joinToString(", ")); put("IncidentDescription", inc.descripcion)
        }
        return m
    }

    /** Resumen compacto para el UserComment del EXIF (ASCII). */
    fun userComment(meta: GeoPhotoMeta, inc: Incidencia?, p: Proyecto?): String = listOfNotNull(
        meta.project.takeIf { it.isNotBlank() }?.let { "Proyecto: $it" },
        meta.codigo.takeIf { meta.numero > 0 }?.let { "Foto: $it" },
        meta.partida?.takeIf { it.isNotBlank() }?.let { "Partida: " + (p?.partida(it)?.etiqueta ?: it) },
        meta.ref.takeIf { it.isNotBlank() }?.let { "Ref: $it" },
        meta.progresiva.takeIf { it.isNotBlank() }?.let { "Progresiva: $it" },
        inc?.let { "Incidencia: ${it.codigo} ${it.tipo.label}" + (meta.fase?.let { f -> " ${f.label}" } ?: "") },
        meta.descripcion.takeIf { it.isNotBlank() }?.let { "Descripcion: $it" },
        meta.etiquetas.takeIf { it.isNotEmpty() }?.let { "Etiquetas: " + it.joinToString(", ") },
    ).joinToString(" | ")

    fun xmpFor(meta: GeoPhotoMeta, inc: Incidencia? = null, p: Proyecto? = null): GeoXmp {
        val tz = TimeZone.getTimeZone(meta.timeZoneId)
        val u = meta.fix?.utm
        return GeoXmp(
            extra = extraFor(meta, inc, p),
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
    fun write(
        file: File, meta: GeoPhotoMeta, inc: Incidencia? = null, p: Proyecto? = null, cameraSource: File? = null,
        normalizeOrientation: Boolean = cameraSource != null,
        /** Dimensiones de [file] (copias que salen del dispositivo): ImageWidth/Length y PixelX/YDimension. */
        width: Int? = null, height: Int? = null,
    ) {
        val exif = ExifInterface(file.absolutePath)
        if (width != null && height != null) setDimensions(exif, width, height)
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

        // ImageDescription = referencias (N°, partida, ref); UserComment = todo lo de la obra (descripciones incluidas)
        val desc = ascii(title(meta, inc))
        exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, desc.ifEmpty { null })
        val comment = userComment(meta, inc, p)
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
            // hora de los satélites (o, sin ella, la de la toma REAL): editar la fecha de la foto no la cambia
            val gpsMs = f.fixTimeUtcMs.takeIf { it > 0 } ?: meta.capturaRealMs
            val utc = TimeZone.getTimeZone("UTC")
            exif.setAttribute(ExifInterface.TAG_GPS_DATESTAMP, SimpleDateFormat("yyyy:MM:dd", Locale.US).apply { timeZone = utc }.format(Date(gpsMs)))
            val c = java.util.Calendar.getInstance(utc).apply { timeInMillis = gpsMs }
            // ExifInterface solo acepta «HH:mm:ss» (la forma racional «h/1,m/1,s/1000» se descartaba sin escribir nada)
            exif.setAttribute(
                ExifInterface.TAG_GPS_TIMESTAMP,
                "%02d:%02d:%02d".format(Locale.US, c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.SECOND)),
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
        writeXmp(file, Xmp.build(xmpFor(meta, inc, p)))
    }

    private val COPY_TAGS = CAMERA_TAGS + listOf(
        ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_DIGITIZED, ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, ExifInterface.TAG_SUBSEC_TIME_DIGITIZED, ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_MAP_DATUM, ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
        ExifInterface.TAG_GPS_SATELLITES, ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
    )

    /**
     * Copia EXIF (sin orientación: [dst] ya está derecho) y XMP de [src] a [dst] (copias reducidas o comprimidas). Solo
     * etiquetas conocidas: nunca la miniatura EXIF ni las dimensiones del original; con [width]/[height] se escriben
     * las de [dst] (ImageWidth/ImageLength y PixelXDimension/PixelYDimension).
     */
    fun copyMetadata(src: File, dst: File, width: Int? = null, height: Int? = null) {
        val o = ExifInterface(src.absolutePath)
        val e = ExifInterface(dst.absolutePath)
        for (t in COPY_TAGS) o.getAttribute(t)?.let { e.setAttribute(t, it) }
        e.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        if (width != null && height != null) setDimensions(e, width, height)
        e.saveAttributes()
        JpegXmp.read(src.readBytes())?.let { writeXmp(dst, it) }
    }

    private fun setDimensions(e: ExifInterface, width: Int, height: Int) {
        e.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, width.toString())
        e.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, height.toString())
        e.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, width.toString())
        e.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, height.toString())
    }

    fun writeXmp(file: File, xmp: String) {
        val bytes = JpegXmp.write(file.readBytes(), xmp)
        val tmp = File(file.parentFile, ".${file.name}.xmp.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
    }

    fun readXmp(file: File): GeoXmp? = JpegXmp.read(file.readBytes())?.let(Xmp::parse)
}
