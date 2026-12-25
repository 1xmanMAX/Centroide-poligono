@file:OptIn(ExperimentalLayoutApi::class)

package com.scannerpromax.ui.geo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.scannerpromax.di.AppContainer
import com.scannerpromax.geo.GeoFix
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.geo.MapSize
import com.scannerpromax.geo.Partida
import com.scannerpromax.geo.Periodo
import com.scannerpromax.geo.Proyecto
import com.scannerpromax.geo.ProyectoDb
import com.scannerpromax.geo.StampConfig
import com.scannerpromax.geo.StampCorner
import com.scannerpromax.geo.StampRenderer
import com.scannerpromax.geo.StampSize
import com.scannerpromax.geo.TileSource
import com.scannerpromax.ui.components.InsetGroup
import com.scannerpromax.ui.components.NavigationRow
import com.scannerpromax.ui.components.ToggleRow
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.TimeZone
import kotlin.math.roundToInt

private val stampJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
private val DMY: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** Fecha «dd/MM/yyyy» (o «d/M/yyyy», o ISO) → día; null si no es válida. */
internal fun parseDay(s: String): LocalDate? = s.trim().let { t ->
    runCatching { LocalDate.parse(t, DMY) }.getOrNull()
        ?: runCatching { LocalDate.parse(t, DateTimeFormatter.ofPattern("d/M/yyyy")) }.getOrNull()
        ?: runCatching { LocalDate.parse(t) }.getOrNull()
}

/** Distrito, provincia y región iniciales: los guardados o, en proyectos antiguos, la ubicación en texto partida por comas. */
internal fun lugarParts(p: Proyecto): Triple<String, String, String> {
    if (p.distrito.isNotBlank() || p.provincia.isNotBlank() || p.region.isNotBlank()) return Triple(p.distrito, p.provincia, p.region)
    val parts = p.ubicacion.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> Triple("", "", "")
        parts.size <= 3 -> Triple(parts.getOrElse(0) { "" }, parts.getOrElse(1) { "" }, parts.getOrElse(2) { "" })
        else -> Triple(parts.dropLast(2).joinToString(", "), parts[parts.size - 2], parts.last())
    }
}

// =====================================================================================================  configurar proyecto

/**
 * «Configurar proyecto»: datos de la obra (nombre, entidad, contratista, supervisión, CUI, distrito/provincia/región),
 * logos (cambiar, recortar, quitar, ordenar; cada cambio es una versión nueva), sello (qué se ve, tamaño, esquinas,
 * mapa, degradado) con vista previa, partidas, periodos, descripciones frecuentes, archivar y eliminar. Al salir, si
 * cambió el logo o el sello y hay fotos: «¿Aplicar a las fotos ya tomadas?».
 */
