package com.scannerpromax.geo

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Fuente de teselas (inyectable en los tests). Devuelve null si no hay conexión ni caché. */
fun interface TileSource {
    fun tile(t: Tile): Bitmap?
}

/**
 * Teselas estándar de OpenStreetMap con caché en disco (`filesDir/geofoto/tiles/z/x/y.png`), cumpliendo la política de
 * uso (https://operations.osmfoundation.org/policies/tiles/): User-Agent propio de la app (nunca datos del usuario),
 * HTTPS, solo las 1–4 teselas de cada foto, caché de 30 días (se reutiliza aunque caduque si no hay red), sin
 * descargas masivas ni previas. Capa satelital: NO incluida (no hay un proveedor gratuito con términos que permitan
 * usarla en una app así sin cuenta/clave; Esri World Imagery exige cuenta ArcGIS para uso en apps).
 */
class OsmTileCache(
    private val dir: File,
    userAgent: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).callTimeout(6, TimeUnit.SECONDS).build(),
) : TileSource {
    private val ua = userAgent

    /** Solo caché (sin red): para la vista previa sin gastar teselas. */
    var offlineOnly = false

    /**
     * Cortacircuitos: tras un fallo de red no se vuelve a intentar hasta este instante (ms). Con mala cobertura en la
     * obra, cada foto ya no espera los tiempos de conexión: se estampa sin mapa y se re-estampa después.
     */
    @Volatile var sinRedHasta = 0L

    fun cached(t: Tile): File = File(dir, "${t.z}/${t.x}/${t.y}.png")

    override fun tile(t: Tile): Bitmap? {
        val f = cached(t)
        val fresh = f.isFile && System.currentTimeMillis() - f.lastModified() < MAX_AGE_MS
        if (fresh || offlineOnly || System.currentTimeMillis() < sinRedHasta) return if (f.isFile) BitmapFactory.decodeFile(f.absolutePath) else null
        val bytes = runCatching {
            val req = Request.Builder().url("https://tile.openstreetmap.org/${t.z}/${t.x}/${t.y}.png")
                .header("User-Agent", ua).build()
            client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
        }.onFailure { sinRedHasta = System.currentTimeMillis() + RETRY_AFTER_MS }.getOrNull()
        if (bytes != null && bytes.isNotEmpty()) {
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bmp != null) {
                f.parentFile?.mkdirs()
                val tmp = File(f.parentFile, ".${f.name}.tmp")
                runCatching { tmp.writeBytes(bytes); if (!tmp.renameTo(f)) { tmp.copyTo(f, true); tmp.delete() } }
                return bmp
            }
        }
        // sin red: la copia caducada sirve igual
        return if (f.isFile) BitmapFactory.decodeFile(f.absolutePath) else null
    }

    companion object {
        const val MAX_AGE_MS = 30L * 24 * 3600 * 1000
        const val RETRY_AFTER_MS = 60_000L
        const val ATTRIBUTION = "© OpenStreetMap"
    }
}

/**
 * Mapa del sello: teselas OSM centradas en la posición con el marcador, el círculo de precisión, el cono del rumbo,
 * la escala y la atribución «© OpenStreetMap». Sin teselas → panel de coordenadas (rejilla + brújula), que se puede
 * volver a estampar con mapa más tarde.
 */
object MapRenderer {
    /** Tamaño lógico del mapa (px de tesela): ≤ 2×2 teselas por foto. */
    const val LOGICAL_W = 300
    const val LOGICAL_H = 240

    data class Result(val bitmap: Bitmap, val state: MapState)

    /** Tope total para obtener las teselas de un mapa (en paralelo): sin red, la foto no espera más que esto. */
    const val FETCH_DEADLINE_MS = 4_000L

