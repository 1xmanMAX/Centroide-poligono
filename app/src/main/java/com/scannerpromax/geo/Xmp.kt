package com.scannerpromax.geo

import java.io.ByteArrayOutputStream

/** Campos que la app escribe en el XMP de una foto georreferenciada. */
data class GeoXmp(
    val title: String = "",
    /** dc:description (descripción detallada oculta: nunca va en el sello). */
    val description: String = "",
    val credit: String = "",
    val creator: String = "",
    val rights: String = "",
    val utmZone: String = "",
    val utmEasting: Double? = null,
    val utmNorthing: Double? = null,
    val accuracyM: Float? = null,
    val project: String = "",
    val ref: String = "",
    val partida: String = "",
    val photoNumber: String = "",
    val incident: String = "",
    val phase: String = "",
    val progresiva: String = "",
    val tags: String = "",
    val detailedDescription: String = "",
    val datum: String = "WGS84",
    val captureTime: String = "",
    val gnssTime: String = "",
    val address: String = "",
    val mapState: String = "",
    /** Más campos `geofoto:<Clave>` (Sequence, PartidaName, IncidentStart…), en orden. */
    val extra: Map<String, String> = emptyMap(),
)

/**
 * XMP mínimo (UTF-8, sin dependencias) con dc:title/description/creator/rights, photoshop:Credit y el espacio propio
 * `geofoto:` (https://scannerpromax.app/ns/geofoto/1.0/) con la zona UTM, E/N, precisión, proyecto y descripciones.
 * Lo leen QGIS, Lightroom, digiKam, Windows y exiftool (los acentos se conservan, a diferencia del EXIF ASCII).
 */
object Xmp {
    const val NS_GEOFOTO = "https://scannerpromax.app/ns/geofoto/1.0/"
    private val KNOWN = setOf(
        "UtmZone", "UtmEasting", "UtmNorthing", "Datum", "HorizontalAccuracy", "Project", "PhotoNumber", "Partida", "Ref",
        "Progresiva", "Incident", "IncidentPhase", "Tags", "DetailedDescription", "CaptureTime", "GnssTime", "Address", "MapState",
    )

