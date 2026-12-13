package com.scannerpromax.ui.vault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.scannerpromax.di.AppContainer
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.components.IconCircleButton
import com.scannerpromax.ui.components.LargeTitleHeader
import com.scannerpromax.ui.components.MoreMenu
import com.scannerpromax.ui.components.MoreMenuItem
import com.scannerpromax.ui.components.PrimaryCapsuleButton
import com.scannerpromax.ui.components.safeHorizontalPadding
import com.scannerpromax.ui.review.ZoomState
import com.scannerpromax.ui.review.zoomGestures
import com.scannerpromax.ui.theme.ui
import com.scannerpromax.vault.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Lado mayor de las miniaturas descifradas. */
internal const val VAULT_THUMB_PX = 480
/** Lado mayor de las páginas del visor (nítido a pantalla completa y con zoom moderado). */
internal const val VAULT_PAGE_PX = 2400

/**
 * Imágenes descifradas EN MEMORIA (nunca en disco) con dos cachés separadas: miniaturas (por bytes) y páginas del visor
 * (pocas entradas). Antes una sola LruCache de 24 MB recibía páginas de ~48 MB (decodificadas a tamaño completo): cada
 * página vaciaba la caché entera (miniaturas incluidas) y tampoco se quedaba guardada.
 */
class VaultImages {
    private val thumbs = object : LruCache<String, ImageBitmap>(THUMB_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    /** Página actual y vecinas (el paginador compone la siguiente antes de verla). */
    private val pages = LruCache<String, ImageBitmap>(PAGE_CACHE_ENTRIES)

    private fun cacheFor(maxSide: Int) = if (maxSide <= VAULT_THUMB_PX) thumbs else pages

    fun get(itemId: String, rel: String?, maxSide: Int): ImageBitmap? = rel?.let { cacheFor(maxSide).get(key(itemId, it, maxSide)) }

    fun load(itemId: String, rel: String, maxSide: Int, bytes: () -> ByteArray): ImageBitmap? {
        val cache = cacheFor(maxSide)
        val k = key(itemId, rel, maxSide)
        cache.get(k)?.let { return it }
        val data = bytes()
        try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, o)
            if (o.outWidth <= 0 || o.outHeight <= 0) return null
            val decoded = BitmapFactory.decodeByteArray(
                data, 0, data.size,
                BitmapFactory.Options().apply { inSampleSize = vaultSampleSize(o.outWidth, o.outHeight, maxSide) },
            ) ?: return null
            val (tw, th) = vaultTargetSize(decoded.width, decoded.height, maxSide)
            val bmp = if (tw != decoded.width || th != decoded.height) {
                Bitmap.createScaledBitmap(decoded, tw, th, true).also { if (it !== decoded) decoded.recycle() }
            } else decoded
            return bmp.asImageBitmap().also { cache.put(k, it) }
        } finally {
            data.fill(0)
        }
    }

    fun clear() {
        thumbs.evictAll()
        pages.evictAll()
    }

    private fun key(itemId: String, rel: String, maxSide: Int) = "$itemId/$rel@$maxSide"

    private companion object {
        const val THUMB_CACHE_BYTES = 12 * 1024 * 1024
        const val PAGE_CACHE_ENTRIES = 3
    }
}

/** Mayor potencia de 2 que deja el lado mayor en ≥ [maxSide] (luego se escala al tamaño exacto). */
internal fun vaultSampleSize(width: Int, height: Int, maxSide: Int): Int {
    var sample = 1
    val longSide = max(width, height)
    while (longSide / (sample * 2) >= maxSide) sample *= 2
    return sample
}

/** Tamaño final: el lado mayor como mucho [maxSide], manteniendo la proporción. */
internal fun vaultTargetSize(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
    val longSide = max(width, height)
    if (longSide <= maxSide) return width to height
    val f = maxSide.toFloat() / longSide
    return max(1, (width * f).roundToInt()) to max(1, (height * f).roundToInt())
}

