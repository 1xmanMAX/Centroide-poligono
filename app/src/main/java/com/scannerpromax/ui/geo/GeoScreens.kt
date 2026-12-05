@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.scannerpromax.ui.geo

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import com.scannerpromax.geo.Etiquetas
import com.scannerpromax.ui.theme.LocalPerf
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
                footer = "Por defecto se usa la cámara sencilla de la app (calidad máxima, HDR/Auto y Noche del fabricante si el teléfono las " +
                    "ofrece). Su botón «Cámara del teléfono» abre la app de cámara del sistema para una foto difícil (todo su procesado: HDR, " +
                    "noche, IA) y la añade al lote. «Usar siempre la cámara del teléfono» la abre directamente cada vez. En los dos casos se " +
                    "conserva el original intacto y el sello va en una copia. Si hubo un problema, se marca después, en los datos del lote.",
            ) {
                item { ToggleRow("Usar siempre la cámara del teléfono", settings.camaraTelefono, { v -> store.updateSettings { it.copy(camaraTelefono = v) } }, icon = AppIcons.Camera) }
                if (settings.camaraTelefono) item { ToggleRow("Volver a abrirla tras cada foto", settings.rafaga, { v -> store.updateSettings { it.copy(rafaga = v) } }, icon = AppIcons.Bolt) }
                item { ToggleRow("Copiar la foto con sello a la galería", settings.copiarAGaleria, { v -> store.updateSettings { it.copy(copiarAGaleria = v) } }, icon = AppIcons.Gallery) }
            }
        }
        item {
            InsetGroup(
                header = "Cámara: opciones avanzadas",
                footer = "La cámara de la app usa siempre la calidad máxima y el modo automático o noche del fabricante según la luz. " +
                    "Aquí puedes forzar el modo noche o ver el sello encima de la imagen al encuadrar.",
            ) {
                item { ToggleRow("Forzar el modo noche", settings.nocheForzada, { v -> store.updateSettings { it.copy(nocheForzada = v) } }, icon = AppIcons.Bolt) }
                item { ToggleRow("Ver el sello en la cámara", settings.selloEnCamara, { v -> store.updateSettings { it.copy(selloEnCamara = v) } }, icon = AppIcons.Gallery) }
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

private val FiltrosSaver = listSaver<FiltrosGaleria, Any?>(
    save = { listOf(it.periodo, it.partida, it.incidencia, it.soloProblema, it.soloSinDatos) },
    restore = { l -> FiltrosGaleria(l[0] as String?, l[1] as String?, l[2] as String?, l[3] as Boolean, l[4] as Boolean) },
)

/**
 * Carpeta de una obra: «Tomar foto» grande abajo; arriba ⋮ (Exportar ZIP, Incidencias, Etiquetas…, Filtrar,
 * Configurar proyecto); pestañas en píldora («Todo» + etiquetas activas); filtros extra plegables; cuadrícula densa
 * de miniaturas cuadradas (estilo Telegram, la más reciente primero, por meses) con zoom por pellizco (3–9
 * columnas, se recuerda) y botón de desplazamiento rápido ▲▼. Tocar = visor; mantener pulsado = selección múltiple
 * («Etiquetar (n)», «Fecha y hora»).
 */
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
    onEtiquetas: () -> Unit = {},
) {
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val settings by store.settings.collectAsState()
    val db = dbs[pid] ?: run { Centered { Text("Proyecto no encontrado") }; return }
    val p = db.proyecto
    val ui = MaterialTheme.ui
    val perf = LocalPerf.current
    val scope = rememberCoroutineScope()
    var filtrosRaw by rememberSaveable(stateSaver = FiltrosSaver) { mutableStateOf(FiltrosGaleria()) }
    val filtros = filtrosRaw.validos(p.periodos.map { it.id }, p.partidas.map { it.codigo }, db.incidencias.map { it.id })
    var verFiltros by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    val pestana = pestanaValida(settings.pestanaGaleria[pid], p.etiquetas)
    fun elegirPestana(e: String?) = store.updateSettings { s -> s.copy(pestanaGaleria = if (e == null) s.pestanaGaleria - pid else s.pestanaGaleria + (pid to e)) }
    val activas = Etiquetas.activas(p.etiquetas).map { it.nombre }
    val fotos = remember(db, pestana, filtros) { fotosGaleria(db, pestana, filtros) }
    val contadores = remember(db, filtros, activas) { contadoresPestanas(db, activas, filtros) }
    val ctx = LocalContext.current
    // selección de varias fotos (mantener pulsada): «Etiquetar (n)» y «Fecha y hora»
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var adjusting by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var nuevaEtiqueta by remember { mutableStateOf(false) }
    var renombrando by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    val open = db.incidencias.count { it.abierta }
    // la carpeta ya enciende la ubicación: al pulsar «Tomar foto» el GPS suele tener posición
    rememberGeoTracker()
    LaunchedEffect(pid) { store.markUsed(pid) }

    // zoom de la cuadrícula: pellizcar cambia las columnas (se recuerda en los ajustes)
    var cols by remember { mutableIntStateOf(GaleriaColumnas.clamp(settings.columnasGaleria)) }
    val pinch = remember { PinchColumnas(cols) }
    val escala = remember { Animatable(1f) }
    var pivotX by remember { mutableFloatStateOf(0.5f) }
    var anchoLista by remember { mutableIntStateOf(1) }
    val listState = rememberLazyListState()

    GeoListScreen(
        title = p.nombre,
        subtitle = listOfNotNull(p.entidad.takeIf { it.isNotBlank() }, p.cui.takeIf { it.isNotBlank() }?.let { "CUI $it" }).joinToString(" · ").ifBlank { null },
        onBack = onBack,
        actions = {
            Box {
                IconButton(onClick = { menu = true }) {
                    Box {
                        Icon(Icons.Default.MoreVert, contentDescription = "Más opciones", tint = ui.accent)
                        // punto: hay filtros puestos con la barra plegada
                        if (filtros.activo && !verFiltros) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(ui.orange))
                    }
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = ui.elevated) {
                    MenuEntrada("Exportar ZIP", AppIcons.Export) { menu = false; exporting = true }
                    MenuEntrada(if (open > 0) "Incidencias ($open abierta${if (open > 1) "s" else ""})" else "Incidencias", AppIcons.Warning) { menu = false; onIncidents() }
                    MenuEntrada("Etiquetas…", Icons.AutoMirrored.Outlined.Label) { menu = false; onEtiquetas() }
                    MenuEntrada(
                        if (verFiltros) "Ocultar filtros" else if (filtros.activo) "Mostrar filtros (${filtros.cuantos} activo${if (filtros.cuantos > 1) "s" else ""})" else "Mostrar filtros",
                        Icons.Outlined.FilterList,
                    ) { menu = false; verFiltros = !verFiltros }
                    MenuEntrada("Configurar proyecto", AppIcons.Settings) { menu = false; onEdit() }
                }
            }
        },
        bottom = {
            if (selected.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { tagging = true }, modifier = Modifier.weight(1f)) { Text("Etiquetar (${selected.size})", maxLines = 1) }
                OutlinedButton(onClick = { adjusting = true }, modifier = Modifier.weight(1f)) { Text("Fecha y hora", maxLines = 1) }
                IconButton(onClick = { selected = emptySet() }) { Icon(AppIcons.Close, contentDescription = "Cancelar selección", tint = ui.secondaryLabel) }
            } else
            // botón GRANDE: abre la cámara de ESTE proyecto al instante (sin preguntar nada)
            Button(onClick = onCapture, modifier = Modifier.fillMaxWidth().height(64.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(AppIcons.Camera, contentDescription = null, modifier = Modifier.size(26.dp))
                Box(Modifier.width(10.dp))
                Text("Tomar foto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        },
        listState = listState,
        listModifier = Modifier.onSizeChanged { anchoLista = it.width.coerceAtLeast(1) }.pellizcoColumnas(
            onPinch = { z, c ->
                pivotX = (c.x / anchoLista).coerceIn(0f, 1f)
                if (pinch.pellizco(z)) {
                    cols = pinch.columnas
                    store.updateSettings { it.copy(columnasGaleria = pinch.columnas) }
                }
                scope.launch { escala.snapTo(pinch.escala) }
            },
            onEnd = { pinch.soltar(); scope.launch { escala.animateTo(1f) } },
        ),
        overlay = {
            val desplazable = listState.canScrollForward || listState.canScrollBackward
            if (desplazable && fotos.size > cols * 6) FastScrollButton(
                onTop = { scope.launch { listState.animateScrollToItem(0) } },
                onBottom = { scope.launch { listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) } },
                onDrag = { dy -> listState.dispatchRawDelta(dy * 6f) },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp),
            )
        },
    ) {
        item(key = "pestanas") {
            PestanasEtiquetas(
                pestanas = activas, contadores = contadores, seleccion = pestana,
                onSelect = { elegirPestana(it) },
                onRenombrar = { renombrando = it },
                onArchivar = { e -> scope.launch { store.archiveEtiqueta(pid, e, true) }; toast(ctx, "#$e archivada: sus fotos siguen en Todo") },
                onNueva = { nuevaEtiqueta = true },
            )
        }
        item(key = "filtros") {
            AnimatedVisibility(verFiltros, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                FiltrosBar(p, db.incidencias, filtros) { filtrosRaw = it }
            }
            if (!verFiltros && filtros.activo) Row(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                // con la barra plegada, que se vea que hay filtros (si no, faltan fotos sin explicación)
                InputChip(
                    selected = true,
                    onClick = { filtrosRaw = filtros.limpiar() },
                    label = { Text(if (filtros.cuantos > 1) "${filtros.cuantos} filtros activos" else "Filtro activo") },
                    trailingIcon = { Icon(AppIcons.Close, contentDescription = "Quitar filtros", modifier = Modifier.size(16.dp)) },
                )
            }
        }
        item(key = "aviso") { RestampBanner(store, pid) }
        if (p.archivado) item(key = "archivado") {
            Card { Text("Proyecto archivado: no sale al elegir proyecto para tomar fotos. Recupéralo en «Configurar».", color = ui.secondaryLabel) }
        }
        val pendientes = db.lotesSinDatos()
        if (pendientes.isNotEmpty()) item(key = "pendientes") {
            SectionLabel("Fotos sin datos")
            Card {
                Text(
                    "${pendientes.sumOf { it.second.size }} foto(s) en ${pendientes.size} lote(s) aún sin descripción. Complétalas para que salgan bien en el panel.",
                    color = ui.label,
                )
                pendientes.forEach { (lote, fs) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onCompleteBatch(lote.ifEmpty { "-" }) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        fs.take(4).forEach { f -> GeoThumbImage(thumbFile(store, f), Modifier.size(44.dp).clip(RoundedCornerShape(6.dp))) }
                        Column(Modifier.weight(1f)) {
                            Text("${fs.size} foto(s) · ${fmtDateTime(fs.first().captureTimeMs, fs.first().timeZoneId)}", color = ui.label, maxLines = 1)
                            if (db.lotes.firstOrNull { it.id == lote }?.problema == true) Text("Marcado: hay un problema", color = ui.secondaryLabel, style = MaterialTheme.typography.labelSmall)
                        }
                        SinDatosBadge("Completar")
                    }
                }
            }
            Gap(6)
        }
        if (selected.isNotEmpty()) item(key = "sel") {
            Text("${selected.size} seleccionada(s)", color = ui.secondaryLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        if (fotos.isEmpty()) item(key = "vacio") {
            Centered { Text(if (db.fotos.isEmpty()) "Aún no hay fotos: pulsa «Tomar foto»." else "Sin fotos con esta pestaña o estos filtros.", color = ui.secondaryLabel) }
        }
        // cuadrícula densa por meses (cabecera pegajosa), la más reciente primero
        for ((mes, fs) in porMes(fotos)) {
            stickyHeader(key = "m_$mes") {
                Text(
                    mes, color = ui.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().background(ui.groupedBackground).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            items(fs.chunked(cols), key = { row -> "$cols:" + row.first().id }) { row ->
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (perf.reduceMotion) Modifier else Modifier.animateItem(fadeInSpec = tween(180), fadeOutSpec = tween(120)))
                        .graphicsLayer {
                            val e = escala.value
                            scaleX = e; scaleY = e
                            transformOrigin = TransformOrigin(pivotX, 0.5f)
                        }
                        .padding(bottom = 1.5.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                ) {
                    row.forEach { f ->
                        fun toggle() { selected = if (f.id in selected) selected - f.id else selected + f.id }
                        GridTile(store, f, cols, Modifier.weight(1f), selected = f.id in selected, onLongClick = { toggle() }) {
                            if (selected.isNotEmpty()) toggle()
                            else { VisorOrden.fijar(pid, fotos.map { it.id }); onPhoto(f.id) }
                        }
                    }
                    repeat(cols - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (exporting) ExportDialog(container, pid, initialPeriod = filtros.periodo) { exporting = false }
    if (tagging) EtiquetarDialog(selected.size, p.etiquetas, onDismiss = { tagging = false }) { poner, quitar ->
        tagging = false
        val ids = selected.toList()
        selected = emptySet()
        store.launchBackground {
            val r = runCatching { store.tagPhotos(pid, ids, poner, quitar) }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                r.onSuccess { toast(ctx, "Etiquetas cambiadas en $it foto(s)") }.onFailure { toast(ctx, "Error: ${it.message}") }
            }
        }
    }
    if (nuevaEtiqueta) EtiquetaNombreDialog("Nueva etiqueta", p.etiquetas, onDismiss = { nuevaEtiqueta = false }) { e ->
        nuevaEtiqueta = false; scope.launch { store.createEtiqueta(pid, e) }
    }
    renombrando?.let { viejo ->
        EtiquetaNombreDialog("Renombrar «$viejo»", p.etiquetas, inicial = viejo, excepto = viejo, onDismiss = { renombrando = null }) { e ->
            renombrando = null
            if (pestana != null && Etiquetas.clave(pestana) == Etiquetas.clave(viejo)) elegirPestana(e)
            store.launchBackground { store.renameEtiqueta(pid, viejo, e) }
        }
    }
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

/** Entrada del menú ⋮ (icono de acento, texto del tema). */
@Composable
internal fun MenuEntrada(texto: String, icon: ImageVector, onClick: () -> Unit) {
    val ui = MaterialTheme.ui
    DropdownMenuItem(
        text = { Text(texto, color = ui.label) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = ui.accent, modifier = Modifier.size(22.dp)) },
        onClick = onClick,
    )
}

/** Filtros extra (plegables desde ⋮): periodo, partida, incidencia, con problema, sin datos. */
@Composable
private fun FiltrosBar(p: com.scannerpromax.geo.Proyecto, incs: List<Incidencia>, f: FiltrosGaleria, onChange: (FiltrosGaleria) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(f.periodo == null, { onChange(f.copy(periodo = null)) }, { Text("Todo el tiempo") })
            p.periodos.forEach { pe -> FilterChip(f.periodo == pe.id, { onChange(f.copy(periodo = if (f.periodo == pe.id) null else pe.id)) }, { Text(pe.nombre) }) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(f.soloProblema, { onChange(f.copy(soloProblema = !f.soloProblema)) }, { Text("Con problema") })
            FilterChip(f.soloSinDatos, { onChange(f.copy(soloSinDatos = !f.soloSinDatos)) }, { Text("Sin datos") })
        }
        if (p.partidas.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(f.partida == null, { onChange(f.copy(partida = null)) }, { Text("Todas las partidas") })
            p.partidas.forEach { pa -> FilterChip(f.partida == pa.codigo, { onChange(f.copy(partida = if (f.partida == pa.codigo) null else pa.codigo)) }, { Text(pa.codigo) }) }
            FilterChip(f.partida == "", { onChange(f.copy(partida = if (f.partida == "") null else "")) }, { Text("Sin partida") })
        }
        if (incs.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            incs.forEach { i -> FilterChip(f.incidencia == i.id, { onChange(f.copy(incidencia = if (f.incidencia == i.id) null else i.id)) }, { Text("${i.codigo} ${i.tipo.label}") }) }
        }
        if (f.activo) TextButton(onClick = { onChange(f.limpiar()) }) { Text("Quitar filtros") }
    }
}

/** Botón flotante pequeño y semitransparente ▲▼: toque = ir arriba/abajo; arrastrar = desplazamiento rápido. */
@Composable
private fun FastScrollButton(onTop: () -> Unit, onBottom: () -> Unit, onDrag: (Float) -> Unit, modifier: Modifier = Modifier) {
    val ui = MaterialTheme.ui
    Column(
        modifier.clip(RoundedCornerShape(50)).background(ui.elevated.copy(alpha = 0.82f))
            .draggable(rememberDraggableState { onDrag(it) }, Orientation.Vertical),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("▲", color = ui.label, modifier = Modifier.clickable(onClickLabel = "Ir arriba", onClick = onTop).padding(horizontal = 10.dp, vertical = 8.dp))
        Text("▼", color = ui.label, modifier = Modifier.clickable(onClickLabel = "Ir abajo", onClick = onBottom).padding(horizontal = 10.dp, vertical = 8.dp))
    }
}

/** Lotes del proyecto (fotos tomadas seguidas hasta «Siguiente»), el más reciente primero. */
internal fun recentLotes(fotos: List<GeoPhotoMeta>): List<Pair<String, List<GeoPhotoMeta>>> =
    fotos.filter { it.loteId != null }.groupBy { it.loteId!! }.entries
        .sortedByDescending { e -> e.value.maxOf { it.captureTimeMs } }
        .map { it.key to it.value.sortedBy { f -> f.numero } }

/**
 * Miniatura cuadrada de la cuadrícula densa (recortada al centro, sin textos). Encima solo indicadores mínimos:
 * incidencia/problema (naranja), fecha editada (✎) y «sin datos» (punto naranja). Seleccionada: borde y ✓ de acento.
 */
@Composable
private fun GridTile(
    store: GeoPhotoStore, f: GeoPhotoMeta, cols: Int, modifier: Modifier,
    selected: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val ui = MaterialTheme.ui
    val small = GaleriaColumnas.compacta(cols)
    Box(modifier.aspectRatio(1f).combinedClickable(onLongClick = onLongClick, onClick = onClick)) {
        GeoThumbImage(thumbFile(store, f), Modifier.fillMaxSize().then(if (selected) Modifier.padding(4.dp).clip(RoundedCornerShape(6.dp)) else Modifier))
        val marcas = buildList {
            if (f.incidenciaId != null) add("⚠")
            if (f.fechaEditada && !small) add("✎")
        }
        if (marcas.isNotEmpty()) Text(
            marcas.joinToString(" "), color = if (f.incidenciaId != null) ProblemOrange else Color.White,
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomStart).padding(3.dp).clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 4.dp),
        )
        if (f.sinDatos) Box(
            Modifier.align(Alignment.TopStart).padding(4.dp).size(if (small) 7.dp else 10.dp).clip(CircleShape).background(ProblemOrange),
        )
        if (selected) Box(Modifier.matchParentSize().border(2.dp, ui.accent))
        if (selected) Text(
            "✓", color = ui.onAccent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).clip(CircleShape).background(ui.accent).padding(horizontal = 6.dp, vertical = 1.dp),
        )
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

