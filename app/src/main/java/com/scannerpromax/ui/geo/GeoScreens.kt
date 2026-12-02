@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.scannerpromax.ui.geo

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.scannerpromax.geo.ExportRange
import com.scannerpromax.geo.ExportVariant
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.geo.GeoExport
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.geo.Incidencia
import com.scannerpromax.geo.LatLonFormat
import com.scannerpromax.geo.LogoPosition
import com.scannerpromax.geo.MapState
import com.scannerpromax.geo.Partida
import com.scannerpromax.geo.StampPlacement
import com.scannerpromax.geo.StampSize
import com.scannerpromax.geo.StampTheme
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
        val list = dbs.values.sortedByDescending { it.proyecto.creadoMs }
        if (list.isEmpty()) item {
            Centered {
                Text(
                    "Crea un proyecto (obra) con sus partidas y logos. Las fotos se toman con la cámara del teléfono y se les añade " +
                        "la ubicación (UTM WGS84), la fecha y hora y un pequeño mapa.",
                    color = MaterialTheme.ui.secondaryLabel,
                )
            }
        }
        item {
            InsetGroup(header = if (list.isEmpty()) null else "Proyectos") {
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
    }.sortedByDescending { it.numero }
    val open = db.incidencias.count { it.abierta }
    GeoListScreen(
        title = p.nombre,
        subtitle = listOfNotNull(p.entidad.takeIf { it.isNotBlank() }, p.cui.takeIf { it.isNotBlank() }?.let { "CUI $it" }).joinToString(" · ").ifBlank { null },
        onBack = onBack,
        bottom = {
            Button(onClick = onCapture, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Tomar fotos") }
        },
    ) {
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
        item {
            InsetGroup {
                item { NavigationRow("Incidencias y retrasos", onIncidents, icon = AppIcons.Warning, value = if (open > 0) "$open abiertas" else "${db.incidencias.size}") }
                item { NavigationRow("Exportar ZIP (fotos + datos para IA)", { exporting = true }, icon = AppIcons.Export) }
                item { NavigationRow("Datos del proyecto, partidas y sello", onEdit, icon = AppIcons.Settings) }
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
            SectionLabel("${fotos.size} fotos")
        }
        if (fotos.isEmpty()) item { Centered { Text("Sin fotos con estos filtros.", color = MaterialTheme.ui.secondaryLabel) } }
        items(fotos.chunked(3), key = { row -> row.first().id }) { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { f -> PhotoTile(store, f, db.incidencias, Modifier.weight(1f)) { onPhoto(f.id) } }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    if (exporting) ExportDialog(container, pid, initialPeriod = per?.id) { exporting = false }
}

@Composable
private fun PhotoTile(store: GeoPhotoStore, f: GeoPhotoMeta, incs: List<Incidencia>, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.ui.card).clickable(onClick = onClick)) {
        Box {
            FileImage(thumbFile(store, f), Modifier.fillMaxWidth().aspectRatio(1f))
            if (f.sinDatos) SinDatosBadge(modifier = Modifier.align(Alignment.TopStart).padding(4.dp))
        }
        Column(Modifier.padding(6.dp)) {
            Text(f.codigo + (f.partida?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.ui.label, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(fmtDateTime(f.captureTimeMs, f.timeZoneId), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.ui.secondaryLabel, maxLines = 1)
            val inc = incs.firstOrNull { it.id == f.incidenciaId }
            if (inc != null) Text("${inc.codigo} ${f.fase?.label.orEmpty()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.ui.orange, maxLines = 1)
            if (f.mapState == MapState.OFFLINE) Text("Mapa pendiente", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.ui.secondaryLabel)
        }
    }
}

/** Exportar ZIP: periodo, copias con/sin etiqueta, copias reducidas para IA; luego compartir o guardar en Descargas. */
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
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<File, Int>?>(null) }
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
                CircularProgressIndicator(Modifier.size(28.dp)); Box(Modifier.width(12.dp)); Text("Preparando fotos y datos…")
            } else if (r != null) {
                Text("${r.second} fotos · ${r.first.length() / 1024 / 1024} MB.\nIncluye manifiesto.json y LEEME_PARA_IA.md con la instrucción para que una IA redacte el panel fotográfico.")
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
                scope.launch {
                    runCatching {
                        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                        val out = File(dir, GeoExport.safe("${p.nombre} - ${rr.nombre}", 90) + ".zip")
                        val rows = store.export(pid, rr, variant, paraIa, out)
                        result = out to rows.size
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
                TextButton(onClick = {
                    val n = GeoExport.fileName(m, db.incidencias.firstOrNull { it.id == m.incidenciaId })
                    shareFiles(ctx, container, listOf(file to n), "image/jpeg", "Compartir foto")
                }) { Text("Compartir") }
            }
        }
        item {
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

// =====================================================================================================  datos del proyecto

@Composable
internal fun GeoProjectEditScreen(container: AppContainer, pid: String, onBack: () -> Unit, onDeleted: () -> Unit) {
    val ctx = LocalContext.current
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val db = dbs[pid] ?: return
    val p = db.proyecto
    val scope = rememberCoroutineScope()
    var nombre by rememberSaveable(pid) { mutableStateOf(p.nombre) }
    var entidad by rememberSaveable(pid) { mutableStateOf(p.entidad) }
    var contratista by rememberSaveable(pid) { mutableStateOf(p.contratista) }
    var cui by rememberSaveable(pid) { mutableStateOf(p.cui) }
    var ubicacion by rememberSaveable(pid) { mutableStateOf(p.ubicacion) }
    var partidasText by rememberSaveable(pid) { mutableStateOf(p.partidas.joinToString("\n") { it.etiqueta }) }
    var confirmDelete by remember { mutableStateOf(false) }
    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch { if (!store.addLogo(pid, uri)) toast(ctx, "No se pudo leer la imagen") }
    }
    fun saveTexts() = scope.launch {
        val parts = partidasText.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val code = line.substringBefore(' ').trim()
            Partida(code, line.substringAfter(' ', "").trim())
        }.distinctBy { it.codigo }
        store.updateProject(pid) {
            it.copy(nombre = nombre.trim().ifEmpty { it.nombre }, entidad = entidad.trim(), contratista = contratista.trim(), cui = cui.trim(), ubicacion = ubicacion.trim(), partidas = parts)
        }
    }
    BackHandler { saveTexts(); onBack() }
    GeoListScreen(title = "Datos del proyecto", onBack = { saveTexts(); onBack() }) {
        item {
            SectionLabel("Obra")
            Card {
                OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre de la obra") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(entidad, { entidad = it }, label = { Text("Entidad") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(contratista, { contratista = it }, label = { Text("Contratista") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(cui, { cui = it }, label = { Text("CUI") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ubicacion, { ubicacion = it }, label = { Text("Ubicación (distrito, provincia, región)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("La ubicación se imprime en el sello cuando el teléfono no puede obtener la dirección.", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            SectionLabel("Partidas / actividades")
            Card {
                OutlinedTextField(
                    partidasText, { partidasText = it }, minLines = 4, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Una por línea: código y nombre") },
                    placeholder = { Text("02.01.03 Concreto f'c=210 en zapatas\n03.01 Encofrado y desencofrado") },
                )
                Text("Puedes pegar la lista del presupuesto. Se guardan al salir.", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            SectionLabel("Periodos (valorizaciones)")
            Card {
                p.periodos.forEach { pe ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${pe.nombre}  (${pe.desde} a ${pe.hasta})", modifier = Modifier.weight(1f))
                        TextButton(onClick = { scope.launch { store.updateProject(pid) { it.copy(periodos = it.periodos - pe) } } }) { Text("Quitar") }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val now = YearMonth.now()
                    listOf(now.minusMonths(1), now, now.plusMonths(1)).forEach { ym ->
                        OutlinedButton(onClick = { scope.launch { store.addMonth(pid, ym) } }) { Text("+ " + GeoPhotoStore.monthName(ym)) }
                    }
                }
            }
        }
        item {
            SectionLabel("Logos (en el sello)")
            Card {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    p.logos.forEach { rel ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            FileImage(File(store.projectDir(pid), rel), Modifier.size(72.dp), crop = false)
                            TextButton(onClick = { scope.launch { store.removeLogo(pid, rel) } }) { Text("Quitar") }
                        }
                    }
                }
                OutlinedButton(onClick = { pickLogo.launch("image/*") }) { Text("Añadir logo de la galería") }
            }
        }
        item {
            val st = p.stamp
            fun upd(f: (com.scannerpromax.geo.StampConfig) -> com.scannerpromax.geo.StampConfig) = scope.launch { store.updateProject(pid) { it.copy(stamp = f(it.stamp)) } }
            InsetGroup(header = "Sello visible en la foto", footer = "La foto solo muestra el mapa, la coordenada UTM, la fecha y hora, el lugar y el logo. Partida, N°, incidencia y descripciones van en los metadatos.") {
                item { ToggleRow("Mapa con el punto", st.fields.map, { v -> upd { it.copy(fields = it.fields.copy(map = v)) } }) }
                item { ToggleRow("Coordenada UTM (WGS84)", st.fields.utm, { v -> upd { it.copy(fields = it.fields.copy(utm = v)) } }) }
                item { ToggleRow("Fecha y hora", st.fields.dateTime, { v -> upd { it.copy(fields = it.fields.copy(dateTime = v)) } }) }
                item { ToggleRow("Lugar (dirección o ubicación de la obra)", st.fields.location, { v -> upd { it.copy(fields = it.fields.copy(location = v)) } }) }
                item { ToggleRow("Logo de la institución", st.fields.logos, { v -> upd { it.copy(fields = it.fields.copy(logos = v)) } }) }
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Posición", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { StampPlacement.entries.forEach { v -> FilterChip(st.placement == v, { upd { it.copy(placement = v) } }, { Text(v.label) }) } }
                Text("Tamaño", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { StampSize.entries.forEach { v -> FilterChip(st.size == v, { upd { it.copy(size = v) } }, { Text(v.label) }) } }
                Text("Colores", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { StampTheme.entries.forEach { v -> FilterChip(st.theme == v, { upd { it.copy(theme = v) } }, { Text(v.label) }) } }
                Text("Logo", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { LogoPosition.entries.forEach { v -> FilterChip(st.logoPosition == v, { upd { it.copy(logoPosition = v) } }, { Text(v.label) }) } }
                Text("Zoom del mapa: ${st.mapZoom} (${if (st.mapZoom >= 17) "calles" else "barrio"})", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { (14..19).forEach { z -> FilterChip(st.mapZoom == z, { upd { it.copy(mapZoom = z) } }, { Text("$z") }) } }
            }
        }
        item {
            Gap(16)
            TextButton(onClick = { confirmDelete = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Eliminar proyecto", color = MaterialTheme.ui.red) }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Eliminar «${p.nombre}»?") },
        text = { Text("Se borran sus ${db.fotos.size} fotos (con sello y originales) e incidencias. Exporta antes un ZIP si las necesitas.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; scope.launch { store.deleteProject(pid); onDeleted() } }) { Text("Eliminar", color = MaterialTheme.ui.red) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
}
