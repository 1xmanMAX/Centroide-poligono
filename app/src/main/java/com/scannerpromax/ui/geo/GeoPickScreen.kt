@file:OptIn(ExperimentalFoundationApi::class)

package com.scannerpromax.ui.geo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.flow.first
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scannerpromax.di.AppContainer
import com.scannerpromax.geo.GeoSettings
import com.scannerpromax.geo.ProyectoDb
import com.scannerpromax.ui.components.RenameDialog
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.launch
import java.time.YearMonth

/** Orden del selector: el último usado primero; luego los demás, el más reciente primero. */
internal fun pickOrder(dbs: Collection<ProyectoDb>, settings: GeoSettings): List<ProyectoDb> =
    dbs.sortedWith(
        compareByDescending<ProyectoDb> { it.proyecto.id == settings.proyectoActivo }
            .thenByDescending { db -> maxOf(db.proyecto.creadoMs, db.fotos.maxOfOrNull { it.captureTimeMs } ?: 0L) },
    )

/**
 * «Tomar foto» (Inicio): elegir el proyecto y abrir la cámara. El último usado va primero y preseleccionado (un toque
 * en «Abrir la cámara»); «Nuevo proyecto» pide solo el nombre (lo demás se completa luego en «Datos del proyecto»).
 */
@Composable
internal fun GeoPickScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onPick: (String) -> Unit,
    onManage: () -> Unit,
    onEdit: (String) -> Unit = {},
    auto: Boolean = false,
) {
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val settings by store.settings.collectAsState()
    val scope = rememberCoroutineScope()
    // «Tomar foto» de Inicio: directo a la cámara (último usado / único / uno nuevo rápido), sin preguntar
    val autoTarget = remember { if (auto) takePhotoTarget(store.dbs.value.values, store.settings.value) else TakePhotoTarget.Pick }
    if (autoTarget != TakePhotoTarget.Pick) {
        val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(Unit) {
            lifecycle.currentStateFlow.first { it.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) }
            val pid = when (val t = autoTarget) {
                is TakePhotoTarget.Direct -> t.pid
                else -> runCatching { store.createQuickProject().id }.getOrNull()
            }
            if (pid != null) { store.updateSettings { it.copy(proyectoActivo = pid) }; onPick(pid) } else onBack()
        }
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    val list = pickOrder(dbs.values.filterNot { it.proyecto.archivado }, settings)
    var selected by rememberSaveable { mutableStateOf(list.firstOrNull()?.proyecto?.id) }
    if (selected != null && dbs[selected] == null) selected = list.firstOrNull()?.proyecto?.id
    var creating by remember { mutableStateOf(list.isEmpty()) }
    val ui = MaterialTheme.ui
    fun go(pid: String) {
        store.updateSettings { it.copy(proyectoActivo = pid) }
        onPick(pid)
    }
    GeoListScreen(
        title = "Tomar foto",
        subtitle = "Elige el proyecto / obra",
        onBack = onBack,
        bottom = {
            val sel = selected
            Button(onClick = { if (sel != null) go(sel) }, enabled = sel != null, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(dbs[sel]?.let { "Abrir la cámara · ${it.proyecto.nombre}" } ?: "Abrir la cámara", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { creating = true }, modifier = Modifier.weight(1f)) { Text("Nuevo proyecto") }
                TextButton(onClick = onManage, modifier = Modifier.weight(1f)) { Text("Gestionar proyectos") }
            }
        },
    ) {
        if (list.isEmpty()) item {
            Centered { Text("Aún no hay proyectos. Crea uno con solo el nombre; el resto (partidas, logos…) se completa después.", color = ui.secondaryLabel) }
        }
        items(list, key = { it.proyecto.id }) { db ->
            val p = db.proyecto
            val isSel = p.id == selected
            val pendientes = db.fotos.count { it.sinDatos }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                    .background(ui.card)
                    .border(if (isSel) 2.dp else 0.dp, if (isSel) ui.accent else Color.Transparent, RoundedCornerShape(12.dp))
                    // un toque elige; tocar el ya elegido abre la cámara; mantener pulsado = configurar
                    .combinedClickable(
                        role = Role.RadioButton,
                        onLongClickLabel = "Configurar proyecto",
                        onLongClick = { onEdit(p.id) },
                    ) { if (isSel) go(p.id) else selected = p.id }
                    .padding(start = 14.dp, top = 8.dp, bottom = 14.dp, end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.nombre, color = ui.label, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (p.id == settings.proyectoActivo) Text("Último usado", color = ui.secondaryLabel, style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(onClick = { onEdit(p.id) }) { Text("✎ Configurar") }
                }
                Text(
                    listOfNotNull(
                        "${db.fotos.size} fotos",
                        db.incidencias.count { it.abierta }.takeIf { it > 0 }?.let { (if (it == 1) "1 incidencia abierta" else "$it incidencias abiertas") },
                        p.entidad.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                )
                if (pendientes > 0) SinDatosBadge("$pendientes sin datos")
            }
        }
    }
    if (creating) RenameDialog(
        initial = "",
        title = "Nuevo proyecto",
        label = "Nombre de la obra",
        onDismiss = { creating = false },
        onConfirm = { name ->
            creating = false
            scope.launch {
                val p = store.createProject(name)
                store.addMonth(p.id, YearMonth.now())
                go(p.id)
            }
        },
    )
}

/** Distintivo «Sin datos» (fondo ámbar con texto negro: contraste alto en claro y oscuro). */
@Composable
internal fun SinDatosBadge(text: String = "Sin datos", modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.Black,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(ProblemOrange).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