    private fun esc(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;")
            '\n' -> append("&#xA;"); '\r' -> Unit; '\t' -> append("&#x9;")
            else -> if (c < ' ') Unit else append(c)
        }
    }

    private fun unesc(s: String): String = s.replace("&#xA;", "\n").replace("&#x9;", "\t").replace("&#10;", "\n")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private fun num(v: Double?) = v?.let { String.format(java.util.Locale.US, "%.4f", it) }

    fun build(x: GeoXmp): String {
        fun alt(tag: String, v: String) = if (v.isEmpty()) "" else
            "   <$tag><rdf:Alt><rdf:li xml:lang=\"x-default\">${esc(v)}</rdf:li></rdf:Alt></$tag>\n"
        fun seq(tag: String, v: String) = if (v.isEmpty()) "" else
            "   <$tag><rdf:Seq><rdf:li>${esc(v)}</rdf:li></rdf:Seq></$tag>\n"
        fun el(tag: String, v: String?) = if (v.isNullOrEmpty()) "" else "   <$tag>${esc(v)}</$tag>\n"
        return buildString {
            append("<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
            append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"ESCANER PRO MAX\">\n")
            append(" <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
            append("  <rdf:Description rdf:about=\"\"\n")
            append("    xmlns:dc=\"http://purl.org/dc/elements/1.1/\"\n")
            append("    xmlns:photoshop=\"http://ns.adobe.com/photoshop/1.0/\"\n")
            append("    xmlns:geofoto=\"$NS_GEOFOTO\">\n")
            append(alt("dc:title", x.title))
            append(alt("dc:description", x.description))
            append(seq("dc:creator", x.creator))
            append(alt("dc:rights", x.rights))
            append(el("photoshop:Credit", x.credit))
            append(el("geofoto:UtmZone", x.utmZone))
            append(el("geofoto:UtmEasting", num(x.utmEasting)))
            append(el("geofoto:UtmNorthing", num(x.utmNorthing)))
            append(el("geofoto:Datum", x.datum))
            append(el("geofoto:HorizontalAccuracy", x.accuracyM?.let { String.format(java.util.Locale.US, "%.1f", it) }))
            append(el("geofoto:Project", x.project))
            append(el("geofoto:PhotoNumber", x.photoNumber))
            append(el("geofoto:Partida", x.partida))
            append(el("geofoto:Ref", x.ref))
            append(el("geofoto:Progresiva", x.progresiva))
            append(el("geofoto:Incident", x.incident))
            append(el("geofoto:IncidentPhase", x.phase))
            append(el("geofoto:Tags", x.tags))
            append(el("geofoto:DetailedDescription", x.detailedDescription))
            append(el("geofoto:CaptureTime", x.captureTime))
            append(el("geofoto:GnssTime", x.gnssTime))
            append(el("geofoto:Address", x.address))
            append(el("geofoto:MapState", x.mapState))
            for ((k, v) in x.extra) if (k.matches(Regex("[A-Za-z][A-Za-z0-9_]*")) && k !in KNOWN) append(el("geofoto:$k", v))
            append("  </rdf:Description>\n")
            append(" </rdf:RDF>\n")
            append("</x:xmpmeta>\n")
            // relleno: permite que otros editores amplíen el XMP sin reescribir todo el archivo
            repeat(8) { append(" ".repeat(99)).append('\n') }
            append("<?xpacket end=\"w\"?>")
        }
    }

    /** Lee de vuelta lo que escribe [build] (y XMP de otros programas con la misma forma). */
    fun parse(xml: String): GeoXmp {
        fun alt(tag: String) = Regex("<$tag>\\s*<rdf:Alt>\\s*<rdf:li[^>]*>(.*?)</rdf:li>", RegexOption.DOT_MATCHES_ALL)
            .find(xml)?.groupValues?.get(1)?.let(::unesc).orEmpty()
        fun seq(tag: String) = Regex("<$tag>\\s*<rdf:(?:Seq|Bag)>\\s*<rdf:li[^>]*>(.*?)</rdf:li>", RegexOption.DOT_MATCHES_ALL)
            .find(xml)?.groupValues?.get(1)?.let(::unesc).orEmpty()
        fun el(tag: String): String {
            Regex("<$tag>(.*?)</$tag>", RegexOption.DOT_MATCHES_ALL).find(xml)?.let { return unesc(it.groupValues[1]) }
            // forma de atributo: geofoto:UtmZone="18L"
            return Regex("\\s$tag=\"([^\"]*)\"").find(xml)?.groupValues?.get(1)?.let(::unesc).orEmpty()
        }
        return GeoXmp(
            title = alt("dc:title"),
            description = alt("dc:description"),
            credit = el("photoshop:Credit"),
            creator = seq("dc:creator"),
            rights = alt("dc:rights"),
            utmZone = el("geofoto:UtmZone"),
            utmEasting = el("geofoto:UtmEasting").toDoubleOrNull(),
            utmNorthing = el("geofoto:UtmNorthing").toDoubleOrNull(),
            accuracyM = el("geofoto:HorizontalAccuracy").toFloatOrNull(),
            project = el("geofoto:Project"),
            ref = el("geofoto:Ref"),
            partida = el("geofoto:Partida"),
            photoNumber = el("geofoto:PhotoNumber"),
            incident = el("geofoto:Incident"),
            phase = el("geofoto:IncidentPhase"),
            progresiva = el("geofoto:Progresiva"),
            tags = el("geofoto:Tags"),
            detailedDescription = el("geofoto:DetailedDescription"),
            datum = el("geofoto:Datum"),
            captureTime = el("geofoto:CaptureTime"),
            gnssTime = el("geofoto:GnssTime"),
            address = el("geofoto:Address"),
            mapState = el("geofoto:MapState"),
            extra = Regex("<geofoto:([A-Za-z0-9_]+)>(.*?)</geofoto:\\1>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
                .filter { it.groupValues[1] !in KNOWN }.associate { it.groupValues[1] to unesc(it.groupValues[2]) },
        )
    }
}

/**
 * Segmentos JPEG: inserta / sustituye / lee el XMP (APP1 «http://ns.adobe.com/xap/1.0/\0») SIN recodificar la imagen.
 * El XMP va justo después de APP0 (JFIF) y del APP1 EXIF, como recomienda la especificación.
 */
object JpegXmp {
    private val XMP_ID = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.ISO_8859_1)
    private val EXIF_ID = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
    /** Carga útil máxima de un segmento (65535 − 2 bytes de longitud). */
    const val MAX_PAYLOAD = 65533

    private data class Seg(val marker: Int, val start: Int, val end: Int, val payloadStart: Int)

    private fun startsWith(b: ByteArray, off: Int, end: Int, id: ByteArray): Boolean {
        if (end - off < id.size) return false
        for (i in id.indices) if (b[off + i] != id[i]) return false
        return true
    }

    /** Segmentos de cabecera hasta SOS (excluido). */
    private fun headerSegments(jpeg: ByteArray): Pair<List<Seg>, Int> {
        require(jpeg.size > 4 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte()) { "No es un JPEG" }
        val out = ArrayList<Seg>()
        var p = 2
        while (p + 4 <= jpeg.size) {
            if (jpeg[p] != 0xFF.toByte()) throw IllegalArgumentException("JPEG corrupto en $p")
            var mp = p + 1
            while (mp < jpeg.size && jpeg[mp] == 0xFF.toByte()) mp++ // relleno
            val marker = jpeg[mp].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) return out to p // SOS / EOI: empieza la imagen
            val len = ((jpeg[mp + 1].toInt() and 0xFF) shl 8) or (jpeg[mp + 2].toInt() and 0xFF)
            val end = mp + 1 + len
            if (len < 2 || end > jpeg.size) throw IllegalArgumentException("Segmento truncado")
            out += Seg(marker, p, end, mp + 3)
            p = end
        }
        throw IllegalArgumentException("JPEG sin SOS")
    }

    private fun isXmp(jpeg: ByteArray, s: Seg) = s.marker == 0xE1 && startsWith(jpeg, s.payloadStart, s.end, XMP_ID)
    private fun isExif(jpeg: ByteArray, s: Seg) = s.marker == 0xE1 && startsWith(jpeg, s.payloadStart, s.end, EXIF_ID)

    fun read(jpeg: ByteArray): String? {
        val (segs, _) = headerSegments(jpeg)
        val s = segs.firstOrNull { isXmp(jpeg, it) } ?: return null
        return String(jpeg, s.payloadStart + XMP_ID.size, s.end - s.payloadStart - XMP_ID.size, Charsets.UTF_8)
    }

    /** Devuelve el JPEG con [xmp] como único XMP (los anteriores se quitan). El resto de bytes queda intacto. */
    fun write(jpeg: ByteArray, xmp: String): ByteArray {
        val data = xmp.toByteArray(Charsets.UTF_8)
        require(data.size + XMP_ID.size <= MAX_PAYLOAD) { "XMP demasiado grande (${data.size} bytes)" }
        val (segs, _) = headerSegments(jpeg)
        // punto de inserción: tras el último APP0/APP1-EXIF iniciales
        var insertAt = 2
        for (s in segs) {
            if (s.marker == 0xE0 || isExif(jpeg, s)) insertAt = s.end else break
        }
        val drop = segs.filter { isXmp(jpeg, it) }
        val out = ByteArrayOutputStream(jpeg.size + data.size + 64)
        var p = 0
        fun copyTo(limit: Int) {
            // copia [p, limit) saltando los XMP viejos
            var q = p
            for (d in drop) {
                if (d.end <= q || d.start >= limit) continue
                out.write(jpeg, q, d.start - q)
                q = d.end
            }
            if (limit > q) out.write(jpeg, q, limit - q)
            p = maxOf(limit, q)
        }
        copyTo(insertAt)
        val len = 2 + XMP_ID.size + data.size
        out.write(0xFF); out.write(0xE1); out.write(len shr 8); out.write(len and 0xFF)
        out.write(XMP_ID); out.write(data)
        copyTo(jpeg.size)
        return out.toByteArray()
    }
}
