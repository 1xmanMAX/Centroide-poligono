@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.scannerpromax.ui.geo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scannerpromax.di.AppContainer
import com.scannerpromax.geo.AlcanceExport
import com.scannerpromax.geo.CompresionExport
import com.scannerpromax.geo.EstimacionTamano
import com.scannerpromax.geo.Etiquetas
import com.scannerpromax.geo.ExportRange
import com.scannerpromax.geo.ExportVariant
import com.scannerpromax.geo.GeoExport
import com.scannerpromax.geo.OpcionesExport
import com.scannerpromax.geo.ResumenCompresion
import com.scannerpromax.geo.TipoAlcance
import com.scannerpromax.geo.ayuda
import com.scannerpromax.geo.corto
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Selector de una opción (segmentado de Material 3) con la elegida RELLENA del color de acento, texto sobre acento y ✓;
 * las demás con contorno y texto del tema. Se lee igual de bien en claro y en oscuro (los colores por defecto de
 * Material salían casi iguales al fondo en el tema oscuro: la elegida parecía texto suelto).
 */
@Composable
internal fun <T> SegmentosExport(
    opciones: List<T>,
    seleccion: T,
    etiqueta: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui = MaterialTheme.ui
    val colors = SegmentedButtonDefaults.colors(
        activeContainerColor = ui.accent, activeContentColor = ui.onAccent, activeBorderColor = ui.accent,
        inactiveContainerColor = ui.card, inactiveContentColor = ui.label, inactiveBorderColor = ui.opaqueSeparator,
    )
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        opciones.forEachIndexed { i, o ->
            SegmentedButton(
                selected = o == seleccion,
                onClick = { onSelect(o) },
                shape = SegmentedButtonDefaults.itemShape(i, opciones.size),
                colors = colors,
                label = { Text(etiqueta(o), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (o == seleccion) FontWeight.SemiBold else FontWeight.Normal) },
            )
        }
    }
}

