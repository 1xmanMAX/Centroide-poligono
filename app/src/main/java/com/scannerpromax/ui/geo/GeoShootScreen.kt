@file:OptIn(ExperimentalLayoutApi::class)

package com.scannerpromax.ui.geo

import android.Manifest
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import com.scannerpromax.geo.CropMath
import com.scannerpromax.geo.FormatoFoto
import com.scannerpromax.ui.components.RenameDialog
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.scannerpromax.di.AppContainer
import com.scannerpromax.geo.CaptureContext
import com.scannerpromax.geo.CaptureMerge
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.geo.FuenteFoto
import com.scannerpromax.geo.GeoFix
import com.scannerpromax.geo.GeoLiveState
import com.scannerpromax.geo.GeoLocationTracker
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.geo.Incidencia
import com.scannerpromax.geo.Lote
import com.scannerpromax.geo.Proyecto
import com.scannerpromax.geo.ProyectoDb
import com.scannerpromax.geo.StampRenderer
import com.scannerpromax.ui.camera.CameraEngine
import com.scannerpromax.ui.camera.FlashSetting
import com.scannerpromax.ui.theme.ForcedDarkTheme
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

private val fixJson = Json { ignoreUnknownKeys = true }

/** Colores fijos de los botones Normal/Problema (sobre la cámara y en las listas, con texto de contraste ≥ 4,5:1). */
internal val NormalGreen = Color(0xFF137333)
internal val ProblemOrange = Color(0xFFFFA000)

