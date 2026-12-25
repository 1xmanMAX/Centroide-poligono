package com.scannerpromax.geo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Una línea del sello: texto, tamaño relativo (× unidad) y estilo. */
data class StampLine(val text: String, val size: Float, val bold: Boolean = false, val accent: Boolean = false, val italic: Boolean = false, val maxLines: Int = 1)

/**
 * Rectángulos del sello en la imagen (px). La salida mide lo mismo que la foto ([outW]×[outH]). [text] = caja del
 * texto; [scrim] = zona del degradado translúcido (null si no se dibujó); [unit] = px por unidad de tamaño de letra.
 */
data class StampLayout(
    val outW: Int,
    val outH: Int,
    val text: Rect,
    val map: Rect?,
    val logo: Rect?,
    val scrim: Rect?,
    val unit: Float,
)

/** Cómo se aseguró la legibilidad: luminancia del fondo bajo el texto, opacidad del degradado y del contorno. */
data class StampContrast(val backgroundLum: Float, val busy: Float, val scrimAlpha: Float, val strongOutline: Boolean)

data class StampResult(val bitmap: Bitmap, val mapState: MapState, val layout: StampLayout, val contrast: StampContrast)

/**
 * Sello de la foto georreferenciada, ENCIMA de la imagen (la foto no crece ni se tapa con una franja): en una esquina
 * el texto (fecha y hora, UTM, lugar) en blanco con contorno y sombra oscuros, y junto a él el mapa pequeño con
 * esquinas redondeadas; el logo, pequeño, en otra esquina. Todo se mide en «unidades» = 1 % del lado corto de la foto
 * × tamaño elegido, así se lee igual en 640×480 que en 50 MP.
 *
 * Legibilidad adaptativa: antes de dibujar se mide la luminancia (y lo recargado) de la foto bajo el texto; si el fondo
 * es claro o muy recargado se refuerza el contorno y se pone detrás del texto un degradado translúcido suave, con la
 * opacidad justa para que el blanco contraste ≥ 4,5:1 (nunca una franja opaca).
 */
object StampRenderer {
    const val MARGIN_UNITS = 2.2f
    const val GAP_UNITS = 1.4f
    const val LOGO_UNITS = 10f
    const val MAX_SCRIM_ALPHA = 0.62f
    /** Luminancia relativa máxima del fondo bajo el texto blanco: 4,5:1 sería 0,183; con margen, ≈ 5:1. */
    const val TARGET_BG_LUM = 0.16f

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
     * Líneas de texto del sello (sin Android: probado en la JVM), igual que en iOS: fecha y hora, UTM, coordenadas y lugar. Nada más: la información
     * de la obra (partida, N°, incidencia, descripciones) va solo en los metadatos.
     */
    fun lines(meta: GeoPhotoMeta, p: Proyecto?, cfg: StampConfig = meta.stampCfg ?: p?.stamp ?: StampConfig()): List<StampLine> {
        val f = cfg.fields
        val out = ArrayList<StampLine>()
        if (f.dateTime) out += StampLine(dateTimeText(meta.captureTimeMs, meta.timeZoneId), 3.2f, bold = true)
        val fix = meta.fix
        if (f.utm) {
            out += if (fix == null) StampLine("Sin ubicación GPS", 3.5f, bold = true, accent = true)
            else StampLine(fix.utm.stampLine() + "  WGS84", 3.5f, bold = true, accent = true)
        }
        if (f.coords && fix != null) out += StampLine(LatLonFormat.stampCoords(fix.lat, fix.lon), 2.6f)
        if (f.location) {
            val place = meta.address?.takeIf { it.isNotBlank() } ?: p?.lugar?.takeIf { it.isNotBlank() }
            if (place != null) out += StampLine(place, 2.9f, maxLines = 2)
        }
        return out
    }

    /** Luminancia relativa (WCAG) de un color sRGB. */
    fun luminance(c: Int): Float {
        fun ch(v: Int): Float { val s = v / 255f; return if (s <= 0.03928f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f) }
        return 0.2126f * ch(Color.red(c)) + 0.7152f * ch(Color.green(c)) + 0.0722f * ch(Color.blue(c))
    }

    fun contrastRatio(a: Float, b: Float): Float = (max(a, b) + 0.05f) / (min(a, b) + 0.05f)

