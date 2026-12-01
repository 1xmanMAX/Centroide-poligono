package com.scannerpromax.ui.geo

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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

/** Pantalla de lista con cabecera grande (estilo del resto de la app). */
@Composable
internal fun GeoListScreen(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val ui = MaterialTheme.ui
    Column(Modifier.fillMaxSize().background(ui.groupedBackground).statusBarsPadding()) {
        LargeTitleHeader(title = title, onBack = onBack, subtitle = subtitle, actions = actions)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp), content = content)
        if (bottom != null) Column(
            Modifier.fillMaxWidth().background(ui.groupedBackground).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = bottom,
        )
    }
}

/** Miniatura de un archivo que cambia (re-estampado): la clave de caché incluye la fecha de modificación. */
@Composable
internal fun FileImage(file: File, modifier: Modifier = Modifier, maxPx: Int = 480, crop: Boolean = true) {
    val ctx = LocalContext.current
    val req = ImageRequest.Builder(ctx).data(file).memoryCacheKey(file.path + "@" + file.lastModified())
        .diskCachePolicy(CachePolicy.DISABLED).size(maxPx).build()
    AsyncImage(model = req, contentDescription = null, contentScale = if (crop) ContentScale.Crop else ContentScale.Fit, modifier = modifier)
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