/** App de cámara del teléfono (sistema primero), sin contar esta app (que también atiende IMAGE_CAPTURE). */
internal fun findCameraApp(ctx: Context): String? {
    val list = runCatching {
        ctx.packageManager.queryIntentActivities(Intent(MediaStore.ACTION_IMAGE_CAPTURE), PackageManager.MATCH_DEFAULT_ONLY)
    }.getOrDefault(emptyList()).filter { it.activityInfo.packageName != ctx.packageName }
    return (list.firstOrNull { (it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 } ?: list.firstOrNull())
        ?.activityInfo?.packageName
}

internal fun online(ctx: Context): Boolean = runCatching {
    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}.getOrDefault(false)

/** Archivo de la miniatura: la vista previa con sello si ya está hecha; si no (aún en segundo plano), el original. */
internal fun thumbFile(store: GeoPhotoStore, m: GeoPhotoMeta): File =
    store.stampedFile(m).takeIf { it.isFile } ?: store.originalFile(m)

/**
 * Posición para una foto: la del instante del disparo; si aún no hay, se espera hasta [waitMs] a la primera posición
 * nueva; si tampoco, la última conocida solo si tiene ≤ 5 min (queda marcada como «última conocida» en los
 * metadatos, con su antigüedad).
 */
internal suspend fun fixAtShot(tracker: GeoLocationTracker, atShot: GeoFix?, waitMs: Long = 5_000L): GeoFix? {
    if (atShot != null) return atShot
    val until = System.currentTimeMillis() + waitMs
    while (System.currentTimeMillis() < until) {
        delay(500)
        tracker.fixForCapture(false)?.let { return it }
    }
    return tracker.fixForCapture(true)?.takeIf { it.ageMs <= 5 * 60_000L }
}

/**
 * Cámara de «Foto GPS» (flujo rápido): se dispara YA y los datos se ponen DESPUÉS, una vez por lote.
 *
 * Cámara de la app (CameraX con la extensión del fabricante: AUTO, si no HDR; NOCHE con poca luz) con botones
 * propios encima: GPS en vivo (ya «caliente» si se viene de la carpeta del proyecto), proyecto (tocar el nombre =
 * cambiarlo), formato de salida (horizontal 4:3 / 16:9 / original), «Todo normal» / «Hay un problema», tira del lote
 * con «Deshacer», disparador (también con los botones de volumen) y «Siguiente». La pantalla queda fija en vertical y
 * los controles giran con el teléfono: las fotos en horizontal salen derechas y con el sello bien orientado. Cada
 * foto se registra al instante («Sin datos») y su recorte, sello y metadatos se preparan en segundo plano.
 * Con «Usar la cámara del teléfono» (ajustes de Foto GPS) se abre la app de cámara del sistema una vez por foto.
 */
@Composable
internal fun GeoShootScreen(
    container: AppContainer,
    pid: String,
    initialIncident: String?,
    initialPhase: FaseIncidencia?,
    onBack: () -> Unit,
    onNext: (String) -> Unit,
    onChangeProject: () -> Unit,
    onEditProject: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val settings by store.settings.collectAsState()
    val processing by store.processing.collectAsState()
    val db = dbs[pid] ?: run { Centered { Text("Proyecto no encontrado") }; return }
    val p = db.proyecto
    val scope = rememberCoroutineScope()
    // ubicación compartida: si se viene de la carpeta del proyecto ya está buscando (o tiene) posición
    val tracker = rememberGeoTracker()
    val live by tracker.state.collectAsState()

    // ---------------------------------------------------------------- permiso de ubicación (explicación UNA vez)
    var hasPerm by remember { mutableStateOf(tracker.hasPermission()) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        hasPerm = r.values.any { it }
        tracker.restart()
    }
    fun requestLocation() {
        if (!tracker.hasPermission()) permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    // Solo la primera vez (explicación obligatoria); después, sin permiso, la línea del GPS dice «tocar para permitir»
    var showDisclosure by remember { mutableStateOf(!settings.disclosureAccepted) }
    LaunchedEffect(Unit) { if (settings.disclosureAccepted && !hasPerm) requestLocation() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val now = tracker.hasPermission()
        if (now != hasPerm || !live.providersEnabled) { hasPerm = now; tracker.restart() }
    }
    LaunchedEffect(Unit) {
        store.markUsed(pid)
        // re-estampar con mapa las fotos hechas sin conexión
        if (online(ctx)) withContext(Dispatchers.IO) { runCatching { store.restampOffline() } }
    }

    // ---------------------------------------------------------------- lote en curso
    var loteId by rememberSaveable { mutableStateOf(store.newLoteId()) }
    var loteUsado by rememberSaveable { mutableStateOf(false) }
    var problema by rememberSaveable { mutableStateOf(initialIncident != null) }
    /** Incidencia elegida con «Hay un problema»: null = NUEVA. */
    var incSel by rememberSaveable { mutableStateOf(initialIncident) }
    var fasePreset by rememberSaveable { mutableStateOf(initialPhase) }
    var pendingRegs by remember { mutableIntStateOf(0) }
    val loteFotos = db.fotos.filter { it.loteId == loteId && it.sinDatos }.sortedBy { it.numero }
    val abiertas = db.incidencias.filter { it.abierta || it.id == incSel }

    // Tras «Guardar y seguir tomando» las fotos del lote ya tienen datos: lote nuevo, otra vez «Todo normal».
    LaunchedEffect(loteUsado, loteFotos.isEmpty(), pendingRegs) {
        if (loteUsado && loteFotos.isEmpty() && pendingRegs == 0) {
            store.removeLote(pid, loteId)
            loteId = store.newLoteId(); loteUsado = false
            problema = false; incSel = null; fasePreset = null
        }
    }
    // El estado Normal/Problema se guarda con el lote (el formulario y la galería lo leen)
    LaunchedEffect(loteId, problema, incSel, fasePreset, loteUsado) {
        if (loteUsado) runCatching { store.upsertLote(pid, Lote(loteId, System.currentTimeMillis(), problema, incSel.takeIf { problema }, fasePreset.takeIf { problema })) }
    }

    /** Registra la foto al instante (galería y lote) y lanza su recorte/sello/metadatos en segundo plano. */
    fun register(shot: File, atShot: GeoFix?, heading: Float?, time: Long, fuente: FuenteFoto, waitFix: Boolean) {
        pendingRegs++
        val lote = loteId
        val gnss = tracker.state.value.gnssOffsetMs
        val copy = settings.copiarAGaleria
        store.launchBackground {
            runCatching {
                val fix = if (waitFix) fixAtShot(tracker, atShot) else atShot
                store.registerPhoto(pid, shot, CaptureContext(fix, heading, gnss, time, fuente = fuente, loteId = lote, sinDatos = true))
            }.onSuccess { m ->
                withContext(Dispatchers.Main) { if (lote == loteId) loteUsado = true; pendingRegs-- }
                store.processInBackground(pid, m.id) { done ->
                    if (copy && done != null) runCatching {
                        container.imageExporter.copyToGallery(store.stampedFile(done), "${p.nombre}_${done.codigo}.jpg", "image/jpeg", "Foto GPS")
                    }
                }
            }.onFailure {
                withContext(Dispatchers.Main) { pendingRegs--; toast(ctx, "No se pudo guardar la foto: ${it.message}") }
            }
        }
    }

    // ---------------------------------------------------------------- salir / siguiente / deshacer
    var review by remember { mutableStateOf<GeoPhotoMeta?>(null) }
    var cropping by remember { mutableStateOf<GeoPhotoMeta?>(null) }
    var renaming by remember { mutableStateOf(false) }
    /** Salir SIN preguntar: las fotos del lote quedan «Sin datos» y la carpeta del proyecto recuerda completarlas. */
    fun leave() {
        val n = loteFotos.size + pendingRegs
        if (n > 0) {
            scope.launch { runCatching { store.upsertLote(pid, Lote(loteId, System.currentTimeMillis(), problema, incSel.takeIf { problema }, fasePreset.takeIf { problema })) } }
            toast(ctx, if (n == 1) "1 foto guardada sin descripción (puedes completarla en la carpeta)" else "$n fotos guardadas sin descripción (puedes completarlas en la carpeta)")
        } else scope.launch { store.removeLote(pid, loteId) }
        onBack()
    }
    fun next() {
        if (loteFotos.isEmpty()) return
        scope.launch {
            runCatching { store.upsertLote(pid, Lote(loteId, System.currentTimeMillis(), problema, incSel.takeIf { problema }, fasePreset.takeIf { problema })) }
            onNext(loteId)
        }
    }
    fun undoLast() {
        val last = loteFotos.lastOrNull() ?: return
        scope.launch { store.deletePhoto(pid, last.id); toast(ctx, "${last.codigo} eliminada") }
    }
    BackHandler { leave() }

    val controls = ShootControlsState(
        problema = problema, incidencia = incSel, abiertas = abiertas,
        onProblema = { v -> problema = v; if (!v) { incSel = null; fasePreset = null } },
        onIncidencia = { incSel = it; if (it == null) fasePreset = null },
    )
    val projectActions = ProjectActions(
        onChange = onChangeProject, onEdit = onEditProject, onRename = { renaming = true },
        onFormat = { f -> scope.launch { runCatching { store.setFormato(pid, f) } } },
    )

    // cámara del teléfono (una foto difícil desde la cámara sencilla, o siempre con el ajuste): la foto entra al lote
    var nativeDone by remember { mutableIntStateOf(0) }
    val nativa = rememberNativeCapture(
        store, tracker,
        onShot = { file, fix, heading, time -> register(file, fix, heading, time, FuenteFoto.NATIVA, waitFix = false) },
        onDone = { nativeDone++ },
    )
    val useNative = settings.camaraTelefono && nativa.disponible
    if (useNative) {
        NativeCameraLoop(
            container, p.nombre, live, hasPerm, loteFotos, processing, pendingRegs, nativa,
            autoStart = !showDisclosure && hasPerm,
            relaunch = if (settings.rafaga) nativeDone else 0,
            onPermission = { requestLocation() },
            onReview = { review = it }, onNext = ::next, onClose = ::leave, onChangeProject = onChangeProject,
            onEditProject = onEditProject,
        )
    } else {
        ForcedDarkTheme {
            InAppGeoCamera(
                container, p, db, live, hasPerm, loteFotos, processing, pendingRegs, controls, projectActions, nativa,
                showStamp = settings.selloEnCamara, forceNight = settings.nocheForzada,
                onShot = { file, time ->
                    register(file, tracker.fixForCapture(false), tracker.state.value.headingDeg, time, FuenteFoto.INTERNA, waitFix = hasPerm && live.providersEnabled)
                },
                onPermission = { if (!hasPerm) requestLocation() },
                onReview = { review = it }, onNext = ::next, onClose = ::leave,
            )
        }
    }

    review?.let { m ->
        PhotoReviewDialog(
            store, m, processing = m.id in processing, onDismiss = { review = null },
            onAdjust = { review = null; cropping = m },
            onDelete = {
                review = null
                scope.launch { store.deletePhoto(pid, m.id); toast(ctx, "${m.codigo} eliminada") }
            },
        )
    }
    cropping?.let { m -> CropDialog(store, m, onDismiss = { cropping = null }) }
    if (renaming) RenameDialog(
        initial = p.nombre, title = "Nombre del proyecto", label = "Nombre de la obra",
        onDismiss = { renaming = false },
        onConfirm = { name -> renaming = false; scope.launch { store.updateProject(pid) { it.copy(nombre = name.trim().ifEmpty { it.nombre }) } } },
    )
    if (showDisclosure) LocationDisclosureDialog(
        hasPerm = hasPerm,
        onDismiss = { showDisclosure = false; store.updateSettings { it.copy(disclosureAccepted = true) } },
        onAccept = {
            showDisclosure = false
            store.updateSettings { it.copy(disclosureAccepted = true) }
            requestLocation()
        },
    )
}

/** Acciones sobre el proyecto desde la cámara (tocar el nombre) y el formato de salida. */
internal class ProjectActions(
    val onChange: () -> Unit,
    val onEdit: () -> Unit,
    val onRename: () -> Unit,
    val onFormat: (FormatoFoto) -> Unit,
)

/** Estado y acciones de los botones «Todo normal» / «Hay un problema» (comunes a las dos cámaras). */
internal class ShootControlsState(
    val problema: Boolean,
    val incidencia: String?,
    val abiertas: List<Incidencia>,
    val onProblema: (Boolean) -> Unit,
    val onIncidencia: (String?) -> Unit,
)

@Composable
internal fun LocationDisclosureDialog(hasPerm: Boolean, onDismiss: () -> Unit, onAccept: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Ubicación para las fotos") },
    text = {
        Text(
            "Foto GPS usa la ubicación PRECISA del teléfono solo mientras la cámara está abierta, para añadir a cada foto " +
                "su coordenada UTM (WGS84), la altitud y la precisión. Se guarda en las fotos y en este teléfono; no se envía a ningún servidor.\n\n" +
                "Para dibujar el mapita se descargan de OpenStreetMap solo las 1–4 teselas de la zona de la foto (sin datos personales). " +
                "La dirección aproximada la da el propio servicio del teléfono, si existe.",
        )
    },
    confirmButton = { TextButton(onClick = onAccept) { Text(if (hasPerm) "Entendido" else "Permitir ubicación") } },
    dismissButton = { if (!hasPerm) TextButton(onClick = onDismiss) { Text("Ahora no") } },
)

// =====================================================================================================  controles

/** Texto blanco con sombra (legible sobre cualquier imagen de la cámara). */
private val OverlayText = TextStyle(color = Color.White, shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1f), 4f))