    /**
     * Fondo bajo el texto: luminancia del percentil 80 (lo claro es lo que estorba al texto blanco) y desviación
     * típica (fondo recargado). Muestreo en rejilla (≤ ~4000 puntos).
     */
    fun measureBackground(photo: Bitmap, r: Rect): Pair<Float, Float> {
        val x0 = r.left.coerceIn(0, photo.width - 1); val x1 = r.right.coerceIn(x0 + 1, photo.width)
        val y0 = r.top.coerceIn(0, photo.height - 1); val y1 = r.bottom.coerceIn(y0 + 1, photo.height)
        val step = max(1, sqrt((x1 - x0).toDouble() * (y1 - y0) / 4000.0).toInt())
        val lums = ArrayList<Float>()
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) { lums += luminance(photo.getPixel(x, y)); x += step }
            y += step
        }
        if (lums.isEmpty()) return 0f to 0f
        lums.sort()
        val p80 = lums[min(lums.size - 1, (lums.size * 0.8f).toInt())]
        val mean = lums.average().toFloat()
        val sd = sqrt(lums.sumOf { ((it - mean) * (it - mean)).toDouble() } / lums.size).toFloat()
        return p80 to sd
    }

    /**
     * Opacidad del degradado (negro) para que el fondo claro baje a [TARGET_BG_LUM]: v' = v·(1 − a) en sRGB ⇒ la
     * luminancia baja ≈ (1 − a)^2,2. Fondo recargado: algo más. [userScrim] = el usuario lo quiere siempre (≥ 0,3).
     */
    fun scrimAlphaFor(bgLum: Float, busy: Float, userScrim: Boolean): Float {
        val eff = min(1f, bgLum + busy * 0.5f)
        var a = if (eff <= TARGET_BG_LUM) 0f else 1f - (TARGET_BG_LUM / eff).pow(1f / 2.2f)
        if (userScrim) a = max(a, 0.3f)
        return a.coerceIn(0f, MAX_SCRIM_ALPHA)
    }

    private class Prepared(val text: String, val paint: TextPaint, val width: Float, val ascent: Float, val descent: Float, val lead: Float)

    private fun typeface(l: StampLine) = Typeface.create(Typeface.SANS_SERIF, when {
        l.bold && l.italic -> Typeface.BOLD_ITALIC
        l.bold -> Typeface.BOLD
        l.italic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    })

    /** Líneas medidas y cortadas al ancho [maxW] (una línea larga se encoge hasta el 75 % y luego se corta con «…»). */
    private fun prepare(lines: List<StampLine>, unit: Float, maxW: Float): List<Prepared> {
        val out = ArrayList<Prepared>()
        for (line in lines) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = typeface(line); textSize = line.size * unit }
            val w = tp.measureText(line.text)
            if (line.maxLines == 1 && w > maxW) tp.textSize = max(tp.textSize * 0.75f, tp.textSize * maxW / w)
            val parts = if (line.maxLines <= 1) listOf(TextUtils.ellipsize(line.text, tp, maxW, TextUtils.TruncateAt.END).toString())
            else wrap(line.text, tp, maxW, line.maxLines)
            val fm = tp.fontMetrics
            for (p in parts) out += Prepared(p, TextPaint(tp), tp.measureText(p), -fm.ascent, fm.descent, tp.textSize * 0.18f)
        }
        return out
    }

    /** Disposición en la esquina: devuelve (texto, mapa, logo). */
    private fun place(
        w: Int, h: Int, cfg: StampConfig, unit: Float, base: Float, mapSize: Pair<Int, Int>?, textW: Int, textH: Int, logoSize: Pair<Int, Int>?,
    ): Triple<Rect, Rect?, Rect?> {
        val margin = (MARGIN_UNITS * base).roundToInt()
        val gap = (GAP_UNITS * unit).roundToInt()
        val corner = cfg.textCorner
        val blockH = max(textH, mapSize?.second ?: 0)
        val top = if (corner.bottom) h - margin - blockH else margin
        var map: Rect? = null
        val text: Rect
        if (corner.left) {
            var x = margin
            if (mapSize != null) {
                val my = if (corner.bottom) top + blockH - mapSize.second else top
                map = Rect(x, my, x + mapSize.first, my + mapSize.second); x = map.right + gap
            }
            val ty = if (corner.bottom) top + blockH - textH else top
            text = Rect(x, ty, x + textW, ty + textH)
        } else {
            var x = w - margin
            if (mapSize != null) {
                val my = if (corner.bottom) top + blockH - mapSize.second else top
                map = Rect(x - mapSize.first, my, x, my + mapSize.second); x = map.left - gap
            }
            val ty = if (corner.bottom) top + blockH - textH else top
            text = Rect(x - textW, ty, x, ty + textH)
        }
        val logo = logoSize?.let { (lw, lh) ->
            val lc = cfg.effectiveLogoCorner
            val lx = if (lc.left) margin else w - margin - lw
            val ly = if (lc.bottom) h - margin - lh else margin
            Rect(lx, ly, lx + lw, ly + lh)
        }
        return Triple(text, map, logo)
    }

    /** Separación entre logos, relativa a la altura. */
    private const val LOGO_GAP = 0.15f

    /**
     * Dibuja el sello sobre [photo] y devuelve una imagen NUEVA del mismo tamaño (no recicla [photo]). [mapSource] null
     * = sin red ni caché; sin teselas se dibuja el panel sin conexión y el estado es [MapState.OFFLINE].
     * [overlayOnly] = devuelve solo el sello sobre fondo transparente (vista previa de la cámara); la foto se usa
     * igualmente para medir el fondo. [cfgOverride]: sello a usar (por defecto el guardado en la foto o el del proyecto).
     */
    fun render(
        photo: Bitmap,
        meta: GeoPhotoMeta,
        p: Proyecto?,
        logos: List<Bitmap>,
        mapSource: TileSource?,
        overlayOnly: Boolean = false,
        cfgOverride: StampConfig? = null,
    ): StampResult {
        val cfg = cfgOverride ?: meta.stampCfg ?: p?.stamp ?: StampConfig()
        val w = photo.width; val h = photo.height
        val base = min(w, h) / 100f
        val unit = base * cfg.size.scale
        val wantMap = cfg.fields.map && meta.fix != null
        val useLogos = if (cfg.fields.logos) logos.filter { it.width > 0 && it.height > 0 } else emptyList()

        val mapPx = if (wantMap) {
            val mh = (cfg.mapSize.units * base).roundToInt().coerceAtMost(h / 3)
            (mh * 1.3f).roundToInt().coerceAtMost(w / 3) to mh
        } else null
        val logoPx = if (useLogos.isEmpty()) null else {
            val aspect = useLogos.sumOf { it.width.toDouble() / it.height }.toFloat() + LOGO_GAP * (useLogos.size - 1)
            var lh = LOGO_UNITS * unit
            var lw = lh * aspect
            val maxW = w * 0.28f
            if (lw > maxW) { lw = maxW; lh = lw / aspect }
            lw.roundToInt().coerceAtLeast(1) to lh.roundToInt().coerceAtLeast(1)
        }
        val margin = MARGIN_UNITS * base
        val gap = GAP_UNITS * unit
        // el logo en la misma fila (arriba o abajo) que el texto también le quita ancho
        val logoSameRow = logoPx != null && cfg.effectiveLogoCorner.bottom == cfg.textCorner.bottom
        val maxTextW = (w - 2 * margin - (mapPx?.let { it.first + gap } ?: 0f) - (if (logoSameRow) logoPx!!.first + 2 * gap else 0f))
            .coerceAtLeast(w * 0.25f)
        val prepared = prepare(lines(meta, p, cfg), unit, maxTextW)
        val textW = (prepared.maxOfOrNull { it.width } ?: 0f).let { kotlin.math.ceil(it).toInt() }
        val textH = prepared.sumOf { (it.ascent + it.descent + it.lead).toDouble() }.toFloat().let { (it - (prepared.lastOrNull()?.lead ?: 0f)).roundToInt() }
        val (textBox, mapBox, logoBox) = place(w, h, cfg, unit, base, mapPx, textW, textH, logoPx)

        // ---- legibilidad: fondo bajo el texto
        val pad = (1.2f * unit).roundToInt()
        val scrimBox = Rect(textBox.left - pad, textBox.top - pad, textBox.right + pad, textBox.bottom + pad).apply { intersect(0, 0, w, h) }
        val (bgLum, busy) = if (prepared.isEmpty()) 0f to 0f else measureBackground(photo, scrimBox)
        val scrimA = if (prepared.isEmpty()) 0f else scrimAlphaFor(bgLum, busy, cfg.scrim)
        val strong = scrimA > 0f || busy > 0.12f || bgLum > 0.3f

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (!overlayOnly) c.drawBitmap(photo, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))

        if (scrimA > 0f) drawScrim(c, scrimBox, scrimA, unit)

        var mapState = MapState.OFF
        mapBox?.let { r ->
            val res = MapRenderer.render(meta.fix!!, meta.headingDeg, r.width(), r.height(), cfg.mapZoom, mapSource)
            val radius = 1.2f * unit
            val rf = RectF(r)
            // sombra suave del recuadro y mapa recortado con esquinas redondeadas
            c.drawRoundRect(RectF(rf).apply { offset(0f, 0.25f * unit) }, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x59000000 })
            c.save()
            c.clipPath(Path().apply { addRoundRect(rf, radius, radius, Path.Direction.CW) })
            c.drawBitmap(res.bitmap, null, r, Paint(Paint.FILTER_BITMAP_FLAG))
            c.restore()
            val sw = max(1f, 0.22f * unit)
            c.drawRoundRect(RectF(rf).apply { inset(sw / 2, sw / 2) }, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = sw; color = 0xE6FFFFFF.toInt()
            })
            res.bitmap.recycle()
            mapState = res.state
        }

        logoBox?.let { r ->
            // tarjeta blanca translúcida: el logo se ve igual sobre cielo, tierra o concreto
            val padL = 0.6f * unit
            val card = RectF(r).apply { inset(-padL, -padL) }
            c.drawRoundRect(card, unit, unit, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD9FFFFFF.toInt() })
            val total = useLogos.sumOf { it.width.toDouble() / it.height }.toFloat() + LOGO_GAP * (useLogos.size - 1)
            val hh = min(r.height().toFloat(), r.width() / total)
            var x = r.left + (r.width() - hh * total) / 2f
            val top = r.top + (r.height() - hh) / 2f
            for (b in useLogos) {
                val lw = hh * b.width / b.height
                c.drawBitmap(b, null, RectF(x, top, x + lw, top + hh), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                x += lw + LOGO_GAP * hh
            }
        }

        drawText(c, prepared, textBox, cfg.textCorner.left, unit, strong)
        val lay = StampLayout(w, h, textBox, mapBox, logoBox, scrimBox.takeIf { scrimA > 0f }, unit)
        return StampResult(out, mapState, lay, StampContrast(bgLum, busy, scrimA, strong))
    }

    /** Degradado translúcido de bordes suaves (capas concéntricas): la opacidad en el centro es [alpha]. */
    private fun drawScrim(c: Canvas, r: Rect, alpha: Float, unit: Float) {
        val layers = 14
        val feather = 2.4f * unit
        // 1 − (1 − a1)^layers = alpha  ⇒  a1
        val a1 = 1f - (1f - alpha).pow(1f / layers)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb((a1 * 255).roundToInt().coerceIn(1, 255), 0, 0, 0) }
        for (i in 0 until layers) {
            val grow = feather * (1f - i / (layers - 1f))
            val rf = RectF(r).apply { inset(-grow, -grow) }
            c.drawRoundRect(rf, unit * 1.5f + grow, unit * 1.5f + grow, paint)
        }
    }

    private fun drawText(c: Canvas, lines: List<Prepared>, box: Rect, alignLeft: Boolean, unit: Float, strong: Boolean) {
        var y = box.top.toFloat()
        for (l in lines) {
            val baseline = y + l.ascent
            val x = if (alignLeft) box.left.toFloat() else box.right - l.width
            val size = l.paint.textSize
            // contorno oscuro (redondeado) + sombra suave + relleno blanco
            val stroke = TextPaint(l.paint).apply {
                style = Paint.Style.STROKE
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                strokeWidth = size * (if (strong) 0.17f else 0.11f)
                color = if (strong) 0xE6000000.toInt() else 0xA6000000.toInt()
                setShadowLayer(max(1f, size * 0.12f), 0f, size * 0.04f, 0x99000000.toInt())
            }
            c.drawText(l.text, x, baseline, stroke)
            val fill = TextPaint(l.paint).apply { style = Paint.Style.FILL; color = Color.WHITE }
            c.drawText(l.text, x, baseline, fill)
            y = baseline + l.descent + l.lead
        }
    }

    private fun wrap(text: String, tp: TextPaint, width: Float, maxLines: Int): List<String> {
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
