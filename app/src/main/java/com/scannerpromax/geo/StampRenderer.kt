package com.scannerpromax.geo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Una línea del sello: texto, tamaño relativo (× unidad) y estilo. */
data class StampLine(val text: String, val size: Float, val bold: Boolean = false, val accent: Boolean = false, val italic: Boolean = false, val maxLines: Int = 1)

/** Rectángulos del sello en la imagen de salida (px). [textSizeUnit] = px por unidad de tamaño de letra. */
data class StampLayout(
    val outW: Int,
    val outH: Int,
    val band: Rect,
    val map: Rect?,
    val logo: Rect?,
    val text: Rect,
    val unit: Float,
)

/**
 * Sello de la foto georreferenciada: franja inferior con mapa, datos (fecha y hora, UTM, lat/lon, altitud, precisión,
 * rumbo, dirección, descripción) y logo. Todo se mide en «unidades» = 1 % del lado corto de la foto × tamaño elegido,
 * así se lee igual en 640×480 que en 50 MP.
 */
object StampRenderer {
    const val BAND_UNITS = 27f
    const val PAD_UNITS = 1.6f

    fun dateTimeText(ms: Long, tzId: String): String {
        val tz = TimeZone.getTimeZone(tzId)
        val d = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).apply { timeZone = tz }.format(Date(ms))
        val off = tz.getOffset(ms) / 60_000
        return "$d (UTC${GeoMetadata.offsetString(off).replace("-", "−")})"
    }

    fun cardinal(deg: Float): String {
        val names = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
        val i = (((deg % 360 + 360) % 360 + 22.5f) / 45f).toInt() % 8
        return names[i]
    }

    /**
     * Líneas de texto según los campos activados (sin Android: probado en la JVM). Solo REFERENCIAS: la descripción
     * detallada de la foto ([GeoPhotoMeta.descripcion]) jamás se imprime.
     */
    fun lines(meta: GeoPhotoMeta, p: Proyecto?, inc: Incidencia?, cfg: StampConfig = p?.stamp ?: StampConfig()): List<StampLine> {
        val f = cfg.fields
        val out = ArrayList<StampLine>()
        val head = listOfNotNull(
            p?.nombre?.takeIf { f.project && it.isNotBlank() },
            p?.entidad?.takeIf { f.entidad && it.isNotBlank() },
        ).joinToString(" · ")
        if (head.isNotEmpty()) out += StampLine(head, 3.0f, bold = true, accent = true)
        val refs = listOfNotNull(
            meta.codigo.takeIf { f.photoNumber && meta.numero > 0 }?.let { "Foto $it" },
            meta.partida?.takeIf { f.partida && it.isNotBlank() }?.let { "Partida $it" },
            meta.ref.takeIf { f.ref && it.isNotBlank() },
            meta.progresiva.takeIf { f.progresiva && it.isNotBlank() }?.let { "Prog. $it" },
        ).joinToString(" · ")
        if (refs.isNotEmpty()) out += StampLine(refs, 2.9f, bold = true)
        if (inc != null && f.incident) {
            out += StampLine(listOfNotNull(inc.codigo, inc.tipo.label, meta.fase?.label).joinToString(" · "), 2.9f, bold = true, accent = true)
        }
        if (f.dateTime) out += StampLine(dateTimeText(meta.captureTimeMs, meta.timeZoneId), 2.9f, bold = true)
        val fix = meta.fix
        if (fix == null) {
            out += StampLine("Sin ubicación GPS", 3.2f, bold = true)
        } else {
            if (f.utm) out += StampLine(fix.utm.stampLine() + "  WGS84", 3.3f, bold = true)
            if (f.latLon) out += StampLine(
                "Lat ${LatLonFormat.decimal(fix.lat)}  Lon ${LatLonFormat.decimal(fix.lon)}  " +
                    "(${LatLonFormat.dms(fix.lat, true)} ${LatLonFormat.dms(fix.lon, false)})",
                2.4f,
            )
            val extra = listOfNotNull(
                fix.altitude?.takeIf { f.altitude }?.let { "Alt. ${it.roundToInt()} m" },
                fix.accuracyM?.takeIf { f.accuracy }?.let { "Precisión ±${max(1, it.roundToInt())} m" },
                meta.headingDeg?.takeIf { f.heading }?.let { "Rumbo ${((it % 360 + 360) % 360).roundToInt()}° ${cardinal(it)}" },
                "Última ubicación conocida".takeIf { fix.lastKnown },
            ).joinToString(" · ")
            if (extra.isNotEmpty()) out += StampLine(extra, 2.4f)
        }
        return out
    }

    /** Disposición del sello para una foto de [w]×[h]. */
    fun layout(w: Int, h: Int, s: StampConfig, hasMap: Boolean, logoAspect: Float?): StampLayout {
        val unit = min(w, h) / 100f * s.size.scale
        val bandH = (BAND_UNITS * unit).roundToInt().coerceAtMost(if (s.placement == StampPlacement.OVERLAY) h / 2 else Int.MAX_VALUE)
        val outH = if (s.placement == StampPlacement.BELOW) h + bandH else h
        val band = Rect(0, outH - bandH, w, outH)
        val pad = (PAD_UNITS * unit).roundToInt()
        val innerH = bandH - 2 * pad
        var left = pad
        var right = w - pad
        var map: Rect? = null
        if (hasMap) {
            val mw = min((innerH * 1.3f).roundToInt(), (w * 0.34f).roundToInt())
            map = Rect(left, band.top + pad, left + mw, band.bottom - pad)
            left = map.right + pad
        }
        var logo: Rect? = null
        if (logoAspect != null && logoAspect > 0f) {
            val lh = innerH
            val lw = min((lh * logoAspect).roundToInt(), (w * 0.26f).roundToInt())
            val lhFit = min(lh, (lw / logoAspect).roundToInt())
            val top = band.top + pad + (innerH - lhFit) / 2
            logo = if (s.logoPosition == LogoPosition.RIGHT) {
                Rect(right - lw, top, right, top + lhFit).also { right = it.left - pad }
            } else {
                Rect(left, top, left + lw, top + lhFit).also { left = it.right + pad }
            }
        }
        return StampLayout(w, outH, band, map, logo, Rect(left, band.top + pad, max(left + 1, right), band.bottom - pad), unit)
    }

    /** Gap entre logos, relativo a la altura. */
    private const val LOGO_GAP = 0.15f

    /**
     * Dibuja el sello sobre (o bajo) [photo] y devuelve la nueva imagen (no recicla [photo]). [mapSource] null = sin
     * red ni caché; si no hay teselas se dibuja el panel sin conexión y el estado es [MapState.OFFLINE].
     */
    fun render(
        photo: Bitmap,
        meta: GeoPhotoMeta,
        p: Proyecto?,
        inc: Incidencia?,
        logos: List<Bitmap>,
        mapSource: TileSource?,
    ): Pair<Bitmap, MapState> {
        val cfg = p?.stamp ?: StampConfig()
        val w = photo.width; val h = photo.height
        val wantMap = cfg.fields.map && meta.fix != null
        val useLogos = if (cfg.fields.logos) logos.filter { it.width > 0 && it.height > 0 } else emptyList()
        val aspect = if (useLogos.isEmpty()) null
        else useLogos.sumOf { it.width.toDouble() / it.height }.toFloat() + LOGO_GAP * (useLogos.size - 1)
        val lay = layout(w, h, cfg, wantMap, aspect)
        val out = Bitmap.createBitmap(w, lay.outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(photo, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        val theme = cfg.theme
        c.drawRect(lay.band, Paint().apply { color = if (cfg.placement == StampPlacement.BELOW) (theme.background or 0xFF000000.toInt()) else theme.background })
        var mapState = MapState.OFF
        lay.map?.let { r ->
            val res = MapRenderer.render(meta.fix!!, meta.headingDeg, r.width(), r.height(), cfg.mapZoom, mapSource)
            c.drawBitmap(res.bitmap, null, r, Paint(Paint.FILTER_BITMAP_FLAG))
            c.drawRect(RectF(r), Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(1f, lay.unit * 0.25f); color = 0x88FFFFFF.toInt() })
            res.bitmap.recycle()
            mapState = res.state
        }
        lay.logo?.let { r ->
            // logos uno al lado del otro, a la misma altura
            val total = useLogos.sumOf { it.width.toDouble() / it.height }.toFloat() + LOGO_GAP * (useLogos.size - 1)
            val hh = r.width() / total
            var x = r.left.toFloat()
            val top = r.top + (r.height() - hh) / 2f
            for (b in useLogos) {
                val lw = hh * b.width / b.height
                c.drawBitmap(b, null, RectF(x, top, x + lw, top + hh), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                x += lw + LOGO_GAP * hh
            }
        }
        drawText(c, lines(meta, p, inc, cfg), lay, theme)
        return out to mapState
    }

    private fun drawText(c: Canvas, lines: List<StampLine>, lay: StampLayout, theme: StampTheme) {
        if (lines.isEmpty()) return
        val box = lay.text
        val gap = 0.55f
        // altura total en unidades (líneas múltiples cuentan una vez por línea)
        val totalUnits = lines.sumOf { ((it.size * (1 + gap * 0.5f)) * it.maxLines).toDouble() }.toFloat()
        val fit = min(1f, box.height() / (totalUnits * lay.unit))
        var y = box.top.toFloat()
        val tp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
        for (line in lines) {
            var size = line.size * lay.unit * fit
            tp.textSize = size
            tp.typeface = Typeface.create(Typeface.SANS_SERIF, when {
                line.bold && line.italic -> Typeface.BOLD_ITALIC
                line.bold -> Typeface.BOLD
                line.italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            })
            tp.color = if (line.accent) theme.accent else theme.text
            // una línea que no cabe se encoge hasta el 75 % y, si aun así no cabe, se corta con «…»
            val width = tp.measureText(line.text)
            if (line.maxLines == 1 && width > box.width()) {
                size = max(size * 0.75f, size * box.width() / width)
                tp.textSize = size
            }
            val parts = if (line.maxLines <= 1) listOf(TextUtils.ellipsize(line.text, tp, box.width().toFloat(), TextUtils.TruncateAt.END).toString())
            else wrap(line.text, tp, box.width().toFloat(), line.maxLines)
            for (p in parts) {
                val fm = tp.fontMetrics
                val baseline = y - fm.ascent
                if (baseline + fm.descent > box.bottom + lay.unit) return
                c.drawText(p, box.left.toFloat(), baseline, tp)
                y = baseline + fm.descent + size * gap * 0.3f
            }
        }
    }

    private fun wrap(text: String, tp: android.text.TextPaint, width: Float, maxLines: Int): List<String> {
        val words = text.split(' ').filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var cur = StringBuilder()
        var i = 0
        while (i < words.size) {
            val cand = if (cur.isEmpty()) words[i] else "$cur ${words[i]}"
            if (tp.measureText(cand) <= width || cur.isEmpty()) {
                cur = StringBuilder(cand); i++
            } else {
                out += cur.toString(); cur = StringBuilder()
                if (out.size == maxLines - 1) break
            }
        }
        val rest = (listOf(cur.toString()) + words.drop(i)).filter { it.isNotEmpty() }.joinToString(" ")
        if (rest.isNotEmpty()) out += TextUtils.ellipsize(rest, tp, width, TextUtils.TruncateAt.END).toString()
        return out.take(maxLines)
    }
}
