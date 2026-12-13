@file:OptIn(ExperimentalLayoutApi::class)

package com.scannerpromax.ui.geo

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.scannerpromax.di.AppContainer
import com.scannerpromax.geo.AjusteFecha
import com.scannerpromax.geo.CambioFoto
import com.scannerpromax.geo.DatosTecnicos
import com.scannerpromax.geo.Etiquetas
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.geo.GeoExport
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.geo.LatLonFormat
import com.scannerpromax.geo.MapRenderer
import com.scannerpromax.geo.MapState
import com.scannerpromax.geo.ProyectoDb
import com.scannerpromax.geo.TipoIncidencia
import com.scannerpromax.geo.fechaLarga
import com.scannerpromax.geo.textosCambiados
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.review.ZoomState
import com.scannerpromax.ui.review.ZoomableFileImage
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Visor de Foto GPS (estilo Galería de Samsung): al tocar una miniatura se abre la foto a pantalla completa sobre
 * negro. Deslizar a los lados = foto anterior/siguiente (mismo orden y filtro que la cuadrícula, [VisorOrden]);
 * pellizco y doble toque = zoom (con zoom no se cambia de foto ni se abre el panel); un toque = mostrar u ocultar las
 * barras. Deslizar hacia arriba = panel de detalles (la foto sube) con todo editable al momento: fecha, descripción,
 * etiquetas, partida, estado/incidencia, ubicación con mapa, datos técnicos del EXIF, encuadre y acciones.
 */