@Composable
internal fun GeoProjectEditScreen(container: AppContainer, pid: String, onBack: () -> Unit, onDeleted: () -> Unit) {
    val ctx = LocalContext.current
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val db = dbs[pid] ?: run { Centered { Text("Proyecto no encontrado") }; return }
    val p = db.proyecto
    val ui = MaterialTheme.ui
    val scope = rememberCoroutineScope()
    val lugar0 = remember(pid) { lugarParts(p) }
    var nombre by rememberSaveable(pid) { mutableStateOf(p.nombre) }
    var entidad by rememberSaveable(pid) { mutableStateOf(p.entidad) }
    var contratista by rememberSaveable(pid) { mutableStateOf(p.contratista) }
    var supervision by rememberSaveable(pid) { mutableStateOf(p.supervision) }
    var cui by rememberSaveable(pid) { mutableStateOf(p.cui) }
    var distrito by rememberSaveable(pid) { mutableStateOf(lugar0.first) }
    var provincia by rememberSaveable(pid) { mutableStateOf(lugar0.second) }
    var region by rememberSaveable(pid) { mutableStateOf(lugar0.third) }
    // sello y logos al entrar: si cambian, al salir se pregunta si aplicarlos a las fotos ya tomadas
    val stamp0 by rememberSaveable(pid) { mutableStateOf(stampJson.encodeToString(StampConfig.serializer(), p.stamp)) }
    val logoVersion0 by rememberSaveable(pid) { mutableStateOf(p.logoVersion) }
    val stampChanged = p.logoVersion != logoVersion0 || stampJson.encodeToString(StampConfig.serializer(), p.stamp) != stamp0

    var askApply by remember { mutableStateOf<ApplyReason?>(null) }
    var pickPhotos by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editPartida by remember { mutableStateOf<Partida?>(null) }
    var newPartida by remember { mutableStateOf(false) }
    var pastePartidas by remember { mutableStateOf(false) }
    var deletePartida by remember { mutableStateOf<Partida?>(null) }
    var editPeriodo by remember { mutableStateOf<Periodo?>(null) }
    var newPeriodo by remember { mutableStateOf(false) }
    var newDesc by rememberSaveable { mutableStateOf("") }
    /** Logo por recortar: (imagen nueva de la galería o null, logo actual que reemplaza/recorta o null). */
    var cropTarget by remember { mutableStateOf<Pair<Uri?, String?>?>(null) }
    var replaceTarget by remember { mutableStateOf<String?>(null) }
    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) cropTarget = uri to replaceTarget
        replaceTarget = null
    }

    fun saveTexts() = scope.launch {
        store.updateProject(pid) {
            it.copy(
                nombre = nombre.trim().ifEmpty { it.nombre }, entidad = entidad.trim(), contratista = contratista.trim(),
                supervision = supervision.trim(), cui = cui.trim(),
                distrito = distrito.trim(), provincia = provincia.trim(), region = region.trim(),
                ubicacion = Proyecto.joinLugar(distrito, provincia, region),
            )
        }
    }
    fun leave() {
        saveTexts()
        if (stampChanged && db.fotos.isNotEmpty()) askApply = ApplyReason.CHANGED else onBack()
    }
    BackHandler { leave() }

    GeoListScreen(title = "Configurar proyecto", subtitle = p.nombre, onBack = { leave() }) {
        item { RestampBanner(store, pid) }
        item {
            SectionLabel("Obra")
            Card {
                OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre de la obra") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(entidad, { entidad = it }, label = { Text("Entidad") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(contratista, { contratista = it }, label = { Text("Contratista") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(supervision, { supervision = it }, label = { Text("Supervisión") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(cui, { cui = it }, label = { Text("CUI") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            SectionLabel("Ubicación")
            Card {
                OutlinedTextField(distrito, { distrito = it }, label = { Text("Distrito") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(provincia, { provincia = it }, label = { Text("Provincia") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(region, { region = it }, label = { Text("Región") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(
                    "Se imprime en el sello cuando el teléfono no consigue la dirección. Los textos se guardan al salir.",
                    color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        // ------------------------------------------------------------------ logos
        item {
            SectionLabel("Logo (en el sello)")
            Card {
                if (p.logos.isEmpty()) Text("Sin logo.", color = ui.secondaryLabel)
                p.logos.forEachIndexed { i, rel ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.dp, ui.separator, RoundedCornerShape(8.dp)).padding(4.dp)) {
                            FileImage(File(store.projectDir(pid), rel), Modifier.fillMaxSize(), crop = false)
                        }
                        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = { replaceTarget = rel; pickLogo.launch("image/*") }) { Text("Cambiar") }
                            TextButton(onClick = { cropTarget = null to rel }) { Text("Recortar") }
                            if (p.logos.size > 1) {
                                TextButton(onClick = { scope.launch { store.moveLogo(pid, rel, -1) } }, enabled = i > 0) { Text("◀") }
                                TextButton(onClick = { scope.launch { store.moveLogo(pid, rel, 1) } }, enabled = i < p.logos.size - 1) { Text("▶") }
                            }
                            TextButton(onClick = { scope.launch { store.removeLogo(pid, rel) } }) { Text("Quitar", color = ui.red) }
                        }
                    }
                }
                OutlinedButton(onClick = { replaceTarget = null; pickLogo.launch("image/*") }) { Text(if (p.logos.isEmpty()) "Añadir logo de la galería" else "Añadir otro logo") }
                Text(
                    "Versión del logo: v${p.logoVersion}. Cambiar el logo no altera las fotos ya tomadas: cada una guarda el logo con el " +
                        "que se estampó (y su versión va en los metadatos). Al salir puedes aplicarlo a las fotos anteriores.",
                    color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        // ------------------------------------------------------------------ sello
        item {
            SectionLabel("Formato de las fotos")
            Card {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.scannerpromax.geo.FormatoFoto.entries.forEach { f ->
                        FilterChip(p.formato == f, { scope.launch { store.setFormato(pid, f) } }, { Text(f.label) })
                    }
                }
                Text(
                    "En los informes las fotos van en horizontal. Con un formato horizontal, la foto tomada con el teléfono en vertical " +
                        "se recorta centrada (puedes «Ajustar encuadre» en el lote o en la foto) y el sello se pone sobre la foto recortada. " +
                        "El original sin recortar se guarda siempre (calidad máxima) y el recorte se aplica al exportar o compartir: " +
                        "puedes cambiar el encuadre o el formato de cada foto cuando quieras. Afecta a las fotos nuevas.",
                    color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item { StampSettings(store, p, db) { f -> scope.launch { store.updateProject(pid) { it.copy(stamp = f(it.stamp)) } } } }
        if (db.fotos.isNotEmpty()) item {
            Gap(8)
            InsetGroup {
                item {
                    NavigationRow(
                        "Volver a estampar fotos ya tomadas…", { askApply = ApplyReason.MANUAL },
                        subtitle = "Con el logo y el sello actuales (los originales no se tocan)",
                    )
                }
            }
        }

        // ------------------------------------------------------------------ partidas
        item {
            SectionLabel("Partidas / actividades")
            Card {
                if (p.partidas.isEmpty()) Text("Aún no hay partidas.", color = ui.secondaryLabel)
                p.partidas.forEachIndexed { i, pa ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { editPartida = pa }.padding(vertical = 4.dp)) {
                            Text(pa.codigo, color = ui.label, fontWeight = FontWeight.SemiBold)
                            if (pa.nombre.isNotBlank()) Text(pa.nombre, color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { scope.launch { store.movePartida(pid, pa.codigo, -1) } }, enabled = i > 0) { Text("↑") }
                        TextButton(onClick = { scope.launch { store.movePartida(pid, pa.codigo, 1) } }, enabled = i < p.partidas.size - 1) { Text("↓") }
                        TextButton(onClick = { editPartida = pa }) { Text("Editar") }
                        TextButton(onClick = { deletePartida = pa }) { Text("✕", color = ui.red) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { newPartida = true }) { Text("Añadir partida") }
                    OutlinedButton(onClick = { pastePartidas = true }) { Text("Pegar lista") }
                }
                Text("Cambiar el código o el nombre actualiza las fotos y sus metadatos.", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
        }

        // ------------------------------------------------------------------ periodos
        item {
            SectionLabel("Periodos (valorizaciones)")
            Card {
                p.periodos.forEach { pe ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { editPeriodo = pe }.padding(vertical = 4.dp)) {
                            Text(pe.nombre, color = ui.label)
                            Text("${pe.desde.format(DMY)} a ${pe.hasta.format(DMY)} · ${db.fotos.count { pe.contiene(it.captureTimeMs) }} fotos", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { editPeriodo = pe }) { Text("Editar") }
                        TextButton(onClick = { scope.launch { store.deletePeriodo(pid, pe.id) } }) { Text("✕", color = ui.red) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val now = YearMonth.now()
                    listOf(now.minusMonths(1), now, now.plusMonths(1)).filter { ym -> p.periodos.none { it.id == "M$ym" } }.forEach { ym ->
                        OutlinedButton(onClick = { scope.launch { store.addMonth(pid, ym) } }) { Text("+ " + GeoPhotoStore.monthName(ym)) }
                    }
                    OutlinedButton(onClick = { newPeriodo = true }) { Text("Periodo con fechas…") }
                }
                Text("Quitar un periodo no borra fotos.", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
        }

        // ------------------------------------------------------------------ descripciones frecuentes
        item {
            SectionLabel("Descripciones frecuentes")
            Card {
                p.descripcionesFrecuentes.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(d, color = ui.label, modifier = Modifier.weight(1f))
                        TextButton(onClick = { scope.launch { store.updateProject(pid) { it.copy(descripcionesFrecuentes = it.descripcionesFrecuentes - d) } } }) { Text("✕", color = ui.red) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(newDesc, { newDesc = it }, label = { Text("Nueva (p. ej. «Vaciado de concreto»)") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        val d = newDesc.trim()
                        if (d.isNotEmpty()) scope.launch { store.updateProject(pid) { it.copy(descripcionesFrecuentes = (it.descripcionesFrecuentes + d).distinct()) } }
                        newDesc = ""
                    }) { Text("Añadir") }
                }
                Text("Salen con un toque en el formulario de las fotos.", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
        }

        // ------------------------------------------------------------------ archivar / eliminar
        item {
            Gap(8)
            InsetGroup(
                header = "Proyecto",
                footer = "Un proyecto archivado no sale al elegir dónde tomar fotos; sus fotos y datos se conservan y se puede recuperar.",
            ) {
                item { ToggleRow("Archivado", p.archivado, { v -> scope.launch { store.setArchived(pid, v) } }) }
            }
            TextButton(onClick = { confirmDelete = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Eliminar proyecto…", color = ui.red) }
        }
    }

    // ---------------------------------------------------------------------------------------------- diálogos
    askApply?.let { reason ->
        ApplyStampDialog(
            reason = reason,
            count = db.fotos.size,
            onOnlyNew = { askApply = null; if (reason == ApplyReason.CHANGED) onBack() },
            onAll = {
                askApply = null
                store.restampInBackground(pid, db.fotos.sortedByDescending { it.numero }.map { it.id })
                toast(ctx, "Volviendo a estampar ${db.fotos.size} fotos en segundo plano")
                if (reason == ApplyReason.CHANGED) onBack()
            },
            onChoose = { askApply = null; pickPhotos = true },
            onDismiss = { askApply = null },
        )
    }
    if (pickPhotos) RestampPickDialog(
        store = store, db = db,
        onDismiss = { pickPhotos = false },
        onConfirm = { ids ->
            pickPhotos = false
            if (ids.isNotEmpty()) {
                store.restampInBackground(pid, ids)
                toast(ctx, "Volviendo a estampar ${ids.size} fotos en segundo plano")
            }
        },
    )
    cropTarget?.let { (uri, rel) ->
        LogoCropDialog(
            source = uri?.let { LogoSource.Gallery(it) } ?: LogoSource.Stored(File(store.projectDir(pid), rel!!)),
            onDismiss = { cropTarget = null },
            onConfirm = { crop, trim ->
                cropTarget = null
                scope.launch {
                    val ok = if (uri != null) store.addLogo(pid, uri, replace = rel, crop = crop, autoTrim = trim)
                    else store.cropLogo(pid, rel!!, crop, trim)
                    if (!ok) toast(ctx, "No se pudo leer la imagen")
                }
            },
        )
    }
    if (newPartida || editPartida != null) {
        val initial = editPartida
        PartidaDialog(
            initial = initial,
            onDismiss = { newPartida = false; editPartida = null },
            onSave = { pa ->
                scope.launch {
                    val ok = if (initial == null) store.addPartida(pid, pa) else store.renamePartida(pid, initial.codigo, pa)
                    if (ok) { newPartida = false; editPartida = null } else toast(ctx, "Ya hay una partida con el código ${pa.codigo}")
                }
            },
        )
    }
    if (pastePartidas) PastePartidasDialog(
        onDismiss = { pastePartidas = false },
        onSave = { text -> pastePartidas = false; scope.launch { toast(ctx, "${store.addPartidas(pid, text)} partida(s) nuevas") } },
    )
    deletePartida?.let { pa ->
        val (nf, ni) = store.partidaUsage(pid, pa.codigo)
        if (nf + ni == 0) {
            LaunchedEffect(pa) { store.deletePartida(pid, pa.codigo); deletePartida = null }
        } else AlertDialog(
            onDismissRequest = { deletePartida = null },
            title = { Text("¿Quitar la partida ${pa.codigo}?") },
            text = {
                Text(
                    "La usan ${fotosTxt(nf)}" + (if (ni > 0) " y ${incidenciasTxt(ni)}" else "") +
                        ". Se quitará de ellas (quedarán «sin partida»); las fotos no se borran. Si solo quieres corregirla, usa «Editar».",
                )
            },
            confirmButton = { TextButton(onClick = { deletePartida = null; scope.launch { store.deletePartida(pid, pa.codigo) } }) { Text("Quitar", color = ui.red) } },
            dismissButton = { TextButton(onClick = { deletePartida = null }) { Text("Cancelar") } },
        )
    }
    if (newPeriodo || editPeriodo != null) {
        val initial = editPeriodo
        PeriodoDialog(
            initial = initial,
            onDismiss = { newPeriodo = false; editPeriodo = null },
            onSave = { nombreP, desde, hasta ->
                scope.launch {
                    val pe = Periodo(initial?.id ?: store.newPeriodoId(), nombreP, desde.toEpochDay(), hasta.toEpochDay())
                    if (store.upsertPeriodo(pid, pe)) { newPeriodo = false; editPeriodo = null } else toast(ctx, "Revisa el nombre y las fechas")
                }
            },
        )
    }
    if (confirmDelete) DeleteProjectDialog(container, db, onDismiss = { confirmDelete = false }, onDeleted = { confirmDelete = false; onDeleted() })
}

// =====================================================================================================  sello

/** Fondo de muestra para la vista previa del sello. */
internal enum class PreviewBackground(val label: String) { MIXED("Obra"), LIGHT("Claro"), DARK("Oscuro") }

/** Foto de muestra (1200×900): cielo y terreno, pared blanca o noche. */
internal fun samplePhoto(bg: PreviewBackground, w: Int = 1200, h: Int = 900): Bitmap {
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    when (bg) {
        PreviewBackground.LIGHT -> c.drawColor(android.graphics.Color.rgb(242, 242, 238))
        PreviewBackground.DARK -> c.drawColor(android.graphics.Color.rgb(22, 24, 30))
        PreviewBackground.MIXED -> {
            val sky = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h * 0.55f, 0xFF8EC5F0.toInt(), 0xFFE8F3FB.toInt(), Shader.TileMode.CLAMP) }
            c.drawRect(0f, 0f, w.toFloat(), h * 0.55f, sky)
            val ground = Paint().apply { shader = LinearGradient(0f, h * 0.55f, 0f, h.toFloat(), 0xFFB08A5A.toInt(), 0xFF6E5233.toInt(), Shader.TileMode.CLAMP) }
            c.drawRect(0f, h * 0.55f, w.toFloat(), h.toFloat(), ground)
            // bloques de «concreto» y «encofrado»
            val conc = Paint().apply { color = android.graphics.Color.rgb(205, 205, 200) }
            c.drawRect(w * 0.08f, h * 0.38f, w * 0.42f, h * 0.8f, conc)
            val wood = Paint().apply { color = android.graphics.Color.rgb(150, 98, 52) }
            for (i in 0 until 6) c.drawRect(w * (0.55f + i * 0.06f), h * 0.42f, w * (0.58f + i * 0.06f), h * 0.86f, wood)
        }
    }
    return b
}

/** Foto de ejemplo para la vista previa: última posición conocida del proyecto (o Lima) y la hora actual. */
internal fun sampleMeta(db: ProyectoDb, cfg: StampConfig): GeoPhotoMeta {
    val fix = db.fotos.lastOrNull { it.fix != null }?.fix ?: GeoFix(-12.046374, -77.042793, accuracyM = 4f)
    val now = System.currentTimeMillis()
    val tz = TimeZone.getDefault()
    return GeoPhotoMeta(
        id = "muestra", proyectoId = db.proyecto.id, captureTimeMs = now, timeZoneId = tz.id, tzOffsetMinutes = tz.getOffset(now) / 60_000,
        fix = fix, address = db.fotos.lastOrNull { !it.address.isNullOrBlank() }?.address, stampCfg = cfg,
    )
}

/** Teselas solo de la caché (la vista previa nunca descarga). */
internal fun cachedTiles(store: GeoPhotoStore) = TileSource { t ->
    store.tiles.cached(t).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.absolutePath) }
}

@Composable
private fun StampSettings(store: GeoPhotoStore, p: Proyecto, db: ProyectoDb, upd: ((StampConfig) -> StampConfig) -> Unit) {
    val st = p.stamp
    val ui = MaterialTheme.ui
    var bg by rememberSaveable { mutableStateOf(PreviewBackground.MIXED) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(st, p.logos, p.lugar, bg) {
        preview = withContext(Dispatchers.Default) {
            runCatching {
                val photo = samplePhoto(bg)
                val logos = store.loadLogos(p)
                try {
                    StampRenderer.render(photo, sampleMeta(db, st), p, logos, cachedTiles(store), cfgOverride = st).bitmap
                } finally { photo.recycle(); logos.forEach { it.recycle() } }
            }.getOrNull()
        }
    }
    SectionLabel("Sello sobre la foto")
    Card {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(8.dp)).background(Color.Black)) {
            preview?.let { Image(it.asImageBitmap(), "Vista previa del sello", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Probar sobre:", color = ui.secondaryLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.CenterVertically))
            PreviewBackground.entries.forEach { v -> FilterChip(bg == v, { bg = v }, { Text(v.label) }) }
        }
        Text(
            "El texto va encima de la foto (la imagen no cambia de tamaño), en blanco con contorno oscuro. Si el fondo es claro o " +
                "muy recargado se oscurece suavemente solo detrás del texto para que se lea.",
            color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
        )
    }
    Gap(8)
    InsetGroup(header = "Qué se ve", footer = "Partida, N°, incidencia y descripciones van solo en los metadatos.") {
        item { ToggleRow("Mapa pequeño con el punto", st.fields.map, { v -> upd { it.copy(fields = it.fields.copy(map = v)) } }) }
        item { ToggleRow("Coordenada UTM (WGS84)", st.fields.utm, { v -> upd { it.copy(fields = it.fields.copy(utm = v)) } }) }
        item { ToggleRow("Coordenadas (decimal y GMS)", st.fields.coords, { v -> upd { it.copy(fields = it.fields.copy(coords = v)) } }) }
        item { ToggleRow("Fecha y hora", st.fields.dateTime, { v -> upd { it.copy(fields = it.fields.copy(dateTime = v)) } }) }
        item { ToggleRow("Lugar (dirección o ubicación de la obra)", st.fields.location, { v -> upd { it.copy(fields = it.fields.copy(location = v)) } }) }
        item { ToggleRow("Logo", st.fields.logos, { v -> upd { it.copy(fields = it.fields.copy(logos = v)) } }) }
        item {
            ToggleRow(
                "Fondo suave detrás del texto siempre", st.scrim, { v -> upd { it.copy(scrim = v) } },
                subtitle = "Si no, solo aparece cuando hace falta",
            )
        }
    }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Tamaño del texto", style = MaterialTheme.typography.labelMedium, color = ui.label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { StampSize.entries.forEach { v -> FilterChip(st.size == v, { upd { it.copy(size = v) } }, { Text(v.label) }) } }
        Text("Esquina del texto y del mapa", style = MaterialTheme.typography.labelMedium, color = ui.label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { StampCorner.entries.forEach { v -> FilterChip(st.textCorner == v, { upd { it.copy(textCorner = v) } }, { Text(v.label) }) } }
        Text("Esquina del logo", style = MaterialTheme.typography.labelMedium, color = ui.label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StampCorner.entries.filter { it != st.textCorner }.forEach { v -> FilterChip(st.effectiveLogoCorner == v, { upd { it.copy(logoCorner = v) } }, { Text(v.label) }) }
        }
        Text("Tamaño del mapa", style = MaterialTheme.typography.labelMedium, color = ui.label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { MapSize.entries.forEach { v -> FilterChip(st.mapSize == v, { upd { it.copy(mapSize = v) } }, { Text(v.label) }) } }
        Text("Acercamiento del mapa: ${st.mapZoom} (${if (st.mapZoom >= 17) "calles" else "barrio"})", style = MaterialTheme.typography.labelMedium, color = ui.label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { (14..19).forEach { z -> FilterChip(st.mapZoom == z, { upd { it.copy(mapZoom = z) } }, { Text("$z") }) } }
    }
}

// =====================================================================================================  aplicar a fotos ya tomadas

internal enum class ApplyReason { CHANGED, MANUAL }

/** «¿Aplicar a las fotos ya tomadas?»: solo a las nuevas (por defecto), volver a estampar todas o elegir. */
@Composable
internal fun ApplyStampDialog(reason: ApplyReason, count: Int, onOnlyNew: () -> Unit, onAll: () -> Unit, onChoose: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (reason == ApplyReason.CHANGED) "¿Aplicar a las fotos ya tomadas?" else "Volver a estampar") },
        text = {
            Text(
                (if (reason == ApplyReason.CHANGED) "Cambiaste el logo o el sello. Las $count fotos ya tomadas conservan su sello anterior. "
                else "Se dibuja otra vez el sello con el logo y los ajustes actuales. ") +
                    "Volver a estamparlas usa los originales (que no se tocan) y no cambia sus datos; se hace en segundo plano.",
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (reason == ApplyReason.CHANGED) Button(onClick = onOnlyNew) { Text("Solo a las nuevas") }
                TextButton(onClick = onAll) { Text("Volver a estampar todas ($count)") }
                TextButton(onClick = onChoose) { Text("Elegir fotos o periodo…") }
                if (reason == ApplyReason.MANUAL) TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )
}

/** Elegir qué fotos volver a estampar: por periodo (selecciona todas las suyas) o una a una. */
@Composable
internal fun RestampPickDialog(store: GeoPhotoStore, db: ProyectoDb, onDismiss: () -> Unit, onConfirm: (List<String>) -> Unit) {
    val fotos = db.fotos.sortedByDescending { it.numero }
    var sel by remember { mutableStateOf(setOf<String>()) }
    val ui = MaterialTheme.ui
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.94f).heightIn(max = 640.dp).clip(RoundedCornerShape(16.dp)).background(ui.groupedBackground).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Elegir fotos", style = MaterialTheme.typography.titleMedium, color = ui.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(sel.size == fotos.size && fotos.isNotEmpty(), { sel = if (sel.size == fotos.size) emptySet() else fotos.map { it.id }.toSet() }, { Text("Todas") })
                db.proyecto.periodos.forEach { pe ->
                    val ids = fotos.filter { pe.contiene(it.captureTimeMs) }.map { it.id }.toSet()
                    if (ids.isNotEmpty()) FilterChip(sel.containsAll(ids), { sel = if (sel.containsAll(ids)) sel - ids else sel + ids }, { Text("${pe.nombre} (${ids.size})") })
                }
            }
            LazyVerticalGrid(GridCells.Adaptive(88.dp), Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(fotos, key = { it.id }) { f ->
                    val on = f.id in sel
                    Box(
                        Modifier.aspectRatio(1f).clip(RoundedCornerShape(6.dp))
                            .border(if (on) 3.dp else 0.dp, if (on) ui.accent else Color.Transparent, RoundedCornerShape(6.dp))
                            .clickable { sel = if (on) sel - f.id else sel + f.id },
                    ) {
                        FileImage(thumbFile(store, f), Modifier.fillMaxSize(), maxPx = 240)
                        Text(
                            (if (on) "✓ " else "") + f.codigo, color = Color.White, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.align(Alignment.BottomStart).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 4.dp),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancelar") }
                Button(onClick = { onConfirm(fotos.filter { it.id in sel }.map { it.id }) }, enabled = sel.isNotEmpty()) { Text("Volver a estampar (${sel.size})") }
            }
        }
    }
}

/** Aviso con el progreso de «Volver a estampar» (en la galería del proyecto y en Configurar proyecto). */
@Composable
internal fun RestampBanner(store: GeoPhotoStore, pid: String) {
    val prog by store.restampProgress.collectAsState()
    val pr = prog?.takeIf { it.pid == pid } ?: return
    Column(Modifier.padding(top = 8.dp)) {
        Card {
            if (!pr.finished) {
                Text("Volviendo a estampar: ${pr.done} de ${pr.total}…", color = MaterialTheme.ui.label)
                LinearProgressIndicator(progress = { if (pr.total == 0) 1f else pr.done / pr.total.toFloat() }, modifier = Modifier.fillMaxWidth())
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Listo: ${fotosTxt(pr.total - pr.failed)} con el sello nuevo" + if (pr.failed > 0) " (${pr.failed} sin original)" else "",
                    color = MaterialTheme.ui.label, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { store.clearRestampProgress() }) { Text("OK") }
            }
        }
    }
}

// =====================================================================================================  logo: recorte

internal sealed interface LogoSource {
    data class Gallery(val uri: Uri) : LogoSource
    data class Stored(val file: File) : LogoSource
}

/** Recorte del logo: márgenes con deslizadores y «Quitar márgenes vacíos» automático. */
@Composable
private fun LogoCropDialog(source: LogoSource, onDismiss: () -> Unit, onConfirm: (RectF?, Boolean) -> Unit) {
    val ctx = LocalContext.current
    val ui = MaterialTheme.ui
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(source) {
        bmp = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = when (source) {
                    is LogoSource.Gallery -> ctx.contentResolver.openInputStream(source.uri)!!.use { it.readBytes() }
                    is LogoSource.Stored -> source.file.readBytes()
                }
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var s = 1
                while (maxOf(o.outWidth, o.outHeight) / s > 900) s *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
            }.getOrNull()
        }
        failed = bmp == null
    }
    var l by remember { mutableFloatStateOf(0f) }
    var t by remember { mutableFloatStateOf(0f) }
    var r by remember { mutableFloatStateOf(0f) }
    var b by remember { mutableFloatStateOf(0f) }
    var trim by remember { mutableStateOf(source is LogoSource.Gallery) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (source is LogoSource.Gallery) "Logo nuevo" else "Recortar logo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val img = bmp
                if (img == null) Text(if (failed) "No se pudo leer la imagen." else "Cargando…", color = ui.secondaryLabel)
                else BoxWithConstraints(
                    Modifier.fillMaxWidth().aspectRatio(img.width.toFloat() / img.height.coerceAtLeast(1)).clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFDDDDDD)),
                ) {
                    Image(img.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    // zona que se quita, sombreada
                    val w = maxWidth; val h = maxHeight
                    Box(Modifier.size(w * l, h).background(Color.Black.copy(alpha = 0.55f)))
                    Box(Modifier.offset(x = w * (1 - r)).size(w * r, h).background(Color.Black.copy(alpha = 0.55f)))
                    Box(Modifier.offset(x = w * l).size(w * (1 - l - r).coerceAtLeast(0f), h * t).background(Color.Black.copy(alpha = 0.55f)))
                    Box(Modifier.offset(x = w * l, y = h * (1 - b)).size(w * (1 - l - r).coerceAtLeast(0f), h * b).background(Color.Black.copy(alpha = 0.55f)))
                }
                Text("Izquierda ${(l * 100).roundToInt()} %", style = MaterialTheme.typography.labelSmall, color = ui.label)
                Slider(l, { l = it }, valueRange = 0f..0.45f)
                Text("Derecha ${(r * 100).roundToInt()} %", style = MaterialTheme.typography.labelSmall, color = ui.label)
                Slider(r, { r = it }, valueRange = 0f..0.45f)
                Text("Arriba ${(t * 100).roundToInt()} %", style = MaterialTheme.typography.labelSmall, color = ui.label)
                Slider(t, { t = it }, valueRange = 0f..0.45f)
                Text("Abajo ${(b * 100).roundToInt()} %", style = MaterialTheme.typography.labelSmall, color = ui.label)
                Slider(b, { b = it }, valueRange = 0f..0.45f)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { trim = !trim }) {
                    Checkbox(trim, { trim = it })
                    Text("Quitar márgenes vacíos automáticamente", color = ui.label)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val crop = if (l + t + r + b > 0f) RectF(l, t, 1f - r, 1f - b) else null
                onConfirm(crop, trim)
            }, enabled = bmp != null) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// =====================================================================================================  partidas y periodos

@Composable
private fun PartidaDialog(initial: Partida?, onDismiss: () -> Unit, onSave: (Partida) -> Unit) {
    var code by rememberSaveable { mutableStateOf(initial?.codigo.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(initial?.nombre.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nueva partida" else "Editar partida") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(code, { code = it }, label = { Text("Código (p. ej. 02.01.03)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
                if (initial != null) Text(
                    "Las fotos e incidencias con esta partida pasan a la nueva.",
                    color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(Partida(code.trim(), name.trim())) }, enabled = code.isNotBlank()) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun PastePartidasDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pegar partidas") },
        text = {
            OutlinedTextField(
                text, { text = it }, minLines = 5, modifier = Modifier.fillMaxWidth(),
                label = { Text("Una por línea: código y nombre") },
                placeholder = { Text("02.01.03 Concreto f'c=210 en zapatas\n03.01 Encofrado y desencofrado") },
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text("Añadir") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun PeriodoDialog(initial: Periodo?, onDismiss: () -> Unit, onSave: (String, LocalDate, LocalDate) -> Unit) {
    val today = LocalDate.now()
    var nombre by rememberSaveable { mutableStateOf(initial?.nombre ?: "Valorización N° ") }
    var desde by rememberSaveable { mutableStateOf((initial?.desde ?: today.withDayOfMonth(1)).format(DMY)) }
    var hasta by rememberSaveable { mutableStateOf((initial?.hasta ?: today.withDayOfMonth(today.lengthOfMonth())).format(DMY)) }
    val d1 = parseDay(desde); val d2 = parseDay(hasta)
    val ok = nombre.isNotBlank() && d1 != null && d2 != null && !d2.isBefore(d1)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Periodo nuevo" else "Editar periodo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(desde, { desde = it }, label = { Text("Desde (dd/mm/aaaa)") }, singleLine = true, isError = d1 == null, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(hasta, { hasta = it }, label = { Text("Hasta (dd/mm/aaaa)") }, singleLine = true, isError = d2 == null || (d1 != null && d2.isBefore(d1)), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(nombre.trim(), d1!!, d2!!) }, enabled = ok) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// =====================================================================================================  eliminar

@Composable
private fun DeleteProjectDialog(container: AppContainer, db: ProyectoDb, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val ctx = LocalContext.current
    val store = container.geoPhotos
    val scope = rememberCoroutineScope()
    val p = db.proyecto
    var keep by rememberSaveable { mutableStateOf(db.fotos.isNotEmpty()) }
    var working by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (working == null) onDismiss() },
        title = { Text("¿Eliminar «${p.nombre}»?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Se borran el proyecto, sus ${db.fotos.size} fotos (con sello y originales) dentro de la app y sus incidencias. " +
                        "Si solo quieres que no salga al tomar fotos, mejor archívalo.",
                )
                if (db.fotos.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { keep = !keep }) {
                    Checkbox(keep, { keep = it })
                    Text("Guardar antes las fotos con sello en la galería del teléfono (Imágenes › Foto GPS)")
                }
                working?.let { Text(it, color = MaterialTheme.ui.secondaryLabel) }
            }
        },
        confirmButton = {
            TextButton(enabled = working == null, onClick = {
                scope.launch {
                    if (keep) {
                        var n = 0; var fail = 0
                        for (f in db.fotos.sortedBy { it.numero }) {
                            working = "Guardando en la galería ${++n} de ${db.fotos.size}…"
                            val src = store.stampedFile(f).takeIf { it.isFile } ?: store.originalFile(f)
                            if (src.isFile) runCatching {
                                container.imageExporter.copyToGallery(src, "${p.nombre}_${f.codigo}.jpg", "image/jpeg", "Foto GPS/${p.nombre}")
                            }.onFailure { fail++ } else fail++
                        }
                        if (fail > 0) {
                            working = null
                            toast(ctx, "${fotosTxt(fail)} no se pudieron guardar: no se eliminó el proyecto")
                            return@launch
                        }
                    }
                    working = "Eliminando…"
                    store.deleteProject(p.id)
                    onDeleted()
                }
            }) { Text(if (keep) "Guardar fotos y eliminar" else "Eliminar todo", color = MaterialTheme.ui.red) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = working == null) { Text("Cancelar") } },
    )
}
