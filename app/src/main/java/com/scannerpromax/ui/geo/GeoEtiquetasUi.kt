@file:OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.scannerpromax.ui.geo

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.scannerpromax.di.AppContainer
import com.scannerpromax.geo.Etiqueta
import com.scannerpromax.geo.Etiquetas
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.launch

/** Píldora (pestaña o etiqueta): seleccionada = fondo de acento y texto sobre acento; si no, gris del tema. */
@Composable
internal fun Pildora(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val ui = MaterialTheme.ui
    Text(
        text,
        color = if (selected) ui.onAccent else ui.label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(if (selected) ui.accent else ui.fill)
            .combinedClickable(onLongClick = onLongClick, onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

/**
 * Barra de pestañas en píldora (estilo Telegram), con desplazamiento horizontal: «Todo» y una por etiqueta ACTIVA,
 * con su contador. Toque largo en una etiqueta = renombrar o archivar. [onNueva] = «+» al final.
 */
@Composable
internal fun PestanasEtiquetas(
    pestanas: List<String>,
    contadores: Map<String?, Int>,
    seleccion: String?,
    onSelect: (String?) -> Unit,
    onRenombrar: (String) -> Unit,
    onArchivar: (String) -> Unit,
    onNueva: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item(key = "\u0000todo") { Pildora(conContador("Todo", contadores[null]), seleccion == null) { onSelect(null) } }
        items(pestanas, key = { it }) { e ->
            var menu by remember { mutableStateOf(false) }
            Box {
                Pildora(conContador(e, contadores[e]), Etiquetas.clave(e) == seleccion?.let(Etiquetas::clave), onLongClick = { menu = true }) { onSelect(e) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = MaterialTheme.ui.elevated) {
                    DropdownMenuItem(text = { Text("Renombrar «$e»", color = MaterialTheme.ui.label) }, onClick = { menu = false; onRenombrar(e) })
                    DropdownMenuItem(text = { Text("Archivar (sus fotos siguen en Todo)", color = MaterialTheme.ui.label) }, onClick = { menu = false; onArchivar(e) })
                }
            }
        }
        item(key = "\u0000nueva") { Pildora("+", false) { onNueva() } }
    }
}

private fun conContador(t: String, n: Int?) = if (n == null) t else "$t $n"

/** Nombre de una etiqueta nueva o renombrada, con la validación (una palabra, sin repetir) a la vista. */
@Composable
internal fun EtiquetaNombreDialog(
    titulo: String,
    lista: List<Etiqueta>,
    inicial: String = "",
    excepto: String? = null,
    onDismiss: () -> Unit,
    onOk: (String) -> Unit,
) {
    var text by remember { mutableStateOf(inicial) }
    val v = Etiquetas.validar(text, lista, excepto)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text("Una palabra (p. ej. MovTierras)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(
                    when {
                        text.isBlank() -> "Sin espacios: «mov tierras» queda «MovTierras». Se permite guion."
                        v is Etiquetas.Validacion.Ok -> "Quedará: #${v.nombre}"
                        else -> (v as Etiquetas.Validacion.Error).mensaje
                    },
                    color = if (v is Etiquetas.Validacion.Error && text.isNotBlank()) MaterialTheme.ui.red else MaterialTheme.ui.secondaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(enabled = v is Etiquetas.Validacion.Ok, onClick = { (v as? Etiquetas.Validacion.Ok)?.let { onOk(it.nombre) } }) { Text("Aceptar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/**
 * Chips «# Etiqueta» para elegir (activas del proyecto, más las que ya lleve la foto aunque estén archivadas o sean
 * antiguas) y «+ Nueva». Un toque pone o quita.
 */
@Composable
internal fun EtiquetasSelector(
    lista: List<Etiqueta>,
    seleccion: List<String>,
    onToggle: (String) -> Unit,
    onNueva: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val opciones = (Etiquetas.activas(lista).map { it.nombre } + seleccion).distinctBy { Etiquetas.clave(it) }
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        opciones.forEach { e -> Pildora("# $e", Etiquetas.tiene(seleccion, e)) { onToggle(e) } }
        Pildora("+ Nueva", false) { onNueva() }
    }
}

/** «Etiquetar (n)» de la selección múltiple: elegir etiquetas y ponerlas o quitarlas de todas. */
@Composable
internal fun EtiquetarDialog(
    n: Int,
    lista: List<Etiqueta>,
    onDismiss: () -> Unit,
    onApply: (poner: List<String>, quitar: List<String>) -> Unit,
) {
    var sel by remember { mutableStateOf(emptyList<String>()) }
    var nueva by remember { mutableStateOf(false) }
    val extra = remember { mutableStateOf(emptyList<Etiqueta>()) }
    val todas = lista + extra.value
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Etiquetar ${fotosTxt(n)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EtiquetasSelector(todas, sel, onToggle = { e -> sel = if (Etiquetas.tiene(sel, e)) Etiquetas.quitarDeFoto(sel, e) else sel + e }, onNueva = { nueva = true })
                Text("«Poner» las añade (conservan las que ya tengan); «Quitar» quita las elegidas.", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = sel.isNotEmpty(), onClick = { onApply(sel, emptyList()) }) { Text("Poner") } },
        dismissButton = {
            Row {
                TextButton(enabled = sel.isNotEmpty(), onClick = { onApply(emptyList(), sel) }) { Text("Quitar", color = MaterialTheme.ui.red) }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )
    if (nueva) EtiquetaNombreDialog("Nueva etiqueta", todas, onDismiss = { nueva = false }) { e ->
        nueva = false; extra.value = extra.value + Etiqueta(e); sel = sel + e
    }
}

// =====================================================================================================  gestión

/** «Etiquetas…» del menú ⋮: crear, renombrar, ordenar, archivar/desarchivar y eliminar. */
@Composable
internal fun GeoEtiquetasScreen(container: AppContainer, pid: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val db = dbs[pid] ?: run { Centered { Text("Proyecto no encontrado") }; return }
    val p = db.proyecto
    val scope = rememberCoroutineScope()
    var creando by remember { mutableStateOf(false) }
    var renombrando by remember { mutableStateOf<String?>(null) }
    var borrando by remember { mutableStateOf<String?>(null) }
    val ui = MaterialTheme.ui
    GeoListScreen(
        title = "Etiquetas",
        subtitle = "Una palabra por etiqueta (MovTierras, Nivelación…): son las pestañas de la galería",
        onBack = onBack,
        bottom = { Button(onClick = { creando = true }, modifier = Modifier.fillMaxWidth()) { Text("Nueva etiqueta") } },
    ) {
        val activas = p.etiquetas.filterNot { it.archivada }
        val archivadas = p.etiquetas.filter { it.archivada }
        if (p.etiquetas.isEmpty()) item {
            Centered { Text("Aún no hay etiquetas. Crea una o ponla al guardar un lote.", color = ui.secondaryLabel) }
        }
        if (activas.isNotEmpty()) item { SectionLabel("Activas (orden de las pestañas)") }
        activas.forEachIndexed { i, e ->
            item(key = "a_" + e.nombre) {
                EtiquetaFila(
                    e, store.etiquetaUsage(pid, e.nombre),
                    acciones = listOfNotNull(
                        accion("▲") { scope.launch { store.moveEtiqueta(pid, e.nombre, -1) } }.takeIf { i > 0 },
                        accion("▼") { scope.launch { store.moveEtiqueta(pid, e.nombre, 1) } }.takeIf { i < activas.size - 1 },
                        accion("Renombrar") { renombrando = e.nombre },
                        accion("Archivar") { scope.launch { store.archiveEtiqueta(pid, e.nombre, true) } },
                        accion("Eliminar") { borrando = e.nombre },
                    ),
                )
            }
        }
        if (archivadas.isNotEmpty()) item { SectionLabel("Archivadas (no salen en las pestañas; sus fotos siguen en Todo)") }
        archivadas.forEach { e ->
            item(key = "r_" + e.nombre) {
                EtiquetaFila(
                    e, store.etiquetaUsage(pid, e.nombre),
                    acciones = listOf(
                        accion("Desarchivar") { scope.launch { store.archiveEtiqueta(pid, e.nombre, false) } },
                        accion("Renombrar") { renombrando = e.nombre },
                        accion("Eliminar") { borrando = e.nombre },
                    ),
                )
            }
        }
        val sugeridas = Etiquetas.desdePartidas(p.partidas, p.etiquetas)
        if (sugeridas.isNotEmpty()) item {
            SectionLabel("Desde las partidas")
            Card {
                Text("Crea una etiqueta por partida: " + sugeridas.take(6).joinToString(" ") { "#$it" } + if (sugeridas.size > 6) "…" else "", color = ui.secondaryLabel)
                TextButton(onClick = { scope.launch { val n = store.createEtiquetasDesdePartidas(pid); toast(ctx, "$n etiqueta(s) creadas") } }) {
                    Text("Crear etiquetas desde partidas (${sugeridas.size})")
                }
            }
        }
    }
    if (creando) EtiquetaNombreDialog("Nueva etiqueta", p.etiquetas, onDismiss = { creando = false }) { e ->
        creando = false; scope.launch { store.createEtiqueta(pid, e) }
    }
    renombrando?.let { viejo ->
        EtiquetaNombreDialog("Renombrar «$viejo»", p.etiquetas, inicial = viejo, excepto = viejo, onDismiss = { renombrando = null }) { e ->
            renombrando = null
            store.launchBackground { store.renameEtiqueta(pid, viejo, e) }
        }
    }
    borrando?.let { e ->
        val n = store.etiquetaUsage(pid, e)
        AlertDialog(
            onDismissRequest = { borrando = null },
            title = { Text("¿Eliminar #$e?") },
            text = { Text(if (n == 0) "No la lleva ninguna foto." else "Se quitará de ${fotosTxt(n)} (las fotos no se borran). Si solo quieres ocultarla de las pestañas, archívala.") },
            confirmButton = { TextButton(onClick = { borrando = null; store.launchBackground { store.deleteEtiqueta(pid, e) } }) { Text("Eliminar", color = MaterialTheme.ui.red) } },
            dismissButton = { TextButton(onClick = { borrando = null }) { Text("Cancelar") } },
        )
    }
}

private fun accion(t: String, f: () -> Unit): Pair<String, () -> Unit> = t to f

@Composable
private fun EtiquetaFila(e: Etiqueta, fotos: Int, acciones: List<Pair<String, () -> Unit>>) {
    val ui = MaterialTheme.ui
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(ui.card).padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("#" + e.nombre, color = if (e.archivada) ui.secondaryLabel else ui.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${fotosTxt(fotos)}", color = ui.secondaryLabel, style = MaterialTheme.typography.labelMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            acciones.forEach { (t, f) ->
                TextButton(onClick = f) { Text(t, color = if (t == "Eliminar") ui.red else ui.accent) }
            }
        }
    }
}
