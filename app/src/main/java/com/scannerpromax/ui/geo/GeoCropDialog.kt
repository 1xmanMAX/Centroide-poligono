package com.scannerpromax.ui.geo

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.scannerpromax.geo.CropHandle
import com.scannerpromax.geo.CropMath
import com.scannerpromax.geo.FormatoFoto
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.geo.Recorte
import com.scannerpromax.imaging.BitmapIO
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

/** Qué se arrastra en «Ajustar encuadre»: una esquina (cambia el tamaño) o el recuadro entero (lo mueve). */
internal sealed interface CropDrag {
    data class Corner(val h: CropHandle) : CropDrag
    data object Move : CropDrag
}

/**
 * Qué agarra un toque en [x], [y] (fracciones de la foto) sobre el recuadro [r]: la esquina más cercana si está a menos
 * de [tolX]/[tolY]; si no, dentro del recuadro (o cerca) = moverlo; fuera = nada.
 */
internal fun cropDragTarget(r: Recorte, x: Float, y: Float, tolX: Float, tolY: Float): CropDrag? {
    val corners = listOf(
        CropHandle.TOP_LEFT to (r.left to r.top), CropHandle.TOP_RIGHT to (r.right to r.top),
        CropHandle.BOTTOM_LEFT to (r.left to r.bottom), CropHandle.BOTTOM_RIGHT to (r.right to r.bottom),
    )
    corners.filter { (_, p) -> abs(p.first - x) <= tolX && abs(p.second - y) <= tolY }
        .minByOrNull { (_, p) -> abs(p.first - x) / tolX + abs(p.second - y) / tolY }
        ?.let { return CropDrag.Corner(it.first) }
    return if (x in r.left - tolX..r.right + tolX && y in r.top - tolY..r.bottom + tolY) CropDrag.Move else null
}

/**
 * «Ajustar encuadre»: la foto original (derecha) con un recuadro de proporción FIJA (4:3 o 16:9) que se arrastra para
 * moverlo y por las esquinas para cambiar su tamaño; centrado por defecto. «Original» = sin recortar. Al guardar se
 * vuelve a dibujar la foto final y el sello desde el original (que no se toca), en segundo plano.
 */
@Composable
internal fun CropDialog(store: GeoPhotoStore, m: GeoPhotoMeta, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val ui = MaterialTheme.ui
    val density = LocalDensity.current
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(m.id) {
        bmp = withContext(Dispatchers.IO) { runCatching { BitmapIO.decodeThumbnail(store.originalFile(m).absolutePath, 1600) }.getOrNull() }
        failed = bmp == null
    }
    DisposableEffect(Unit) { onDispose { bmp?.recycle() } }
    val project = store.db(m.proyectoId)?.proyecto
    var formato by remember { mutableStateOf(m.formato ?: project?.formato ?: FormatoFoto.HORIZONTAL_4_3) }
    var rect by remember { mutableStateOf<Recorte?>(m.recorte) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Cancelar", color = Color.White) }
                Text("Ajustar encuadre · ${m.codigo}", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            }
            val img = bmp
            Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                if (img == null) {
                    if (failed) Text("No se pudo abrir el original.", color = Color.White) else CircularProgressIndicator(color = Color.White)
                } else BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val iw = img.width; val ih = img.height
                    val ratio = formato.ratio
                    // recuadro actual (centrado por defecto) ajustado a la proporción elegida
                    val cur = if (ratio == null) null else CropMath.clamp(rect ?: CropMath.centered(iw, ih, ratio), iw, ih, ratio)
                    val curNow by rememberUpdatedState(cur)
                    val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
                    val s = min(boxW / iw, boxH / ih)
                    val dw = iw * s; val dh = ih * s
                    Box(Modifier.size(with(density) { dw.toDp() }, with(density) { dh.toDp() })) {
                        Image(img.asImageBitmap(), "Foto original", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                        if (cur != null) Canvas(
                            Modifier.fillMaxSize().pointerInput(iw, ih, ratio) {
                                var target: CropDrag? = null
                                detectDragGestures(
                                    onDragStart = { o ->
                                        val r = curNow ?: return@detectDragGestures
                                        val tol = 28.dp.toPx()
                                        target = cropDragTarget(r, o.x / size.width, o.y / size.height, tol / size.width, tol / size.height)
                                    },
                                    onDragEnd = { target = null },
                                    onDrag = { change, d ->
                                        val r = curNow ?: return@detectDragGestures
                                        val ra = ratio ?: return@detectDragGestures
                                        val dx = d.x / size.width; val dy = d.y / size.height
                                        rect = when (val t = target) {
                                            is CropDrag.Corner -> CropMath.resize(r, t.h, dx, dy, iw, ih, ra)
                                            CropDrag.Move -> CropMath.move(r, dx, dy)
                                            null -> return@detectDragGestures
                                        }
                                        change.consume()
                                    },
                                )
                            },
                        ) {
                            val l = cur.left * size.width; val t = cur.top * size.height
                            val r = cur.right * size.width; val b = cur.bottom * size.height
                            val shade = Color.Black.copy(alpha = 0.55f)
                            drawRect(shade, Offset.Zero, Size(size.width, t))
                            drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
                            drawRect(shade, Offset(0f, t), Size(l, b - t))
                            drawRect(shade, Offset(r, t), Size(size.width - r, b - t))
                            drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(2.dp.toPx()))
                            // tercios (ayudan a encuadrar) y esquinas gruesas
                            val thin = Color.White.copy(alpha = 0.35f)
                            for (k in 1..2) {
                                drawLine(thin, Offset(l + (r - l) * k / 3f, t), Offset(l + (r - l) * k / 3f, b), 1.dp.toPx())
                                drawLine(thin, Offset(l, t + (b - t) * k / 3f), Offset(r, t + (b - t) * k / 3f), 1.dp.toPx())
                            }
                            val c = 18.dp.toPx(); val w = 4.dp.toPx()
                            for ((x, y) in listOf(l to t, r to t, l to b, r to b)) {
                                val sx = if (x == l) 1f else -1f; val sy = if (y == t) 1f else -1f
                                drawLine(Color.White, Offset(x, y), Offset(x + sx * c, y), w)
                                drawLine(Color.White, Offset(x, y), Offset(x, y + sy * c), w)
                            }
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().background(ui.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Formato de la foto final", color = ui.label, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FormatoFoto.entries.forEach { f ->
                        FilterChip(formato == f, { formato = f; rect = null }, { Text(f.label) })
                    }
                }
                Text(
                    if (formato.ratio == null) "Sin recorte: la foto entera, tal como se tomó."
                    else "Arrastra el recuadro para moverlo y sus esquinas para cambiar el tamaño (la proporción ${formato.corto} se mantiene). El original se conserva.",
                    color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { rect = null }, enabled = formato.ratio != null, modifier = Modifier.weight(1f)) { Text("Centrar") }
                    Button(
                        enabled = bmp != null,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val img2 = bmp ?: return@Button
                            val ra = formato.ratio
                            val final = if (ra == null) null else CropMath.clamp(rect ?: CropMath.centered(img2.width, img2.height, ra), img2.width, img2.height, ra)
                            store.setCropInBackground(m.proyectoId, m.id, final, formato)
                            toast(ctx, "Encuadre guardado: preparando la foto…")
                            onDismiss()
                        },
                    ) { Text("Guardar") }
                }
            }
        }
    }
}
