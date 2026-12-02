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

    /** Se puede guardar: con problema NUEVO hace falta el tipo. */
    val valido: Boolean get() = !problema || incidencia != null || tipo != null

    fun elegirIncidencia(id: String?) {
        incidencia = id
        if (fase != FaseIncidencia.FIN) fase = if (id == null) FaseIncidencia.INICIO else FaseIncidencia.SEGUIMIENTO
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
        ref = m.ref; desc = m.descripcion; prog = m.progresiva; tags = m.etiquetas.joinToString(", ")
    }

    companion object {
        val Saver = listSaver<BatchFormState, Any?>(
            save = {
                listOf(it.partida, it.buscar, it.ref, it.desc, it.prog, it.tags, it.problema, it.incidencia, it.tipo?.name, it.fase.name,
                    ArrayList(it.afectadas), it.probDesc)
            },
            restore = { l ->
                BatchFormState(l[0] as String?, l[6] as Boolean, l[7] as String?, FaseIncidencia.valueOf(l[9] as String)).apply {
                    buscar = l[1] as String; ref = l[2] as String; desc = l[3] as String; prog = l[4] as String; tags = l[5] as String
                    tipo = (l[8] as String?)?.let { TipoIncidencia.valueOf(it) }
                    @Suppress("UNCHECKED_CAST")
                    afectadas = (l[10] as List<String>).toSet()
                    probDesc = l[11] as String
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
 * Formulario ÚNICO para todas las fotos de un lote (tras «Siguiente» en la cámara, o «Completar» desde la galería):
 * partida (lista con buscador; la última usada preseleccionada), descripción corta y detallada, progresiva,
 * etiquetas y, si hubo problema, la incidencia (tipo, nueva o abierta, fase, partidas afectadas y descripción).
 * Guardar aplica lo mismo a todas (metadatos; el sello no cambia). Si se sale sin guardar, quedan «Sin datos».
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
        ).apply { prefill(fotos.firstOrNull { !it.sinDatos || it.ref.isNotBlank() || it.partida != null }) }
    }
    var busy by remember { mutableStateOf(false) }
    BackHandler(enabled = busy) { }

    fun save(then: () -> Unit) {
        if (busy || fotos.isEmpty() || !state.valido) return
        busy = true
        scope.launch {
            runCatching { store.applyBatch(pid, fotos.map { it.id }, state.toDatos()) }
                .onSuccess { inc ->
                    toast(ctx, "Datos guardados en ${fotos.size} foto(s)" + (inc?.let { " · ${it.codigo} ${state.fase.label}" + if (!it.abierta) " (cerrada)" else "" } ?: ""))
                    busy = false
                    then()
                }
                .onFailure { busy = false; toast(ctx, "No se pudo guardar: ${it.message}") }
        }
    }

    GeoListScreen(
        title = "Datos del lote",
        subtitle = "${p.nombre} · ${fotos.size} foto(s)",
        onBack = onBack,
        bottom = {
            if (!state.valido) Text("Elige el tipo de problema.", color = MaterialTheme.ui.red, style = MaterialTheme.typography.bodySmall)
            if (fromCamera) {
                Button(onClick = { save(onContinue) }, enabled = !busy && fotos.isNotEmpty() && state.valido, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    else Text("Guardar y seguir tomando")
                }
                OutlinedButton(onClick = { save(onFinish) }, enabled = !busy && fotos.isNotEmpty() && state.valido, modifier = Modifier.fillMaxWidth()) { Text("Guardar y terminar") }
            } else {
                Button(onClick = { save(onBack) }, enabled = !busy && fotos.isNotEmpty() && state.valido, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    else Text("Guardar en ${fotos.size} foto(s)")
                }
            }
        },
    ) {
        item {
            Gap(4)
            androidx.compose.foundation.layout.Box(Modifier.padding(horizontal = 16.dp)) {
                BatchStrip(store, fotos, processing, 0, onReview = {}, size = 64)
            }
        }
        batchFormItems(
            state = state,
            partidas = p.partidas,
            frecuentes = p.descripcionesFrecuentes,
            abiertas = db.incidencias.filter { it.abierta || it.id == state.incidencia },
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
                "Estos datos no se imprimen en la foto: van en sus metadatos (EXIF/XMP) y en el ZIP para la IA. " +
                    "Si sales sin guardar, las fotos quedan «Sin datos» y puedes completarlas desde la galería del proyecto.",
                color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

/** Contenido del formulario (sin almacén: se prueba también en el tema oscuro). */
internal fun androidx.compose.foundation.lazy.LazyListScope.batchFormItems(
    state: BatchFormState,
    partidas: List<Partida>,
    abiertas: List<Incidencia>,
    onNewPartida: (String) -> Unit,
    frecuentes: List<String> = emptyList(),
) {
    item { PartidaPicker(state, partidas, onNewPartida) }
    item {
        SectionLabel("Descripción (igual para todas las fotos)")
        Card {
            OutlinedTextField(state.ref, { state.ref = it }, label = { Text("Descripción corta (eje, frente, elemento…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            // descripciones frecuentes del proyecto (Configurar proyecto): un toque las pone
            if (frecuentes.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                frecuentes.forEach { d -> FilterChip(state.ref == d, { state.ref = if (state.ref == d) "" else d }, { Text(d, maxLines = 1) }) }
            }
            OutlinedTextField(state.desc, { state.desc = it }, label = { Text("Descripción detallada (opcional)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(state.prog, { state.prog = it }, label = { Text("Progresiva (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(state.tags, { state.tags = it }, label = { Text("Etiquetas (separadas por comas)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }
    item {
        SectionLabel("¿Hubo algún problema?")
        Card {
            ProblemToggle(
                ShootControlsState(
                    problema = state.problema, incidencia = state.incidencia, abiertas = abiertas,
                    onProblema = { state.problema = it },
                    onIncidencia = { state.elegirIncidencia(it) },
                ),
                onDark = false,
            )
            if (state.problema) ProblemFields(state, partidas, abiertas)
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
            Text(sel?.etiqueta ?: state.partida ?: "Sin partida", color = ui.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (state.partida != null) TextButton(onClick = { state.partida = null }) { Text("Quitar") }
        }
        if (partidas.isEmpty() && state.buscar.isBlank()) Text(
            "El proyecto aún no tiene partidas: escribe una («02.01 Concreto en zapatas») o pégalas luego en «Datos del proyecto».",
            color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            state.buscar, { state.buscar = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(if (partidas.isEmpty()) "Nueva partida (código y nombre)" else "Buscar partida (código o nombre)") },
        )
        val found = searchPartidas(partidas, state.buscar)
        val shown = found.take(if (state.buscar.isBlank()) 8 else 30)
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
        if (q.isNotEmpty() && partidas.none { it.codigo.equals(q.substringBefore(' '), ignoreCase = true) }) {
            TextButton(onClick = { onNewPartida(q) }) { Text("Añadir «$q» como partida nueva", maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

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
