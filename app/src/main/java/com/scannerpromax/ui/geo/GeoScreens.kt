@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.scannerpromax.ui.geo

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.scannerpromax.di.AppContainer
import com.scannerpromax.geo.CompresionExport
import com.scannerpromax.geo.ExportRange
import com.scannerpromax.geo.ExportVariant
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.geo.GeoExport
import com.scannerpromax.geo.ResumenCompresion
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.geo.Incidencia
import com.scannerpromax.geo.LatLonFormat
import com.scannerpromax.geo.MapState
import com.scannerpromax.geo.Partida
import com.scannerpromax.geo.TipoIncidencia
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.components.InsetGroup
import com.scannerpromax.ui.components.NavigationRow
import com.scannerpromax.ui.components.RenameDialog
import com.scannerpromax.ui.components.ToggleRow
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

// =====================================================================================================  proyectos

@Composable
internal fun GeoProjectsScreen(container: AppContainer, onBack: () -> Unit, onOpen: (String) -> Unit, onEdit: (String) -> Unit) {
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val settings by store.settings.collectAsState()
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    GeoListScreen(
        title = "Foto GPS",
        subtitle = "Fotos georreferenciadas por obra para el panel fotográfico",
        onBack = onBack,
        bottom = { Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text("Nuevo proyecto / obra") } },
    ) {
        val all = dbs.values.sortedByDescending { it.proyecto.creadoMs }
        val list = all.filterNot { it.proyecto.archivado }
        val archived = all.filter { it.proyecto.archivado }
        if (all.isEmpty()) item {
            Centered {
                Text(
                    "Crea un proyecto (obra) con sus partidas y logos. Las fotos se toman con la cámara del teléfono y se les añade " +
                        "la ubicación (UTM WGS84), la fecha y hora y un pequeño mapa.",
                    color = MaterialTheme.ui.secondaryLabel,
                )
            }
        }
        if (list.isNotEmpty()) item {
            InsetGroup(header = "Proyectos") {
                list.forEach { db ->
                    val p = db.proyecto
                    val open = db.incidencias.count { it.abierta }
                    item {
                        NavigationRow(
                            title = p.nombre,
                            subtitle = listOfNotNull(
                                "${db.fotos.size} fotos",
                                db.fotos.count { it.sinDatos }.takeIf { it > 0 }?.let { "$it sin datos" },
                                if (open > 0) "$open incidencia(s) abierta(s)" else null,
                                p.cui.takeIf { it.isNotBlank() }?.let { "CUI $it" },
                            ).joinToString(" · "),
                            icon = AppIcons.Folder,
                            onClick = { store.updateSettings { it.copy(proyectoActivo = p.id) }; onOpen(p.id) },
                        )
                    }
                }
            }
        }
        if (archived.isNotEmpty()) item {
            Gap(8)
            InsetGroup(header = "Archivados", footer = "No salen al elegir proyecto para tomar fotos. Para recuperarlos: Configurar › Archivado.") {
                archived.forEach { db ->
                    item {
                        NavigationRow(
                            title = db.proyecto.nombre, subtitle = "${db.fotos.size} fotos", icon = AppIcons.Folder,
                            iconTint = MaterialTheme.ui.secondaryLabel, onClick = { onOpen(db.proyecto.id) },
                        )
                    }
                }
            }
        }
        item {
            InsetGroup(
                header = "Cámara",
                footer = "Por defecto se usa la cámara de la app con la mejora del fabricante (HDR/Auto y Noche si el teléfono las ofrece) " +
                    "y los botones «Todo normal» / «Hay un problema» y «Siguiente» sobre la imagen. «Usar la cámara del teléfono» abre la app de " +
                    "cámara del sistema para cada foto (todo su procesado, también modos que no se ofrecen a otras apps) con una pantalla " +
                    "intermedia con los mismos botones. En los dos casos se conserva el original intacto y el sello va en una copia.",
            ) {
                item { ToggleRow("Usar la cámara del teléfono", settings.camaraTelefono, { v -> store.updateSettings { it.copy(camaraTelefono = v) } }, icon = AppIcons.Camera) }
                if (settings.camaraTelefono) item { ToggleRow("Volver a abrirla tras cada foto", settings.rafaga, { v -> store.updateSettings { it.copy(rafaga = v) } }, icon = AppIcons.Bolt) }
                item { ToggleRow("Copiar la foto con sello a la galería", settings.copiarAGaleria, { v -> store.updateSettings { it.copy(copiarAGaleria = v) } }, icon = AppIcons.Gallery) }
            }
        }
        item {
            InsetGroup(
                header = "Fotos que salen del teléfono",
                footer = "En el teléfono las fotos se guardan siempre en ORIGINAL (calidad máxima) y el encuadre, el formato y el sello se " +
                    "pueden cambiar cuando quieras sin perder nada. Al exportar el ZIP o compartir una foto salen listas para el panel " +
                    "fotográfico: recortadas al formato del proyecto (Horizontal 4:3 por defecto; 16:9 u Original en Configurar del " +
                    "proyecto), reducidas como en Telegram, con el sello a esa resolución y con todos sus metadatos (GPS, fecha, descripciones).",
            ) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Compresión", fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CompresionExport.entries.forEach { c ->
                                FilterChip(settings.compresionExport == c, { store.updateSettings { it.copy(compresionExport = c) } }, { Text(c.label) })
                            }
                        }
                        Text(settings.compresionExport.detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.ui.secondaryLabel)
                    }
                }
            }
        }
    }
    if (creating) RenameDialog(
        initial = "",
        title = "Nuevo proyecto",
        label = "Nombre de la obra",
        onDismiss = { creating = false },
        onConfirm = { name ->
            scope.launch {
                val p = store.createProject(name)
                store.addMonth(p.id, YearMonth.now())
                store.updateSettings { it.copy(proyectoActivo = p.id) }
                onEdit(p.id)
            }
        },
    )
}

