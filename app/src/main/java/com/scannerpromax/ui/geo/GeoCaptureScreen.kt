@file:OptIn(ExperimentalLayoutApi::class)

package com.scannerpromax.ui.geo

import android.Manifest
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.scannerpromax.geo.StampRenderer
import com.scannerpromax.ui.camera.CameraEngine
import com.scannerpromax.ui.camera.FlashSetting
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

/** App de cámara del teléfono (sistema primero), sin contar esta app (que también atiende IMAGE_CAPTURE). */
internal fun findCameraApp(ctx: Context): String? {
    val list = runCatching {
        ctx.packageManager.queryIntentActivities(Intent(MediaStore.ACTION_IMAGE_CAPTURE), PackageManager.MATCH_DEFAULT_ONLY)
    }.getOrDefault(emptyList()).filter { it.activityInfo.packageName != ctx.packageName }
    return (list.firstOrNull { (it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 } ?: list.firstOrNull())
        ?.activityInfo?.packageName
}

private fun online(ctx: Context): Boolean = runCatching {
    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}.getOrDefault(false)

/**
 * Captura de fotos de obra: estado del GPS en vivo, datos de la foto (partida, descripción corta y detallada,
 * progresiva, incidencia) y la cámara del TELÉFONO (ACTION_IMAGE_CAPTURE a un archivo propio). Al volver: hora de la
 * cámara (EXIF) si es coherente, mejor posición (al abrir, al volver o la del EXIF), original intacto + copia con
 * sello, metadatos en las dos. En ráfaga vuelve a abrir la cámara. Sin app de cámara: cámara integrada.
 */
@Composable
internal fun GeoCaptureScreen(
    container: AppContainer,
    pid: String,
    initialIncident: String?,
    initialPhase: FaseIncidencia?,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val store = container.geoPhotos
    val dbs by store.dbs.collectAsState()
    val settings by store.settings.collectAsState()
    val db = dbs[pid] ?: run { Centered { Text("Proyecto no encontrado") }; return }
    val p = db.proyecto
    val scope = rememberCoroutineScope()
    val tracker = remember { GeoLocationTracker(ctx.applicationContext) }
    val live by tracker.state.collectAsState()

    // ---------------------------------------------------------------- permiso de ubicación (con explicación previa)
    var hasPerm by remember { mutableStateOf(tracker.hasPermission()) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        hasPerm = r.values.any { it }
        tracker.restart()
    }
    var showDisclosure by remember { mutableStateOf(!settings.disclosureAccepted || !hasPerm) }
    DisposableEffect(Unit) {
        tracker.start()
        onDispose { tracker.stop() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val now = tracker.hasPermission()
        if (now != hasPerm || !live.providersEnabled) { hasPerm = now; tracker.restart() }
    }
    // re-estampar con mapa las fotos hechas sin conexión
    LaunchedEffect(Unit) {
        if (online(ctx)) withContext(Dispatchers.IO) { runCatching { store.restampOffline() } }
    }

    // ---------------------------------------------------------------- datos de la próxima foto
    var partida by rememberSaveable { mutableStateOf<String?>(null) }
    var ref by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }
    var prog by rememberSaveable { mutableStateOf("") }
    var incId by rememberSaveable { mutableStateOf(initialIncident) }
    var fase by rememberSaveable { mutableStateOf(initialPhase) }
    var allowLastKnown by rememberSaveable { mutableStateOf(false) }
    var lastSaved by remember { mutableStateOf<GeoPhotoMeta?>(null) }
    var busy by remember { mutableStateOf(false) }
    var inApp by rememberSaveable { mutableStateOf(false) }
    var askNoFix by remember { mutableStateOf(false) }
    var relaunch by remember { mutableStateOf(0) }
    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); nowTick = System.currentTimeMillis() } }

    // toma pendiente (sobrevive a la muerte del proceso mientras la cámara está abierta)
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingLaunch by rememberSaveable { mutableLongStateOf(0L) }
    var pendingFix by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingHeading by rememberSaveable { mutableStateOf<Float?>(null) }

    fun ctxFor(fix: GeoFix?, time: Long, heading: Float?, fuente: FuenteFoto) = CaptureContext(
        fix = fix, headingDeg = heading, gnssOffsetMs = tracker.state.value.gnssOffsetMs, captureTimeMs = time,
        partida = partida, ref = ref, descripcion = desc, progresiva = prog, incidenciaId = incId,
        fase = if (incId != null) (fase ?: FaseIncidencia.SEGUIMIENTO) else null, fuente = fuente,
    )

    suspend fun afterSaved(m: GeoPhotoMeta) {
        lastSaved = m
        if (settings.copiarAGaleria) runCatching {
            container.imageExporter.copyToGallery(store.stampedFile(m), "${p.nombre}_${m.codigo}.jpg", "image/jpeg", "Foto GPS")
        }
        // tras INICIO, las siguientes de la misma incidencia son de SEGUIMIENTO; tras FIN, ya no hay incidencia
        if (fase == FaseIncidencia.INICIO) fase = FaseIncidencia.SEGUIMIENTO
        if (fase == FaseIncidencia.FIN) { incId = null; fase = null }
        desc = ""
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val path = pendingPath
        val launchMs = pendingLaunch
        val launchFix = pendingFix?.let { runCatching { fixJson.decodeFromString(GeoFix.serializer(), it) }.getOrNull() }
        val heading = pendingHeading
        pendingPath = null
        val shot = path?.let(::File)
        if (res.resultCode != Activity.RESULT_OK || shot == null || !shot.isFile || shot.length() == 0L) {
            shot?.delete()
            return@rememberLauncherForActivityResult
        }
        busy = true
        scope.launch {
            runCatching {
                val returnMs = System.currentTimeMillis()
                // al volver, unos segundos para una posición fresca
                var back: GeoFix? = null
                repeat(10) {
                    back = tracker.fixForCapture(false)?.takeIf { it.ageMs < 5_000 }
                    if (back != null) return@repeat
                    delay(300)
                }
                val exif = withContext(Dispatchers.IO) { CaptureMerge.read(shot) }
                val (time, _) = CaptureMerge.captureTime(exif, launchMs, returnMs, TimeZone.getDefault())
                val last = if (allowLastKnown) tracker.fixForCapture(true)?.takeIf { it.lastKnown } else null
                val fix = CaptureMerge.chooseFix(listOf(back, launchFix, CaptureMerge.exifFix(exif), last), time)
                store.addPhoto(pid, shot, ctxFor(fix, time, heading, FuenteFoto.NATIVA))
            }.onSuccess { m ->
                afterSaved(m)
                toast(ctx, "${m.codigo} guardada" + if (m.fix == null) " (sin ubicación)" else "")
                busy = false
                if (settings.rafaga) relaunch++
            }.onFailure {
                busy = false
                toast(ctx, "No se pudo guardar la foto: ${it.message}")
            }
        }
    }

    fun openCamera() {
        if (!settings.camaraNativa || findCameraApp(ctx) == null) { inApp = true; return }
        launchNative(ctx, store, cameraLauncher::launch) { file, launch ->
            pendingPath = file.absolutePath; pendingLaunch = launch
            pendingFix = tracker.fixForCapture(allowLastKnown)?.let { fixJson.encodeToString(GeoFix.serializer(), it) }
            pendingHeading = tracker.state.value.headingDeg
        }
    }

    LaunchedEffect(relaunch) { if (relaunch > 0) openCamera() }

    fun shoot() {
        if (busy) return
        if (live.fix == null && !allowLastKnown) askNoFix = true else openCamera()
    }

    if (inApp) {
        InAppCamera(container, live, onClose = { inApp = false }) { file ->
            busy = true
            scope.launch {
                runCatching {
                    val fix = tracker.fixForCapture(allowLastKnown)
                    store.addPhoto(pid, file, ctxFor(fix, System.currentTimeMillis(), tracker.state.value.headingDeg, FuenteFoto.INTERNA))
                }.onSuccess { afterSaved(it); toast(ctx, "${it.codigo} guardada") }
                    .onFailure { toast(ctx, "No se pudo guardar: ${it.message}") }
                busy = false
            }
        }
        return
    }

    GeoListScreen(
        title = "Tomar fotos",
        subtitle = p.nombre,
        onBack = onBack,
        bottom = {
            Button(onClick = { shoot() }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                else Text(if (settings.camaraNativa && findCameraApp(ctx) != null) "Abrir la cámara del teléfono" else "Abrir la cámara")
            }
        },
    ) {
        item { GpsStatusCard(live, hasPerm, settings.fixTimeoutSec, nowTick, allowLastKnown, onAllowLastKnown = { allowLastKnown = it }, onPermission = { showDisclosure = true }) }
        item {
            SectionLabel("Datos de la foto (no se imprimen; van en los metadatos)")
            Card {
                if (p.partidas.isNotEmpty()) {
                    Text("Partida / actividad", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(partida == null, { partida = null }, { Text("Sin partida") })
                        p.partidas.forEach { pa -> FilterChip(partida == pa.codigo, { partida = pa.codigo }, { Text(pa.codigo) }) }
                    }
                    p.partida(partida)?.nombre?.takeIf { it.isNotBlank() }?.let { Text(it, color = MaterialTheme.ui.secondaryLabel) }
                } else Text("Añade las partidas en «Datos del proyecto» para clasificar las fotos.", color = MaterialTheme.ui.secondaryLabel)
                OutlinedTextField(ref, { ref = it }, label = { Text("Descripción corta / referencia (eje, frente…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(desc, { desc = it }, label = { Text("Descripción detallada (opcional, editable luego)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(prog, { prog = it }, label = { Text("Progresiva (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val open = db.incidencias.filter { it.abierta || it.id == incId }
                if (open.isNotEmpty()) {
                    Text("Incidencia", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(incId == null, { incId = null; fase = null }, { Text("Ninguna") })
                        open.forEach { i -> FilterChip(incId == i.id, { incId = i.id; if (fase == null) fase = FaseIncidencia.SEGUIMIENTO }, { Text("${i.codigo} ${i.tipo.label}") }) }
                    }
                    if (incId != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FaseIncidencia.entries.forEach { fa -> FilterChip(fase == fa, { fase = fa }, { Text(fa.label) }) }
                    }
                }
            }
        }
        item {
            val m = lastSaved
            if (m != null) {
                SectionLabel("Última foto")
                Card {
                    FileImage(store.stampedFile(m), Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(8.dp)), maxPx = 1200, crop = false)
                    Text("${m.codigo} · ${fmtDateTime(m.captureTimeMs, m.timeZoneId)}" + (m.fix?.let { " · " + it.utm.stampLine() } ?: " · sin ubicación"))
                    if (m.mapState == com.scannerpromax.geo.MapState.OFFLINE) Text("Sin conexión: el mapa se añadirá cuando vuelva internet.", color = MaterialTheme.ui.secondaryLabel)
                }
            }
        }
    }

    if (showDisclosure) AlertDialog(
        onDismissRequest = { showDisclosure = false },
        title = { Text("Ubicación para las fotos") },
        text = {
            Text(
                "Foto GPS usa la ubicación PRECISA del teléfono solo mientras esta pantalla está abierta, para añadir a cada foto " +
                    "su coordenada UTM (WGS84), la altitud y la precisión. Se guarda en las fotos y en este teléfono; no se envía a ningún servidor.\n\n" +
                    "Para dibujar el mapita se descargan de OpenStreetMap solo las 1–4 teselas de la zona de la foto (sin datos personales). " +
                    "La dirección aproximada la da el propio servicio del teléfono, si existe.",
            )
        },
        confirmButton = {
            TextButton(onClick = {
                showDisclosure = false
                store.updateSettings { it.copy(disclosureAccepted = true) }
                if (!tracker.hasPermission()) permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }) { Text(if (hasPerm) "Entendido" else "Permitir ubicación") }
        },
        dismissButton = { if (!hasPerm) TextButton(onClick = { showDisclosure = false }) { Text("Ahora no") } },
    )
    if (askNoFix) AlertDialog(
        onDismissRequest = { askNoFix = false },
        title = { Text("Aún no hay señal GPS") },
        text = {
            val lk = live.lastKnown
            Text("La foto se tomará igual y la app intentará obtener la posición mientras la cámara está abierta." +
                if (lk != null) "\n\nÚltima ubicación conocida: hace ${lk.ageMs / 60_000} min, ±${lk.accuracyM?.roundToInt() ?: "?"} m." else "")
        },
        confirmButton = { TextButton(onClick = { askNoFix = false; openCamera() }) { Text("Tomar igual") } },
        dismissButton = {
            if (live.lastKnown != null) TextButton(onClick = { askNoFix = false; allowLastKnown = true; openCamera() }) { Text("Usar última conocida") }
            else TextButton(onClick = { askNoFix = false }) { Text("Esperar") }
        },
    )
}

/** Abre la cámara del teléfono escribiendo en un archivo propio (FileProvider de la caché). */
private fun launchNative(
    ctx: Context,
    store: com.scannerpromax.geo.GeoPhotoStore,
    launch: (Intent) -> Unit,
    remember: (File, Long) -> Unit,
) {
    val pkg = findCameraApp(ctx) ?: return
    val file = store.newShotFile()
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
        setPackage(pkg)
        putExtra(MediaStore.EXTRA_OUTPUT, uri)
        clipData = ClipData.newRawUri("foto", uri)
        addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    remember(file, System.currentTimeMillis())
    runCatching { launch(intent) }.onFailure { toast(ctx, "No se pudo abrir la cámara") }
}

@Composable
private fun GpsStatusCard(
    s: GeoLiveState,
    hasPerm: Boolean,
    timeoutSec: Int,
    now: Long,
    allowLastKnown: Boolean,
    onAllowLastKnown: (Boolean) -> Unit,
    onPermission: () -> Unit,
) {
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
                if (waited >= timeoutSec) {
                    val lk = s.lastKnown
                    if (lk != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(allowLastKnown, onAllowLastKnown)
                        Text("Usar última ubicación conocida (hace ${lk.ageMs / 60_000} min, ±${lk.accuracyM?.roundToInt() ?: "?"} m)")
                    } else Text("Sin señal: sal a cielo abierto o espera unos segundos.", color = ui.secondaryLabel)
                }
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
        val heading = s.headingDeg
        Text(
            StampRenderer.dateTimeText(now, TimeZone.getDefault().id) +
                (heading?.let { " · Rumbo ${it.roundToInt()}° ${StampRenderer.cardinal(it)}" + if (s.compassUnreliable) " (calibra la brújula)" else "" } ?: ""),
            color = ui.secondaryLabel,
        )
        s.gnssOffsetMs?.let { d -> if (abs(d) > 30_000) Text("La hora del teléfono difiere ${-d / 1000} s de la hora GPS: revisa la fecha y hora automáticas.", color = ui.orange) }
    }
}

/** Cámara integrada (respaldo si el teléfono no tiene app de cámara que atienda IMAGE_CAPTURE). */
@Composable
private fun InAppCamera(container: AppContainer, live: GeoLiveState, onClose: () -> Unit, onShot: (File) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val engine = remember { CameraEngine(ctx.applicationContext, container.pageProcessor.detector, container.deviceTier) }
    val preview = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    var capturing by remember { mutableStateOf(false) }
    val camPerm = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (!it) onClose() }
    LaunchedEffect(Unit) { if (!camPerm) camLauncher.launch(Manifest.permission.CAMERA) }
    androidx.activity.compose.BackHandler(onBack = onClose)
    if (!camPerm) return
    DisposableEffect(engine) {
        engine.detectionEnabled = false
        engine.bind(owner, preview, FlashSetting.OFF)
        onDispose { engine.release() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
        Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(live.fix?.let { "±${it.accuracyM?.roundToInt() ?: "?"} m · " + it.utm.stampLine() } ?: "Buscando señal GPS…", color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                TextButton(onClick = onClose) { Text("Cerrar", color = Color.White) }
                Box(
                    Modifier.size(72.dp).clip(CircleShape).background(if (capturing) Color.Gray else Color.White)
                        .then(Modifier.padding(4.dp)),
                ) {
                    TextButton(onClick = {
                        if (capturing) return@TextButton
                        capturing = true
                        scope.launch {
                            val f = container.geoPhotos.newShotFile()
                            runCatching { engine.capture(f, preview) }.onSuccess { onShot(f) }.onFailure { toast(ctx, "No se pudo hacer la foto") }
                            capturing = false
                        }
                    }, modifier = Modifier.fillMaxSize()) { }
                }
                Box(Modifier.size(48.dp))
            }
        }
    }
}
