package com.scannerpromax.geo

import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Qué copias van en el ZIP: con SELLO (texto con UTM, fecha/hora, mapa y logo dibujado sobre la foto), sin sello (foto
 * final limpia) o ambas (carpetas `con_sello/` y `sin_sello/`). «Sello» y no «etiqueta»: las etiquetas son las palabras
 * (#MovTierras…) con que se agrupan las fotos. [clave] = valor en el manifiesto; [carpeta] = carpeta con «Ambas».
 */
@kotlinx.serialization.Serializable
enum class ExportVariant(val label: String, val clave: String, val carpeta: String) {
    STAMPED("Con sello", "con_sello", "con_sello"),
    ORIGINAL("Sin sello", "sin_sello", "sin_sello"),
    BOTH("Ambas", "ambas", ""),
}

/** Rango de la exportación (días locales, ambos incluidos) con un nombre («Noviembre 2026»). */
data class ExportRange(val nombre: String, val desdeDia: Long, val hastaDia: Long) {
    companion object {
        fun of(p: Periodo) = ExportRange(p.nombre, p.desdeDia, p.hastaDia)
        val ALL = ExportRange("Todo", Long.MIN_VALUE / 4, Long.MAX_VALUE / 4)
    }
}

/**
 * QUÉ se exporta (alcance): todo, un periodo (o rango de fechas), las fotos con alguna de unas etiquetas, o una
 * selección explícita de fotos (por id). Las incidencias incluidas: en «Todo» y «Periodo», las que se solapan con el
 * rango; en «Etiqueta» y «Selección», las que tienen alguna foto exportada.
 */
sealed class AlcanceExport {
    abstract val tipo: TipoAlcance
    /** Nombre legible («Noviembre 2026», «Etiqueta MovTierras», «Selección de 3 fotos»): carpeta raíz del ZIP. */
    abstract val nombre: String

    data object Todo : AlcanceExport() {
        override val tipo get() = TipoAlcance.TODO
        override val nombre get() = ExportRange.ALL.nombre
    }

    data class Periodo(val range: ExportRange) : AlcanceExport() {
        override val tipo get() = if (range == ExportRange.ALL) TipoAlcance.TODO else TipoAlcance.PERIODO
        override val nombre get() = range.nombre
    }

    data class PorEtiquetas(val etiquetas: List<String>) : AlcanceExport() {
        override val tipo get() = TipoAlcance.ETIQUETA
        override val nombre get() = (if (etiquetas.size == 1) "Etiqueta " else "Etiquetas ") + etiquetas.joinToString(", ")
    }

    data class Seleccion(val ids: List<String>) : AlcanceExport() {
        override val tipo get() = TipoAlcance.SELECCION
        override val nombre get() = if (ids.size == 1) "Selección de 1 foto" else "Selección de ${ids.size} fotos"
    }

    /** Rango de días del manifiesto: el del periodo, o el que abarcan las fotos exportadas (null = sin fotos). */
    fun rango(fotos: List<GeoPhotoMeta>, zone: ZoneId): ExportRange? = when (this) {
        is Todo -> ExportRange.ALL
        is Periodo -> range
        else -> if (fotos.isEmpty()) null else {
            val d = fotos.map { Instant.ofEpochMilli(it.captureTimeMs).atZone(zone).toLocalDate().toEpochDay() }
            ExportRange(nombre, d.min(), d.max())
        }
    }
}

/** Tipo de alcance (lo que se recuerda en los ajustes; [SELECCION] nunca se recuerda). [clave] = manifiesto. */
@kotlinx.serialization.Serializable
enum class TipoAlcance(val clave: String) { TODO("todo"), PERIODO("periodo"), ETIQUETA("etiqueta"), SELECCION("seleccion") }

/**
 * Una foto tal como entró en el ZIP: tamaño del archivo de la app ([bytesOriginal]: `foto.jpg` u `original.jpg`) y
 * del exportado ([bytesExportado]), dimensiones de la exportada (null = copia byte a byte, no se midió), si se
 * preparó para el panel ([procesada]: recorte, reducción y/o JPEG nuevo; false = el archivo de la app tal cual), si se
 * recortó ([recortada]) y, en la copia con sello, si el sello se dibujó a la resolución de salida ([reestampada]).
 */
data class FotoComprimida(
    val bytesOriginal: Long,
    val bytesExportado: Long,
    val ancho: Int? = null,
    val alto: Int? = null,
    val procesada: Boolean = false,
    val reestampada: Boolean = false,
    val recortada: Boolean = false,
) {
    companion object {
        fun copia(f: File) = FotoComprimida(f.length(), f.length())
    }
}

/** Totales de la compresión de una exportación (todas las copias con y sin sello; sin para_ia/). */
data class ResumenCompresion(val archivos: Int, val bytesOriginal: Long, val bytesExportado: Long) {
    val ahorroPct: Double get() = if (bytesOriginal <= 0) 0.0 else 100.0 * (bytesOriginal - bytesExportado) / bytesOriginal

    /** «48 MB → 9 MB (−81 %)». */
    fun texto(): String {
        val pct = Math.round(ahorroPct).toInt()
        return "${mb(bytesOriginal)} → ${mb(bytesExportado)}" + if (pct > 0) " (−$pct %)" else ""
    }

    companion object {
        fun of(rows: List<IndexRow>): ResumenCompresion {
            val all = rows.flatMap { listOfNotNull(it.stampedComp, it.originalComp) }
            return ResumenCompresion(all.size, all.sumOf { it.bytesOriginal }, all.sumOf { it.bytesExportado })
        }

        /** Megabytes legibles: «9 MB», «1,4 MB», «850 KB». */
        fun mb(b: Long): String = when {
            b >= 10L * 1024 * 1024 -> "${Math.round(b / 1048576.0)} MB"
            b >= 1024L * 1024 -> String.format(java.util.Locale("es"), "%.1f MB", b / 1048576.0)
            else -> "${Math.max(1L, Math.round(b / 1024.0))} KB"
        }
    }
}

/** Fila del índice (una por foto exportada): rutas dentro de la carpeta raíz del ZIP. */
data class IndexRow(
    val meta: GeoPhotoMeta,
    val path: String,
    val inc: Incidencia?,
    val stampedPath: String? = null,
    val originalPath: String? = null,
    val aiPath: String? = null,
    val stampedComp: FotoComprimida? = null,
    val originalComp: FotoComprimida? = null,
)

/**
 * ZIP de un proyecto y periodo para el panel fotográfico del informe mensual: fotos por partida e incidencia (con y/o
 * sin sello; byte a byte o comprimidas como Telegram según [CompresionExport], siempre con sus metadatos), índice (Excel .xlsx + CSV UTF-8 con BOM),
 * resumen de incidencias (.xlsx + CSV) y puntos KML (Google Earth / QGIS). Sin Android: probado en la JVM.
 */
object GeoExport {
    /** ¿Entrada JPEG? (ya comprimida: va STORED en el ZIP). */
    internal fun esJpeg(path: String): Boolean = path.endsWith(".jpg", true) || path.endsWith(".jpeg", true)

    /** CRC-32 de [f] (para las entradas STORED). */
    internal fun crc32(f: File): Long {
        val c = java.util.zip.CRC32()
        val buf = ByteArray(64 * 1024)
        f.inputStream().use { i -> while (true) { val n = i.read(buf); if (n < 0) break; c.update(buf, 0, n) } }
        return c.value
    }

    private fun day(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()

    /** Nombre seguro para archivos y carpetas (sin / \ : * ? " < > |; acentos se conservan). */
    fun safe(s: String, max: Int = 60): String =
        s.trim().replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "-").replace(Regex("\\s+"), " ").take(max).trim().trimEnd('.')

    fun photosIn(db: ProyectoDb, r: ExportRange, zone: ZoneId = ZoneId.systemDefault()): List<GeoPhotoMeta> =
        db.fotos.filter { day(it.captureTimeMs, zone) in r.desdeDia..r.hastaDia }.sortedWith(CRONOLOGICO)

    /** Orden cronológico de las fotos (fecha de la foto, editada o no; a igual hora, el N°). */
    val CRONOLOGICO: Comparator<GeoPhotoMeta> = compareBy<GeoPhotoMeta> { it.captureTimeMs }.thenBy { it.numero }

    fun incidentsIn(db: ProyectoDb, r: ExportRange, zone: ZoneId = ZoneId.systemDefault()): List<Incidencia> =
        db.incidencias.filter { it.solapa(r.desdeDia, r.hastaDia, zone) }.sortedBy { it.numero }

    private fun ymd(ms: Long, tz: TimeZone) = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = tz }.format(Date(ms))
    private fun isoDay(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toString()

    fun incidentFolder(i: Incidencia, zone: ZoneId = ZoneId.systemDefault()): String =
        safe("${i.codigo} ${i.tipo.label} (${isoDay(i.inicioMs, zone)} a ${i.finMs?.let { isoDay(it, zone) } ?: "en curso"})", 80)

    /** «20261103_F0012_02.01.03_INC-001-INICIO.jpg» */
    fun fileName(m: GeoPhotoMeta, inc: Incidencia?, suffix: String = ""): String {
        val tz = TimeZone.getTimeZone(m.timeZoneId)
        val parts = listOfNotNull(
            ymd(m.captureTimeMs, tz), m.codigo, m.partida?.takeIf { it.isNotBlank() }?.let { safe(it, 24) },
            inc?.let { listOfNotNull(it.codigo, m.fase?.label).joinToString("-") },
        )
        return parts.joinToString("_") + suffix + ".jpg"
    }

    /** Carpeta de la foto dentro de una variante: Incidencias/<inc>/ o Fotos/<partida>/. */
    fun folderOf(m: GeoPhotoMeta, p: Proyecto, inc: Incidencia?, zone: ZoneId = ZoneId.systemDefault()): String =
        if (inc != null) "Incidencias/${incidentFolder(inc, zone)}"
        else "Fotos/" + (p.partida(m.partida)?.let { safe(it.etiqueta) } ?: m.partida?.takeIf { it.isNotBlank() }?.let { safe(it) } ?: "Sin partida")

    /**
     * Escribe el ZIP en [out]. [stamped]/[original] dan el archivo de cada foto (null = no existe: se omite).
     * Devuelve las filas del índice.
     */
    fun writeZip(
        db: ProyectoDb,
        range: ExportRange,
        variant: ExportVariant,
        out: OutputStream,
        stamped: (GeoPhotoMeta) -> File?,
        original: (GeoPhotoMeta) -> File?,
        zone: ZoneId = ZoneId.systemDefault(),
        nowMs: Long = System.currentTimeMillis(),
        reduceForAi: ((GeoPhotoMeta, File, File) -> Boolean)? = null,
        tmpDir: File? = null,
        compresion: CompresionExport = CompresionExport.ORIGINAL,
        compress: ((GeoPhotoMeta, Boolean, File, File) -> FotoComprimida?)? = null,
        onProgress: ((Int, Int) -> Unit)? = null,
    ): List<IndexRow> = writeZip(
        db, AlcanceExport.Periodo(range), variant, out, stamped, original, zone, nowMs, reduceForAi, tmpDir, compresion, compress, onProgress,
    )

    /** Fotos del [alcance], en orden cronológico. */
    fun photosOf(db: ProyectoDb, alcance: AlcanceExport, zone: ZoneId = ZoneId.systemDefault()): List<GeoPhotoMeta> = when (alcance) {
        is AlcanceExport.Todo -> photosIn(db, ExportRange.ALL, zone)
        is AlcanceExport.Periodo -> photosIn(db, alcance.range, zone)
        is AlcanceExport.PorEtiquetas -> db.fotos.filter { f -> alcance.etiquetas.any { Etiquetas.tiene(f.etiquetas, it) } }.sortedWith(CRONOLOGICO)
        is AlcanceExport.Seleccion -> alcance.ids.toSet().let { ids -> db.fotos.filter { it.id in ids }.sortedWith(CRONOLOGICO) }
    }

    /**
     * Incidencias del [alcance]: con Todo/Periodo, las que se solapan con el rango (aunque no tengan fotos); con
     * Etiqueta/Selección, solo las que tienen ALGUNA foto entre [fotos].
     */
    fun incidentsOf(db: ProyectoDb, alcance: AlcanceExport, fotos: List<GeoPhotoMeta>, zone: ZoneId = ZoneId.systemDefault()): List<Incidencia> = when (alcance) {
        is AlcanceExport.Todo -> incidentsIn(db, ExportRange.ALL, zone)
        is AlcanceExport.Periodo -> incidentsIn(db, alcance.range, zone)
        else -> fotos.mapNotNull { it.incidenciaId }.toSet().let { ids -> db.incidencias.filter { it.id in ids }.sortedBy { it.numero } }
    }

    /** Nombre del ZIP por defecto: «Obra - Noviembre 2026» (periodo) o «Obra - Selección de 3 fotos - 2026-12-05». */
    fun nombreZipPorDefecto(p: Proyecto, alcance: AlcanceExport, hoy: LocalDate): String =
        safe(if (alcance is AlcanceExport.Periodo && alcance.range != ExportRange.ALL) "${p.nombre} - ${alcance.nombre}" else "${p.nombre} - ${alcance.nombre} - $hoy", 90)

    /** Nombre de archivo del ZIP a partir de lo que escribió el usuario (vacío = [porDefecto]; sin «.zip» repetido). */
    fun archivoZip(escrito: String, porDefecto: String): String =
        (safe(escrito.trim().removeSuffix(".zip").removeSuffix(".ZIP"), 90).ifBlank { porDefecto }) + ".zip"

    fun writeZip(
        db: ProyectoDb,
        alcance: AlcanceExport,
        variant: ExportVariant,
        out: OutputStream,
        stamped: (GeoPhotoMeta) -> File?,
        original: (GeoPhotoMeta) -> File?,
        zone: ZoneId = ZoneId.systemDefault(),
        nowMs: Long = System.currentTimeMillis(),
        /** Copia reducida para la IA (foto, archivo de la app → dst, conservando metadatos); null = sin carpeta para_ia/. */
        reduceForAi: ((GeoPhotoMeta, File, File) -> Boolean)? = null,
        tmpDir: File? = null,
        /** Compresión de las copias con/sin sello (solo se anota en el manifiesto; la hace [compress]). */
        compresion: CompresionExport = CompresionExport.ORIGINAL,
        /**
         * Prepara la copia para el panel (foto, ¿con sello?, archivo de la app → archivo temporal). null (o error) o
         * `procesada = false` = va el archivo de la app tal cual. Nunca escribe en el archivo de la app.
         */
        compress: ((GeoPhotoMeta, Boolean, File, File) -> FotoComprimida?)? = null,
        /** Progreso (fotos hechas, total). */
        onProgress: ((Int, Int) -> Unit)? = null,
    ): List<IndexRow> {
        val p = db.proyecto
        val photos = photosOf(db, alcance, zone)
        val incs = incidentsOf(db, alcance, photos, zone)
        val incById = db.incidencias.associateBy { it.id }
        val rootName = safe("${p.nombre} - ${alcance.nombre}", 90)
        val rows = ArrayList<IndexRow>()
        val used = HashSet<String>()
        ZipOutputStream(out.buffered(64 * 1024)).use { zip ->
            fun put(path: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(path)); zip.write(data); zip.closeEntry()
            }
            fun putFile(path: String, f: File) {
                val e = ZipEntry(path).apply { time = f.lastModified() }
                // JPEG ya comprimido: STORED (sin recomprimir; DEFLATE gasta CPU para ganar ~1 %). Exige tamaño y CRC
                // antes de escribir: una pasada de lectura extra (rápida, solo CRC32).
                if (esJpeg(path)) {
                    e.method = ZipEntry.STORED
                    e.size = f.length(); e.compressedSize = e.size
                    e.crc = crc32(f)
                }
                zip.putNextEntry(e); f.inputStream().use { it.copyTo(zip, 64 * 1024) }; zip.closeEntry()
            }
            val variants = when (variant) {
                ExportVariant.STAMPED -> listOf("" to true)
                ExportVariant.ORIGINAL -> listOf("" to false)
                ExportVariant.BOTH -> listOf("${ExportVariant.STAMPED.carpeta}/" to true, "${ExportVariant.ORIGINAL.carpeta}/" to false)
            }
            for ((idx, m) in photos.withIndex()) {
                onProgress?.invoke(idx, photos.size)
                val inc = m.incidenciaId?.let { incById[it] }
                var first: String? = null
                var stampedPath: String? = null
                var originalPath: String? = null
                var stampedComp: FotoComprimida? = null
                var originalComp: FotoComprimida? = null
                for ((prefix, isStamped) in variants) {
                    val f = (if (isStamped) stamped(m) else original(m))?.takeIf { it.isFile } ?: continue
                    var path = "$rootName/$prefix${folderOf(m, p, inc, zone)}/${fileName(m, inc)}"
                    var k = 2
                    while (!used.add(path)) path = "$rootName/$prefix${folderOf(m, p, inc, zone)}/${fileName(m, inc, "_$k")}".also { k++ }
                    // copia comprimida en un temporal (de una en una: nunca varias fotos en memoria); el archivo de la app no se toca
                    var comp = FotoComprimida.copia(f)
                    if (compress != null && tmpDir != null) {
                        val t = File(tmpDir, "zip_${m.id}_${if (isStamped) "s" else "o"}.jpg")
                        try {
                            val r = runCatching { compress(m, isStamped, f, t) }.getOrNull()
                            if (r != null && r.procesada && t.isFile && t.length() > 0) {
                                putFile(path, t)
                                comp = r.copy(bytesExportado = t.length())
                            } else putFile(path, f)
                        } finally { t.delete() }
                    } else putFile(path, f)
                    val rel = path.removePrefix("$rootName/")
                    if (first == null) first = rel
                    if (isStamped) { stampedPath = rel; stampedComp = comp } else { originalPath = rel; originalComp = comp }
                }
                // copia reducida para la IA: de la foto final sin sello (el original recortado) o, si no hay, de la que lleva sello
                var aiPath: String? = null
                if (first != null && reduceForAi != null && tmpDir != null) {
                    val src = original(m)?.takeIf { it.isFile } ?: stamped(m)?.takeIf { it.isFile }
                    if (src != null) {
                        val t = File(tmpDir, "ia_${m.id}.jpg")
                        if (runCatching { reduceForAi(m, src, t) }.getOrDefault(false) && t.isFile) {
                            val rel = "para_ia/${m.codigo}.jpg"
                            putFile("$rootName/$rel", t)
                            aiPath = rel
                        }
                        t.delete()
                    }
                }
                if (first != null) rows += IndexRow(m, first, inc, stampedPath, originalPath, aiPath, stampedComp, originalComp)
            }
            onProgress?.invoke(photos.size, photos.size)
            val fotosSheet = indexTable(rows, p)
            val incSheet = incidentTable(incs, db.fotos, nowMs, zone)
            put("$rootName/indice_fotos.csv", csv(fotosSheet))
            put("$rootName/incidencias.csv", csv(incSheet))
            put("$rootName/indice.xlsx", Xlsx.build(listOf("Fotos" to fotosSheet, "Incidencias" to incSheet)))
            put("$rootName/puntos.kmz", kmz(kml(p, rows)))
            put("$rootName/manifiesto.json", GeoManifest.build(db, alcance, variant, rows, incs, nowMs, zone, compresion).toByteArray(Charsets.UTF_8))
            put("$rootName/LEEME_PARA_IA.md", GeoManifest.readmeForAi(p, alcance.rango(photos, zone) ?: ExportRange(alcance.nombre, 0, 0), variant, rows.size, incs.size, reduceForAi != null, nowMs, compresion, ResumenCompresion.of(rows), rows.map { it.meta }.filter { it.fechaEditada }, alcance).toByteArray(Charsets.UTF_8))
        }
        return rows
    }

    internal fun fmtTime(m: GeoPhotoMeta): String {
        val tz = TimeZone.getTimeZone(m.timeZoneId)
        return SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).apply { timeZone = tz }.format(Date(m.captureTimeMs)) +
            " UTC" + GeoMetadata.offsetString(tz.getOffset(m.captureTimeMs) / 60_000)
    }

    val INDEX_HEADER = listOf(
        "N°", "Archivo", "Fecha y hora", "Zona UTM", "Este (m)", "Norte (m)", "Latitud", "Longitud", "Altitud (m)",
        "Precisión (m)", "Partida", "Descripción partida", "Referencia", "Progresiva", "Descripción detallada",
        "Incidencia", "Fase", "Etiquetas", "Fecha de captura real (si se editó)",
    )

    /** «dd/MM/yyyy HH:mm:ss UTC−05:00» de la captura REAL si la fecha de la foto se editó; null si no. */
    internal fun fmtRealTime(m: GeoPhotoMeta): String? {
        if (!m.fechaEditada) return null
        val tz = TimeZone.getTimeZone(m.capturaRealZona)
        return SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).apply { timeZone = tz }.format(Date(m.capturaRealMs)) +
            " UTC" + GeoMetadata.offsetString(tz.getOffset(m.capturaRealMs) / 60_000)
    }

    fun indexTable(rows: List<IndexRow>, p: Proyecto): List<List<Any?>> = listOf(INDEX_HEADER) + rows.map { r ->
        val m = r.meta
        val u = m.fix?.utm
        listOf(
            m.numero, r.path, fmtTime(m), u?.let { "${it.zoneLabel} (${it.zoneHemisphere})" },
            u?.easting?.let { Math.round(it * 100) / 100.0 }, u?.northing?.let { Math.round(it * 100) / 100.0 },
            m.fix?.lat, m.fix?.lon, m.fix?.altitude?.let { Math.round(it * 10) / 10.0 }, m.fix?.accuracyM?.let { Math.round(it * 10) / 10.0 },
            m.partida, p.partida(m.partida)?.nombre, m.ref, m.progresiva, m.descripcion,
            r.inc?.let { "${it.codigo} ${it.tipo.label}" }, m.fase?.label, m.etiquetas.joinToString(", "), fmtRealTime(m),
        )
    }

    val INCIDENT_HEADER = listOf("ID", "Tipo", "Inicio", "Fin", "Días", "Estado", "Partidas afectadas", "Descripción", "Fotos")

    fun incidentTable(incs: List<Incidencia>, fotos: List<GeoPhotoMeta>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): List<List<Any?>> =
        listOf(INCIDENT_HEADER) + incs.map { i ->
            val ph = fotos.filter { it.incidenciaId == i.id }.sortedWith(CRONOLOGICO)
            listOf(
                i.codigo, i.tipo.label, isoDay(i.inicioMs, zone), i.finMs?.let { isoDay(it, zone) }, i.dias(nowMs, zone),
                if (i.abierta) "En curso" else "Cerrada", i.partidas.joinToString(", "), i.descripcion,
                ph.joinToString(", ") { f -> f.codigo + (f.fase?.let { " (${it.label})" } ?: "") },
            )
        }

    /** CSV UTF-8 con BOM y «;» (Excel en español lo abre bien), números con punto decimal. */
    fun csv(rows: List<List<Any?>>): ByteArray {
        val sb = StringBuilder("﻿")
        for (r in rows) {
            sb.append(r.joinToString(";") { v ->
                val s = when (v) { null -> ""; is Double -> v.toBigDecimal().stripTrailingZeros().toPlainString(); else -> v.toString() }
                if (s.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
            }).append("\r\n")
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    private fun x(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun kml(p: Proyecto, rows: List<IndexRow>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n<Document>\n")
        append("<name>").append(x(p.nombre)).append("</name>\n")
        for ((folder, list) in rows.filter { it.meta.fix != null }.groupBy { r -> r.inc?.let { "${it.codigo} ${it.tipo.label}" } ?: (r.meta.partida ?: "Sin partida") }) {
            append("<Folder><name>").append(x(folder)).append("</name>\n")
            for (r in list) {
                val m = r.meta; val f = m.fix!!
                val u = f.utm
                append("<Placemark><name>").append(x(m.codigo)).append("</name>")
                append("<TimeStamp><when>").append(GeoMetadata.isoTime(m.captureTimeMs, TimeZone.getTimeZone(m.timeZoneId))).append("</when></TimeStamp>")
                append("<description>").append(x(listOfNotNull(
                    r.path, fmtTime(m), "UTM ${u.zoneLabel} E ${"%.2f".format(Locale.US, u.easting)} N ${"%.2f".format(Locale.US, u.northing)} (WGS84)",
                    m.partida?.let { "Partida $it" }, m.ref.takeIf { it.isNotBlank() }, m.descripcion.takeIf { it.isNotBlank() },
                ).joinToString("\n"))).append("</description>")
                append("<Point><coordinates>").append("%.7f,%.7f,%.1f".format(Locale.US, f.lon, f.lat, f.altitude ?: 0.0)).append("</coordinates></Point></Placemark>\n")
            }
            append("</Folder>\n")
        }
        append("</Document>\n</kml>\n")
    }

    /** KMZ = ZIP con doc.kml. */
    fun kmz(kml: String): ByteArray {
        val bos = java.io.ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> z.putNextEntry(ZipEntry("doc.kml")); z.write(kml.toByteArray(Charsets.UTF_8)); z.closeEntry() }
        return bos.toByteArray()
    }
}

/**
 * Archivo de la app del que sale una copia del ZIP (para estimar su tamaño sin comprimir nada): [bytes] y dimensiones
 * de la imagen que se exportará (ya recortada; 0 = desconocidas).
 */
data class FuenteCopia(val bytes: Long, val ancho: Int = 0, val alto: Int = 0)

/**
 * Estimación RÁPIDA del tamaño del ZIP («~48 MB → ~9 MB») sin comprimir nada: por copia, píxeles de salida (lado largo
 * ≤ el de [CompresionExport]) × bytes por píxel típicos del JPEG de esa calidad en fotos de obra (HD/JPEG 99 ≈ 0,45 B/px;
 * Estándar/JPEG 80 ≈ 0,13 B/px), nunca más que el archivo de la app reducido en proporción (y nunca más que el archivo:
 * al exportar se usa el de la app si la copia no sale más pequeña). «Original» = el archivo tal cual. para_ia/ suma
 * ≈ 0,2 B/px a 1600 px. Es orientativa (±30 %): el tamaño real se muestra al terminar.
 */
object EstimacionTamano {
    const val BPP_HD = 0.45
    const val BPP_ESTANDAR = 0.13
    const val BPP_IA = 0.2
    const val LADO_IA = 1600

    private fun escala(ancho: Int, alto: Int, lado: Int): Double {
        val l = maxOf(ancho, alto)
        return if (lado <= 0 || l <= lado) 1.0 else lado.toDouble() / l
    }

    /** Bytes estimados de una copia exportada con [modo]. */
    fun copia(f: FuenteCopia, modo: CompresionExport): Long {
        if (!modo.comprime || f.bytes <= 0) return f.bytes
        val bpp = if (modo == CompresionExport.HD) BPP_HD else BPP_ESTANDAR
        if (f.ancho <= 0 || f.alto <= 0) return Math.round(f.bytes * (if (modo == CompresionExport.HD) 0.4 else 0.08))
        val e = escala(f.ancho, f.alto, modo.ladoLargo)
        val px = f.ancho * e * f.alto * e
        val porPixeles = px * bpp
        val proporcional = f.bytes * e * e
        return Math.round(minOf(porPixeles, proporcional, f.bytes.toDouble()))
    }

    /** Copia para la IA (1600 px, JPEG 85). */
    fun copiaIa(f: FuenteCopia): Long {
        if (f.ancho <= 0 || f.alto <= 0) return Math.round(f.bytes * 0.1)
        val e = escala(f.ancho, f.alto, LADO_IA)
        return Math.round(minOf(f.ancho * e * f.alto * e * BPP_IA, f.bytes.toDouble()))
    }

    /**
     * (antes, después): suma de los archivos de la app de las copias que irían al ZIP y su tamaño estimado tras la
     * compresión (+ para_ia/ si [paraIa], que no existe «antes»). [copias] = (con sello, sin sello) por foto; null =
     * esa copia no existe.
     */
    fun total(copias: List<Pair<FuenteCopia?, FuenteCopia?>>, variant: ExportVariant, modo: CompresionExport, paraIa: Boolean): Pair<Long, Long> {
        var antes = 0L
        var despues = 0L
        for ((st, orig) in copias) {
            val usadas = when (variant) {
                ExportVariant.STAMPED -> listOfNotNull(st)
                ExportVariant.ORIGINAL -> listOfNotNull(orig)
                ExportVariant.BOTH -> listOfNotNull(st, orig)
            }
            if (usadas.isEmpty()) continue
            usadas.forEach { antes += it.bytes; despues += copia(it, modo) }
            if (paraIa) (orig ?: st)?.let { despues += copiaIa(it) }
        }
        return antes to despues
    }

    /**
     * Tamaño estimado del ZIP: «~9 MB · ahorra ~39 MB (−81 %)» si se comprime, o solo «~48 MB» si queda igual o
     * mayor (Original, copias para IA): antes «~4,0 MB → ~4,8 MB» confundía porque parecía que el tamaño subía.
     */
    fun texto(antesDespues: Pair<Long, Long>): String {
        val (a, d) = antesDespues
        val md = ResumenCompresion.mb(d)
        if (d >= a || ResumenCompresion.mb(a) == md) return "~$md"
        val pct = Math.round(100.0 * (a - d) / a).toInt()
        return "~$md · ahorra ~${ResumenCompresion.mb(a - d)}" + if (pct > 0) " (−$pct %)" else ""
    }
}

/** Escritor mínimo de .xlsx (Office Open XML): hojas con cadenas en línea y números; cabecera en negrita. */
object Xlsx {
    private fun col(i: Int): String {
        var n = i + 1
        val sb = StringBuilder()
        while (n > 0) { val r = (n - 1) % 26; sb.insert(0, 'A' + r); n = (n - 1) / 26 }
        return sb.toString()
    }

    private fun x(s: String) = buildString(s.length) {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
            c < ' ' && c != '\n' && c != '\t' -> Unit
            else -> append(c)
        }
    }

    private fun sheetXml(rows: List<List<Any?>>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>")
        append("<sheetData>")
        rows.forEachIndexed { ri, r ->
            append("<row r=\"").append(ri + 1).append("\">")
            r.forEachIndexed { ci, v ->
                if (v == null) return@forEachIndexed
                val ref = col(ci) + (ri + 1)
                val style = if (ri == 0) " s=\"1\"" else ""
                when (v) {
                    is Number -> append("<c r=\"$ref\"$style><v>").append(v.toString()).append("</v></c>")
                    else -> append("<c r=\"$ref\" t=\"inlineStr\"$style><is><t xml:space=\"preserve\">").append(x(v.toString())).append("</t></is></c>")
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    fun build(sheets: List<Pair<String, List<List<Any?>>>>): ByteArray {
        val bos = java.io.ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            fun put(name: String, s: String) { z.putNextEntry(ZipEntry(name)); z.write(s.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            put("[Content_Types].xml", buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
                append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
                sheets.indices.forEach { append("<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>") }
                append("</Types>")
            })
            put("_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
            put("xl/workbook.xml", buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>")
                sheets.forEachIndexed { i, (n, _) -> append("<sheet name=\"").append(x(n.take(31))).append("\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>") }
                append("</sheets></workbook>")
            })
            put("xl/_rels/workbook.xml.rels", buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
                sheets.indices.forEach { append("<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>") }
                append("<Relationship Id=\"rId${sheets.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
                append("</Relationships>")
            })
            put("xl/styles.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
                "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
                "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>" +
                "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
                "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
                "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/></cellXfs>" +
                "</styleSheet>")
            sheets.forEachIndexed { i, (_, rows) -> put("xl/worksheets/sheet${i + 1}.xml", sheetXml(rows)) }
        }
        return bos.toByteArray()
    }
}