/**
 * Dos botones grandes «Todo normal» / «Hay un problema» y, con problema, la incidencia: NUEVA o una abierta del
 * proyecto (un toque). [onDark] = sobre la cámara (fondo negro translúcido).
 */
@Composable
internal fun ProblemToggle(s: ShootControlsState, onDark: Boolean, modifier: Modifier = Modifier) {
    val ui = MaterialTheme.ui
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StateButton("Todo normal", selected = !s.problema, color = NormalGreen, textOnColor = Color.White, onDark = onDark, modifier = Modifier.weight(1f)) { s.onProblema(false) }
            StateButton("Hay un problema", selected = s.problema, color = ProblemOrange, textOnColor = Color.Black, onDark = onDark, modifier = Modifier.weight(1f)) { s.onProblema(true) }
        }
        if (s.problema) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item(key = "nueva") { IncChip("Nueva incidencia", s.incidencia == null, onDark) { s.onIncidencia(null) } }
            items(s.abiertas, key = { it.id }) { i ->
                IncChip("Sigue ${i.codigo} ${i.tipo.label}", s.incidencia == i.id, onDark) { s.onIncidencia(i.id) }
            }
        }
        if (!onDark && s.problema) Text(
            if (s.incidencia == null) "Se creará una incidencia nueva al poner los datos (tipo, fase y descripción en el siguiente paso)."
            else "Las fotos continúan la incidencia elegida (SEGUIMIENTO o FIN en el siguiente paso).",
            color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun StateButton(text: String, selected: Boolean, color: Color, textOnColor: Color, onDark: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ui = MaterialTheme.ui
    val idleBg = if (onDark) Color.Black.copy(alpha = 0.45f) else ui.fill
    val idleFg = if (onDark) Color.White else ui.label
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) color else idleBg)
            .border(if (selected) 0.dp else 1.dp, if (selected) Color.Transparent else color, RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text((if (selected) "✓ " else "") + text, color = if (selected) textOnColor else idleFg, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun IncChip(text: String, selected: Boolean, onDark: Boolean, onClick: () -> Unit) {
    val ui = MaterialTheme.ui
    Text(
        text,
        color = if (selected) Color.Black else if (onDark) Color.White else ui.label,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) ProblemOrange else if (onDark) Color.Black.copy(alpha = 0.5f) else ui.fill)
            .border(1.dp, ProblemOrange, RoundedCornerShape(50))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/** Tira de miniaturas del lote (tocar = revisar / eliminar). */
@Composable
internal fun BatchStrip(store: GeoPhotoStore, fotos: List<GeoPhotoMeta>, processing: Set<String>, pending: Int, onReview: (GeoPhotoMeta) -> Unit, size: Int = 56) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(fotos, key = { it.id }) { m ->
            Box(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)).background(Color.DarkGray).clickable { onReview(m) }) {
                FileImage(thumbFile(store, m), Modifier.fillMaxSize(), maxPx = 200)
                if (m.id in processing) CircularProgressIndicator(Modifier.size(16.dp).align(Alignment.TopEnd).padding(2.dp), color = Color.White, strokeWidth = 2.dp)
                if (m.fix == null) Text(
                    "sin GPS", color = Color.White, fontSize = 9.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).padding(1.dp),
                )
            }
        }
        if (pending > 0) item(key = "pending") {
            Box(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)).background(Color.DarkGray), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            }
        }
    }
}