/** Chip de opción: elegido = relleno de acento con ✓; si no, contorno. Nunca texto suelto sin borde. */
@Composable
internal fun ChipExport(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ui = MaterialTheme.ui
    val shape = RoundedCornerShape(50)
    Row(
        modifier.height(36.dp).clip(shape)
            .then(if (selected) Modifier.background(ui.accent) else Modifier.background(ui.card).border(1.dp, ui.opaqueSeparator, shape))
            .semantics { this.selected = selected }
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (selected) Icon(AppIcons.Check, contentDescription = null, tint = ui.onAccent, modifier = Modifier.size(16.dp))
        Text(
            text, color = if (selected) ui.onAccent else ui.label, maxLines = 1,
            style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/** Título de sección de la hoja. */
@Composable
private fun TituloSeccion(text: String) {
    Text(
        text, color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

/** Línea de ayuda corta bajo un selector. */
@Composable
private fun Ayuda(text: String) {
    Text(text, color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
}

internal fun fotosTxt(n: Int) = if (n == 1) "1 foto" else "$n fotos"
internal fun incidenciasTxt(n: Int) = if (n == 1) "1 incidencia" else "$n incidencias"

private val DIA_CORTO = DateTimeFormatter.ofPattern("d MMM yyyy", Locale("es"))

private enum class Fase { OPCIONES, EXPORTANDO, LISTO }

/**
 * Hoja «Exportar» (sustituye al antiguo diálogo «Exportar ZIP»): QUÉ exportar (Seleccionadas (n) si hay selección —y
 * entonces es la opción elegida—, Todo, Periodo con «Rango de fechas…», Etiqueta), resumen en vivo con el tamaño
 * estimado, Sello (Con sello | Sin sello | Ambas), Calidad (HD | Estándar | Original) con una línea de ayuda, «Más
 * opciones» plegadas (copias para IA, nombre del ZIP) y un botón grande «Exportar N fotos». El progreso y el resultado
 * (ahorro, Compartir / Guardar en Descargas) se muestran en la misma hoja. Recuerda sello, calidad, IA y el tipo de
 * alcance, pero nunca «Seleccionadas».
 */
@Composable
internal fun ExportSheet(
    container: AppContainer,
    pid: String,
    seleccion: List<String> = emptyList(),
    initialPeriod: String? = null,
    initialEtiqueta: String? = null,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val store = container.geoPhotos
    val db = store.db(pid) ?: return
    val p = db.proyecto
    val ui = MaterialTheme.ui
    val scope = rememberCoroutineScope()
    val etiquetasActivas = remember(p.etiquetas) { Etiquetas.activas(p.etiquetas).map { it.nombre } }
    val init = remember {
        OpcionesExport.iniciales(store.settings.value, seleccion.size, p.periodos.isNotEmpty(), etiquetasActivas.isNotEmpty())
    }
    var tipo by remember { mutableStateOf(init.alcance) }
    var periodo by remember { mutableStateOf(initialPeriod ?: p.periodos.lastOrNull()?.id) }
    var rango by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    var usarRango by remember { mutableStateOf(false) }
    var eligiendoRango by remember { mutableStateOf(false) }
    var etiquetas by remember {
        mutableStateOf(listOfNotNull(initialEtiqueta?.takeIf { e -> etiquetasActivas.any { Etiquetas.clave(it) == Etiquetas.clave(e) } } ?: etiquetasActivas.firstOrNull()).toSet())
    }
    var sello by remember { mutableStateOf(init.sello) }
    var calidad by remember { mutableStateOf(init.calidad) }
    var paraIa by remember { mutableStateOf(init.paraIa) }
    var masOpciones by remember { mutableStateOf(false) }
    var nombreZip by remember { mutableStateOf<String?>(null) }
    var fase by remember { mutableStateOf(Fase.OPCIONES) }
    var progreso by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var trabajo by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var resultado by remember { mutableStateOf<Triple<File, Int, ResumenCompresion>?>(null) }

    val alcance: AlcanceExport? = when (tipo) {
        TipoAlcance.TODO -> AlcanceExport.Todo
        TipoAlcance.PERIODO -> if (usarRango) rango?.let { (a, b) ->
            AlcanceExport.Periodo(ExportRange("${a.format(DIA_CORTO)} a ${b.format(DIA_CORTO)}", a.toEpochDay(), b.toEpochDay()))
        } else p.periodos.firstOrNull { it.id == periodo }?.let { AlcanceExport.Periodo(ExportRange.of(it)) }
        TipoAlcance.ETIQUETA -> etiquetasActivas.filter { e -> etiquetas.any { Etiquetas.clave(it) == Etiquetas.clave(e) } }.takeIf { it.isNotEmpty() }?.let { AlcanceExport.PorEtiquetas(it) }
        TipoAlcance.SELECCION -> seleccion.takeIf { it.isNotEmpty() }?.let { AlcanceExport.Seleccion(it) }
    }
    val fotos = remember(db, alcance) { alcance?.let { GeoExport.photosOf(db, it) } ?: emptyList() }
    val incs = remember(db, alcance, fotos) { alcance?.let { GeoExport.incidentsOf(db, it, fotos) } ?: emptyList() }
    val fuentes by produceState<List<Pair<com.scannerpromax.geo.FuenteCopia?, com.scannerpromax.geo.FuenteCopia?>>?>(null, fotos) {
        value = null
        value = runCatching { store.fuentesEstimacion(fotos) }.getOrNull()
    }
    val porDefecto = alcance?.let { GeoExport.nombreZipPorDefecto(p, it, LocalDate.now()) } ?: GeoExport.safe(p.nombre, 90)

    val ocupado = fase == Fase.EXPORTANDO
    val ocupadoState = rememberUpdatedState(ocupado)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !ocupadoState.value },
    )
    fun cerrar() { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }

    fun exportar() {
        val a = alcance ?: return
        if (fotos.isEmpty()) return
        val opciones = OpcionesExport(tipo, sello, calidad, paraIa)
        store.updateSettings { OpcionesExport.recordar(it, opciones) }
        fase = Fase.EXPORTANDO
        progreso = null
        val nombre = GeoExport.archivoZip(nombreZip ?: porDefecto, porDefecto)
        trabajo = scope.launch {
            runCatching {
                val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                val out = File(dir, nombre)
                val rows = store.export(pid, a, sello, paraIa, out, calidad) { done, total -> progreso = done to total }
                Triple(out, rows.size, ResumenCompresion.of(rows))
            }.onSuccess { resultado = it; fase = Fase.LISTO }
                .onFailure {
                    // cancelado por el usuario: sin aviso de error (el ZIP a medias ya se borró)
                    if (it !is kotlinx.coroutines.CancellationException) toast(ctx, "No se pudo exportar: ${it.message}")
                    fase = Fase.OPCIONES
                }
            trabajo = null
        }
    }
    fun cancelarExportacion() { trabajo?.cancel(); trabajo = null; fase = Fase.OPCIONES; progreso = null }
    // Móvil en horizontal: hoja más ancha, sin asa grande y con las opciones en dos columnas.
    val compact = com.scannerpromax.ui.components.windowSize().isCompactHeight

    ModalBottomSheet(
        onDismissRequest = { if (!ocupado) onDismiss() },
        sheetState = sheetState,
        containerColor = ui.groupedBackground,
        contentColor = ui.label,
        tonalElevation = 0.dp,
        dragHandle = {
            if (compact) Box(Modifier.padding(vertical = 8.dp).size(width = 32.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(ui.opaqueSeparator))
            else BottomSheetDefaults.DragHandle(color = ui.opaqueSeparator)
        },
        sheetMaxWidth = if (compact) 900.dp else BottomSheetDefaults.SheetMaxWidth,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !ocupado),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = if (compact) 20.dp else 16.dp).padding(bottom = if (compact) 12.dp else 20.dp).navigationBarsPadding(),
        ) {
            when (fase) {
                Fase.OPCIONES -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Exportar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ui.label, modifier = Modifier.weight(1f))
                        TextButton(onClick = ::cerrar) { Text("Cancelar", color = ui.accent) }
                    }
                    val alcanceUi: @Composable () -> Unit = {
                        ExportOpcionesAlcance(
                            haySeleccion = seleccion.isNotEmpty(), nSeleccion = seleccion.size,
                            tipo = tipo, onTipo = { tipo = it },
                            periodos = p.periodos.map { it.id to it.nombre }, periodo = periodo, usarRango = usarRango,
                            rangoTxt = rango?.let { (a, b) -> "${a.format(DIA_CORTO)} – ${b.format(DIA_CORTO)}" },
                            onPeriodo = { periodo = it; usarRango = false }, onRango = { eligiendoRango = true },
                            etiquetas = etiquetasActivas, etiquetasElegidas = etiquetas,
                            onEtiqueta = { e -> etiquetas = if (etiquetas.any { Etiquetas.clave(it) == Etiquetas.clave(e) }) etiquetas.filterNot { Etiquetas.clave(it) == Etiquetas.clave(e) }.toSet() else etiquetas + e },
                            resumen = if (alcance == null) when (tipo) {
                                TipoAlcance.ETIQUETA -> "Elige al menos una etiqueta"
                                TipoAlcance.PERIODO -> "Elige un periodo o un rango de fechas"
                                else -> "Nada que exportar"
                            } else "${fotosTxt(fotos.size)} · ${incidenciasTxt(incs.size)}",
                            tamano = when {
                                alcance == null || fotos.isEmpty() -> null
                                fuentes == null -> "calculando tamaño…"
                                else -> EstimacionTamano.texto(EstimacionTamano.total(fuentes!!, sello, calidad, paraIa))
                            },
                        )
                    }
                    val formatoUi: @Composable () -> Unit = {
                        ExportOpcionesFormato(
                            sello = sello, onSello = { sello = it },
                            calidad = calidad, onCalidad = { calidad = it },
                            masOpciones = masOpciones, onMasOpciones = { masOpciones = !masOpciones },
                            paraIa = paraIa, onParaIa = { paraIa = it },
                            nombreZip = nombreZip ?: porDefecto, onNombreZip = { nombreZip = it },
                        )
                    }
                    val botonUi: @Composable () -> Unit = {
                        Button(
                            onClick = ::exportar, enabled = alcance != null && fotos.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().height(if (compact) 50.dp else 56.dp), shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(AppIcons.Export, contentDescription = null, modifier = Modifier.size(22.dp))
                            Box(Modifier.width(10.dp))
                            Text(if (fotos.isEmpty()) "Nada que exportar" else "Exportar ${fotosTxt(fotos.size)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (compact) {
                        // Poca altura: dos columnas (qué exportar + botón | sello, calidad y más opciones).
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Column(Modifier.weight(1f)) {
                                alcanceUi()
                                Spacer(Modifier.height(14.dp))
                                botonUi()
                            }
                            Column(Modifier.weight(1f)) { formatoUi() }
                        }
                    } else {
                        alcanceUi()
                        formatoUi()
                        Spacer(Modifier.height(20.dp))
                        botonUi()
                    }
                }
                Fase.EXPORTANDO -> {
                    Text("Exportando…", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ui.label, modifier = Modifier.padding(vertical = 12.dp))
                    val pr = progreso
                    if (pr != null && pr.second > 0) {
                        LinearProgressIndicator(
                            progress = { (pr.first.toFloat() / pr.second).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = ui.accent, trackColor = ui.fill,
                        )
                    } else LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = ui.accent, trackColor = ui.fill)
                    Text(
                        if (pr != null && pr.second > 0 && pr.first < pr.second) {
                            (if (calidad.comprime) "Comprimiendo fotos " else "Preparando fotos ") + "${pr.first + 1} de ${pr.second}…"
                        } else "Preparando índice, mapa y manifiesto…",
                        color = ui.secondaryLabel, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp),
                    )
                    TextButton(onClick = ::cancelarExportacion, modifier = Modifier.align(Alignment.End).padding(bottom = 12.dp)) {
                        Text("Cancelar exportación", color = ui.red)
                    }
                }
                Fase.LISTO -> resultado?.let { r ->
                    ExportResultado(
                        fotos = r.second, zip = r.first, resumen = r.third, calidad = calidad,
                        onCompartir = { shareFiles(ctx, container, listOf(r.first to r.first.name), "application/zip", "Compartir ZIP") },
                        onDescargas = {
                            scope.launch {
                                runCatching { container.imageExporter.saveToDownloads(r.first, r.first.name, "application/zip", "zip") }
                                    .onSuccess { toast(ctx, "Guardado en Descargas/EscanerProMax") }
                                    .onFailure { toast(ctx, "No se pudo guardar: ${it.message}") }
                            }
                        },
                        onListo = ::cerrar,
                    )
                }
            }
        }
    }

    if (eligiendoRango) {
        val ms = { d: LocalDate -> d.toEpochDay() * 86_400_000L }
        val st = rememberDateRangePickerState(
            initialSelectedStartDateMillis = (rango?.first ?: LocalDate.now().withDayOfMonth(1)).let(ms),
            initialSelectedEndDateMillis = (rango?.second ?: LocalDate.now()).let(ms),
        )
        fun dia(v: Long) = Instant.ofEpochMilli(v).atZone(ZoneOffset.UTC).toLocalDate()
        DatePickerDialog(
            onDismissRequest = { eligiendoRango = false },
            confirmButton = {
                TextButton(enabled = st.selectedStartDateMillis != null, onClick = {
                    val a = dia(st.selectedStartDateMillis!!)
                    val b = st.selectedEndDateMillis?.let(::dia) ?: a
                    rango = a to b; usarRango = true; tipo = TipoAlcance.PERIODO; eligiendoRango = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { eligiendoRango = false }) { Text("Cancelar") } },
        ) {
            DateRangePicker(
                st, modifier = Modifier.weight(1f),
                title = { Text("Rango de fechas", modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            )
        }
    }
}

/**
 * Cuerpo de opciones de la hoja (sin estado propio: se prueba suelto en GeoDarkThemeTest). Secciones: Qué exportar
 * (+ periodos / etiquetas), resumen, Sello, Calidad y «Más opciones».
 */
@Composable
internal fun ExportOpciones(
haySeleccion: Boolean,
    nSeleccion: Int,
    tipo: TipoAlcance,
    onTipo: (TipoAlcance) -> Unit,
    periodos: List<Pair<String, String>>,
    periodo: String?,
    usarRango: Boolean,
    rangoTxt: String?,
    onPeriodo: (String) -> Unit,
    onRango: () -> Unit,
    etiquetas: List<String>,
    etiquetasElegidas: Set<String>,
    onEtiqueta: (String) -> Unit,
    resumen: String,
    tamano: String?,
    sello: ExportVariant,
    onSello: (ExportVariant) -> Unit,
    calidad: CompresionExport,
    onCalidad: (CompresionExport) -> Unit,
    masOpciones: Boolean,
    onMasOpciones: () -> Unit,
    paraIa: Boolean,
    onParaIa: (Boolean) -> Unit,
    nombreZip: String,
    onNombreZip: (String) -> Unit,
) {
    ExportOpcionesAlcance(haySeleccion = haySeleccion, nSeleccion = nSeleccion, tipo = tipo, onTipo = onTipo, periodos = periodos, periodo = periodo, usarRango = usarRango, rangoTxt = rangoTxt, onPeriodo = onPeriodo, onRango = onRango, etiquetas = etiquetas, etiquetasElegidas = etiquetasElegidas, onEtiqueta = onEtiqueta, resumen = resumen, tamano = tamano)
    ExportOpcionesFormato(sello = sello, onSello = onSello, calidad = calidad, onCalidad = onCalidad, masOpciones = masOpciones, onMasOpciones = onMasOpciones, paraIa = paraIa, onParaIa = onParaIa, nombreZip = nombreZip, onNombreZip = onNombreZip)
}

/** Primera parte de las opciones: Qué exportar (+ periodos / etiquetas) y el resumen en vivo. */
@Composable
internal fun ExportOpcionesAlcance(
haySeleccion: Boolean,
    nSeleccion: Int,
    tipo: TipoAlcance,
    onTipo: (TipoAlcance) -> Unit,
    periodos: List<Pair<String, String>>,
    periodo: String?,
    usarRango: Boolean,
    rangoTxt: String?,
    onPeriodo: (String) -> Unit,
    onRango: () -> Unit,
    etiquetas: List<String>,
    etiquetasElegidas: Set<String>,
    onEtiqueta: (String) -> Unit,
    resumen: String,
    tamano: String?,
) {
    val ui = MaterialTheme.ui
    TituloSeccion("Qué exportar")
    val tipos = buildList {
        if (haySeleccion) add(TipoAlcance.SELECCION)
        add(TipoAlcance.TODO); add(TipoAlcance.PERIODO)
        if (etiquetas.isNotEmpty()) add(TipoAlcance.ETIQUETA)
    }
    // pocas opciones (≤ 4): todas a la vista, en filas ordenadas (nunca una opción escondida tras el borde)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tipos.forEach { t ->
            ChipExport(
                when (t) {
                    TipoAlcance.SELECCION -> "Seleccionadas ($nSeleccion)"
                    TipoAlcance.TODO -> "Todo"
                    TipoAlcance.PERIODO -> "Periodo"
                    TipoAlcance.ETIQUETA -> "Etiqueta"
                },
                selected = t == tipo,
            ) { onTipo(t) }
        }
    }
    AnimatedVisibility(tipo == TipoAlcance.PERIODO, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(periodos, key = { it.first }) { (id, nombre) -> ChipExport(nombre, !usarRango && periodo == id) { onPeriodo(id) } }
            item(key = "\u0000rango") { ChipExport(if (usarRango && rangoTxt != null) rangoTxt else "Rango de fechas…", usarRango) { onRango() } }
        }
    }
    AnimatedVisibility(tipo == TipoAlcance.ETIQUETA, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(etiquetas, key = { it }) { e ->
                ChipExport("#$e", etiquetasElegidas.any { Etiquetas.clave(it) == Etiquetas.clave(e) }) { onEtiqueta(e) }
            }
        }
    }
    // resumen en vivo: fotos, incidencias y tamaño estimado
    Row(
        Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ui.card).padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(ui.accent))
        Box(Modifier.width(10.dp))
        Column {
            Text(resumen, color = ui.label, fontWeight = FontWeight.SemiBold)
            if (tamano != null) Text(tamano, color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Segunda parte: Sello, Calidad y «Más opciones». */
@Composable
internal fun ExportOpcionesFormato(
    sello: ExportVariant,
    onSello: (ExportVariant) -> Unit,
    calidad: CompresionExport,
    onCalidad: (CompresionExport) -> Unit,
    masOpciones: Boolean,
    onMasOpciones: () -> Unit,
    paraIa: Boolean,
    onParaIa: (Boolean) -> Unit,
    nombreZip: String,
    onNombreZip: (String) -> Unit,
) {
    val ui = MaterialTheme.ui
    TituloSeccion("Sello")
    SegmentosExport(ExportVariant.entries, sello, { it.label }, onSello)
    Ayuda(sello.ayuda)

    TituloSeccion("Calidad")
    SegmentosExport(CompresionExport.entries, calidad, { it.corto }, onCalidad)
    Ayuda(calidad.ayuda)

    // opciones avanzadas plegadas
    Row(
        Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onMasOpciones).padding(vertical = 8.dp, horizontal = 4.dp)
            .semantics { contentDescription = if (masOpciones) "Menos opciones" else "Más opciones" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (masOpciones) "Menos opciones ▾" else "Más opciones ▸", color = ui.accent, fontWeight = FontWeight.SemiBold)
    }
    AnimatedVisibility(masOpciones, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ui.card).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { onParaIa(!paraIa) }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Copias para IA", color = ui.label)
                    Text("Carpeta para_ia/ · 1600 px, para subirlas a una IA", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    paraIa, onParaIa,
                    colors = SwitchDefaults.colors(checkedTrackColor = ui.accent, checkedThumbColor = ui.onAccent, uncheckedTrackColor = ui.fill, uncheckedBorderColor = ui.opaqueSeparator),
                )
            }
            OutlinedTextField(
                nombreZip, onNombreZip, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text("Nombre del archivo") }, suffix = { Text(".zip", color = ui.secondaryLabel) },
            )
        }
    }
}

