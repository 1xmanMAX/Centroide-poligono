@file:OptIn(ExperimentalLayoutApi::class)

package com.scannerpromax.ui.geo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scannerpromax.di.AppContainer
import com.scannerpromax.geo.DatosLote
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.Incidencia
import com.scannerpromax.geo.Lote
import com.scannerpromax.geo.Partida
import com.scannerpromax.geo.ProblemaLote
import com.scannerpromax.geo.TipoIncidencia
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.launch

/** Estado del formulario de un lote (sobrevive al giro de pantalla). */
@Stable
internal class BatchFormState(
    partida: String? = null,
    problema: Boolean = false,
    incidencia: String? = null,
    fase: FaseIncidencia? = null,
) {
    var partida by mutableStateOf(partida)
    var buscar by mutableStateOf("")
    var ref by mutableStateOf("")
    var desc by mutableStateOf("")
    var prog by mutableStateOf("")
    var tags by mutableStateOf("")
    var problema by mutableStateOf(problema)
    /** null = incidencia NUEVA. */
    var incidencia by mutableStateOf(incidencia)
    var tipo by mutableStateOf<TipoIncidencia?>(null)
    var fase by mutableStateOf(fase ?: if (incidencia == null) FaseIncidencia.INICIO else FaseIncidencia.SEGUIMIENTO)
    var afectadas by mutableStateOf(setOfNotNull(partida))
    var probDesc by mutableStateOf("")
    /** «Más datos» desplegado (detalle, progresiva, etiquetas). */
    var masDatos by mutableStateOf(false)

    /** Siempre se puede guardar: sin tipo, el problema nuevo queda como «Otro» (se cambia luego en Incidencias). */
    val valido: Boolean get() = true

    fun elegirIncidencia(id: String?) {
        incidencia = id
        if (fase != FaseIncidencia.FIN) fase = if (id == null) FaseIncidencia.INICIO else FaseIncidencia.SEGUIMIENTO
    }

    /** Etiquetas elegidas (se guardan en [tags] separadas por comas). */
    fun etiquetas(): List<String> = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun toggleEtiqueta(e: String) {
        val cur = etiquetas()
        tags = (if (com.scannerpromax.geo.Etiquetas.tiene(cur, e)) com.scannerpromax.geo.Etiquetas.quitarDeFoto(cur, e) else cur + e).joinToString(", ")
    }

    fun toDatos(): DatosLote = DatosLote(
        partida = partida, ref = ref, descripcion = desc, progresiva = prog,
        etiquetas = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        problema = if (!problema) null else ProblemaLote(
            tipo = tipo ?: TipoIncidencia.OTRO, incidenciaId = incidencia, fase = fase,
            partidas = afectadas.toList(), descripcion = probDesc,
        ),
    )

    /** Rellena con los datos que ya tenga la primera foto del lote (completar desde la galería). */
    fun prefill(m: GeoPhotoMeta?) {
        if (m == null) return
        if (m.partida != null) { partida = m.partida; afectadas = afectadas + m.partida }
        ref = m.ref; desc = m.descripcion; prog = m.progresiva
        if (m.etiquetas.isNotEmpty() || !m.sinDatos) tags = m.etiquetas.joinToString(", ")
        masDatos = desc.isNotBlank() || prog.isNotBlank()
    }

    companion object {
        val Saver = listSaver<BatchFormState, Any?>(
            save = {
                listOf(it.partida, it.buscar, it.ref, it.desc, it.prog, it.tags, it.problema, it.incidencia, it.tipo?.name, it.fase.name,
                    ArrayList(it.afectadas), it.probDesc, it.masDatos)
            },
            restore = { l ->
                BatchFormState(l[0] as String?, l[6] as Boolean, l[7] as String?, FaseIncidencia.valueOf(l[9] as String)).apply {
                    buscar = l[1] as String; ref = l[2] as String; desc = l[3] as String; prog = l[4] as String; tags = l[5] as String
                    tipo = (l[8] as String?)?.let { TipoIncidencia.valueOf(it) }
                    @Suppress("UNCHECKED_CAST")
                    afectadas = (l[10] as List<String>).toSet()
                    probDesc = l[11] as String
                    masDatos = l[12] as Boolean
                }
            },
        )
    }
}