@Composable
private fun PhotoReviewDialog(store: GeoPhotoStore, m: GeoPhotoMeta, processing: Boolean, onDismiss: () -> Unit, onAdjust: () -> Unit, onDelete: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(m.codigo + " · " + fmtDateTime(m.captureTimeMs, m.timeZoneId)) },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FileImage(thumbFile(store, m), Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(8.dp)), maxPx = 1400, crop = false)
            Text(m.fix?.let { "±${it.accuracyM?.roundToInt() ?: "?"} m · " + it.utm.stampLine() } ?: "Sin ubicación GPS")
            if (processing) Text("Preparando el sello…", color = MaterialTheme.ui.secondaryLabel)
            TextButton(onClick = onAdjust) { Text(if (m.recorte != null) "Ajustar encuadre (recorte ${m.formato?.corto ?: ""})" else "Ajustar encuadre") }
        }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    dismissButton = { TextButton(onClick = onDelete) { Text("Deshacer (eliminar)", color = MaterialTheme.ui.red) } },
)

/** Línea de estado del GPS (para la cámara): punto de color + precisión + UTM, o lo que falta. */
@Composable
private fun GpsLine(s: GeoLiveState, hasPerm: Boolean, onPermission: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val f = s.fix
    val (dot, text) = when {
        !hasPerm -> Color(0xFFFF453A) to "Sin permiso de ubicación (tocar)"
        !s.providersEnabled -> Color(0xFFFF453A) to "Ubicación desactivada (tocar)"
        f == null -> Color(0xFFFFD60A) to ("Buscando GPS… " + (s.satellitesVisible?.let { "${s.satellitesUsed ?: 0}/$it sat." } ?: ""))
        else -> {
            val acc = f.accuracyM
            (when { acc == null -> Color.LightGray; acc <= 10 -> Color(0xFF30D158); acc <= 30 -> Color(0xFFFFD60A); else -> Color(0xFFFF453A) }) to
                ("±${acc?.roundToInt() ?: "?"} m · " + f.utm.stampLine())
        }
    }
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.5f))
            .clickable {
                if (!hasPerm) onPermission() else if (!s.providersEnabled) runCatching { ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).background(dot, CircleShape))
        Text("  $text", style = OverlayText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun OverlayChip(text: String, active: Boolean = false, onClick: (() -> Unit)? = null) {
    Text(
        text,
        color = if (active) Color.Black else Color.White,
        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (active) Color(0xFFFFD60A) else Color.Black.copy(alpha = 0.5f))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

// =====================================================================================================  cámara de la app

/**
 * Zona de la foto FINAL sobre la vista previa (píxeles de la vista): [photo] = toda la imagen de la cámara (FIT_CENTER)
 * y [crop] = lo que quedará tras el recorte del formato (null = la foto entera). El teléfono girado [rotation] grados:
 * la foto derecha es la imagen de la pantalla girada esos grados (la pantalla está fija en vertical).
 */
internal data class FinalFrame(val photo: Rect, val crop: Rect?) {
    val region: Rect get() = crop ?: photo
}

internal fun finalFrame(box: IntSize, capture: Pair<Int, Int>?, rotation: Int, formato: FormatoFoto): FinalFrame {
    val photo = fitCenterRect(box, capture)
    if (photo.width() <= 0 || photo.height() <= 0) return FinalFrame(photo, null)
    val (uw, uh) = CropMath.uprightSize(photo.width(), photo.height(), rotation)
    val c = CropMath.autoCrop(uw, uh, formato) ?: return FinalFrame(photo, null)
    val s = CropMath.rotate(c, -rotation)
    val r = Rect(
        photo.left + (s.left * photo.width()).roundToInt(), photo.top + (s.top * photo.height()).roundToInt(),
        photo.left + (s.right * photo.width()).roundToInt(), photo.top + (s.bottom * photo.height()).roundToInt(),
    )
    return FinalFrame(photo, r)
}

/**
 * Cámara integrada (CameraX), SENCILLA como la del teléfono: arriba ✕, el nombre del proyecto (tocar = cambiarlo) y el
 * flash (icono que cicla automático/encendido/apagado); un punto de GPS con «±4 m»; la vista previa a pantalla
 * completa con un marco guía sutil del recorte 4:3 al sostenerlo en vertical; los chips de zoom; abajo la miniatura
 * de la última foto con el contador (tocar = revisar o deshacer), el botón «Cámara del teléfono», el disparador y
 * «Siguiente (n)» (solo con fotos). Siempre calidad máxima y la extensión AUTO del fabricante; NOCHE sola con poca
 * luz (o siempre con «Forzar el modo noche» en Ajustes). Pantalla fija en vertical: el giro del teléfono va a la foto
 * (targetRotation → EXIF) y gira los controles. «Hay un problema» se marca después, en los datos del lote.
 */
@Composable
private fun InAppGeoCamera(
    container: AppContainer,
    project: Proyecto,
    projectDb: ProyectoDb,
    live: GeoLiveState,
    hasPerm: Boolean,
    fotos: List<GeoPhotoMeta>,
    processing: Set<String>,
    pending: Int,
    controls: ShootControlsState,
    actions: ProjectActions,
    nativa: NativeCapture,
    showStamp: Boolean,
    forceNight: Boolean,
    onShot: (File, Long) -> Unit,
    onPermission: () -> Unit,
    onReview: (GeoPhotoMeta) -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val store = container.geoPhotos
    LockPortrait()
    val engine = remember { CameraEngine(ctx.applicationContext, container.pageProcessor.detector, container.deviceTier) }
    val rotation = rememberDeviceRotation { r -> engine.captureRotation = CropMath.surfaceRotation(r) }
    val preview = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    var capturing by remember { mutableStateOf(false) }
    var camPerm by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        camPerm = ok
        if (!ok) toast(ctx, "Sin permiso de cámara")
    }
    LaunchedEffect(Unit) { if (!camPerm) camLauncher.launch(Manifest.permission.CAMERA) }
    val zoom by engine.zoom.collectAsState()
    val hasFlash by engine.hasFlash.collectAsState()
    val info by engine.captureInfo.collectAsState()
    val error by engine.error.collectAsState()
    val tooDark by engine.tooDark.collectAsState()
    val nightAvailable by engine.nightAvailable.collectAsState()
    var flash by rememberSaveable { mutableStateOf(FlashSetting.AUTO) }
    var night by rememberSaveable { mutableStateOf(false) }
    var focusAt by remember { mutableStateOf<Offset?>(null) }
    val shutterFlash = remember { Animatable(0f) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    if (camPerm) DisposableEffect(engine) {
        engine.detectionEnabled = false
        engine.lightMeter = true
        engine.captureRotation = CropMath.surfaceRotation(rotation)
        engine.bind(owner, preview, flash)
        onDispose { engine.release() }
    }
    // Modo noche automático: con poca luz ~2 s seguidos (si el fabricante lo ofrece); o siempre si se forzó en Ajustes
    LaunchedEffect(tooDark, nightAvailable, forceNight) {
        if (!nightAvailable) return@LaunchedEffect
        if (forceNight) { if (!night) { night = true; engine.setNightMode(true) }; return@LaunchedEffect }
        if (tooDark && !night) {
            delay(2_000)
            if (!capturing) { night = true; engine.setNightMode(true) }
        }
    }
    LaunchedEffect(focusAt) { if (focusAt != null) { delay(1_200); focusAt = null } }

    fun shoot() {
        if (capturing || !camPerm) return
        capturing = true
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        val t = System.currentTimeMillis()
        scope.launch { shutterFlash.snapTo(0.7f); shutterFlash.animateTo(0f, tween(220)) }
        scope.launch {
            val f = store.newShotFile()
            runCatching { engine.capture(f, preview) }
                .onSuccess { onShot(f, t) }
                .onFailure { f.delete(); toast(ctx, "No se pudo hacer la foto: ${it.message}") }
            capturing = false
        }
    }
    // botones de volumen = disparador
    val shootNow by rememberUpdatedState(::shoot)
    DisposableEffect(Unit) {
        HardwareShutter.set { shootNow() }
        onDispose { HardwareShutter.set(null) }
    }

    val frame = finalFrame(box, info?.let { it.width to it.height }, rotation, project.formato)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (camPerm) AndroidView(
            factory = { preview },
            modifier = Modifier.fillMaxSize()
                .onSizeChanged { box = it }
                .pointerInput(Unit) {
                    detectTapGestures { o -> focusAt = o; engine.focusAt(preview, o.x, o.y) }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, z, _ -> if (z != 1f) engine.setZoom(engine.zoom.value.ratio * z) }
                },
        ) else Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("La cámara necesita permiso.", style = OverlayText)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { camLauncher.launch(Manifest.permission.CAMERA) }) { Text("Permitir cámara") }
        }
        // marco guía sutil del recorte (solo líneas; lo de fuera, apenas oscurecido)
        if (camPerm) frame.crop?.let { c -> CropGuide(frame.photo, c) }
        focusAt?.let { o ->
            val r = with(density) { 36.dp.toPx() }
            Box(Modifier.offset { IntOffset((o.x - r).roundToInt(), (o.y - r).roundToInt()) }.size(72.dp).border(2.dp, Color(0xFFFFD60A), CircleShape))
        }
        // vista previa del sello: solo si se activó en Ajustes › Foto GPS
        if (camPerm && showStamp) StampPreviewOverlay(store, project, projectDb, live, preview, frame.region, rotation)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = shutterFlash.value }.background(Color.White))

        // ---------------------------------------------------------------- controles (giran con el teléfono)
        RotatingLayer(rotation) { landscape ->
            val top: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RoundIcon("✕", "Cerrar", onClick = onClose)
                        ProjectNameButton(project.nombre, actions, Modifier.weight(1f, fill = !landscape))
                        if (hasFlash) RoundIcon(
                            when (flash) { FlashSetting.OFF -> "⚡̸"; FlashSetting.AUTO -> "⚡A"; else -> "⚡" },
                            flash.label, active = flash == FlashSetting.ON,
                        ) {
                            flash = CamaraUi.siguienteFlash(flash)
                            engine.setFlash(flash)
                        }
                    }
                    GpsDot(live, hasPerm, onPermission)
                    error?.let { e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e, style = OverlayText, modifier = Modifier.weight(1f))
                            if (nativa.disponible) OverlayChip("Usar la cámara del teléfono", onClick = nativa.abrir)
                        }
                    }
                }
            }
            val zoomRow: @Composable () -> Unit = {
                if (zoom.supported) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    zoomStops(zoom.min, zoom.max).forEach { z ->
                        OverlayChip(if (z < 1f) "%.1f×".format(z) else "${z.roundToInt()}×", active = abs(zoom.ratio - z) < 0.05f) { engine.setZoom(z) }
                    }
                }
            }
            val n = fotos.size + pending
            val shutter: @Composable () -> Unit = {
                Box(
                    Modifier.size(78.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).padding(7.dp).clip(CircleShape)
                        .background(if (capturing) Color.White.copy(alpha = 0.5f) else if (controls.problema) ProblemOrange else Color.White)
                        .clickable(enabled = !capturing && camPerm, role = Role.Button, onClickLabel = "Tomar foto") { shoot() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (capturing || nativa.ocupado) CircularProgressIndicator(Modifier.size(28.dp), color = Color.Black, strokeWidth = 3.dp)
                }
            }
            val nextButton: @Composable () -> Unit = {
                if (CamaraUi.mostrarSiguiente(n)) Button(onClick = onNext, enabled = fotos.isNotEmpty() && pending == 0 && !capturing) {
                    Text(CamaraUi.textoSiguiente(n), maxLines = 1)
                }
            }
            val last: @Composable () -> Unit = { LastShotThumb(store, fotos.lastOrNull(), n, processing, onReview) }
            val nativeButton: @Composable () -> Unit = {
                if (nativa.disponible) RoundIcon("📱", "Cámara del teléfono (HDR, noche…)", big = true, onClick = nativa.abrir)
            }
            if (!landscape) {
                Column(
                    Modifier.fillMaxWidth().align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent)))
                        .statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                ) { top() }
                Column(
                    Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                        .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally)) { zoomRow() }
                    Box(Modifier.fillMaxWidth().height(84.dp)) {
                        Box(Modifier.align(Alignment.CenterStart)) { last() }
                        Box(Modifier.align(Alignment.Center).offset(x = (-76).dp)) { nativeButton() }
                        Box(Modifier.align(Alignment.Center)) { shutter() }
                        Box(Modifier.align(Alignment.CenterEnd)) { nextButton() }
                    }
                }
            } else {
                Column(
                    Modifier.align(Alignment.TopStart).fillMaxWidth(0.78f)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent)))
                        .padding(start = 28.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                ) { top() }
                Box(Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 12.dp)) { zoomRow() }
                Column(
                    Modifier.align(Alignment.CenterEnd).padding(end = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    nextButton()
                    shutter()
                    nativeButton()
                    last()
                }
            }
        }
    }
}