/** Resultado dentro de la hoja: ZIP listo, ahorro y acciones (Compartir / Guardar en Descargas). */
@Composable
private fun ExportResultado(
    fotos: Int,
    zip: File,
    resumen: ResumenCompresion,
    calidad: CompresionExport,
    onCompartir: () -> Unit,
    onDescargas: () -> Unit,
    onListo: () -> Unit,
) {
    val ui = MaterialTheme.ui
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(top = 8.dp).size(56.dp).clip(CircleShape).background(ui.green), contentAlignment = Alignment.Center) {
            Icon(AppIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Text("ZIP listo", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ui.label, modifier = Modifier.padding(top = 10.dp))
        Text("${fotosTxt(fotos)} · ${ResumenCompresion.mb(zip.length())}", color = ui.secondaryLabel, modifier = Modifier.padding(top = 2.dp))
        if (resumen.archivos > 0) Text(
            (if (calidad.comprime) "Fotos ${calidad.corto}: " else "Fotos sin comprimir: ") + resumen.texto(),
            color = ui.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp),
        )
        Text(zip.name, color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(20.dp))
        Button(onClick = onCompartir, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(AppIcons.Share, contentDescription = null, modifier = Modifier.size(22.dp)); Box(Modifier.width(10.dp))
            Text("Compartir", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onDescargas, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
            Icon(AppIcons.Download, contentDescription = null, tint = ui.accent, modifier = Modifier.size(20.dp)); Box(Modifier.width(10.dp))
            Text("Guardar en Descargas", color = ui.accent)
        }
        TextButton(onClick = onListo, modifier = Modifier.padding(top = 6.dp)) { Text("Listo", color = ui.accent) }
    }
}
