package com.scannerpromax.ui.geo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scannerpromax.geo.GeoSettings
import com.scannerpromax.geo.ProyectoDb
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.theme.ui
import java.io.File

/** Carpeta de un proyecto en Inicio. */
internal data class ObraCard(
    val id: String,
    val nombre: String,
    val fotos: Int,
    val sinDatos: Int,
    val incidenciasAbiertas: Int,
    /** Última actividad (foto, uso o creación), para ordenar. */
    val actividadMs: Long,
    /** Es el último proyecto usado (destino de «Tomar foto»). */
    val ultimo: Boolean,
    /** Miniatura: foto más reciente (archivo con sello si ya existe). */
    val portada: File? = null,
)

/** Última actividad del proyecto: su última foto, la última vez que se usó o su creación. */
internal fun actividad(db: ProyectoDb): Long =
    maxOf(db.proyecto.creadoMs, db.proyecto.usadoMs, db.fotos.maxOfOrNull { it.captureTimeMs } ?: 0L)

/**
 * Carpetas de Inicio: proyectos NO archivados, el de actividad más reciente primero (el último usado, a igualdad).
 * [portada] da el archivo de la miniatura de una foto (null = sin miniatura).
 */
internal fun homeObras(dbs: Collection<ProyectoDb>, settings: GeoSettings, portada: (ProyectoDb) -> File? = { null }): List<ObraCard> =
    dbs.filterNot { it.proyecto.archivado }
        .sortedWith(compareByDescending<ProyectoDb> { actividad(it) }.thenByDescending { it.proyecto.id == settings.proyectoActivo })
        .map { db ->
            ObraCard(
                id = db.proyecto.id, nombre = db.proyecto.nombre, fotos = db.fotos.size, sinDatos = db.fotos.count { it.sinDatos },
                incidenciasAbiertas = db.incidencias.count { it.abierta }, actividadMs = actividad(db),
                ultimo = db.proyecto.id == settings.proyectoActivo, portada = portada(db),
            )
        }

/** Adónde lleva «Tomar foto» de Inicio. */
internal sealed interface TakePhotoTarget {
    /** Directo a la cámara de ese proyecto (se cambia con el aviso «Obra: X · cambiar» al abrir la cámara). */
    data class Direct(val pid: String) : TakePhotoTarget
    /** Varios proyectos y ninguno usado antes: elegir (una vez; después ya hay «último usado»). */
    data object Pick : TakePhotoTarget
    /** Ningún proyecto: se crea uno al momento («Obra 1») y se abre la cámara. */
    data object CreateQuick : TakePhotoTarget
}

/**
 * «Tomar foto» sin preguntar: el último proyecto usado (si sigue activo); si no, el único activo; sin ninguno, uno
 * nuevo rápido; solo con varios y ninguno usado se elige.
 */
internal fun takePhotoTarget(dbs: Collection<ProyectoDb>, settings: GeoSettings): TakePhotoTarget {
    val activos = dbs.filterNot { it.proyecto.archivado }
    activos.firstOrNull { it.proyecto.id == settings.proyectoActivo }?.let { return TakePhotoTarget.Direct(it.proyecto.id) }
    return when (activos.size) {
        0 -> TakePhotoTarget.CreateQuick
        1 -> TakePhotoTarget.Direct(activos[0].proyecto.id)
        else -> TakePhotoTarget.Pick
    }
}

/** Línea secundaria de una carpeta: «12 fotos · 1 incidencia abierta». */
internal fun obraSubtitle(o: ObraCard): String = listOfNotNull(
    if (o.fotos == 1) "1 foto" else "${o.fotos} fotos",
    o.incidenciasAbiertas.takeIf { it > 0 }?.let { if (it == 1) "1 incidencia abierta" else "$it incidencias abiertas" },
).joinToString(" · ")

/**
 * Sección «Obras» de Inicio: una carpeta por proyecto con el NOMBRE GRANDE (tocar = entrar a la carpeta, donde está
 * «Tomar foto»), fotos y pendientes; al final «Nueva obra». Va encima de los documentos escaneados y con su mismo
 * estilo de tarjeta (colores del tema: se ve bien en claro y oscuro).
 */
@Composable
internal fun ObrasSection(
    obras: List<ObraCard>,
    onOpen: (String) -> Unit,
    onAll: () -> Unit,
    onNew: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui = MaterialTheme.ui
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Text("Obras · Foto GPS", style = MaterialTheme.typography.titleLarge, color = ui.label, modifier = Modifier.weight(1f))
            Text(
                "Ver todas", style = MaterialTheme.typography.bodyMedium, color = ui.accent,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onAll).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(obras, key = { it.id }) { o -> ObraFolder(o) { onOpen(o.id) } }
            item(key = "nueva") { NewObraFolder(onNew) }
        }
    }
}

@Composable
private fun ObraFolder(o: ObraCard, onClick: () -> Unit) {
    val ui = MaterialTheme.ui
    Column(
        Modifier.width(176.dp).height(132.dp).clip(RoundedCornerShape(16.dp)).background(ui.card)
            .clickable(role = Role.Button, onClickLabel = "Abrir la carpeta", onClick = onClick)
            .semantics { contentDescription = "Carpeta ${o.nombre}" }
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(ui.fill), contentAlignment = Alignment.Center) {
                val f = o.portada
                // miniatura cacheada (sin decodificar la foto entera ni consultar el disco en la composición)
                if (f != null) GeoThumbImage(f, Modifier.fillMaxSize())
                else Icon(AppIcons.Folder, contentDescription = null, tint = ui.accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.weight(1f))
            if (o.sinDatos > 0) SinDatosBadge("${o.sinDatos} sin datos")
        }
        Spacer(Modifier.height(8.dp))
        Text(
            o.nombre, color = ui.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Text(obraSubtitle(o), color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NewObraFolder(onClick: () -> Unit) {
    val ui = MaterialTheme.ui
    Column(
        Modifier.width(120.dp).height(132.dp).clip(RoundedCornerShape(16.dp)).background(ui.card)
            .clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(AppIcons.Plus, contentDescription = null, tint = ui.accent, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text("Nueva obra", color = ui.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