/** Partidas que coinciden con la búsqueda (código o nombre, sin distinguir mayúsculas ni tildes). */
internal fun searchPartidas(all: List<Partida>, q: String): List<Partida> {
    fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    val t = norm(q.trim())
    if (t.isEmpty()) return all
    val words = t.split(Regex("\\s+"))
    return all.filter { p -> val e = norm(p.etiqueta); words.all { e.contains(it) } }
}

/**
 * Sugerencias de descripción para el lote: primero las «descripciones frecuentes» del proyecto y luego las últimas
 * usadas en sus fotos (la más reciente primero), sin repetir ni vacías.
 */
internal fun descripcionSugerencias(frecuentes: List<String>, fotos: List<GeoPhotoMeta>, max: Int = 8): List<String> =
    (frecuentes.map { it.trim() } + fotos.filterNot { it.sinDatos }.sortedByDescending { it.captureTimeMs }.map { it.ref.trim() })
        .filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(max)

/**
 * Pantalla del lote MUY ligera (tras «Siguiente» en la cámara, o «Completar» desde la carpeta): todo es opcional y
 * con valores recordados. Descripción con sugerencias de un toque (frecuentes y últimas usadas), la partida de la
 * última vez ya puesta (se cambia con un toque), «Más datos» plegado (detalle, progresiva, etiquetas) y el problema
 * solo si se marcó en la cámara. Guardar = un toque (vacío = «Guardar sin descripción»). Tocar una foto = ajustar su
 * encuadre. Si se sale sin guardar, las fotos quedan «Sin datos».
 */