/** Botón redondo translúcido con un símbolo (sobre la imagen de la cámara). */
@Composable
private fun RoundIcon(symbol: String, label: String, active: Boolean = false, big: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(if (big) 48.dp else 40.dp).clip(CircleShape)
            .background(if (active) Color(0xFFFFD60A) else Color.Black.copy(alpha = 0.45f))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, color = if (active) Color.Black else Color.White, fontSize = if (big) 20.sp else 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Miniatura de la última foto del lote con el contador; tocar = revisarla (encuadre o deshacer). */
@Composable
private fun LastShotThumb(store: GeoPhotoStore, m: GeoPhotoMeta?, n: Int, processing: Set<String>, onReview: (GeoPhotoMeta) -> Unit) {
    if (n == 0) { Spacer(Modifier.size(56.dp)); return }
    Box(Modifier.size(56.dp)) {
        Box(
            Modifier.matchParentSize().clip(RoundedCornerShape(10.dp)).background(Color.DarkGray).border(2.dp, Color.White, RoundedCornerShape(10.dp))
                .clickable(enabled = m != null, onClickLabel = "Revisar o deshacer la última foto") { m?.let(onReview) },
        ) {
            if (m != null) FileImage(thumbFile(store, m), Modifier.fillMaxSize(), maxPx = 200)
            if (m == null || m.id in processing) CircularProgressIndicator(Modifier.size(16.dp).align(Alignment.Center), color = Color.White, strokeWidth = 2.dp)
        }
        Text(
            "$n", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp).clip(CircleShape).background(Color.White).padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

/** GPS mínimo: punto de color y «±4 m» (tocar = permiso o ajustes de ubicación). */
@Composable
private fun GpsDot(s: GeoLiveState, hasPerm: Boolean, onPermission: () -> Unit) {
    val ctx = LocalContext.current
    val acc = s.fix?.accuracyM
    val nivel = CamaraUi.nivelGps(hasPerm, s.providersEnabled, acc, s.fix != null)
    val dot = when (nivel) { CamaraUi.NivelGps.VERDE -> Color(0xFF30D158); CamaraUi.NivelGps.AMARILLO -> Color(0xFFFFD60A); CamaraUi.NivelGps.ROJO -> Color(0xFFFF453A) }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.4f))
            .clickable(onClickLabel = "Estado del GPS") {
                if (!hasPerm) onPermission() else if (!s.providersEnabled) runCatching { ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            }
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Text(" " + CamaraUi.textoGps(hasPerm, s.providersEnabled, acc, s.fix != null), style = OverlayText, fontSize = 11.sp, maxLines = 1)
    }
}

/**
 * Capa de controles girada con el teléfono: con el teléfono de lado se maqueta en un rectángulo apaisado (alto y
 * ancho de la pantalla intercambiados) girado −[rotation] grados, así los textos se leen derechos. Los toques se
 * transforman con la capa (graphicsLayer).
 */
@Composable
internal fun RotatingLayer(rotation: Int, content: @Composable androidx.compose.foundation.layout.BoxScope.(landscape: Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = rotation % 180 == 90
        val w = if (landscape) maxHeight else maxWidth
        val h = if (landscape) maxWidth else maxHeight
        Box(Modifier.align(Alignment.Center).requiredSize(w, h).graphicsLayer { rotationZ = -rotation.toFloat() }) {
            content(landscape)
        }
    }
}

/** Oscurece lo que el recorte deja fuera y marca el borde del marco guía. */
@Composable
private fun CropGuide(photo: Rect, crop: Rect) {
    Canvas(Modifier.fillMaxSize()) {
        val shade = Color.Black.copy(alpha = 0.25f)
        val p = androidx.compose.ui.geometry.Rect(photo.left.toFloat(), photo.top.toFloat(), photo.right.toFloat(), photo.bottom.toFloat())
        val c = androidx.compose.ui.geometry.Rect(crop.left.toFloat(), crop.top.toFloat(), crop.right.toFloat(), crop.bottom.toFloat())
        drawRect(shade, Offset(p.left, p.top), androidx.compose.ui.geometry.Size(p.width, c.top - p.top))
        drawRect(shade, Offset(p.left, c.bottom), androidx.compose.ui.geometry.Size(p.width, p.bottom - c.bottom))
        drawRect(shade, Offset(p.left, c.top), androidx.compose.ui.geometry.Size(c.left - p.left, c.height))
        drawRect(shade, Offset(c.right, c.top), androidx.compose.ui.geometry.Size(p.right - c.right, c.height))
        drawRect(Color.White.copy(alpha = 0.6f), Offset(c.left, c.top), c.size, style = Stroke(width = 1.dp.toPx()))
    }
}

/** Nombre del proyecto (tocar = cambiar de proyecto, renombrar o configurar). */
@Composable
private fun ProjectNameButton(name: String, actions: ProjectActions, modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Text(
            "📁 $name ▾", style = OverlayText, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClickLabel = "Cambiar de proyecto u opciones") { menu = true }.padding(vertical = 6.dp),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Cambiar de proyecto") }, onClick = { menu = false; actions.onChange() })
            DropdownMenuItem(text = { Text("Cambiar el nombre") }, onClick = { menu = false; actions.onRename() })
            DropdownMenuItem(text = { Text("Configurar proyecto (logo, sello, partidas…)") }, onClick = { menu = false; actions.onEdit() })
        }
    }
}