    /**
     * Teselas en PARALELO con un tope total de [FETCH_DEADLINE_MS]: las que no lleguen a tiempo cuentan como ausentes
     * (mapa sin conexión, re-estampable); las descargas siguen y quedan en la caché para la próxima vez.
     */
    private fun fetchAll(placed: List<PlacedTile>, source: TileSource): List<Pair<PlacedTile, Bitmap?>> {
        if (placed.size <= 1) return placed.map { it to runCatching { source.tile(it.tile) }.getOrNull() }
        val pool = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val jobs = placed.map { pt -> pool.async { runCatching { source.tile(pt.tile) }.getOrNull() } }
        val got = kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(FETCH_DEADLINE_MS) { jobs.awaitAll() } }
        // tiempo agotado: mapa «sin conexión» (las teselas que lleguen tarde quedan en la caché; sus bitmaps los libera el GC)
        if (got == null) return placed.map { it to null }
        return placed.zip(got)
    }

    /** ¿Se puede obtener (caché o red) la tesela central del mapa de esta posición? (sin decodificar ninguna foto). */
    fun tilesAvailable(fix: GeoFix, source: TileSource, zoom: Int = 16): Boolean {
        val z = zoom.coerceIn(3, 19)
        val t = TileMath.tilesFor(fix.lat, fix.lon, z, 1, 1).firstOrNull() ?: return false
        val b = runCatching { source.tile(t.tile) }.getOrNull() ?: return false
        b.recycle()
        return true
    }

    fun render(
        fix: GeoFix,
        headingDeg: Float?,
        outW: Int,
        outH: Int,
        zoom: Int,
        source: TileSource?,
    ): Result {
        val z = zoom.coerceIn(3, 19)
        // tamaño lógico con la proporción de salida
        val lw = LOGICAL_W
        val lh = max(64, (LOGICAL_W.toFloat() * outH / outW).toInt())
        val placed = TileMath.tilesFor(fix.lat, fix.lon, z, lw, lh)
        val tiles = if (source == null) emptyList() else fetchAll(placed, source)
        val ok = tiles.isNotEmpty() && tiles.all { it.second != null }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val s = outW.toFloat() / lw
        if (ok) {
            val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            for ((pt, bmp) in tiles) {
                val dst = RectF((pt.left * s).toFloat(), (pt.top * s).toFloat(), ((pt.left + TileMath.TILE) * s).toFloat(), ((pt.top + TileMath.TILE) * s).toFloat())
                c.drawBitmap(bmp!!, null, dst, p)
            }
            tiles.forEach { it.second?.recycle() }
            drawOverlay(c, fix, headingDeg, z, s, outW, outH)
            drawAttribution(c, outW, outH)
        } else {
            tiles.forEach { it.second?.recycle() }
            drawOffline(c, fix, headingDeg, outW, outH)
        }
        return Result(out, if (ok) MapState.OK else MapState.OFFLINE)
    }

    private fun drawOverlay(c: Canvas, fix: GeoFix, heading: Float?, z: Int, s: Float, w: Int, h: Int) {
        val cx = w / 2f; val cy = h / 2f
        val unit = min(w, h) / 100f
        // círculo de precisión
        fix.accuracyM?.let { acc ->
            val r = (acc / TileMath.metersPerPixel(fix.lat, z) * s).toFloat()
            if (r > unit * 3) {
                c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x331E88E5 })
                c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA1E88E5.toInt(); style = Paint.Style.STROKE; strokeWidth = unit * 0.6f })
            }
        }
        heading?.let { drawCone(c, cx, cy, it, unit * 30f) }
        drawPin(c, cx, cy, unit)
        drawScale(c, fix.lat, z, s, w, h, unit)
    }

    private fun drawCone(c: Canvas, cx: Float, cy: Float, heading: Float, len: Float) {
        val half = Math.toRadians(25.0)
        val a = Math.toRadians(heading.toDouble())
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx + (len * sin(a - half)).toFloat(), cy - (len * cos(a - half)).toFloat())
            lineTo(cx + (len * sin(a + half)).toFloat(), cy - (len * cos(a + half)).toFloat())
            close()
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(cx, cy, len, 0xAAFF3B30.toInt(), 0x00FF3B30, android.graphics.Shader.TileMode.CLAMP)
        })
    }

    /** Alfiler rojo con la punta en (x, y). */
    fun drawPin(c: Canvas, x: Float, y: Float, unit: Float) {
        val r = unit * 5f
        val head = y - r * 2.2f
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x - r * 0.75f, head + r * 0.6f)
            lineTo(x + r * 0.75f, head + r * 0.6f)
            close()
        }
        val red = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE53935.toInt() }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = unit * 0.7f }
        c.drawPath(path, red)
        c.drawCircle(x, head, r, red)
        c.drawCircle(x, head, r, edge)
        c.drawCircle(x, head, r * 0.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    }

    private fun drawScale(c: Canvas, lat: Double, z: Int, s: Float, w: Int, h: Int, unit: Float) {
        val mPerPx = TileMath.metersPerPixel(lat, z) / s
        val target = w * 0.28 * mPerPx
        val nice = listOf(5, 10, 20, 25, 50, 100, 200, 250, 500, 1000, 2000, 5000).lastOrNull { it <= target } ?: 5
        val len = (nice / mPerPx).toFloat()
        val x0 = unit * 3; val y0 = h - unit * 4
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = unit * 0.7f }
        val halo = Paint(line).apply { color = Color.WHITE; strokeWidth = unit * 2f }
        c.drawLine(x0, y0, x0 + len, y0, halo); c.drawLine(x0, y0, x0 + len, y0, line)
        val label = if (nice >= 1000) "${nice / 1000} km" else "$nice m"
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = unit * 5f; typeface = Typeface.DEFAULT_BOLD }
        val halotp = Paint(tp).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = unit * 1.2f }
        c.drawText(label, x0, y0 - unit * 1.6f, halotp); c.drawText(label, x0, y0 - unit * 1.6f, tp.apply { color = Color.BLACK })
    }

    private fun drawAttribution(c: Canvas, w: Int, h: Int) {
        val unit = min(w, h) / 100f
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = max(9f, unit * 5f); color = 0xFF222222.toInt() }
        val text = OsmTileCache.ATTRIBUTION
        val tw = tp.measureText(text)
        val pad = unit * 1.2f
        val r = RectF(w - tw - pad * 2, h - tp.textSize - pad * 2, w.toFloat(), h.toFloat())
        c.drawRect(r, Paint().apply { color = 0xCCFFFFFF.toInt() })
        c.drawText(text, r.left + pad, h - pad - tp.descent(), tp)
    }

    /** Panel sin conexión: rejilla, cruz central, norte y rumbo, con la leyenda «Sin mapa (sin conexión)». */
    private fun drawOffline(c: Canvas, fix: GeoFix, heading: Float?, w: Int, h: Int) {
        val unit = min(w, h) / 100f
        c.drawColor(0xFF1F2A33.toInt())
        val grid = Paint().apply { color = 0x33FFFFFF; strokeWidth = max(1f, unit * 0.3f) }
        val step = unit * 12
        var x = w / 2f % step
        while (x < w) { c.drawLine(x, 0f, x, h.toFloat(), grid); x += step }
        var y = h / 2f % step
        while (y < h) { c.drawLine(0f, y, w.toFloat(), y, grid); y += step }
        val cx = w / 2f; val cy = h / 2f
        heading?.let { drawCone(c, cx, cy, it, unit * 30f) }
        drawPin(c, cx, cy, unit)
        // flecha del norte
        val nx = w - unit * 9; val ny = unit * 12
        val north = Path().apply { moveTo(nx, ny - unit * 7); lineTo(nx - unit * 3.5f, ny + unit * 3); lineTo(nx, ny + unit * 1); lineTo(nx + unit * 3.5f, ny + unit * 3); close() }
        c.drawPath(north, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = unit * 6f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        c.drawText("N", nx, ny + unit * 10, tp)
        val small = Paint(tp).apply { textSize = unit * 5.5f; typeface = Typeface.DEFAULT; textAlign = Paint.Align.LEFT; color = 0xCCFFFFFF.toInt() }
        c.drawText("Sin mapa (sin conexión)", unit * 3, h - unit * 4, small)
        c.drawText(fix.utm.zoneLabel + " WGS84", unit * 3, unit * 8, small)
    }
}
