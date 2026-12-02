package com.scannerpromax.ui.geo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.scannerpromax.geo.GeoLiveState
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.geo.Proyecto
import com.scannerpromax.geo.ProyectoDb
import com.scannerpromax.geo.StampRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Rectángulo de la imagen dentro de una vista [box] que la muestra con FIT_CENTER; [capture] = tamaño de la foto
 * (orientación del sensor: se gira para que coincida con la de la vista). Sin tamaño: 3:4 / 4:3.
 */
internal fun fitCenterRect(box: IntSize, capture: Pair<Int, Int>?): Rect {
    val (cw, ch) = capture ?: (3 to 4)
    val longS = max(cw, ch).toFloat(); val shortS = min(cw, ch).toFloat()
    val aspect = if (box.height >= box.width) shortS / longS else longS / shortS // ancho / alto
    val iw: Float; val ih: Float
    if (box.width.toFloat() / box.height > aspect) { ih = box.height.toFloat(); iw = ih * aspect } else { iw = box.width.toFloat(); ih = iw / aspect }
    val l = ((box.width - iw) / 2f).roundToInt(); val t = ((box.height - ih) / 2f).roundToInt()
    return Rect(l, t, l + iw.roundToInt(), t + ih.roundToInt())
}

/**
 * Vista previa del sello encima de la cámara: el sello se dibuja con el MISMO [StampRenderer] que la foto (sobre fondo
 * transparente, a la resolución de la pantalla) y con la imagen de la cámara como fondo para medir el contraste, así
 * se ve igual que saldrá (esquina, tamaño, mapa, logo y el degradado si el fondo es claro). [region] = zona de la foto
 * FINAL en la vista (el recorte horizontal si lo hay); [rotation] = giro del teléfono (la foto derecha es esa zona
 * girada [rotation] grados: el sello se dibuja derecho para ella y se muestra girado sobre la pantalla). Se actualiza
 * cada ~1,5 s con la posición y la hora del momento. El mapa sale solo de la caché (sin descargar).
 */
@Composable
internal fun StampPreviewOverlay(
    store: GeoPhotoStore,
    project: Proyecto,
    db: ProyectoDb,
    live: GeoLiveState,
    preview: PreviewView,
    region: Rect,
    rotation: Int = 0,
) {
    val density = LocalDensity.current
    var box by remember { mutableStateOf(IntSize.Zero) }
    var overlay by remember { mutableStateOf<Triple<Bitmap, Rect, Int>?>(null) }
    val liveNow by rememberUpdatedState(live)
    val dbNow by rememberUpdatedState(db)
    LaunchedEffect(project.stamp, project.logos, project.lugar, box, region, rotation) {
        if (box.width <= 0 || box.height <= 0) return@LaunchedEffect
        val logos = withContext(Dispatchers.IO) { runCatching { store.loadLogos(project) }.getOrDefault(emptyList()) }
        val tiles = cachedTiles(store)
        try {
            while (isActive) {
                val r = region
                if (r.width() > 0 && r.height() > 0) {
                    val side = rotation % 180 == 90
                    val uw = if (side) r.height() else r.width(); val uh = if (side) r.width() else r.height()
                    val scale = min(1f, 1080f / min(uw, uh))
                    val tw = max(1, (uw * scale).roundToInt()); val th = max(1, (uh * scale).roundToInt())
                    val snap = runCatching { preview.bitmap }.getOrNull()
                    val fix = liveNow.fix ?: liveNow.lastKnown
                    val now = System.currentTimeMillis()
                    val tz = TimeZone.getDefault()
                    val meta = GeoPhotoMeta(
                        id = "vista", proyectoId = project.id, captureTimeMs = now, timeZoneId = tz.id,
                        tzOffsetMinutes = tz.getOffset(now) / 60_000, fix = fix, headingDeg = liveNow.headingDeg,
                        address = dbNow.fotos.lastOrNull { !it.address.isNullOrBlank() && it.fix != null && fix != null && near(it.fix!!.lat, it.fix!!.lon, fix.lat, fix.lon) }?.address,
                        stampCfg = project.stamp,
                    )
                    val out = withContext(Dispatchers.Default) {
                        runCatching {
                            val bg = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                            if (snap != null) {
                                val sx = snap.width.toFloat() / box.width; val sy = snap.height.toFloat() / box.height
                                val src = Rect((r.left * sx).roundToInt(), (r.top * sy).roundToInt(), (r.right * sx).roundToInt(), (r.bottom * sy).roundToInt())
                                // la zona de la pantalla girada [rotation] grados = la foto derecha
                                val c = Canvas(bg)
                                c.translate(tw / 2f, th / 2f)
                                c.rotate(rotation.toFloat())
                                val dw = if (side) th else tw; val dh = if (side) tw else th
                                c.drawBitmap(snap, src, android.graphics.RectF(-dw / 2f, -dh / 2f, dw / 2f, dh / 2f), Paint(Paint.FILTER_BITMAP_FLAG))
                            }
                            try {
                                StampRenderer.render(bg, meta, project, logos, tiles, overlayOnly = true, cfgOverride = project.stamp).bitmap
                            } finally { bg.recycle() }
                        }.getOrNull()
                    }
                    snap?.recycle()
                    if (out != null) overlay = Triple(out, Rect(r), rotation)
                }
                delay(1_500)
            }
        } finally {
            logos.forEach { it.recycle() }
        }
    }
    Box(Modifier.fillMaxSize().onSizeChanged { box = it }) {
        overlay?.let { (bmp, r, rot) ->
            val side = rot % 180 == 90
            val uw = if (side) r.height() else r.width(); val uh = if (side) r.width() else r.height()
            with(density) {
                Image(
                    bmp.asImageBitmap(), contentDescription = "Vista previa del sello",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .offset { IntOffset(r.centerX() - uw / 2, r.centerY() - uh / 2) }
                        .size(uw.toDp(), uh.toDp())
                        .graphicsLayer { rotationZ = -rot.toFloat() },
                )
            }
        }
    }
}

/** ¿Dos puntos a menos de ~300 m? (para reutilizar la última dirección conocida en la vista previa). */
private fun near(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Boolean =
    kotlin.math.abs(lat1 - lat2) < 0.003 && kotlin.math.abs(lon1 - lon2) < 0.003
