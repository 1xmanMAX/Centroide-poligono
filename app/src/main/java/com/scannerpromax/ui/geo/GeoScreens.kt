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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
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
import androidx.compose.foundation.layout.Spacer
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
import com.scannerpromax.geo.ayuda
import com.scannerpromax.geo.corto
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.geo.GeoExport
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
                    "Crea una obra con solo el nombre (partidas y logos se completan después). Las fotos se toman con la cámara de " +
                        "la app y llevan la ubicación (UTM WGS84), la fecha y hora y un pequeño mapa.",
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
                                if (open > 0) (if (open == 1) "1 incidencia abierta" else "$open incidencias abiertas") else null,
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
                        // mismo segmentado que la hoja «Exportar» (la elegida rellena de acento, legible en oscuro)
                        SegmentosExport(CompresionExport.entries, settings.compresionExport, { it.corto }, { c -> store.updateSettings { it.copy(compresionExport = c) } })
                        Text(settings.compresionExport.ayuda + " · " + settings.compresionExport.detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.ui.secondaryLabel)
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
 * con barra de acciones («Compartir (n)», «Exportar (n)», «Etiquetar (n)», «Fecha y hora»).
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
    val processing by store.processing.collectAsState()
    val ocultas by store.ocultas.collectAsState()
    val db = dbs[pid] ?: run { Centered { Text("Proyecto no encontrado") }; return }
    val p = db.proyecto
    val ui = MaterialTheme.ui
    val perf = LocalPerf.current
    val scope = rememberCoroutineScope()
    var filtrosRaw by rememberSaveable(stateSaver = FiltrosSaver) { mutableStateOf(FiltrosGaleria()) }
    val filtros = filtrosRaw.validos(p.periodos.map { it.id }, p.partidas.map { it.codigo }, db.incidencias.map { it.id })
    var verFiltros by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    // hoja «Exportar»: null = cerrada; lista = fotos seleccionadas (vacía = desde ⋮, sin selección)
    var exportando by remember { mutableStateOf<List<String>?>(null) }
    var compartiendo by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val pestana = pestanaValida(settings.pestanaGaleria[pid], p.etiquetas)
    fun elegirPestana(e: String?) = store.updateSettings { s -> s.copy(pestanaGaleria = if (e == null) s.pestanaGaleria - pid else s.pestanaGaleria + (pid to e)) }
    val activas = Etiquetas.activas(p.etiquetas).map { it.nombre }
    val fotos = remember(db, pestana, filtros, ocultas) { fotosGaleria(db, pestana, filtros).filterNot { it.id in ocultas } }
    val contadores = remember(db, filtros, activas) { contadoresPestanas(db, activas, filtros) }
    val ctx = LocalContext.current
    // selección de varias fotos (mantener pulsada): «Etiquetar (n)» y «Fecha y hora»
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var adjusting by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var nuevaEtiqueta by remember { mutableStateOf(false) }
    var renombrando by remember { mutableStateOf<String?>(null) }
    var borrando by remember { mutableStateOf(false) }
    /** Últimas fotos eliminadas (para «Deshacer»). */
    var deshacer by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(deshacer) { if (deshacer != null) { kotlinx.coroutines.delay(5_500); deshacer = null } }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    val open = db.incidencias.count { it.abierta }
    // la carpeta enciende la ubicación UN RATO: al pulsar «Tomar foto» el GPS suele tener posición
    rememberGeoTracker(calentarMs = 120_000L)
    LaunchedEffect(pid) { store.markUsed(pid); store.recoverPending() }

    // zoom de la cuadrícula: pellizcar cambia la preferencia (se recuerda); las columnas reales dependen del ancho
    var pref by remember { mutableIntStateOf(GaleriaColumnas.clamp(settings.columnasGaleria)) }
    val pinch = remember { PinchColumnas(pref) }
    val escala = remember { Animatable(1f) }
    var pivotX by remember { mutableFloatStateOf(0.5f) }
    var anchoLista by remember { mutableIntStateOf(1) }
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val anchoDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat()
        .let { conf -> if (anchoLista > 1) anchoLista / densidad.density else conf }
    val cols = GaleriaColumnas.porAncho(anchoDp, pref)
    val ladoMini = com.scannerpromax.geo.GeoThumbs.ladoPara(anchoLista / cols.coerceAtLeast(1))
    val listState = rememberLazyListState()

    /**
     * «Compartir (n)»: las fotos elegidas listas para el panel (sello, recorte y compresión de Ajustes), como varias
     * imágenes (ACTION_SEND_MULTIPLE), sin ZIP.
     */
    fun compartirSeleccion(ids: Set<String>) {
        if (compartiendo != null) return
        val sel = db.fotos.filter { it.id in ids }.sortedWith(GeoExport.CRONOLOGICO)
        if (sel.isEmpty()) return
        compartiendo = 0 to sel.size
        scope.launch {
            runCatching {
                val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                sel.mapIndexed { i, m ->
                    compartiendo = i to sel.size
                    val dst = File(dir, "foto_" + m.id + "_sello.jpg")
                    store.sharePhoto(pid, m.id, true, dst)
                    dst to GeoExport.fileName(m, db.incidencias.firstOrNull { it.id == m.incidenciaId })
                }
            }.onSuccess { shareFiles(ctx, container, it, "image/jpeg", if (it.size == 1) "Compartir foto" else "Compartir ${it.size} fotos") }
                .onFailure { toast(ctx, "No se pudieron preparar las fotos: ${it.message}") }
            compartiendo = null
        }
    }

    val pocaAltura = com.scannerpromax.ui.components.windowSize().isCompactHeight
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
                    MenuEntrada("Exportar…", AppIcons.Export) { menu = false; exportando = emptyList() }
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
            if (selected.isNotEmpty()) SeleccionBar(
                n = selected.size,
                onCompartir = { compartirSeleccion(selected) },
                onExportar = { exportando = db.fotos.filter { it.id in selected }.sortedWith(GeoExport.CRONOLOGICO).map { it.id } },
                onEtiquetar = { tagging = true },
                onFecha = { adjusting = true },
                onCancelar = { selected = emptySet() },
                compartiendo = compartiendo,
                onEliminar = { borrando = true },
                onTodo = { selected = if (selected.size >= fotos.size) emptySet() else fotos.map { it.id }.toSet() },
                todo = selected.size >= fotos.size && fotos.isNotEmpty(),
            ) else
            // botón GRANDE: abre la cámara de ESTE proyecto al instante (sin preguntar nada)
            Button(onClick = onCapture, modifier = Modifier.fillMaxWidth().height(if (com.scannerpromax.ui.components.windowSize().isCompactHeight) 50.dp else 64.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(AppIcons.Camera, contentDescription = null, modifier = Modifier.size(26.dp))
                Box(Modifier.width(10.dp))
                Text("Tomar foto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        },
        listState = listState,
        maxWidth = com.scannerpromax.ui.components.GridMaxWidth,
        listModifier = Modifier.onSizeChanged { anchoLista = it.width.coerceAtLeast(1) }.pellizcoColumnas(
            onPinch = { z, c ->
                pivotX = (c.x / anchoLista).coerceIn(0f, 1f)
                if (pinch.pellizco(z)) {
                    pref = pinch.columnas
                    store.updateSettings { it.copy(columnasGaleria = pinch.columnas) }
                }
                scope.launch { escala.snapTo(pinch.escala) }
            },
            onEnd = { pinch.soltar(); scope.launch { escala.animateTo(1f) } },
        ),
        overlay = {
            deshacer?.let { ids ->
                UndoBar(
                    if (ids.size == 1) "Foto eliminada" else "${ids.size} fotos eliminadas",
                    onUndo = { store.deshacerBorrado(ids); deshacer = null },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                )
            }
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
        if (pendientes.isNotEmpty() && pocaAltura) item(key = "pendientes") {
            // Móvil en horizontal: una sola línea «N fotos sin descripción · Completar» (la tarjeta completa llenaba
            // la pantalla y no dejaba ver la galería). «Completar» abre el primer lote.
            val n = pendientes.sumOf { it.second.size }
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp)).background(ui.card)
                    .clickable(onClickLabel = "Completar los datos") { onCompleteBatch(pendientes.first().first.ifEmpty { "-" }) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(ProblemOrange))
                Spacer(Modifier.width(10.dp))
                Text(
                    "${fotosTxt(n)} sin descripción" + if (pendientes.size > 1) " en ${pendientes.size} lotes" else "",
                    color = ui.label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                SinDatosBadge("Completar")
            }
        }
        if (pendientes.isNotEmpty() && !pocaAltura) item(key = "pendientes") {
            SectionLabel("Fotos sin datos")
            Card {
                Text(
                    "${fotosTxt(pendientes.sumOf { it.second.size })} en ${if (pendientes.size == 1) "1 lote" else "${pendientes.size} lotes"} aún sin descripción. Complétalas para que salgan bien en el panel.",
                    color = ui.label,
                )
                pendientes.forEach { (lote, fs) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onCompleteBatch(lote.ifEmpty { "-" }) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        fs.take(4).forEach { f -> GeoThumbImage(store, f, Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)), version = f.id in processing) }
                        Column(Modifier.weight(1f)) {
                            // Fecha en su propia línea: en una sola, «3 fotos · 13/12/2026 03:08» se cortaba en «3 fotos ·».
                            Text(fotosTxt(fs.size), color = ui.label, maxLines = 1)
                            Text(fmtDateTime(fs.first().captureTimeMs, fs.first().timeZoneId), color = ui.secondaryLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (db.lotes.firstOrNull { it.id == lote }?.problema == true) Text("Marcado: hay un problema", color = ui.secondaryLabel, style = MaterialTheme.typography.labelSmall)
                        }
                        SinDatosBadge("Completar")
                    }
                }
            }
            Gap(6)
        }
        if (fotos.isEmpty()) item(key = "vacio") {
            Centered { Text(if (db.fotos.isEmpty()) "Aún no hay fotos: pulsa «Tomar foto»." else "Sin fotos con esta pestaña o estos filtros.", color = ui.secondaryLabel) }
        }
        // cuadrícula densa por meses (cabecera pegajosa), la más reciente primero
        for ((mes, fs) in porMes(fotos)) {
            stickyHeader(key = "m_$mes") {
                // con selección: tocar el mes selecciona (o quita) todas sus fotos
                val idsMes = fs.map { it.id }
                val todoMes = selected.isNotEmpty() && selected.containsAll(idsMes)
                Row(
                    Modifier.fillMaxWidth().background(ui.groupedBackground)
                        .then(if (selected.isNotEmpty()) Modifier.clickable(onClickLabel = "Seleccionar el mes") {
                            selected = if (todoMes) selected - idsMes.toSet() else selected + idsMes
                        } else Modifier)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(mes, color = ui.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (selected.isNotEmpty()) Text(if (todoMes) "Quitar el mes" else "Seleccionar el mes", color = ui.accent, style = MaterialTheme.typography.labelMedium)
                }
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
                        GridTile(store, f, cols, Modifier.weight(1f), selected = f.id in selected, lado = ladoMini, enProceso = f.id in processing, onLongClick = { toggle() }) {
                            if (selected.isNotEmpty()) toggle()
                            else { VisorOrden.fijar(pid, fotos.map { it.id }); onPhoto(f.id) }
                        }
                    }
                    repeat(cols - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (borrando) AlertDialog(
        onDismissRequest = { borrando = false },
        title = { Text(if (selected.size == 1) "¿Eliminar 1 foto?" else "¿Eliminar ${selected.size} fotos?") },
        text = { Text("Se borran la foto con sello y el original. Puedes deshacerlo durante unos segundos.") },
        confirmButton = {
            TextButton(onClick = {
                borrando = false
                val ids = selected.toList()
                selected = emptySet()
                store.borrarConDeshacer(pid, ids)
                deshacer = ids
            }) { Text("Eliminar", color = ui.red) }
        },
        dismissButton = { TextButton(onClick = { borrando = false }) { Text("Cancelar") } },
    )
    exportando?.let { sel ->
        ExportSheet(container, pid, seleccion = sel, initialPeriod = filtros.periodo, initialEtiqueta = pestana) { exportando = null }
    }
    if (tagging) EtiquetarDialog(selected.size, p.etiquetas, onDismiss = { tagging = false }) { poner, quitar ->
        tagging = false
        val ids = selected.toList()
        selected = emptySet()
        store.launchBackground {
            val r = runCatching { store.tagPhotos(pid, ids, poner, quitar) }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                r.onSuccess { toast(ctx, "Etiquetas cambiadas en ${fotosTxt(it)}") }.onFailure { toast(ctx, "Error: ${it.message}") }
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
                    r.onSuccess { toast(ctx, if (restore) "Fecha original restaurada en ${fotosTxt(it.size)}" else "Fecha y hora ajustadas en ${fotosTxt(it.size)}") }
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

/**
 * Barra de acciones de la selección múltiple: «n seleccionadas» con ✕ y cuatro acciones con icono (Compartir (n),
 * Exportar (n), Etiquetar (n), Fecha y hora). Mientras se preparan las fotos para compartir, su progreso.
 */
@Composable
internal fun SeleccionBar(
    n: Int,
    onCompartir: () -> Unit,
    onExportar: () -> Unit,
    onEtiquetar: () -> Unit,
    onFecha: () -> Unit,
    onCancelar: () -> Unit,
    compartiendo: Pair<Int, Int>? = null,
    onEliminar: (() -> Unit)? = null,
    onTodo: (() -> Unit)? = null,
    todo: Boolean = false,
) {
    val ui = MaterialTheme.ui
    val texto = compartiendo?.let { "Preparando ${it.first + 1} de ${it.second}…" } ?: if (n == 1) "1 seleccionada" else "$n seleccionadas"
    if (com.scannerpromax.ui.components.windowSize().isCompactHeight) {
        // Móvil en horizontal: una sola fila (dos filas dejaban sitio para una sola fila de fotos).
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = onCancelar) { Icon(AppIcons.Close, contentDescription = "Cancelar selección", tint = ui.secondaryLabel) }
            Text(texto, color = ui.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            AccionSeleccion("Compartir", Icons.Outlined.Share, enabled = n > 0 && compartiendo == null, onClick = onCompartir, modifier = Modifier.width(76.dp))
            AccionSeleccion("Exportar", AppIcons.Export, enabled = n > 0, onClick = onExportar, modifier = Modifier.width(76.dp))
            AccionSeleccion("Etiquetar", Icons.AutoMirrored.Outlined.Label, enabled = n > 0, onClick = onEtiquetar, modifier = Modifier.width(76.dp))
            AccionSeleccion("Fecha y hora", AppIcons.Rename, enabled = n > 0, onClick = onFecha, modifier = Modifier.width(84.dp))
            if (onTodo != null) TextButton(onClick = onTodo) { Text(if (todo) "Ninguna" else "Todas", color = ui.accent) }
            if (onEliminar != null) IconButton(onClick = onEliminar, enabled = n > 0 && compartiendo == null) {
                Icon(Icons.Outlined.Delete, contentDescription = "Eliminar ($n)", tint = if (n > 0) ui.red else ui.tertiaryLabel)
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancelar) { Icon(AppIcons.Close, contentDescription = "Cancelar selección", tint = ui.secondaryLabel) }
            Text(texto, color = ui.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (onTodo != null) TextButton(onClick = onTodo) { Text(if (todo) "Ninguna" else "Todas", color = ui.accent) }
            if (onEliminar != null) IconButton(onClick = onEliminar, enabled = n > 0 && compartiendo == null) {
                Icon(Icons.Outlined.Delete, contentDescription = "Eliminar ($n)", tint = if (n > 0) ui.red else ui.tertiaryLabel)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AccionSeleccion("Compartir ($n)", Icons.Outlined.Share, enabled = n > 0 && compartiendo == null, onClick = onCompartir, modifier = Modifier.weight(1f))
            AccionSeleccion("Exportar ($n)", AppIcons.Export, enabled = n > 0, onClick = onExportar, modifier = Modifier.weight(1f))
            AccionSeleccion("Etiquetar ($n)", Icons.AutoMirrored.Outlined.Label, enabled = n > 0, onClick = onEtiquetar, modifier = Modifier.weight(1f))
            AccionSeleccion("Fecha y hora", AppIcons.Rename, enabled = n > 0, onClick = onFecha, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun AccionSeleccion(texto: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ui = MaterialTheme.ui
    val c = if (enabled) ui.accent else ui.tertiaryLabel
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = c, modifier = Modifier.size(24.dp))
        Text(
            texto, color = if (enabled) ui.label else ui.tertiaryLabel, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
        )
    }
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
    selected: Boolean = false, lado: Int = com.scannerpromax.geo.GeoThumbs.LADO, enProceso: Boolean = false,
    onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val ui = MaterialTheme.ui
    val small = GaleriaColumnas.compacta(cols)
    Box(modifier.aspectRatio(1f).combinedClickable(onLongClick = onLongClick, onClick = onClick)) {
        GeoThumbImage(store, f, Modifier.fillMaxSize().then(if (selected) Modifier.padding(4.dp).clip(RoundedCornerShape(6.dp)) else Modifier), lado = lado, version = enProceso)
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


/** Barra «Foto eliminada · Deshacer» (unos segundos tras eliminar). */
@Composable
internal fun UndoBar(texto: String, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val ui = MaterialTheme.ui
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(ui.label).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(texto, color = ui.groupedBackground, modifier = Modifier.padding(vertical = 12.dp))
        Box(Modifier.width(12.dp))
        TextButton(onClick = onUndo) { Text("Deshacer", color = ui.groupedBackground, fontWeight = FontWeight.Bold) }
    }
}