@Composable
internal fun GeoBatchScreen(
    container: AppContainer,
    pid: String,
    loteId: String,
    fromCamera: Boolean,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onFinish: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val processing by store.processing.collectAsState()
    val db = dbs[pid] ?: run { Centered { Text("Proyecto no encontrado") }; return }
    val p = db.proyecto
    val scope = rememberCoroutineScope()
    // fotos del lote ("" = las «Sin datos» sin lote, de versiones anteriores)
    val fotos = remember(db.fotos, loteId) {
        db.fotos.filter { if (loteId.isEmpty() || loteId == "-") it.loteId == null && it.sinDatos else it.loteId == loteId }
            .let { all -> all.filter { it.sinDatos }.ifEmpty { all } }.sortedBy { it.numero }
    }
    val lote: Lote? = db.lotes.firstOrNull { it.id == loteId }
    val state = rememberSaveable(loteId, saver = BatchFormState.Saver) {
        BatchFormState(
            partida = p.ultimaPartida?.takeIf { c -> p.partidas.any { it.codigo == c } },
            problema = lote?.problema == true,
            incidencia = lote?.incidenciaId,
            fase = lote?.fase,
        ).apply {
            // la última etiqueta usada (si sigue activa) ya viene elegida
            com.scannerpromax.geo.Etiquetas.buscar(com.scannerpromax.geo.Etiquetas.activas(p.etiquetas), p.ultimaEtiqueta)?.let { tags = it.nombre }
            prefill(fotos.firstOrNull { !it.sinDatos || it.ref.isNotBlank() || it.partida != null })
        }
    }
    var nuevaEtiqueta by remember { mutableStateOf(false) }
    val sugerencias = remember(p.descripcionesFrecuentes, db.fotos) { descripcionSugerencias(p.descripcionesFrecuentes, db.fotos) }
    var busy by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf<GeoPhotoMeta?>(null) }
    var adjustingDate by remember { mutableStateOf(false) }
    BackHandler(enabled = busy) { }

    /** «Ajustar fecha y hora» del lote (o restaurar): el sello de cada foto se regenera desde su original. */
    fun changeDates(restore: Boolean, ajuste: com.scannerpromax.geo.AjusteFecha?) {
        adjustingDate = false
        val ids = fotos.map { it.id }
        busy = true
        scope.launch {
            runCatching { if (restore) store.restoreDates(pid, ids) else store.editDates(pid, ids, ajuste!!) }
                .onSuccess { toast(ctx, if (restore) "Fecha original restaurada en ${fotosTxt(it.size)}" else "Fecha y hora ajustadas en ${fotosTxt(it.size)}") }
                .onFailure { toast(ctx, "Error: ${it.message}") }
            busy = false
        }
    }

    fun save(then: () -> Unit) {
        if (busy || fotos.isEmpty()) return
        busy = true
        scope.launch {
            runCatching { store.applyBatch(pid, fotos.map { it.id }, state.toDatos()) }
                .onSuccess { inc ->
                    toast(ctx, "Guardado en ${fotosTxt(fotos.size)}" + (inc?.let { " · ${it.codigo} ${state.fase.label}" + if (!it.abierta) " (cerrada)" else "" } ?: ""))
                    busy = false
                    then()
                }
                .onFailure { busy = false; toast(ctx, "No se pudo guardar: ${it.message}") }
        }
    }
    val vacio = state.ref.isBlank() && state.desc.isBlank()

    GeoListScreen(
        title = "Datos del lote",
        subtitle = "${p.nombre} · ${fotosTxt(fotos.size)}",
        onBack = onBack,
        bottom = {
            val enabled = !busy && fotos.isNotEmpty()
            if (fromCamera) {
                // poca altura (horizontal): los dos botones en una fila para dejar sitio al formulario
                val bajo = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
                val seguir: @Composable (Modifier) -> Unit = { mod ->
                    Button(onClick = { save(onContinue) }, enabled = enabled, modifier = mod.height(if (bajo) 48.dp else 56.dp)) {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        else Text(if (vacio) "Guardar sin descripción y seguir" else "Guardar y seguir tomando", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                val terminar: @Composable (Modifier) -> Unit = { mod ->
                    OutlinedButton(onClick = { save(onFinish) }, enabled = enabled, modifier = mod) { Text("Guardar y terminar", maxLines = 1) }
                }
                if (bajo) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    terminar(Modifier.weight(1f).height(48.dp)); seguir(Modifier.weight(1.4f))
                } else { seguir(Modifier.fillMaxWidth()); terminar(Modifier.fillMaxWidth()) }
            } else {
                Button(onClick = { save(onBack) }, enabled = enabled, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    else Text(if (vacio) "Guardar sin descripción (${fotos.size})" else "Guardar en ${fotosTxt(fotos.size)}")
                }
            }
        },
    ) {
        item {
            Gap(4)
            androidx.compose.foundation.layout.Box(Modifier.padding(horizontal = 16.dp)) {
                BatchStrip(store, fotos, processing, 0, onReview = { cropping = it }, size = 64)
            }
            if (fotos.any { it.recorte != null }) Text(
                "Toca una foto para ajustar su encuadre (recorte ${p.formato.corto}).",
                color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (fotos.isNotEmpty()) Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val f0 = fotos.minByOrNull { it.captureTimeMs }!!
                Text(
                    fmtDateTime(f0.captureTimeMs, f0.timeZoneId) + if (fotos.any { it.fechaEditada }) " · fecha editada" else "",
                    color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                TextButton(enabled = !busy, onClick = { adjustingDate = true }) { Text("Ajustar fecha y hora") }
            }
        }
        batchFormItems(
            state = state,
            partidas = p.partidas,
            frecuentes = sugerencias,
            abiertas = db.incidencias.filter { it.abierta || it.id == state.incidencia },
            etiquetas = p.etiquetas,
            onNuevaEtiqueta = { nuevaEtiqueta = true },
            problemaDesdeCamara = lote?.problema == true,
            onNewPartida = { code ->
                scope.launch {
                    val line = code.trim()
                    val pa = Partida(line.substringBefore(' ').trim(), line.substringAfter(' ', "").trim())
                    store.updateProject(pid) { it.copy(partidas = (it.partidas + pa).distinctBy { x -> x.codigo }) }
                    state.partida = pa.codigo; state.buscar = ""
                }
            },
        )
        item {
            Gap(8)
            Text(
                "Todo es opcional. Estos datos no se imprimen en la foto: van en sus metadatos (EXIF/XMP) y en el ZIP para la IA. " +
                    "Si sales sin guardar, las fotos quedan «Sin datos» y puedes completarlas desde la carpeta del proyecto.",
                color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
    cropping?.let { m -> CropDialog(store, m, onDismiss = { cropping = null }) }
    if (nuevaEtiqueta) EtiquetaNombreDialog("Nueva etiqueta", p.etiquetas, onDismiss = { nuevaEtiqueta = false }) { e ->
        nuevaEtiqueta = false
        scope.launch { store.createEtiqueta(pid, e) }
        state.toggleEtiqueta(e)
    }
    if (adjustingDate) AjustarFechaDialog(
        fotos, onDismiss = { adjustingDate = false },
        onApply = { changeDates(false, it) }, onRestore = { changeDates(true, null) },
    )
}

/** Contenido del formulario (sin almacén: se prueba también en el tema oscuro). [frecuentes] = sugerencias de un toque. */
internal fun androidx.compose.foundation.lazy.LazyListScope.batchFormItems(
    state: BatchFormState,
    partidas: List<Partida>,
    abiertas: List<Incidencia>,
    onNewPartida: (String) -> Unit,
    frecuentes: List<String> = emptyList(),
    etiquetas: List<com.scannerpromax.geo.Etiqueta> = emptyList(),
    onNuevaEtiqueta: () -> Unit = {},
    /** El problema se marcó en la cámara (si no, se marcó aquí con el interruptor). */
    problemaDesdeCamara: Boolean = false,
) {
    item {
        SectionLabel("Descripción (opcional, igual para todas)")
        Card {
            OutlinedTextField(state.ref, { state.ref = it }, label = { Text("Qué se ve (eje, frente, elemento…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            // un toque pone la descripción (frecuentes del proyecto y últimas usadas)
            if (frecuentes.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                frecuentes.forEach { d -> FilterChip(state.ref == d, { state.ref = if (state.ref == d) "" else d }, { Text(d, maxLines = 1, overflow = TextOverflow.Ellipsis) }) }
            }
        }
    }
    item {
        // etiqueta de una palabra (pestañas de la galería): la última usada ya viene elegida; un toque pone o quita
        SectionLabel("Etiqueta")
        Card {
            EtiquetasSelector(
                etiquetas, state.etiquetas(),
                onToggle = { e -> state.toggleEtiqueta(e) },
                onNueva = onNuevaEtiqueta,
            )
        }
    }
    item { PartidaPicker(state, partidas, onNewPartida) }
    item {
        Gap(4)
        TextButton(onClick = { state.masDatos = !state.masDatos }, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(if (state.masDatos) "▾ Menos datos" else "▸ Más datos (detalle, progresiva)")
        }
        if (state.masDatos) Card {
            OutlinedTextField(state.desc, { state.desc = it }, label = { Text("Descripción detallada (opcional)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(state.prog, { state.prog = it }, label = { Text("Progresiva (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }
    item {
        if (state.problema) {
            SectionLabel(if (problemaDesdeCamara) "Problema marcado en la cámara" else "Hay un problema")
            Card {
                ProblemToggle(
                    ShootControlsState(
                        problema = state.problema, incidencia = state.incidencia, abiertas = abiertas,
                        onProblema = { state.problema = it },
                        onIncidencia = { state.elegirIncidencia(it) },
                    ),
                    onDark = false,
                )
                ProblemFields(state, partidas, abiertas)
            }
        } else Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // por defecto todo es normal; el problema (incidencia nueva o continuación) se marca aquí
            Text("Hay un problema", color = MaterialTheme.ui.label, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(checked = false, onCheckedChange = { state.problema = it })
        }
    }
}

@Composable
private fun PartidaPicker(state: BatchFormState, partidas: List<Partida>, onNewPartida: (String) -> Unit) {
    val ui = MaterialTheme.ui
    SectionLabel("Partida / actividad")
    Card {
        val sel = partidas.firstOrNull { it.codigo == state.partida }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(sel?.etiqueta ?: state.partida ?: "Sin partida", color = ui.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (state.partida != null) TextButton(onClick = { state.partida = null }) { Text("Quitar") }
        }
        // las primeras partidas como chips de un toque (la recordada ya está elegida)
        val quick = partidas.take(QUICK_PARTIDAS)
        if (quick.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            quick.forEach { pa ->
                FilterChip(pa.codigo == state.partida, {
                    state.partida = pa.codigo; state.afectadas = state.afectadas + pa.codigo
                }, { Text(pa.etiqueta, maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
        }
        if (partidas.size > QUICK_PARTIDAS || partidas.isEmpty() || state.buscar.isNotEmpty()) {
            OutlinedTextField(
                state.buscar, { state.buscar = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(if (partidas.isEmpty()) "Nueva partida (código y nombre, opcional)" else "Buscar otra partida (código o nombre)") },
            )
        }
        if (state.buscar.isNotBlank()) {
            val found = searchPartidas(partidas, state.buscar)
            val shown = found.take(30)
            Column(Modifier.clip(RoundedCornerShape(8.dp)).background(ui.fill)) {
                shown.forEach { pa ->
                    val isSel = pa.codigo == state.partida
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.RadioButton) {
                            state.partida = pa.codigo; state.afectadas = state.afectadas + pa.codigo; state.buscar = ""
                        }.background(if (isSel) ui.accent else Color.Transparent).padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(pa.codigo, color = if (isSel) ui.onAccent else ui.label, fontWeight = FontWeight.SemiBold)
                        Text("  " + pa.nombre, color = if (isSel) ui.onAccent else ui.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (found.size > shown.size) Text("…y ${found.size - shown.size} más: escribe para filtrar.", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            val q = state.buscar.trim()
            if (partidas.none { it.codigo.equals(q.substringBefore(' '), ignoreCase = true) }) {
                TextButton(onClick = { onNewPartida(q) }) { Text("Añadir «$q» como partida nueva", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** Partidas que se ofrecen como chips de un toque (las demás, con el buscador). */
private const val QUICK_PARTIDAS = 6

@Composable
private fun ProblemFields(state: BatchFormState, partidas: List<Partida>, abiertas: List<Incidencia>) {
    val ui = MaterialTheme.ui
    val existing = abiertas.firstOrNull { it.id == state.incidencia }
    if (existing == null) {
        Text("Tipo de problema", color = ui.label, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TipoIncidencia.entries.forEach { t -> FilterChip(state.tipo == t, { state.tipo = t }, { Text(t.label) }) }
        }
    } else {
        Text(
            "${existing.codigo} · ${existing.tipo.label} — desde ${fmtDate(existing.inicioMs)}" + if (existing.descripcion.isNotBlank()) "\n${existing.descripcion}" else "",
            color = ui.label,
        )
    }
    Text("Fase que muestran estas fotos", color = ui.label, fontWeight = FontWeight.SemiBold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FaseIncidencia.entries.forEach { fa -> FilterChip(state.fase == fa, { state.fase = fa }, { Text(fa.label) }) }
    }
    Text(
        when (state.fase) {
            FaseIncidencia.INICIO -> "INICIO: empieza el problema (fecha de inicio = primera foto del lote)."
            FaseIncidencia.SEGUIMIENTO -> "SEGUIMIENTO: el problema sigue; la incidencia queda abierta."
            FaseIncidencia.FIN -> "FIN: el problema terminó; la incidencia se CIERRA con la hora de la última foto."
        },
        color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
    )
    if (partidas.isNotEmpty()) {
        Text("Partidas afectadas", color = ui.label, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            partidas.forEach { pa ->
                FilterChip(pa.codigo in state.afectadas, {
                    state.afectadas = if (pa.codigo in state.afectadas) state.afectadas - pa.codigo else state.afectadas + pa.codigo
                }, { Text(pa.codigo) })
            }
        }
    }
    OutlinedTextField(
        state.probDesc, { state.probDesc = it }, minLines = 2, modifier = Modifier.fillMaxWidth(),
        label = { Text(if (existing == null) "Descripción del problema" else "Novedades del problema (se añaden a la incidencia)") },
    )
}