@Composable
internal fun GeoVisorScreen(container: AppContainer, pid: String, fid: String, onBack: () -> Unit, onBatch: (String) -> Unit = {}) {
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val ocultas by store.ocultas.collectAsState()
    val db = dbs[pid] ?: run { Centered { Text("Proyecto no encontrado") }; return }
    val orden = remember(pid) { VisorOrden.ids(pid, fid, db.fotos) }
    val porId = db.fotos.associateBy { it.id }
    val vivos = orden.filter { it in porId && it !in ocultas }
    if (vivos.isEmpty()) { LaunchedEffect(Unit) { onBack() }; return }
    val pager = rememberPagerState(initialPage = vivos.indexOf(fid).coerceAtLeast(0)) { vivos.size }
    val page = pager.currentPage.coerceIn(0, vivos.size - 1)
    val m = porId.getValue(vivos[page])
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var chrome by rememberSaveable { mutableStateOf(true) }
    var conSello by rememberSaveable { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf(false) }
    var borrar by remember { mutableStateOf(false) }
    var exportar by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var deshacer by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(deshacer) { if (deshacer != null) { delay(5_500); deshacer = null } }
    val zooms = remember { mutableStateMapOf<String, ZoomState>() }
    val zoomed = zooms[m.id]?.zoomed == true
    // al cambiar de foto: la anterior vuelve a verse entera y con sello
    LaunchedEffect(page) { zooms.filterKeys { it != m.id }.values.forEach { it.reset() }; conSello = true }
    val panel = remember { Animatable(0f) }
    BackHandler(enabled = panel.value > 0f) { scope.launch { panel.animateTo(0f) } }

    fun compartir() {
        val n = GeoExport.fileName(m, db.incidencias.firstOrNull { it.id == m.incidenciaId })
        busy = true
        scope.launch {
            runCatching {
                val dst = File(File(ctx.cacheDir, "share"), "foto_" + m.id + (if (conSello) "_sello" else "") + ".jpg")
                store.sharePhoto(pid, m.id, conSello, dst)
            }.onSuccess { shareFiles(ctx, container, listOf(it to n), "image/jpeg", "Compartir foto") }
                .onFailure { toast(ctx, "No se pudo preparar la foto: ${it.message}") }
            busy = false
        }
    }
    fun reestampar() {
        busy = true
        scope.launch {
            runCatching { store.restamp(pid, m.id) }.onSuccess { toast(ctx, "Sello actualizado") }.onFailure { toast(ctx, "Error: ${it.message}") }
            busy = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val density = LocalDensity.current
        val alto = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        // en horizontal o en una tableta el panel va al LADO (a la derecha); en vertical, debajo
        val lateral = visorPanelLateral(maxWidth.value, maxHeight.value)
        val anchoPanel = with(density) { minOf(400.dp.toPx(), constraints.maxWidth * 0.45f) }
        val altoPanel = alto * 0.62f
        val recorrido = if (lateral) anchoPanel else altoPanel
        fun soltar(v: Float) {
            val abrir = if (abs(v) > 600f) v < 0f else panel.value > 0.4f
            scope.launch { panel.animateTo(if (abrir) 1f else 0f) }
        }
        val arrastre = rememberDraggableState { d -> scope.launch { panel.snapTo((panel.value - d / recorrido).coerceIn(0f, 1f)) } }
        // foto: ocupa la pantalla y se aparta al abrir el panel (se desplaza, no cambia de tamaño: no se vuelve a decodificar)
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    if (lateral) translationX = -anchoPanel * panel.value / 2f else translationY = -altoPanel * panel.value / 2f
                }
                .draggable(arrastre, Orientation.Vertical, enabled = !zoomed, onDragStopped = { soltar(it) }),
        ) {
            HorizontalPager(
                pager, Modifier.fillMaxSize(), key = { vivos.getOrElse(it) { "x$it" } },
                userScrollEnabled = !zoomed && panel.value == 0f, beyondViewportPageCount = 1,
            ) { i ->
                val f = porId[vivos.getOrNull(i)] ?: return@HorizontalPager
                val st = zooms.getOrPut(f.id) { ZoomState(maxScale = 6f) }
                val sinSello = if (!conSello && f.id == m.id) rememberCleanPreview(store, f) else null
                val file = sinSello ?: thumbFile(store, f)
                key(file.path, file.lastModified()) {
                    ZoomableFileImage(file, Modifier.fillMaxSize(), state = st, onTap = { chrome = !chrome }, cedeUnDedo = true)
                }
            }
        }
        // panel de detalles (debajo de la foto)
        if (panel.value > 0f) Column(
            (if (lateral) Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(with(density) { (anchoPanel * panel.value).toDp() }).statusBarsPadding()
            else Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(with(density) { (altoPanel * panel.value).toDp() }))
                .background(MaterialTheme.ui.groupedBackground).imePadding(),
        ) {
            if (lateral) Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Detalles", color = MaterialTheme.ui.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 12.dp))
                IconButton(onClick = { scope.launch { panel.animateTo(0f) } }) { Icon(AppIcons.Close, "Cerrar detalles", tint = MaterialTheme.ui.secondaryLabel) }
            } else Box(
                Modifier.fillMaxWidth().draggable(arrastre, Orientation.Vertical, onDragStopped = { soltar(it) }).padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.ui.tertiaryLabel)) }
            DetallesPanel(
                store, db, m, conSello, busy,
                onConSello = { conSello = it }, onCrop = { cropping = true }, onShare = ::compartir, onRestamp = ::reestampar,
                onDelete = { borrar = true }, onBatch = onBatch,
                modifier = Modifier.weight(1f),
            )
        }
        // barras (un toque las oculta)
        AnimatedVisibility(chrome && panel.value < 0.99f, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).statusBarsPadding().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(m.codigo + if (!conSello) " · sin sello" else "", color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("${page + 1} de ${vivos.size}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                }
                IconButton(enabled = !busy, onClick = ::compartir) { Icon(Icons.Outlined.Share, "Compartir", tint = Color.White) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Más opciones", tint = Color.White) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = MaterialTheme.ui.elevated) {
                        MenuEntrada(if (conSello) "Ver sin sello" else "Ver con sello", AppIcons.Gallery) { menu = false; conSello = !conSello }
                        MenuEntrada("Detalles", AppIcons.Settings) { menu = false; scope.launch { panel.animateTo(1f) } }
                        MenuEntrada("Exportar esta foto", AppIcons.Export) { menu = false; exportar = m.id }
                        MenuEntrada("Ajustar encuadre", AppIcons.Scan) { menu = false; cropping = true }
                        MenuEntrada("Volver a estampar", AppIcons.Camera) { menu = false; reestampar() }
                        m.loteId?.let { l -> MenuEntrada("Datos del lote", AppIcons.Folder) { menu = false; onBatch(l) } }
                        MenuEntrada("Eliminar", AppIcons.Close) { menu = false; borrar = true }
                    }
                }
            }
        }
        AnimatedVisibility(chrome && panel.value == 0f, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(fmtDateTime(m.captureTimeMs, m.timeZoneId) + if (m.fechaEditada) " · ✎" else "", color = Color.White, maxLines = 1)
                    val linea = listOfNotNull(
                        m.ref.takeIf { it.isNotBlank() }, m.etiquetas.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" },
                        if (m.sinDatos) "Sin datos" else null,
                    ).joinToString(" · ")
                    if (linea.isNotEmpty()) Text(linea, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                TextButton(onClick = { scope.launch { panel.animateTo(1f) } }) { Text(if (lateral) "Detalles ▸" else "Detalles ▲", color = Color.White) }
            }
        }
        deshacer?.let { id ->
            UndoBar("Foto eliminada", onUndo = { store.deshacerBorrado(listOf(id)); deshacer = null },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp))
        }
    }
    if (cropping) CropDialog(store, m, onDismiss = { cropping = false })
    exportar?.let { id -> ExportSheet(container, pid, seleccion = listOf(id)) { exportar = null } }
    if (borrar) AlertDialog(
        onDismissRequest = { borrar = false },
        title = { Text("¿Eliminar ${m.codigo}?") },
        text = { Text("Se borran la foto con sello y el original (puedes deshacerlo unos segundos). Los números de las demás fotos no cambian.") },
        confirmButton = {
            TextButton(onClick = {
                borrar = false
                val id = m.id
                store.borrarConDeshacer(pid, listOf(id))
                deshacer = id
            }) { Text("Eliminar", color = MaterialTheme.ui.red) }
        },
        dismissButton = { TextButton(onClick = { borrar = false }) { Text("Cancelar") } },
    )
}

