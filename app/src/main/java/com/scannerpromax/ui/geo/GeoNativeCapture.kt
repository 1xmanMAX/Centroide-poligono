package com.scannerpromax.ui.geo

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.scannerpromax.geo.CaptureMerge
import com.scannerpromax.geo.GeoFix
import com.scannerpromax.geo.GeoLocationTracker
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.ui.camera.FlashSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.TimeZone

/** Lógica pura de la cámara sencilla (sin Compose: se prueba en la JVM). */
internal object CamaraUi {
    /** «Siguiente (n)» solo cuando el lote ya tiene fotos. */
    fun mostrarSiguiente(n: Int): Boolean = n > 0

    /** Texto del botón «Siguiente». */
    fun textoSiguiente(n: Int): String = "Siguiente ($n)"

    /** El icono del flash cicla automático → encendido → apagado → automático. */
    fun siguienteFlash(f: FlashSetting): FlashSetting = when (f) {
        FlashSetting.AUTO -> FlashSetting.ON
        FlashSetting.ON -> FlashSetting.OFF
        else -> FlashSetting.AUTO
    }

    enum class NivelGps { VERDE, AMARILLO, ROJO }

    /** Punto del GPS: verde ≤ 10 m, amarillo ≤ 30 m o buscando, rojo sin permiso/desactivado o > 30 m. */
    fun nivelGps(permiso: Boolean, activado: Boolean, precisionM: Float?, hayPosicion: Boolean): NivelGps = when {
        !permiso || !activado -> NivelGps.ROJO
        !hayPosicion -> NivelGps.AMARILLO
        precisionM == null -> NivelGps.AMARILLO
        precisionM <= 10f -> NivelGps.VERDE
        precisionM <= 30f -> NivelGps.AMARILLO
        else -> NivelGps.ROJO
    }

    /** Texto pequeño junto al punto: «±4 m», «GPS…», «Sin GPS». */
    fun textoGps(permiso: Boolean, activado: Boolean, precisionM: Float?, hayPosicion: Boolean): String = when {
        !permiso || !activado -> "Sin GPS"
        !hayPosicion -> "GPS…"
        else -> "±${precisionM?.let { Math.round(it) } ?: "?"} m"
    }
}

private val fixJson = Json { ignoreUnknownKeys = true }

/** Acceso a la app de cámara del teléfono desde la cámara de Foto GPS. */
internal class NativeCapture(val disponible: Boolean, val ocupado: Boolean, val abrir: () -> Unit)

/** ¿La app declara CAMERA en el manifiesto? (entonces Android exige tenerlo concedido para ACTION_IMAGE_CAPTURE). */
internal fun declaraPermisoCamara(ctx: Context): Boolean = runCatching {
    ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        .contains(Manifest.permission.CAMERA)
}.getOrDefault(true)

/**
 * Cámara del teléfono para una foto (ACTION_IMAGE_CAPTURE con EXTRA_OUTPUT a un archivo propio por FileProvider): el
 * teléfono aplica todo su procesado (HDR, noche, IA). Al volver la foto se ingiere en el lote como una propia
 * ([onShot]: el JPEG tal cual pasa a ser original.jpg; hora y GPS con [CaptureMerge.ingestaNativa]). La ruta del
 * archivo, la hora y la posición al abrir se guardan en el estado guardado: si el sistema mata la app mientras la
 * cámara está abierta, al volver se recupera la foto. Cancelar no hace nada. Sin app de cámara: [NativeCapture.disponible] = false.
 */
@Composable
internal fun rememberNativeCapture(
    store: GeoPhotoStore,
    tracker: GeoLocationTracker,
    pid: String?,
    onShot: (File, GeoFix?, Float?, Long) -> Unit,
    onDone: () -> Unit = {},
): NativeCapture {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pkg = remember { findCameraApp(ctx) }
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingLaunch by rememberSaveable { mutableLongStateOf(0L) }
    var pendingFix by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingHeading by rememberSaveable { mutableStateOf<Float?>(null) }
    var busy by remember { mutableStateOf(false) }
    val shot by rememberUpdatedState(onShot)
    val done by rememberUpdatedState(onDone)

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val path = pendingPath
        val launchMs = pendingLaunch
        val launchFix = pendingFix?.let { runCatching { fixJson.decodeFromString(GeoFix.serializer(), it) }.getOrNull() }
        val heading = pendingHeading
        pendingPath = null
        val f = path?.let(::File)
        if (res.resultCode != Activity.RESULT_OK || f == null || !f.isFile || f.length() == 0L) {
            f?.delete() // cancelado: no pasa nada
            return@rememberLauncherForActivityResult
        }
        busy = true
        scope.launch {
            runCatching {
                val returnMs = System.currentTimeMillis()
                // al volver, unos segundos para una posición fresca
                var back: GeoFix? = null
                for (i in 0 until 10) {
                    back = tracker.fixForCapture(false)?.takeIf { it.ageMs < 5_000 }
                    if (back != null) break
                    delay(300)
                }
                val exif = withContext(Dispatchers.IO) { CaptureMerge.read(f) }
                val last = tracker.fixForCapture(true)?.takeIf { it.lastKnown }
                val ing = CaptureMerge.ingestaNativa(exif, launchMs, returnMs, TimeZone.getDefault(), launchFix, back, last)
                shot(f, ing.fix, heading, ing.captureMs)
            }.onFailure { toast(ctx, "No se pudo guardar la foto: ${it.message}") }
            busy = false
            done()
        }
    }

    fun launchNow() {
        val p = pkg ?: return
        if (pendingPath != null) return // ya hay una abierta (doble toque)
        val file = store.newNativeShotFile(pid)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            setPackage(p)
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            clipData = ClipData.newRawUri("foto", uri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        pendingPath = file.absolutePath; pendingLaunch = System.currentTimeMillis()
        pendingFix = tracker.fixForCapture(false)?.let { fixJson.encodeToString(GeoFix.serializer(), it) }
        pendingHeading = tracker.state.value.headingDeg
        runCatching { cameraLauncher.launch(intent) }.onFailure { pendingPath = null; file.delete(); toast(ctx, "No se pudo abrir la cámara del teléfono") }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) launchNow() else toast(ctx, "Sin permiso de cámara")
    }
    return NativeCapture(
        disponible = pkg != null,
        ocupado = busy,
        abrir = {
            if (pkg != null && !busy) {
                val needs = declaraPermisoCamara(ctx) && ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                if (needs) permLauncher.launch(Manifest.permission.CAMERA) else launchNow()
            }
        },
    )
}