/** Botones de zoom: 0,5× (si hay gran angular), 1×, 2×, 5× (los que quepan). */
private fun zoomStops(min: Float, max: Float): List<Float> =
    (listOfNotNull(min.takeIf { it < 0.95f }) + listOf(1f, 2f, 5f).filter { it in min..max }).distinct()

// =====================================================================================================  cámara del teléfono

/**
 * «Usar siempre la cámara del teléfono»: se abre la app de cámara del sistema para cada foto (ACTION_IMAGE_CAPTURE);
 * entre foto y foto, esta pantalla con el GPS, el lote, «Otra foto» y «Siguiente». En ráfaga se vuelve a abrir la
 * cámara sola: «atrás» en la cámara del teléfono trae aquí. El problema, si lo hubo, se marca en los datos del lote.
 */
@Composable
private fun NativeCameraLoop(
    container: AppContainer,
    projectName: String,
    live: GeoLiveState,
    hasPerm: Boolean,
    fotos: List<GeoPhotoMeta>,
    processing: Set<String>,
    pending: Int,
    nativa: NativeCapture,
    autoStart: Boolean,
    relaunch: Int,
    onPermission: () -> Unit,
    onReview: (GeoPhotoMeta) -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onChangeProject: () -> Unit,
    onEditProject: () -> Unit,
) {
    val store = container.geoPhotos
    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); nowTick = System.currentTimeMillis() } }
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(autoStart) { if (autoStart && !started) { started = true; nativa.abrir() } }
    LaunchedEffect(relaunch) { if (relaunch > 0) nativa.abrir() }

    GeoListScreen(
        title = "Tomar fotos",
        subtitle = projectName,
        onBack = onClose,
        bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = nativa.abrir, enabled = !nativa.ocupado, modifier = Modifier.weight(1f).height(52.dp)) {
                    if (nativa.ocupado) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Otra foto")
                }
                Button(onClick = onNext, enabled = fotos.isNotEmpty() && pending == 0 && !nativa.ocupado, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text(CamaraUi.textoSiguiente(fotos.size))
                }
            }
        },
    ) {
        item { GpsStatusCard(live, hasPerm, nowTick, onPermission) }
        item {
            SectionLabel("Fotos de este lote (${fotos.size + pending})")
            Card {
                if (fotos.isEmpty() && pending == 0) Text("Aún no hay fotos. Pulsa «Otra foto».", color = MaterialTheme.ui.secondaryLabel)
                else BatchStrip(store, fotos, processing, pending, onReview, size = 72)
                Text("Se guardan al momento. Los datos (partida, descripción, etiqueta y si hubo un problema) se ponen una vez para todo el lote con «Siguiente».", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Gap(8)
            Row(Modifier.padding(horizontal = 8.dp)) {
                TextButton(onClick = onEditProject) { Text("Configurar proyecto") }
                TextButton(onClick = onChangeProject) { Text("Cambiar de proyecto") }
            }
        }
    }
}

@Composable
private fun GpsStatusCard(s: GeoLiveState, hasPerm: Boolean, now: Long, onPermission: () -> Unit) {
    val ctx = LocalContext.current
    val ui = MaterialTheme.ui
    SectionLabel("Ubicación")
    Card {
        val f = s.fix
        when {
            !hasPerm -> {
                Text("Sin permiso de ubicación: las fotos no llevarán coordenadas.", color = ui.red)
                OutlinedButton(onClick = onPermission) { Text("Permitir ubicación") }
            }
            !s.providersEnabled -> {
                Text("La ubicación del teléfono está desactivada.", color = ui.red)
                OutlinedButton(onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) } }) { Text("Activar ubicación") }
            }
            f == null -> {
                val waited = ((android.os.SystemClock.elapsedRealtime() - s.searchStartedAt) / 1000).coerceAtLeast(0)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("  Buscando señal GPS… $waited s" + (s.satellitesVisible?.let { " · ${s.satellitesUsed ?: 0}/$it satélites" } ?: ""))
                }
                Text("Si no llega a tiempo se usa la última ubicación conocida (≤ 5 min), marcada como tal.", color = ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
            }
            else -> {
                val acc = f.accuracyM
                val color = when { acc == null -> ui.secondaryLabel; acc <= 10 -> ui.green; acc <= 30 -> ui.orange; else -> ui.red }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(color, CircleShape))
                    Text("  ±${acc?.roundToInt() ?: "?"} m" + (s.satellitesUsed?.let { " · $it/${s.satellitesVisible} satélites" } ?: "") +
                        (f.altitude?.let { " · Alt. ${it.roundToInt()} m" } ?: "") + " · ${f.provider}", fontWeight = FontWeight.SemiBold)
                }
                Text(f.utm.stampLine() + "  WGS84")
            }
        }
        Text(
            StampRenderer.dateTimeText(now, TimeZone.getDefault().id) +
                (s.headingDeg?.let { " · Rumbo ${it.roundToInt()}° ${StampRenderer.cardinal(it)}" + if (s.compassUnreliable) " (calibra la brújula)" else "" } ?: ""),
            color = ui.secondaryLabel,
        )
        s.gnssOffsetMs?.let { d -> if (abs(d) > 30_000) Text("La hora del teléfono difiere ${-d / 1000} s de la hora GPS: revisa la fecha y hora automáticas.", color = ui.red) }
    }
}