/** Panel de detalles: cada cambio se guarda al momento (con un «Guardado» discreto). */
@Composable
private fun DetallesPanel(
    store: GeoPhotoStore,
    db: ProyectoDb,
    m: GeoPhotoMeta,
    conSello: Boolean,
    busy: Boolean,
    onConSello: (Boolean) -> Unit,
    onCrop: () -> Unit,
    onShare: () -> Unit,
    onRestamp: () -> Unit,
    onDelete: () -> Unit,
    onBatch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui = MaterialTheme.ui
    val ctx = LocalContext.current
    val p = db.proyecto
    val pid = p.id
    var guardados by remember { mutableIntStateOf(0) }
    var visto by remember { mutableStateOf(false) }
    LaunchedEffect(guardados) { if (guardados > 0) { visto = true; delay(1500); visto = false } }
    fun guardar(c: CambioFoto) {
        store.launchBackground {
            val r = runCatching { store.editPhoto(pid, m.id, c) }
            withContext(Dispatchers.Main) { r.onSuccess { guardados++ }.onFailure { toast(ctx, "No se pudo guardar: ${it.message}") } }
        }
    }
    var ref by remember(m.id) { mutableStateOf(m.ref) }
    var desc by remember(m.id) { mutableStateOf(m.descripcion) }
    var prog by remember(m.id) { mutableStateOf(m.progresiva) }
    // lo escrito y aún sin guardar se guarda al cambiar de foto, cerrar el panel o salir del visor
    val borrador = remember(m.id) { com.scannerpromax.geo.BorradorTextos(m.id, m.ref, m.descripcion, m.progresiva) }
    borrador.poner(ref, desc, prog)
    DisposableEffect(borrador) {
        onDispose {
            val fid = borrador.fotoId
            borrador.alSalir(store.photo(pid, fid))?.let { c -> store.launchBackground { runCatching { store.editPhoto(pid, fid, c) } } }
        }
    }
    // textos: se guardan solos al dejar de escribir
    LaunchedEffect(m.id, ref, desc, prog) {
        if (!textosCambiados(m, ref, desc, prog)) return@LaunchedEffect
        delay(700)
        guardar(CambioFoto.Textos(ref, desc, prog))
    }
    var editandoFecha by remember { mutableStateOf(false) }
    var nuevaEtiqueta by remember { mutableStateOf(false) }
    val sugerencias = remember(p.descripcionesFrecuentes, db.fotos) { descripcionSugerencias(p.descripcionesFrecuentes, db.fotos) }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // fecha grande + Editar
        Row(verticalAlignment = Alignment.Top) {
            Text(fechaLarga(m.captureTimeMs, m.timeZoneId), color = ui.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = { editandoFecha = true }) { Text("Editar", color = ui.accent) }
        }
        if (m.fechaEditada) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "fecha editada", color = ui.orange, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(ui.fill).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            TextButton(onClick = { store.launchBackground { runCatching { store.restoreDates(pid, listOf(m.id)) }; withContext(Dispatchers.Main) { guardados++ } } }) {
                Text("Restaurar fecha original", color = ui.accent)
            }
        }
        if (m.fechaEditada) Text(fechaRealTexto(m), color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.codigo + (m.loteId?.let { "" } ?: ""), color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            if (visto) Text("Guardado ✓", color = ui.green, style = MaterialTheme.typography.labelMedium)
        }

        // descripción
        OutlinedTextField(ref, { ref = it }, label = { Text("Descripción (qué se ve)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (sugerencias.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            sugerencias.forEach { d -> Pildora(d, ref.trim() == d) { ref = if (ref.trim() == d) "" else d } }
        }
        OutlinedTextField(desc, { desc = it }, label = { Text("Detalle (opcional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(prog, { prog = it }, label = { Text("Progresiva (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        // etiquetas
        Seccion("Etiquetas")
        EtiquetasSelector(
            p.etiquetas, m.etiquetas,
            onToggle = { e -> guardar(if (Etiquetas.tiene(m.etiquetas, e)) CambioFoto.EtiquetasFoto(quitar = listOf(e)) else CambioFoto.EtiquetasFoto(poner = listOf(e))) },
            onNueva = { nuevaEtiqueta = true },
        )

        // partida y periodo
        Seccion("Partida")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(m.partida == null, { guardar(CambioFoto.Partida(null)) }, { Text("Sin partida") })
            p.partidas.forEach { pa -> FilterChip(m.partida == pa.codigo, { guardar(CambioFoto.Partida(pa.codigo)) }, { Text(pa.codigo) }) }
        }
        p.partida(m.partida)?.nombre?.takeIf { it.isNotBlank() }?.let { Text(it, color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall) }
        val periodo = p.periodos.firstOrNull { it.contiene(m.captureTimeMs) }
        Text("Periodo: " + (periodo?.nombre ?: "ninguno (fuera de los periodos del proyecto)"), color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)

        // estado
        Seccion("Estado")
        EstadoFoto(store, db, m) { guardar(it) }

        // ubicación
        Seccion("Ubicación")
        val fx = m.fix
        if (fx == null) Text("Sin ubicación GPS", color = ui.secondaryLabel) else {
            val u = fx.utm
            Text(u.stampLine() + "  WGS84 (zona ${u.zoneHemisphere})", color = ui.label, fontWeight = FontWeight.SemiBold)
            Text("Lat ${LatLonFormat.decimal(fx.lat)}  Lon ${LatLonFormat.decimal(fx.lon)}", color = ui.label)
            Text(
                listOfNotNull(
                    fx.accuracyM?.let { "±${it.roundToInt()} m" }, fx.altitude?.let { "Alt. ${it.roundToInt()} m" },
                    fx.satellitesUsed?.let { "$it satélites" }, "Fuente: ${fx.provider}", if (fx.lastKnown) "última conocida" else null,
                ).joinToString(" · "),
                color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
            )
            (m.address ?: p.lugar.takeIf { it.isNotBlank() })?.let { Text(it, color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall) }
            val mapa by produceState<android.graphics.Bitmap?>(null, m.id, fx) {
                value = withContext(Dispatchers.IO) { runCatching { MapRenderer.render(fx, m.headingDeg, 720, 320, 16, store.tiles).bitmap }.getOrNull() }
            }
            // hueco fijo: el panel no «salta» mientras se dibuja (sin conexión sale el panel de coordenadas)
            Box(Modifier.fillMaxWidth().aspectRatio(720f / 320f).clip(RoundedCornerShape(10.dp)).background(ui.fill), contentAlignment = Alignment.Center) {
                val b = mapa
                if (b != null) Image(b.asImageBitmap(), contentDescription = "Mapa", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Text("Cargando mapa…", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${fx.lat},${fx.lon}?q=${fx.lat},${fx.lon}(${Uri.encode(m.codigo)})")))
                }.onFailure { toast(ctx, "No hay app de mapas") }
            }) { Text("Abrir en Mapas", color = ui.accent) }
            if (m.mapState == MapState.OFFLINE) Text("Se estampó sin conexión: «Volver a estampar» con internet añade el mapa.", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
        }

        // datos técnicos (EXIF del original, solo lectura)
        Seccion("Detalles del archivo")
        val orig = store.originalFile(m)
        val tec by produceState<DatosTecnicos?>(null, orig.path, orig.lastModified()) {
            value = withContext(Dispatchers.IO) { runCatching { if (orig.isFile) DatosTecnicos.leer(orig) else null }.getOrNull() }
        }
        tec?.let { t ->
            Text(t.archivo, color = ui.label)
            Text(t.ruta, color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            t.dispositivo?.let { Text(it, color = ui.label) }
            Text(t.lineaTamano, color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            t.lineaExposicion?.let { Text(it, color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall) }
        }
        Text("Cámara: " + if (m.fuente == com.scannerpromax.geo.FuenteFoto.NATIVA) "del teléfono" else "de la app", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)

        // formato y encuadre
        Seccion("Formato y encuadre")
        Text(
            "Formato ${m.formato?.label ?: p.formato.label}" + (m.recorte?.let { r ->
                " · recorte ${if (m.recorteManual) "a mano" else "automático"} (${(r.width * 100).toInt()} % × ${(r.height * 100).toInt()} %)"
            } ?: ""),
            color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(conSello, { onConSello(true) }, { Text("Con sello") })
            FilterChip(!conSello, { onConSello(false) }, { Text("Sin sello") })
            TextButton(onClick = onCrop) { Text("Ajustar encuadre", color = ui.accent) }
        }
        m.loteId?.let { l -> TextButton(onClick = { onBatch(l) }) { Text("Datos del lote…", color = ui.accent) } }

        // acciones
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(enabled = !busy, onClick = onShare) { Text("Compartir", color = ui.accent) }
            TextButton(enabled = !busy, onClick = onRestamp) { Text("Volver a estampar", color = ui.accent) }
            TextButton(onClick = onDelete) { Text("Eliminar", color = ui.red) }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (editandoFecha) EditarFechaDialog(m, onDismiss = { editandoFecha = false }) { fecha ->
        editandoFecha = false
        store.launchBackground {
            val r = runCatching { store.editDates(pid, listOf(m.id), AjusteFecha.Fijar(fecha)) }
            withContext(Dispatchers.Main) { r.onSuccess { guardados++ }.onFailure { toast(ctx, "Error: ${it.message}") } }
        }
    }
    if (nuevaEtiqueta) EtiquetaNombreDialog("Nueva etiqueta", p.etiquetas, onDismiss = { nuevaEtiqueta = false }) { e ->
        nuevaEtiqueta = false; guardar(CambioFoto.EtiquetasFoto(poner = listOf(e)))
    }
}

@Composable
private fun Seccion(t: String) = Text(t.uppercase(), color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))

/** Normal / Problema (con su incidencia y fase). «Nueva incidencia» la crea con la fecha de la foto (fase INICIO). */
@Composable
private fun EstadoFoto(store: GeoPhotoStore, db: ProyectoDb, m: GeoPhotoMeta, onCambio: (CambioFoto) -> Unit) {
    val ui = MaterialTheme.ui
    var problema by remember(m.id) { mutableStateOf(m.incidenciaId != null) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(!problema, { problema = false; if (m.incidenciaId != null) onCambio(CambioFoto.Estado(null)) }, { Text("Normal") })
        FilterChip(problema, { problema = true }, { Text("Hay un problema") })
    }
    if (problema) {
        val opciones = db.incidencias.filter { it.abierta || it.id == m.incidenciaId }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            opciones.forEach { i -> FilterChip(m.incidenciaId == i.id, { onCambio(CambioFoto.Estado(i.id)) }, { Text("${i.codigo} ${i.tipo.label}") }) }
            FilterChip(false, {
                store.launchBackground {
                    val inc = store.createIncident(db.proyecto.id, TipoIncidencia.OTRO, listOfNotNull(m.partida), m.ref, m.captureTimeMs)
                    withContext(Dispatchers.Main) { onCambio(CambioFoto.Estado(inc.id, FaseIncidencia.INICIO)) }
                }
            }, { Text("+ Nueva incidencia") })
        }
        if (m.incidenciaId != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FaseIncidencia.entries.forEach { fa -> FilterChip(m.fase == fa, { onCambio(CambioFoto.Estado(m.incidenciaId, fa)) }, { Text(fa.label) }) }
        }
        if (opciones.isEmpty() && m.incidenciaId == null) Text("Elige «+ Nueva incidencia» (tipo, fin… se editan en Incidencias).", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
    }
}

/** ¿Panel de detalles al lado? En horizontal o con ≥ 600 dp de ancho (tabletas, plegables abiertos). */
internal fun visorPanelLateral(anchoDp: Float, altoDp: Float): Boolean = anchoDp >= 600f || anchoDp > altoDp

/**
 * Foto final SIN sello para el visor (el original con el recorte de la foto aplicado, como saldrá en el ZIP), en una
 * caché temporal; null mientras se prepara (se ve la de con sello).
 */
@Composable
private fun rememberCleanPreview(store: GeoPhotoStore, m: GeoPhotoMeta): File? {
    val ctx = LocalContext.current
    val r = m.recorte?.takeUnless { it.isFull }
    if (r == null) return store.originalFile(m)
    val clean by produceState<File?>(null, m.id, r) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(ctx.cacheDir, "geo_clean/${m.id}_${r.hashCode()}.jpg")
                if (!f.isFile) {
                    f.parentFile?.listFiles()?.filter { it.name.startsWith(m.id + "_") }?.forEach { it.delete() }
                    f.parentFile?.mkdirs()
                    val bmp = store.decodeFinal(m, 3000)
                    try { f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } } finally { bmp.recycle() }
                }
                f
            }.getOrNull()
        }
    }
    return clean
}