// =====================================================================================================  proyecto

@Composable
internal fun GeoProjectScreen(
    container: AppContainer,
    pid: String,
    onBack: () -> Unit,
    onCapture: () -> Unit,
    onPhoto: (String) -> Unit,
    onIncidents: () -> Unit,
    onEdit: () -> Unit,
    onCompleteBatch: (String) -> Unit = {},
) {
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val db = dbs[pid] ?: run { Centered { Text("Proyecto no encontrado") }; return }
    val p = db.proyecto
    var periodo by rememberSaveable { mutableStateOf<String?>(null) }
    var partida by rememberSaveable { mutableStateOf<String?>(null) }
    var incid by rememberSaveable { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val per = p.periodos.firstOrNull { it.id == periodo }
    val fotos = db.fotos.filter { f ->
        (per == null || per.contiene(f.captureTimeMs)) &&
            (partida == null || (if (partida == "") f.partida.isNullOrBlank() else f.partida == partida)) &&
            (incid == null || f.incidenciaId == incid)
    }.sortedWith(GeoExport.CRONOLOGICO.reversed()) // la más reciente primero (por la fecha de la foto, editada o no)
    val ctx = LocalContext.current
    // selección de varias fotos (mantener pulsada) para «Ajustar fecha y hora»
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var adjusting by remember { mutableStateOf(false) }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    val open = db.incidencias.count { it.abierta }
    // la carpeta ya enciende la ubicación: al pulsar «Tomar foto» el GPS suele tener posición
    rememberGeoTracker()
    LaunchedEffect(pid) { store.markUsed(pid) }
    val lotes = remember(db.fotos) { recentLotes(db.fotos) }
    GeoListScreen(
        title = p.nombre,
        subtitle = listOfNotNull(p.entidad.takeIf { it.isNotBlank() }, p.cui.takeIf { it.isNotBlank() }?.let { "CUI $it" }).joinToString(" · ").ifBlank { null },
        onBack = onBack,
        actions = { TextButton(onClick = onEdit) { Text("Configurar") } },
        bottom = {
            if (selected.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { adjusting = true }, modifier = Modifier.weight(1f)) { Text("Ajustar fecha y hora (${selected.size})") }
                OutlinedButton(onClick = { selected = emptySet() }) { Text("Cancelar") }
            } else
            // botón GRANDE: abre la cámara de ESTE proyecto al instante (sin preguntar nada)
            Button(onClick = onCapture, modifier = Modifier.fillMaxWidth().height(64.dp), shape = RoundedCornerShape(16.dp)) {
                androidx.compose.material3.Icon(AppIcons.Camera, contentDescription = null, modifier = Modifier.size(26.dp))
                Box(Modifier.width(10.dp))
                Text("Tomar foto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        },
    ) {
        item {
            // accesos rápidos de la carpeta
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickTile("Exportar ZIP", AppIcons.Export, Modifier.weight(1f)) { exporting = true }
                QuickTile(if (open > 0) "Incidencias ($open)" else "Incidencias", AppIcons.Warning, Modifier.weight(1f), onClick = onIncidents)
                QuickTile("Configurar", AppIcons.Settings, Modifier.weight(1f), onClick = onEdit)
            }
            Text(
                "Formato de las fotos: ${p.formato.label}" + if (p.formato.ratio != null) " (las verticales se recortan; el original se guarda)" else "",
                color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        item { RestampBanner(store, pid) }
        if (p.archivado) item {
            Card { Text("Proyecto archivado: no sale al elegir proyecto para tomar fotos. Recupéralo en «Configurar».", color = MaterialTheme.ui.secondaryLabel) }
        }
        val pendientes = db.lotesSinDatos()
        if (pendientes.isNotEmpty()) item {
            SectionLabel("Fotos sin datos")
            Card {
                Text(
                    "${pendientes.sumOf { it.second.size }} foto(s) en ${pendientes.size} lote(s) aún sin descripción. Complétalas para que salgan bien en el panel.",
                    color = MaterialTheme.ui.label,
                )
                pendientes.forEach { (lote, fs) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onCompleteBatch(lote.ifEmpty { "-" }) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        fs.take(4).forEach { f -> FileImage(thumbFile(store, f), Modifier.size(44.dp).clip(RoundedCornerShape(6.dp))) }
                        Column(Modifier.weight(1f)) {
                            Text("${fs.size} foto(s) · ${fmtDateTime(fs.first().captureTimeMs, fs.first().timeZoneId)}", color = MaterialTheme.ui.label, maxLines = 1)
                            if (db.lotes.firstOrNull { it.id == lote }?.problema == true) Text("Marcado: hay un problema", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.labelSmall)
                        }
                        SinDatosBadge("Completar")
                    }
                }
            }
        }
        // últimos lotes ya descritos (tocar = cambiar sus datos)
        val hechos = lotes.filter { (_, fs) -> fs.none { it.sinDatos } }.take(3)
        if (hechos.isNotEmpty()) item {
            SectionLabel("Últimos lotes")
            Card {
                hechos.forEach { (lote, fs) ->
                    val f0 = fs.first()
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onCompleteBatch(lote) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        fs.take(4).forEach { f -> FileImage(thumbFile(store, f), Modifier.size(44.dp).clip(RoundedCornerShape(6.dp))) }
                        Column(Modifier.weight(1f)) {
                            Text(f0.ref.ifBlank { f0.partida?.let { pa -> p.partida(pa)?.etiqueta ?: pa } ?: "Sin descripción" }, color = MaterialTheme.ui.label, maxLines = 1)
                            Text("${fs.size} foto(s) · ${fmtDateTime(f0.captureTimeMs, f0.timeZoneId)}", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
        }
        item {
            SectionLabel("Filtrar")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(per == null, { periodo = null }, { Text("Todo") })
                p.periodos.forEach { pe -> FilterChip(periodo == pe.id, { periodo = if (periodo == pe.id) null else pe.id }, { Text(pe.nombre) }) }
            }
            if (p.partidas.isNotEmpty()) FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(partida == null, { partida = null }, { Text("Todas las partidas") })
                p.partidas.forEach { pa -> FilterChip(partida == pa.codigo, { partida = if (partida == pa.codigo) null else pa.codigo }, { Text(pa.codigo) }) }
                FilterChip(partida == "", { partida = if (partida == "") null else "" }, { Text("Sin partida") })
            }
            if (db.incidencias.isNotEmpty()) FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                db.incidencias.forEach { i -> FilterChip(incid == i.id, { incid = if (incid == i.id) null else i.id }, { Text("${i.codigo} ${i.tipo.label}") }) }
            }
            SectionLabel("Todas las fotos · ${fotos.size}" + if (selected.isNotEmpty()) " · ${selected.size} seleccionada(s)" else "")
            if (fotos.size > 1 && selected.isEmpty()) Text(
                "Mantén pulsada una foto para seleccionar varias (p. ej. para ajustar su fecha y hora).",
                color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        if (fotos.isEmpty()) item { Centered { Text("Sin fotos con estos filtros.", color = MaterialTheme.ui.secondaryLabel) } }
        items(fotos.chunked(3), key = { row -> row.first().id }) { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { f ->
                    fun toggle() { selected = if (f.id in selected) selected - f.id else selected + f.id }
                    PhotoTile(
                        store, f, db.incidencias, Modifier.weight(1f), selected = f.id in selected,
                        onLongClick = { toggle() },
                    ) { if (selected.isNotEmpty()) toggle() else onPhoto(f.id) }
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    if (exporting) ExportDialog(container, pid, initialPeriod = per?.id) { exporting = false }
    if (adjusting) {
        val sel = db.fotos.filter { it.id in selected }
        fun run(restore: Boolean, ajuste: com.scannerpromax.geo.AjusteFecha?) {
            adjusting = false
            val ids = sel.map { it.id }
            selected = emptySet()
            // sigue aunque se salga de la pantalla (se regenera el sello de cada foto desde su original)
            store.launchBackground {
                val r = runCatching { if (restore) store.restoreDates(pid, ids) else store.editDates(pid, ids, ajuste!!) }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    r.onSuccess { toast(ctx, if (restore) "Fecha original restaurada en ${it.size} foto(s)" else "Fecha y hora ajustadas en ${it.size} foto(s)") }
                        .onFailure { toast(ctx, "Error: ${it.message}") }
                }
            }
        }
        AjustarFechaDialog(sel, onDismiss = { adjusting = false }, onApply = { run(false, it) }, onRestore = { run(true, null) })
    }
}

/** Lotes del proyecto (fotos tomadas seguidas hasta «Siguiente»), el más reciente primero. */
internal fun recentLotes(fotos: List<GeoPhotoMeta>): List<Pair<String, List<GeoPhotoMeta>>> =
    fotos.filter { it.loteId != null }.groupBy { it.loteId!! }.entries
        .sortedByDescending { e -> e.value.maxOf { it.captureTimeMs } }
        .map { it.key to it.value.sortedBy { f -> f.numero } }

/** Acceso rápido de la carpeta (icono + texto, colores del tema). */
@Composable
private fun QuickTile(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val ui = MaterialTheme.ui
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(ui.card).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        androidx.compose.material3.Icon(icon, contentDescription = null, tint = ui.accent, modifier = Modifier.size(22.dp))
        Text(text, color = ui.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun PhotoTile(
    store: GeoPhotoStore, f: GeoPhotoMeta, incs: List<Incidencia>, modifier: Modifier,
    selected: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val ui = MaterialTheme.ui
    Column(
        modifier.clip(RoundedCornerShape(8.dp)).background(if (selected) ui.accent else ui.card)
            .combinedClickable(onLongClick = onLongClick, onClick = onClick).padding(if (selected) 3.dp else 0.dp),
    ) {
        Box {
            FileImage(thumbFile(store, f), Modifier.fillMaxWidth().aspectRatio(1f))
            if (f.sinDatos) SinDatosBadge(modifier = Modifier.align(Alignment.TopStart).padding(4.dp))
            if (selected) Text(
                "✓", color = ui.onAccent, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(50)).background(ui.accent).padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        Column(Modifier.padding(6.dp)) {
            Text(f.codigo + (f.partida?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.ui.label, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                fmtDateTime(f.captureTimeMs, f.timeZoneId) + if (f.fechaEditada) " ·✎" else "",
                style = MaterialTheme.typography.labelSmall, color = if (selected) ui.onAccent else ui.secondaryLabel, maxLines = 1,
            )
            val inc = incs.firstOrNull { it.id == f.incidenciaId }
            if (inc != null) Text("${inc.codigo} ${f.fase?.label.orEmpty()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.ui.orange, maxLines = 1)
            if (f.mapState == MapState.OFFLINE) Text("Mapa pendiente", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.ui.secondaryLabel)
        }
    }
}

/** Exportar ZIP: periodo, copias con/sin etiqueta, compresión, copias reducidas para IA; luego compartir o guardar en Descargas. */
@Composable
private fun ExportDialog(container: AppContainer, pid: String, initialPeriod: String?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val store = container.geoPhotos
    val db = store.db(pid) ?: return
    val p = db.proyecto
    val scope = rememberCoroutineScope()
    var period by remember { mutableStateOf(initialPeriod ?: p.periodos.lastOrNull()?.id) }
    var custom by remember { mutableStateOf(false) }
    var desde by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1).toString()) }
    var hasta by remember { mutableStateOf(LocalDate.now().toString()) }
    var variant by remember { mutableStateOf(ExportVariant.BOTH) }
    var paraIa by remember { mutableStateOf(true) }
    // última compresión elegida (por defecto HD, como Telegram)
    var compresion by remember { mutableStateOf(store.settings.value.compresionExport) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var result by remember { mutableStateOf<Triple<File, Int, ResumenCompresion>?>(null) }
    fun range(): ExportRange? = when {
        custom -> runCatching { ExportRange("${LocalDate.parse(desde.trim())} a ${LocalDate.parse(hasta.trim())}", LocalDate.parse(desde.trim()).toEpochDay(), LocalDate.parse(hasta.trim()).toEpochDay()) }.getOrNull()
        period == null -> ExportRange.ALL
        else -> p.periodos.firstOrNull { it.id == period }?.let(ExportRange::of)
    }
    BackHandler(enabled = busy) { }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (result == null) "Exportar ZIP" else "ZIP listo") },
        text = {
            val r = result
            if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(28.dp)); Box(Modifier.width(12.dp))
                val pr = progress
                Text(
                    if (pr != null && pr.second > 0 && pr.first < pr.second) {
                        (if (compresion.comprime) "Comprimiendo fotos " else "Preparando fotos ") + "${pr.first + 1} de ${pr.second}…"
                    } else "Preparando fotos y datos…",
                )
            } else if (r != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${r.second} fotos · ZIP de ${ResumenCompresion.mb(r.first.length())}.")
                    if (r.third.archivos > 0) {
                        Text(
                            (if (compresion.comprime) "Fotos ${compresion.label}: " else "Fotos sin comprimir: ") + r.third.texto(),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text("Incluye manifiesto.json y LEEME_PARA_IA.md con la instrucción para que una IA redacte el panel fotográfico.")
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Periodo", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(!custom && period == null, { custom = false; period = null }, { Text("Todo") })
                    p.periodos.forEach { pe -> FilterChip(!custom && period == pe.id, { custom = false; period = pe.id }, { Text(pe.nombre) }) }
                    FilterChip(custom, { custom = true }, { Text("Rango…") })
                }
                if (custom) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(desde, { desde = it }, label = { Text("Desde (AAAA-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(hasta, { hasta = it }, label = { Text("Hasta") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Fotos", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportVariant.entries.forEach { v -> FilterChip(variant == v, { variant = v }, { Text(v.label) }) }
                }
                Text("Compresión", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompresionExport.entries.forEach { c -> FilterChip(compresion == c, { compresion = c }, { Text(c.label) }) }
                }
                Text(
                    when (compresion) {
                        CompresionExport.HD -> "Como Telegram HD: lado largo hasta 2560 px, JPEG 99. Conserva GPS, fecha y descripciones."
                        CompresionExport.ESTANDAR -> "Como Telegram normal: lado largo hasta 1280 px, JPEG 80. Mucho más liviano; sello legible."
                        CompresionExport.ORIGINAL -> "Las fotos tal cual están en la app (más pesado)."
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.ui.secondaryLabel,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(paraIa, { paraIa = it })
                    Text("Copias reducidas para IA (1600 px, carpeta para_ia/)")
                }
                val rr = range()
                Text(if (rr == null) "Fechas no válidas" else "${GeoExport.photosIn(db, rr).size} fotos · ${GeoExport.incidentsIn(db, rr).size} incidencias", color = MaterialTheme.ui.secondaryLabel)
            }
        },
        confirmButton = {
            val r = result
            if (r != null) TextButton(onClick = {
                shareFiles(ctx, container, listOf(r.first to r.first.name), "application/zip", "Compartir ZIP")
            }) { Text("Compartir") }
            else TextButton(enabled = !busy && range() != null, onClick = {
                val rr = range() ?: return@TextButton
                busy = true
                progress = null
                val modo = compresion
                store.updateSettings { it.copy(compresionExport = modo) }
                scope.launch {
                    runCatching {
                        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                        val out = File(dir, GeoExport.safe("${p.nombre} - ${rr.nombre}", 90) + ".zip")
                        val rows = store.export(pid, rr, variant, paraIa, out, modo) { done, total -> progress = done to total }
                        result = Triple(out, rows.size, ResumenCompresion.of(rows))
                    }.onFailure { toast(ctx, "No se pudo exportar: ${it.message}") }
                    busy = false
                }
            }) { Text("Exportar") }
        },
        dismissButton = {
            val r = result
            if (r != null) TextButton(onClick = {
                scope.launch {
                    runCatching { container.imageExporter.saveToDownloads(r.first, r.first.name, "application/zip", "zip") }
                        .onSuccess { toast(ctx, "Guardado en Descargas/EscanerProMax") }
                        .onFailure { toast(ctx, "No se pudo guardar: ${it.message}") }
                }
            }) { Text("Guardar en Descargas") }
            else TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

// =====================================================================================================  foto

@Composable
internal fun GeoPhotoScreen(container: AppContainer, pid: String, fid: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val db = dbs[pid]
    val m = db?.fotos?.firstOrNull { it.id == fid } ?: run { Centered { Text("Foto no encontrada") }; return }
    val p = db.proyecto
    val scope = rememberCoroutineScope()
    var showOriginal by rememberSaveable { mutableStateOf(false) }
    var desc by rememberSaveable(fid) { mutableStateOf(m.descripcion) }
    var ref by rememberSaveable(fid) { mutableStateOf(m.ref) }
    var prog by rememberSaveable(fid) { mutableStateOf(m.progresiva) }
    var tags by rememberSaveable(fid) { mutableStateOf(m.etiquetas.joinToString(", ")) }
    var partida by rememberSaveable(fid) { mutableStateOf(m.partida) }
    var incId by rememberSaveable(fid) { mutableStateOf(m.incidenciaId) }
    var fase by rememberSaveable(fid) { mutableStateOf(m.fase) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf(false) }
    var editingDate by remember { mutableStateOf(false) }
    val processingSet by store.processing.collectAsState()
    /** Cambia la fecha (o la restaura) y regenera el sello desde el original. */
    fun changeDate(restore: Boolean, fecha: java.time.LocalDateTime? = null) {
        busy = true
        scope.launch {
            runCatching {
                if (restore) store.restoreDates(pid, listOf(fid))
                else store.editDates(pid, listOf(fid), com.scannerpromax.geo.AjusteFecha.Fijar(fecha!!))
            }.onSuccess { toast(ctx, if (restore) "Fecha original restaurada" else "Fecha y hora actualizadas (sello incluido)") }
                .onFailure { toast(ctx, "Error: ${it.message}") }
            busy = false
        }
    }
    val dirty = m.sinDatos || desc != m.descripcion || ref != m.ref || prog != m.progresiva || tags != m.etiquetas.joinToString(", ") ||
        partida != m.partida || incId != m.incidenciaId || fase != m.fase
    fun save(restamp: Boolean) {
        busy = true
        scope.launch {
            runCatching {
                store.updatePhoto(pid, fid, restamp) {
                    it.copy(
                        descripcion = desc.trim(), ref = ref.trim(), progresiva = prog.trim(), partida = partida,
                        etiquetas = tags.split(',').map { t -> t.trim() }.filter { t -> t.isNotEmpty() },
                        incidenciaId = incId, fase = if (incId == null) null else (fase ?: FaseIncidencia.SEGUIMIENTO),
                        sinDatos = false,
                    )
                }
            }.onSuccess { toast(ctx, if (restamp) "Guardado y sello actualizado" else "Guardado en los metadatos") }
                .onFailure { toast(ctx, "Error: ${it.message}") }
            busy = false
        }
    }
    GeoListScreen(
        title = m.codigo,
        subtitle = fmtDateTime(m.captureTimeMs, m.timeZoneId),
        onBack = onBack,
        bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy && dirty, onClick = { save(false) }, modifier = Modifier.weight(1f)) { Text("Guardar") }
                OutlinedButton(enabled = !busy, onClick = { save(true) }, modifier = Modifier.weight(1f)) { Text("Guardar y re-estampar") }
            }
        },
    ) {
        item {
            val file = if (showOriginal) store.originalFile(m) else thumbFile(store, m)
            FileImage(file, Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(10.dp)).aspectRatio(4f / 3f), maxPx = 1600, crop = false)
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(!showOriginal, { showOriginal = false }, { Text("Con sello") })
                FilterChip(showOriginal, { showOriginal = true }, { Text("Original") })
                TextButton(onClick = { cropping = true }) { Text("Ajustar encuadre") }
                TextButton(enabled = !busy, onClick = {
                    // sale del teléfono: lista para el panel (recorte, compresión de Ajustes, sello a esa resolución)
                    val n = GeoExport.fileName(m, db.incidencias.firstOrNull { it.id == m.incidenciaId })
                    val stamped = !showOriginal
                    busy = true
                    scope.launch {
                        runCatching {
                            val dst = File(File(ctx.cacheDir, "share"), "foto_" + m.id + (if (stamped) "_sello" else "") + ".jpg")
                            store.sharePhoto(pid, fid, stamped, dst)
                        }.onSuccess { shareFiles(ctx, container, listOf(it to n), "image/jpeg", "Compartir foto") }
                            .onFailure { toast(ctx, "No se pudo preparar la foto: ${it.message}") }
                        busy = false
                    }
                }) { Text("Compartir") }
            }
        }
        item {
            if (fid in processingSet) Text("Preparando la foto…", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp))
            m.recorte?.let { r ->
                Text(
                    "Recorte ${m.formato?.corto ?: ""} ${if (m.recorteManual) "ajustado a mano" else "automático (centrado)"}: " +
                        "${(r.width * 100).toInt()} % × ${(r.height * 100).toInt()} % del original (que se conserva).",
                    color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            SectionLabel("Ubicación y hora")
            Card {
                val f = m.fix
                if (f == null) Text("Sin ubicación GPS") else {
                    val u = f.utm
                    Text(u.stampLine() + "  WGS84 (zona ${u.zoneHemisphere})", fontWeight = FontWeight.SemiBold)
                    Text("Lat ${LatLonFormat.decimal(f.lat)}  Lon ${LatLonFormat.decimal(f.lon)}  (${LatLonFormat.dms(f.lat, true)} ${LatLonFormat.dms(f.lon, false)})")
                    Text(listOfNotNull(
                        f.altitude?.let { "Alt. ${it.toInt()} m" }, f.accuracyM?.let { "±${it.toInt()} m" },
                        f.satellitesUsed?.let { "$it satélites" }, "Fuente: ${f.provider}", if (f.lastKnown) "última conocida" else null,
                        m.headingDeg?.let { "Rumbo ${it.toInt()}°" },
                    ).joinToString(" · "), color = MaterialTheme.ui.secondaryLabel)
                }
                Text("Fecha y hora: ${fmtDateTime(m.captureTimeMs, m.timeZoneId)} (${m.timeZoneId})")
                if (m.fechaEditada) {
                    // pequeño indicador: la fecha se editó (el sello no lo muestra; aquí y en los metadatos sí)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "fecha editada", color = MaterialTheme.ui.orange, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.ui.fill).padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                        Text(fechaRealTexto(m), color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled = !busy, onClick = { editingDate = true }) { Text("Editar fecha y hora") }
                    if (m.fechaEditada) TextButton(enabled = !busy, onClick = { changeDate(restore = true) }) { Text("Restaurar fecha original") }
                }
                m.clockDiffMs?.let { d -> if (kotlin.math.abs(d) > 30_000) Text("El reloj del teléfono difería ${d / 1000} s de la hora GPS", color = MaterialTheme.ui.orange) }
                m.address?.let { Text(it) }
                if (m.mapState == MapState.OFFLINE) Text("Se estampó sin conexión: «Guardar y re-estampar» con internet añade el mapa.", color = MaterialTheme.ui.secondaryLabel)
            }
        }
        if (m.sinDatos) item {
            Gap(8)
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                SinDatosBadge()
                Text("  Foto aún sin datos: rellénalos y pulsa Guardar.", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            SectionLabel("Datos de la obra (solo en los metadatos, no en la foto)")
            Card {
                Text("Partida", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(partida == null, { partida = null }, { Text("Sin partida") })
                    p.partidas.forEach { pa -> FilterChip(partida == pa.codigo, { partida = pa.codigo }, { Text(pa.codigo) }) }
                }
                p.partida(partida)?.nombre?.takeIf { it.isNotBlank() }?.let { Text(it, color = MaterialTheme.ui.secondaryLabel) }
                OutlinedTextField(ref, { ref = it }, label = { Text("Descripción corta / referencia") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(desc, { desc = it }, label = { Text("Descripción detallada") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(prog, { prog = it }, label = { Text("Progresiva (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tags, { tags = it }, label = { Text("Etiquetas (separadas por comas)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (db.incidencias.isNotEmpty()) {
                    Text("Incidencia", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(incId == null, { incId = null }, { Text("Ninguna") })
                        db.incidencias.forEach { i -> FilterChip(incId == i.id, { incId = i.id }, { Text("${i.codigo} ${i.tipo.label}") }) }
                    }
                    if (incId != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FaseIncidencia.entries.forEach { fa -> FilterChip(fase == fa, { fase = fa }, { Text(fa.label) }) }
                    }
                }
            }
        }
        item {
            Gap(12)
            TextButton(onClick = { confirmDelete = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Eliminar foto", color = MaterialTheme.ui.red) }
        }
    }
    if (cropping) CropDialog(store, m, onDismiss = { cropping = false })
    if (editingDate) EditarFechaDialog(m, onDismiss = { editingDate = false }) { fecha -> editingDate = false; changeDate(restore = false, fecha = fecha) }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Eliminar ${m.codigo}?") },
        text = { Text("Se borran la foto con sello y el original. Los números de las demás fotos no cambian.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; scope.launch { store.deletePhoto(pid, fid); onBack() } }) { Text("Eliminar", color = MaterialTheme.ui.red) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
}

// =====================================================================================================  incidencias

@Composable
internal fun GeoIncidentsScreen(
    container: AppContainer,
    pid: String,
    onBack: () -> Unit,
    onCapture: (String, FaseIncidencia) -> Unit,
    onPhoto: (String) -> Unit,
) {
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val db = dbs[pid] ?: return
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Incidencia?>(null) }
    GeoListScreen(
        title = "Incidencias",
        subtitle = "Problemas y retrasos de la obra (lluvia, falta de material, paralización…)",
        onBack = onBack,
        bottom = { Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text("Reportar incidencia o retraso") } },
    ) {
        val list = db.incidencias.sortedWith(compareBy<Incidencia> { !it.abierta }.thenByDescending { it.inicioMs })
        if (list.isEmpty()) item { Centered { Text("Sin incidencias.", color = MaterialTheme.ui.secondaryLabel) } }
        items(list, key = { it.id }) { i ->
            val fotos = db.fotos.filter { it.incidenciaId == i.id }.sortedBy { it.captureTimeMs }
            Gap(10)
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i.codigo} · ${i.tipo.label}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(if (i.abierta) "EN CURSO" else "CERRADA", color = if (i.abierta) MaterialTheme.ui.orange else MaterialTheme.ui.green, style = MaterialTheme.typography.labelMedium)
                }
                Text("Del ${fmtDate(i.inicioMs)} al ${i.finMs?.let(::fmtDate) ?: "—"} · ${i.dias()} día(s)")
                if (i.partidas.isNotEmpty()) Text("Partidas: " + i.partidas.joinToString(", "), color = MaterialTheme.ui.secondaryLabel)
                if (i.descripcion.isNotBlank()) Text(i.descripcion)
                if (fotos.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    fotos.take(4).forEach { f ->
                        Column(Modifier.weight(1f).clickable { onPhoto(f.id) }) {
                            FileImage(store.stampedFile(f), Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)))
                            Text("${f.codigo} ${f.fase?.label.orEmpty()}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    repeat(4 - minOf(4, fotos.size)) { Box(Modifier.weight(1f)) }
                }
                if (fotos.size > 4) Text("+${fotos.size - 4} fotos más", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (i.abierta) {
                        val hasStart = fotos.any { it.fase == FaseIncidencia.INICIO }
                        OutlinedButton(onClick = { onCapture(i.id, if (hasStart) FaseIncidencia.SEGUIMIENTO else FaseIncidencia.INICIO) }) {
                            Text(if (hasStart) "Foto de seguimiento" else "Foto de INICIO")
                        }
                        // la fase FIN del lote cierra la incidencia al guardar sus datos
                        OutlinedButton(onClick = { onCapture(i.id, FaseIncidencia.FIN) }) { Text("Cerrar con foto FIN") }
                        TextButton(onClick = { scope.launch { store.updateIncident(pid, i.id) { it.copy(finMs = System.currentTimeMillis()) } } }) { Text("Cerrar sin foto") }
                    } else {
                        TextButton(onClick = { scope.launch { store.updateIncident(pid, i.id) { it.copy(finMs = null) } } }) { Text("Reabrir") }
                    }
                    TextButton(onClick = { editing = i }) { Text("Editar") }
                }
            }
        }
    }
    if (creating || editing != null) IncidentDialog(
        partidas = db.proyecto.partidas,
        initial = editing,
        onDismiss = { creating = false; editing = null },
        onSave = { tipo, parts, desc, startNow, takePhoto ->
            val ed = editing
            creating = false; editing = null
            scope.launch {
                if (ed != null) store.updateIncident(pid, ed.id) { it.copy(tipo = tipo, partidas = parts, descripcion = desc) }
                else {
                    val inc = store.createIncident(pid, tipo, parts, desc, startNow)
                    if (takePhoto) onCapture(inc.id, FaseIncidencia.INICIO)
                }
            }
        },
    )
}

@Composable
private fun IncidentDialog(
    partidas: List<Partida>,
    initial: Incidencia?,
    onDismiss: () -> Unit,
    onSave: (TipoIncidencia, List<String>, String, Long, Boolean) -> Unit,
) {
    var tipo by remember { mutableStateOf(initial?.tipo ?: TipoIncidencia.LLUVIA) }
    var parts by remember { mutableStateOf(initial?.partidas?.toSet() ?: emptySet()) }
    var desc by remember { mutableStateOf(initial?.descripcion.orEmpty()) }
    var daysAgo by remember { mutableStateOf("0") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nueva incidencia" else "Editar ${initial.codigo}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Tipo", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TipoIncidencia.entries.forEach { t -> FilterChip(tipo == t, { tipo = t }, { Text(t.label) }) }
                }
                if (partidas.isNotEmpty()) {
                    Text("Partidas afectadas", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        partidas.forEach { pa -> FilterChip(pa.codigo in parts, { parts = if (pa.codigo in parts) parts - pa.codigo else parts + pa.codigo }, { Text(pa.codigo) }) }
                    }
                }
                OutlinedTextField(desc, { desc = it }, label = { Text("Descripción") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                if (initial == null) OutlinedTextField(
                    daysAgo, { daysAgo = it.filter(Char::isDigit).take(3) }, label = { Text("Empezó hace (días; 0 = hoy)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val start = System.currentTimeMillis() - (daysAgo.toLongOrNull() ?: 0L) * 86_400_000L
                onSave(tipo, partidas.map { it.codigo }.filter { it in parts }, desc.trim(), start, initial == null)
            }) { Text(if (initial == null) "Guardar y foto de INICIO" else "Guardar") }
        },
        dismissButton = {
            if (initial == null) TextButton(onClick = {
                val start = System.currentTimeMillis() - (daysAgo.toLongOrNull() ?: 0L) * 86_400_000L
                onSave(tipo, partidas.map { it.codigo }.filter { it in parts }, desc.trim(), start, false)
            }) { Text("Guardar sin foto") } else TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

