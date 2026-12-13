package com.scannerpromax.ui.geo

import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.GeoPhotoStore
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.scannerpromax.di.AppContainer
import com.scannerpromax.ui.components.LargeTitleHeader
import com.scannerpromax.ui.theme.ui
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Ancho máximo del contenido de las listas de Foto GPS (legible en tabletas y en horizontal). */
internal val ANCHO_MAX_CONTENIDO = 720.dp

/** Pantalla de lista con cabecera grande (estilo del resto de la app). */
@Composable
internal fun GeoListScreen(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    listState: LazyListState? = null,
    listModifier: Modifier = Modifier,
    /** Encima de la lista (p. ej. botón de desplazamiento rápido). */
    overlay: @Composable BoxScope.() -> Unit = {},
    /** Ancho máximo del contenido (la galería usa más: es una cuadrícula de fotos). */
    maxWidth: androidx.compose.ui.unit.Dp = ANCHO_MAX_CONTENIDO,
    content: LazyListScope.() -> Unit,
) {
    val ui = MaterialTheme.ui
    // Móvil en horizontal: título de una línea y más pequeño (antes la cabecera grande y el botón inferior dejaban la
    // lista sin sitio: en la galería de la obra no se veía ninguna foto).
    val compact = com.scannerpromax.ui.components.windowSize().isCompactHeight
    // imePadding: con edge-to-edge el teclado no redimensiona la ventana; sin esto taparía campos y botones.
    // Contenido con ancho máximo (tabletas / horizontal: no se estira de lado a lado).
    Column(Modifier.fillMaxSize().background(ui.groupedBackground).statusBarsPadding().imePadding()) {
        LargeTitleHeader(
            title = title, onBack = onBack, subtitle = subtitle, actions = actions,
            titleStyle = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge,
            compact = compact,
        )
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                // widthIn ANTES de fillMaxSize: al revés, el ancho máximo no se aplicaba (formularios de lado a lado en tablet).
                Modifier.widthIn(max = maxWidth).fillMaxSize().then(listModifier), state = listState ?: rememberLazyListState(),
                contentPadding = PaddingValues(bottom = 24.dp), content = content,
            )
            overlay()
        }
        if (bottom != null) Column(
            Modifier.fillMaxWidth().background(ui.groupedBackground).navigationBarsPadding()
                .wrapContentWidth().widthIn(max = ANCHO_MAX_CONTENIDO).padding(horizontal = 16.dp, vertical = if (compact) 6.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = bottom,
        )
    }
}

/** Miniatura de un archivo que cambia (re-estampado): la clave de caché incluye la fecha de modificación. */
@Composable
internal fun FileImage(file: File, modifier: Modifier = Modifier, maxPx: Int = 480, crop: Boolean = true, cacheKey: String? = null) {
    val ctx = LocalContext.current
    val req = ImageRequest.Builder(ctx).data(file).memoryCacheKey(cacheKey ?: (file.path + "@" + file.lastModified()))
        .diskCachePolicy(CachePolicy.DISABLED).size(maxPx).build()
    AsyncImage(model = req, contentDescription = null, contentScale = if (crop) ContentScale.Crop else ContentScale.Fit, modifier = modifier)
}

/** Límite de miniaturas generándose a la vez (gama baja: no saturar CPU ni memoria al desplazar rápido). */
private val thumbPermits = kotlinx.coroutines.sync.Semaphore(2)

/** Últimas miniaturas resueltas por clave (se muestran al momento mientras se comprueba si siguen al día). */
private val thumbMem = object : LinkedHashMap<String, File>(512, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, File>?) = size > 1500
}

/**
 * Miniatura cuadrada de la cuadrícula: desde la caché de [GeoThumbs] (256 o 512 px, recortada al centro). Todo lo que
 * toca el disco (qué archivo usar, si la miniatura está al día, generarla) va en segundo plano: la composición no hace
 * ninguna consulta al disco. [version] = cualquier cosa que cambie cuando la foto se re-estampa.
 */
@Composable
internal fun GeoThumbImage(store: GeoPhotoStore, m: GeoPhotoMeta, modifier: Modifier = Modifier, lado: Int = com.scannerpromax.geo.GeoThumbs.LADO, version: Any? = null) {
    val ctx = LocalContext.current
    val dir = remember { File(ctx.cacheDir, "geo_thumbs") }
    val memKey = m.id + "@" + lado
    val thumb by produceState(synchronized(thumbMem) { thumbMem[memKey] }, m, lado, version) {
        val t = thumbPermits.withPermit {
            withContext(Dispatchers.IO) { com.scannerpromax.geo.GeoThumbs.obtener(dir, thumbFile(store, m), lado) }
        }
        if (t != null) { synchronized(thumbMem) { thumbMem[memKey] = t }; value = t }
    }
    val t = thumb
    if (t == null) Box(modifier.background(MaterialTheme.ui.fill))
    else FileImage(t, modifier, maxPx = lado, cacheKey = t.path)
}

/** Igual, para un archivo cualquiera (portada de la carpeta en Inicio): sin consultas al disco en la composición. */
@Composable
internal fun GeoThumbImage(src: File, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val dir = remember { File(ctx.cacheDir, "geo_thumbs") }
    val memKey = src.path
    val thumb by produceState(synchronized(thumbMem) { thumbMem[memKey] }, src) {
        val t = thumbPermits.withPermit { withContext(Dispatchers.IO) { com.scannerpromax.geo.GeoThumbs.obtener(dir, src) } }
        if (t != null) { synchronized(thumbMem) { thumbMem[memKey] = t } }
        value = t
    }
    val t = thumb
    if (t == null) Box(modifier.background(MaterialTheme.ui.fill))
    else FileImage(t, modifier, maxPx = com.scannerpromax.geo.GeoThumbs.LADO, cacheKey = t.path)
}

internal fun fmtDateTime(ms: Long, tzId: String = TimeZone.getDefault().id): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone(tzId) }.format(Date(ms))

internal fun fmtDate(ms: Long): String = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(ms))

internal fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

/** Comparte archivos con un nombre legible (copia byte a byte en la caché: conserva EXIF/XMP). */
internal fun shareFiles(ctx: Context, container: AppContainer, files: List<Pair<File, String>>, mime: String, title: String) {
    runCatching {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val copies = files.map { (f, name) -> File(dir, name).also { f.copyTo(it, overwrite = true) } }
        ctx.startActivity(container.imageExporter.shareChooser(copies, mime, title))
    }.onFailure { toast(ctx, "No se pudo compartir: ${it.message}") }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.ui.secondaryLabel,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
internal fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .background(MaterialTheme.ui.card, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
internal fun Gap(h: Int = 8) = Spacer(Modifier.height(h.dp))

@Composable
internal fun Centered(content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().padding(24.dp)) { content() }