/**
 * Visor de un documento de la Bóveda: paginador horizontal con zoom (pellizco, doble toque, arrastre limitado a los
 * bordes). Sin zoom, el arrastre con un dedo pasa de página; con zoom, mueve la imagen. Cabecera con Compartir y •••
 * (las mismas acciones que el menú de la tarjeta).
 */
@Composable
internal fun VaultViewer(
    container: AppContainer,
    item: VaultItem,
    images: VaultImages,
    onBack: () -> Unit,
    onShare: () -> Unit,
    menu: List<List<MoreMenuItem>>,
) {
    val ui = MaterialTheme.ui
    val pager = rememberPagerState { item.pages.size }
    val zooms = remember(item.id) { HashMap<Int, ZoomState>() }
    var menuOpen by remember { mutableStateOf(false) }
    val currentZoom = zooms.getOrPut(pager.currentPage) { ZoomState(maxScale = 5f) }
    Column(
        Modifier
            .fillMaxSize()
            .background(if (ui.isDark) Color.Black else ui.groupedBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .safeHorizontalPadding(),
    ) {
        LargeTitleHeader(
            title = item.title,
            backLabel = VAULT_NAME,
            onBack = onBack,
            subtitle = if (item.pages.isEmpty()) null else "Página ${pager.currentPage + 1} de ${item.pages.size}",
            titleStyle = MaterialTheme.typography.titleLarge,
            actions = {
                if (item.pages.isNotEmpty()) IconCircleButton(AppIcons.Share, contentDescription = "Compartir PDF", onClick = onShare)
                Box {
                    IconCircleButton(AppIcons.More, contentDescription = "Más opciones", onClick = { menuOpen = true })
                    MoreMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, groups = menu)
                }
            },
        )
        if (item.pages.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Icon(AppIcons.Document, contentDescription = null, tint = ui.tertiaryLabel, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(12.dp))
                Text("Documento sin páginas", style = MaterialTheme.typography.titleLarge, color = ui.label)
                Spacer(Modifier.height(6.dp))
                Text(
                    "No tiene ninguna página que mostrar. Puedes eliminarlo desde el menú •••.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ui.secondaryLabel,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                PrimaryCapsuleButton(text = "Volver", icon = AppIcons.Back, onClick = onBack, tonal = true)
            }
            return@Column
        }
        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            key = { it },
            // con zoom el arrastre mueve la imagen, no la página
            userScrollEnabled = !currentZoom.zoomed,
            beyondViewportPageCount = 1,
        ) { index ->
            val rel = item.pages[index].image
            val bmp by produceState(images.get(item.id, rel, VAULT_PAGE_PX), item.id, rel) {
                if (value == null) value = withContext(Dispatchers.IO) {
                    runCatching { images.load(item.id, rel, VAULT_PAGE_PX) { container.vault.store.readBytes(item.id, rel) } }.getOrNull()
                }
            }
            val zoom = remember(index) { zooms.getOrPut(index) { ZoomState(maxScale = 5f) } }
            ZoomableImage(bmp, zoom, contentDescription = "Página ${index + 1} de ${item.pages.size}")
        }
    }
}

@Composable
private fun ZoomableImage(bmp: ImageBitmap?, zoom: ZoomState, contentDescription: String) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(12.dp)
            .zoomGestures(zoom, cedeUnDedo = true),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp == null) {
            Text("Descifrando…", color = MaterialTheme.ui.secondaryLabel)
        } else {
            // Tamaño del contenido ajustado a la vista (escala 1): lo usan los límites del arrastre.
            SideEffect {
                val vw = zoom.viewport.width.toFloat()
                val vh = zoom.viewport.height.toFloat()
                if (vw > 0f && vh > 0f) {
                    val f = min(vw / bmp.width, vh / bmp.height)
                    zoom.content = Size(bmp.width * f, bmp.height * f)
                }
            }
            Image(
                bmp,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y
                    },
            )
        }
    }
}
