package com.scannerpromax.ui.camera

import com.scannerpromax.ui.review.UserError
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.RectF
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withStarted
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.scannerpromax.data.AppSettings
import com.scannerpromax.di.AppContainer
import com.scannerpromax.domain.Document
import com.scannerpromax.domain.FilterType
import com.scannerpromax.domain.PageEdits
import com.scannerpromax.domain.Quad
import com.scannerpromax.ui.editor.IdCardConfirmOverlay
import com.scannerpromax.domain.ScanMode
import com.scannerpromax.imaging.Cv
import com.scannerpromax.imaging.HeavyWork
import com.scannerpromax.imaging.MultiFrameFusion
import com.scannerpromax.ui.theme.ui
import com.scannerpromax.ui.components.AlertAction
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.components.IosAlert
import com.scannerpromax.ui.components.MoreMenuItem
import com.scannerpromax.ui.components.ProgressHud
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Ámbito de PROCESO para el procesamiento de capturas: si la pantalla se destruye (recreación de la
 * actividad, salir con trabajos pendientes) las fotos ya hechas terminan de procesarse y se guardan en
 * su documento en vez de perderse. Solo "Descartar" cancela estos trabajos de forma explícita.
 */
private val captureScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

// =================================================================================================
// Punto de entrada: permiso de cámara
// =================================================================================================

@Composable
fun CameraScreen(
    container: AppContainer,
    docId: String?,
    mode: ScanMode,
    onFinished: (docId: String) -> Unit,
    onBack: () -> Unit,
    /** «FOTO GPS» en el selector de modos (null = no se muestra). */
    onGeoPhoto: (() -> Unit)? = null,
    /**
     * Una sola captura (integración con otras apps que piden una imagen): tras la primera foto se termina sola y
     * pasa a la revisión. En DNI espera al reverso (o a "Omitir").
     */
    singleShot: Boolean = false,
    /** Texto del botón de terminar (por defecto "Listo"); el flujo directo para otra app usa "Adjuntar". */
    doneLabel: String? = null,
    /**
     * Si no es null, tocar la miniatura del lote termina igual que "Listo" pero llama a esto (p. ej. abrir la
     * revisión para retocar en el modo directo para otra app, donde "Adjuntar" entrega sin revisión).
     */
    onOpenBatch: ((docId: String) -> Unit)? = null,
    /** Volver a escanear esta página de [docId]: la nueva captura ocupa su lugar y la antigua se borra. */
    replacePageId: String? = null,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.hasCameraPermission()) }
    var permanentlyDenied by rememberSaveable { mutableStateOf(false) }
    var askedOnce by rememberSaveable { mutableStateOf(false) }

    // La cámara trabaja en vertical (como todos los escáneres): la vista previa, la guía del DNI y el
    // cuadrilátero se calculan para esa orientación. Se restaura la orientación al salir.
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            if (activity != null && previous != null) activity.requestedOrientation = previous
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (!ok) {
            val activity = context.findActivity()
            permanentlyDenied = activity != null && !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        }
    }

    // Al volver de los Ajustes del sistema se vuelve a comprobar.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = context.hasCameraPermission()
    }

    LaunchedEffect(Unit) {
        if (!granted && !askedOnce) {
            askedOnce = true
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    if (granted) {
        CameraContent(container, docId, mode, onFinished, onBack, singleShot, doneLabel, onOpenBatch, replacePageId, onGeoPhoto)
    } else {
        PermissionScreen(
            permanentlyDenied = permanentlyDenied,
            onRequest = { launcher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
            },
            onBack = onBack,
        )
    }
}

private fun Context.hasCameraPermission() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

// =================================================================================================
// Cámara
// =================================================================================================


/**
 * Modo poca luz / anti-reflejos (ráfaga + fusión multi-cuadro). AUTO: se activa solo cuando el análisis en vivo
 * detecta oscuridad o reflejos.
 */
/** Cara del DNI en revisión: [draft] null mientras se detecta; [token] descarta detecciones de una foto ya repetida. */
private class CardReview(val draft: CardDraft?, val back: Boolean, val token: Int)

private enum class LowLightSetting(val label: String, val menuLabel: String) {
    AUTO("Poca luz / anti-reflejos: automático", "Poca luz: automático"),
    ON("Poca luz / anti-reflejos: activado", "Poca luz: activado"),
    OFF("Poca luz / anti-reflejos: desactivado", "Poca luz: desactivado"),
}

@Composable
private fun CameraContent(
    container: AppContainer,
    docId: String?,
    initialMode: ScanMode,
    onFinished: (String) -> Unit,
    onBack: () -> Unit,
    singleShot: Boolean = false,
    doneLabel: String? = null,
    onOpenBatch: ((String) -> Unit)? = null,
    replacePageId: String? = null,
    onGeoPhoto: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val accent = MaterialTheme.ui.accent

    val settingsFlow = remember(container) { container.settings.settings }
    val settings by settingsFlow.collectAsState(initial = AppSettings())
    val engine = remember { CameraEngine(context.applicationContext, container.pageProcessor.detector, container.deviceTier) }
    val processor = remember { CaptureProcessor(container) }
    // posición del móvil al disparar (desempata la orientación de la cara del DNI)
    val deviceUp = com.scannerpromax.ui.editor.rememberDeviceUp()
    // Ámbito de la pantalla (animaciones, captura). El procesamiento va en [captureScope].
    val workScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    // Las animaciones (Animatable) necesitan el reloj de cuadros de la composición: workScope no lo tiene.
    val animScope = rememberCoroutineScope()
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    var mode by rememberSaveable { mutableStateOf(initialMode) }
    // B6: en teléfonos la cámara queda fija en vertical; solo giran los iconos y la foto sale con la orientación del móvil
    // (en DNI no: el marco guía es vertical y la cara se endereza sola con [CardOrientation]).
    val deviceRotation = rememberCameraDeviceRotation()
    LaunchedEffect(deviceRotation, mode) {
        engine.captureRotation = if (mode == ScanMode.ID_CARD || deviceRotation == 0) null
        else com.scannerpromax.geo.CropMath.surfaceRotation(deviceRotation)
    }
    var flash by rememberSaveable { mutableStateOf(FlashSetting.OFF) }
    var currentDocId by rememberSaveable { mutableStateOf(docId) }
    // Páginas que ya tenía el documento al abrir la cámara (para volver a escanear una página)
    var initialPageIds by rememberSaveable { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(docId) { if (docId != null && initialPageIds == null) initialPageIds = container.documents.get(docId)?.pages?.map { it.id }.orEmpty() }
    val createdHere = docId == null
    val docMutex = remember { Mutex() }
    val jobs = remember { mutableListOf<Job>() }
    var pendingJobs by remember { mutableIntStateOf(0) }
    var capturing by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var capturedThisSession by rememberSaveable { mutableIntStateOf(0) }
    /** DNI: anverso ya aceptado (foto + recorte) esperando el reverso. */
    var idFront by remember { mutableStateOf<CardSource?>(null) }
    /** DNI: cara recién capturada esperando que el usuario confirme o corrija el recorte (draft null = detectando). */
    var cardReview by remember { mutableStateOf<CardReview?>(null) }
    var reviewSeq by remember { mutableIntStateOf(0) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var stableProgress by remember { mutableFloatStateOf(0f) }
    /** «Encuadre IA»: acuerdo red/clásico de la última detección (null = sin red) → color del contorno. */
    var neuralAgree by remember { mutableStateOf<Boolean?>(null) }
    // La red en vivo sólo con el ajuste activado (sin él ni siquiera se copia el frame)
    LaunchedEffect(engine, settings.neuralFraming) {
        engine.neural = if (settings.neuralFraming) container.neuralCorners else null
    }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var lowLight by rememberSaveable { mutableStateOf(LowLightSetting.AUTO) }
    /** Ráfaga en curso: fotos hechas / total (0 = sin ráfaga). */
    var burstShot by remember { mutableIntStateOf(0) }
    var burstTotal by remember { mutableIntStateOf(0) }
    var burstForGlare by remember { mutableStateOf(false) }
    var focusKey by remember { mutableIntStateOf(0) }
    val shutterFlash = remember { Animatable(0f) }
    val smoothed = rememberSmoothedQuad()

    val quality by engine.quality.collectAsState()
    val captureInfo by engine.captureInfo.collectAsState()
    val zoom by engine.zoom.collectAsState()
    val motion = remember { MotionMonitor(appContext) }
    /** Ruta del archivo que está escribiendo la app de cámara del teléfono (sobrevive a la recreación). */
    var systemShotPath by rememberSaveable { mutableStateOf<String?>(null) }
    var systemCamAutoLaunched by rememberSaveable { mutableStateOf(false) }
    val tooDark = quality.tooDark
    val hasFlash by engine.hasFlash.collectAsState()
    val ready by engine.ready.collectAsState()
    val cameraError by engine.error.collectAsState()
    val doc by remember(currentDocId) {
        currentDocId?.let { container.documents.observe(it) } ?: flowOf<Document?>(null)
    }.collectAsState(initial = null)
    val pageCount = doc?.pages?.size ?: 0

    fun toast(msg: String) = Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()

    /** Borra la foto de un anverso pendiente que ya no se va a usar. */
    fun dropFront(f: CardSource?) {
        f ?: return
        captureScope.launch(Dispatchers.IO) { runCatching { f.file.delete() } }
    }

    /** Descarta la cara en revisión (su foto se borra; la vista reducida la libera el recolector). */
    fun dropReview() {
        val d = cardReview?.draft
        cardReview = null
        if (d != null) captureScope.launch(Dispatchers.IO) { runCatching { d.file.delete() } }
    }

    DisposableEffect(engine) {
        engine.bind(lifecycleOwner, previewView, flash)
        // Gama baja: menos hilos de OpenCV con la cámara abierta. Se aplica desde el hilo de baja prioridad para
        // que los hilos del pool (si se recrean) hereden esa prioridad.
        val tier = container.deviceTier
        HeavyWork.post { Cv.setCameraActive(true, tier) }
        // Sin OCR de fondo con la cámara abierta: vista previa, análisis y ráfagas tienen la CPU.
        container.documents.pauseBackgroundOcr()
        onDispose {
            container.documents.resumeBackgroundOcr()
            HeavyWork.post { Cv.setCameraActive(false, tier) }
            engine.release()
            workScope.cancel()
            // Los trabajos de procesamiento NO se cancelan: terminan en segundo plano y guardan sus páginas.
            dropFront(idFront)
            idFront = null
            dropReview()
        }
    }
    // Sensores de movimiento solo con la pantalla visible (nada en segundo plano).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { motion.start() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { motion.stop() }
    DisposableEffect(motion) { onDispose { motion.stop() } }
    LaunchedEffect(flash) { engine.setFlash(flash) }
    LaunchedEffect(settings.lensCorrection) { engine.lensCorrection = settings.lensCorrection }
    // Con capturas mejorándose en segundo plano, el análisis en vivo cede CPU (la UI sigue fluida en gama baja).
    LaunchedEffect(pendingJobs) { engine.backgroundBusy = pendingJobs > 0 }
    // Ráfaga larga de capturas (3+ procesándose) en «Máximo»: modo de rendimiento SOSTENIDO del sistema (si lo tiene), que
    // evita los bajones por temperatura en tandas largas. Con 1-2 capturas no: limita el pico y la foto tardaría más.
    val window = remember(context) { context.findActivity()?.window }
    LaunchedEffect(pendingJobs) { com.scannerpromax.imaging.DevicePerf.sustained(window, pendingJobs >= 3) }
    DisposableEffect(window) { onDispose { com.scannerpromax.imaging.DevicePerf.sustained(window, false) } }
    // (sin detección en vivo mientras se revisa el recorte de una cara del DNI: la CPU es para esa pantalla)
    val reviewing = cardReview != null
    LaunchedEffect(mode, reviewing) {
        engine.detectionEnabled = mode != ScanMode.PHOTO && !reviewing
        stableProgress = 0f
    }

    suspend fun ensureDoc(m: ScanMode): String = docMutex.withLock {
        currentDocId ?: container.documents.create(m).id.also { currentDocId = it }
    }

    fun extraEdits(m: ScanMode) = CaptureProcessor.composedEdits(m, settings)
    fun cardFilter(): FilterType? = CaptureProcessor.cardFilter(settings)

    /** Lanza un trabajo de procesamiento en segundo plano (no bloquea la cámara y sobrevive a la pantalla). */
    fun launchJob(block: suspend () -> Unit) {
        val job = captureScope.launch {
            pendingJobs++
            try {
                block()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                toast(UserError.message(t, "No se pudo procesar la foto"))
            } finally {
                pendingJobs--
            }
        }
        jobs += job
        job.invokeOnCompletion { captureScope.launch { jobs.remove(job) } }
    }

    fun guideNormalized(): RectF? {
        if (viewSize.width <= 0 || viewSize.height <= 0) return null
        val vw = viewSize.width.toFloat(); val vh = viewSize.height.toFloat()
        val map = FrameMapping.fillCenter(vw, vh, smoothed.frameW, smoothed.frameH)
        return map.viewRectToNormalized(idCardGuideRect(vw, vh))
    }

    /** Centro del cuadrilátero suavizado en coordenadas de la vista (para enfocar antes de la autocaptura). */
    fun quadCenterInView(): Offset? {
        if (viewSize.width <= 0 || viewSize.height <= 0 || smoothed.alpha < 0.3f) return null
        val map = FrameMapping.fillCenter(viewSize.width.toFloat(), viewSize.height.toFloat(), smoothed.frameW, smoothed.frameH)
        val p = smoothed.points
        val cx = (p[0] + p[2] + p[4] + p[6]) / 4f
        val cy = (p[1] + p[3] + p[5] + p[7]) / 4f
        return map.toView(cx, cy)
    }

    /** ¿Va a disparar el flash en la próxima foto? (ON siempre; AUTO, con poca luz). */
    fun flashWillFire(): Boolean = hasFlash && (flash == FlashSetting.ON || (flash == FlashSetting.AUTO && quality.tooDark))

    /**
     * ¿Usar ráfaga + fusión? Manual (activado/desactivado) o automático si hay poca luz o reflejos.
     * Nunca si el flash va a disparar: cada foto llevaría su predisparo (1-2 s en gama baja) y el reflejo del
     * flash está fijo respecto a la cámara, así que el anti-reflejos no puede quitarlo. Con la linterna
     * encendida tampoco se usa el anti-reflejos (mismo motivo).
     */
    fun burstWanted(): Boolean {
        if (flashWillFire()) return false
        // Con la extensión del fabricante (AUTO/HDR) el ISP ya fusiona varios cuadros: en automático no se añade
        // la ráfaga propia (sería más lenta y no mejoraría la nitidez).
        if (lowLight == LowLightSetting.AUTO && engine.extensionActive) return false
        val torchGlareOnly = hasFlash && flash == FlashSetting.TORCH && !quality.tooDark
        return when (lowLight) {
            LowLightSetting.ON -> !torchGlareOnly || quality.tooDark
            LowLightSetting.OFF -> false
            LowLightSetting.AUTO -> quality.tooDark || (quality.glare && mode != ScanMode.PHOTO && !torchGlareOnly)
        }
    }

    /**
     * Flujo normal de una captura (cámara propia o app de cámara del teléfono) según el modo [m]. [shots]: una foto
     * o una ráfaga (se fusiona en el trabajo de fondo). [guide]: marco del DNI normalizado (null = sin marco).
     */
    fun processShots(m: ScanMode, shots: List<File>, guide: RectF?, lens: com.scannerpromax.imaging.SensorLens? = null) {
        // La fusión (si hay ráfaga) corre en el trabajo de fondo, antes del flujo normal de cada modo; después, la
        // corrección de la lente (distorsión y aberración cromática) sobre la foto original.
        val lensOn = settings.lensCorrection
        suspend fun shotFile(): File =
            LensStep.apply(processor.mergeBurst(shots, removeGlare = true), lens, m, lensOn, container.deviceTier)
        // B10: el diario apunta las fotos antes de mejorarlas (si Android mata la app, se recuperan al volver).
        suspend fun journaled(block: suspend () -> Unit) {
            val entry = CaptureJournal.add(container, m, currentDocId, shots)
            try { block() } finally { CaptureJournal.remove(container, entry) }
        }
        when (m) {
            ScanMode.BOOK -> launchJob { journaled { processor.addBook(ensureDoc(m), shotFile(), extraEdits(m)) } }
            // DNI: se detecta la tarjeta (por su color) y se muestra al momento con sus esquinas para confirmar o
            // corregir el recorte; la hoja se compone al aceptar el reverso (o «Solo anverso").
            ScanMode.ID_CARD -> {
                val back = idFront != null
                val upAtShot = deviceUp()
                val token = ++reviewSeq
                cardReview = CardReview(null, back, token)
                captureScope.launch {
                    val draft = try {
                        processor.detectCardSide(shotFile(), guide, withPreview = true, deviceUp = upAtShot)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (t: Throwable) {
                        null
                    }
                    if (draft != null && cardReview?.token == token) {
                        cardReview = CardReview(draft, back, token)
                    } else {
                        if (draft != null) withContext(NonCancellable + Dispatchers.IO) { draft.file.delete() }
                        if (cardReview?.token == token) {
                            cardReview = null
                            toast("No se pudo procesar la foto")
                        }
                    }
                }
            }
            else -> launchJob { journaled { processor.addStandard(ensureDoc(m), shotFile(), m) } }
        }
    }

    /** La cara en revisión se acepta con su recorte (normalizado), giro, espejo y mejora; con el reverso se compone la hoja. */
    fun acceptCard(side: com.scannerpromax.domain.IdCardSide) {
        val r = cardReview ?: return
        val d = r.draft ?: return
        cardReview = null
        val src = CardSource(d.file, side)
        val front = idFront
        if (front == null) {
            idFront = src
        } else {
            idFront = null
            val m = ScanMode.ID_CARD
            val filter = cardFilter()
            launchJob { processor.addIdCard(ensureDoc(m), front, src, filter, extraEdits(m)) }
        }
    }

    fun captureNow(auto: Boolean = false) {
        if (capturing || finishing || !ready || cardReview != null) return
        capturing = true
        val m = mode
        val guide = if (m == ScanMode.ID_CARD) guideNormalized() else null
        // Enfoque + medición en el centro del documento (o de la vista) antes de CADA foto, manual o automática:
        // el texto pequeño sale nítido. Si ya está enfocado ahí, no se repite (disparo rápido).
        val focusTarget = quadCenterInView()
            ?: if (viewSize.width > 0) Offset(viewSize.width / 2f, viewSize.height / 2f) else null
        val burst = burstWanted()
        val glareMode = quality.glare && !quality.tooDark
        workScope.launch {
            // Sin fotos movidas: esperar a que el teléfono esté quieto ~300 ms (autocaptura: hasta 1.5 s; manual:
            // hasta 0.6 s, el propio toque mueve el móvil). Luego enfocar en el documento y esperar al AF.
            motion.awaitStill(stillMs = 300L, timeoutMs = if (auto) 1_500L else 600L)
            if (focusTarget != null) engine.focusBeforeCapture(previewView, focusTarget.x, focusTarget.y)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            animScope.launch {
                shutterFlash.snapTo(0.8f)
                shutterFlash.animateTo(0f, tween(320))
            }
            val count = if (burst) MultiFrameFusion.recommendedFrameCount(container.deviceTier) else 1
            val files = List(count) { container.documents.newCaptureFile() }
            val shots: List<File> = try {
                if (count == 1) {
                    engine.capture(files[0], previewView)
                    files
                } else {
                    burstForGlare = glareMode
                    burstShot = 0
                    burstTotal = count
                    engine.captureBurst(files, previewView) { n -> burstShot = n }
                }
            } catch (c: CancellationException) {
                files.forEach { it.delete() }
                burstTotal = 0
                throw c
            } catch (t: Throwable) {
                files.forEach { it.delete() }
                capturing = false
                burstTotal = 0
                toast("No se pudo capturar la foto")
                return@launch
            }
            burstTotal = 0
            capturing = false
            capturedThisSession++
            engine.resetDetection()
            processShots(m, shots, guide, engine.lastLens)
        }
    }

    /** DNI: guardar solo el anverso. */
    fun skipBack() {
        val front = idFront ?: return
        idFront = null
        val filter = cardFilter()
        launchJob { processor.addIdCard(ensureDoc(ScanMode.ID_CARD), front, null, filter, extraEdits(ScanMode.ID_CARD)) }
    }

    /** Cambia de modo. Si hay un anverso de DNI pendiente, se guarda como una sola cara (no se pierde). */
    fun changeMode(m: ScanMode) {
        if (m == mode) return
        if (idFront != null) {
            skipBack()
            toast("Anverso guardado como tarjeta de una cara")
        }
        mode = m
    }

    fun finish(target: (String) -> Unit = onFinished) {
        if (finishing) return
        finishing = true
        if (idFront != null) skipBack()
        workScope.launch {
            // B8: con capturas aún mejorándose se abre la revisión YA (hojas «Procesando…»). Se sigue esperando al volver
            // a escanear una página (hay que sustituirla) y en la Bóveda (no puede cifrarse un documento a medias).
            val running = jobs.filter { it.isActive }
            val earlyId = if (running.isNotEmpty() && replacePageId == null) runCatching { ensureDoc(mode) }.getOrNull() else null
            if (earlyId != null && !container.documents.isVaultPending(earlyId)) {
                PendingCaptures.track(earlyId, running) {
                    // Si fallaron todas y el documento se creó aquí, no queda un documento vacío.
                    if (createdHere) captureScope.launch {
                        if (container.documents.get(earlyId)?.pages?.isEmpty() == true) runCatching { container.documents.delete(earlyId) }
                    }
                }
                lifecycleOwner.lifecycle.withStarted {
                    finishing = false
                    target(earlyId)
                }
                return@launch
            }
            jobs.toList().joinAll()
            val id = currentDocId
            // Volver a escanear: las páginas nuevas ocupan el lugar de la sustituida, que se borra
            if (id != null && replacePageId != null) runCatching { replaceWithNew(container, id, replacePageId, initialPageIds) }
            val hasPages = id != null && (container.documents.get(id)?.pages?.isNotEmpty() == true)
            if (id != null && !hasPages && createdHere) runCatching { container.documents.delete(id) }
            // Si la app pasó a segundo plano mientras se procesaba, se espera a volver antes de navegar
            // (antes la navegación se descartaba y la cámara quedaba abierta con el documento a medias).
            lifecycleOwner.lifecycle.withStarted {
                finishing = false
                if (id != null && (hasPages || !createdHere)) target(id) else onBack()
            }
        }
    }

    fun discard() {
        val id = currentDocId
        val pending = jobs.toList()
        pending.forEach { it.cancel() }
        dropFront(idFront)
        idFront = null
        dropReview()
        if (id != null && createdHere) {
            // Borrar cuando terminen de cancelarse los trabajos (fuera del ciclo de vida de la pantalla).
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                pending.joinAll()
                runCatching { container.documents.delete(id) }
            }
        }
        onBack()
    }

    /** Lógica única de cierre (botón Cerrar y gesto/botón Atrás del sistema). */
    fun requestClose() {
        when {
            finishing -> Unit
            createdHere && (pageCount > 0 || pendingJobs > 0 || idFront != null) -> showDiscard = true
            !createdHere && (capturedThisSession > 0 || pendingJobs > 0) -> finish()
            createdHere && currentDocId != null -> discard() // documento vacío (p. ej. falló la 1.ª captura)
            else -> onBack()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        capturedThisSession += uris.size
        val m = mode
        when (m) {
            // Libro: cada foto de la galería se divide en dos páginas, igual que con la cámara.
            ScanMode.BOOK -> uris.forEach { uri ->
                launchJob { processor.addBook(ensureDoc(m), processor.copyToCaptureFile(uri), extraEdits(m)) }
            }
            // DNI: las imágenes se toman de dos en dos (anverso + reverso); si sobra una, va sola.
            ScanMode.ID_CARD -> {
                if (idFront != null) skipBack()
                val filter = cardFilter()
                // (sin confirmación: cada hoja queda editable en Revisión › Editar › Recortar)
                uris.chunked(2).forEach { pair ->
                    launchJob { processor.importIdCard(ensureDoc(m), pair, filter, extraEdits(m)) }
                }
                // B12: explicar cómo se emparejan (el orden de selección decide anverso/reverso).
                toast(idCardGalleryNotice(uris.size))
            }
            else -> launchJob { container.documents.addPagesFromUris(ensureDoc(m), uris, mode = m) }
        }
    }

    // ---------------------------------------------------------------- cámara del teléfono
    // La app de cámara del sistema (en Samsung: multi-cuadro, HDR, reducción de ruido y nitidez, 12-200 MP) escribe
    // la foto en un archivo de la app (FileProvider); al volver se procesa como una captura propia del modo actual.
    // La ruta se guarda en rememberSaveable: si el sistema recrea la actividad (o mata el proceso) mientras la
    // cámara está abierta, el resultado se sigue procesando.
    val systemCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = systemShotPath
        systemShotPath = null
        val file = path?.let { File(it) }
        if (file == null) return@rememberLauncherForActivityResult
        if (!ok || !file.exists() || file.length() == 0L) {
            file.delete()
            return@rememberLauncherForActivityResult
        }
        capturedThisSession++
        val m = mode
        // Sin marco del DNI: la foto del sistema no tiene el encuadre de nuestra vista previa.
        processShots(m, listOf(file), null)
    }

    fun launchSystemCamera() {
        if (systemShotPath != null || finishing) return
        val file = container.documents.newCaptureFile()
        val uri = try {
            androidx.core.content.FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
        } catch (t: Throwable) {
            toast("No se pudo preparar la foto")
            return
        }
        systemShotPath = file.absolutePath
        try {
            systemCameraLauncher.launch(uri)
        } catch (t: Throwable) {
            systemShotPath = null
            file.delete()
            toast("No hay una app de cámara disponible")
        }
    }

    // "Usar la cámara del teléfono por defecto": se abre una vez al entrar (al volver, se queda aquí para
    // seguir con la cámara propia, repetir con el botón o terminar).
    LaunchedEffect(settings.useSystemCamera) {
        if (settings.useSystemCamera && !systemCamAutoLaunched && systemShotPath == null) {
            systemCamAutoLaunched = true
            launchSystemCamera()
        }
    }

    // Capturas que quedaron a medias si Android cerró la app (una vez por proceso).
    LaunchedEffect(Unit) {
        captureScope.launch {
            val n = runCatching { CaptureJournal.recover(container) }.getOrDefault(0)
            if (n > 0) toast(if (n == 1) "Se recuperó 1 captura que quedó a medias" else "Se recuperaron $n capturas que quedaron a medias")
        }
    }

    BackHandler { requestClose() }

    // Una sola captura: en cuanto hay una foto (y no falta el reverso del DNI) se termina y se pasa a la revisión.
    LaunchedEffect(singleShot, capturedThisSession, idFront, reviewing) {
        if (singleShot && capturedThisSession > 0 && idFront == null && !reviewing) finish()
    }

    // ---------------------------------------------------------------- autocaptura
    val autoCapture by rememberUpdatedState(settings.autoCapture)
    val modeState by rememberUpdatedState(mode)
    val busy by rememberUpdatedState(capturing || finishing || !ready || reviewing)
    val blurryState by rememberUpdatedState(quality.blurry)
    // Autocaptura por TIEMPO estable (~0,75 s), igual en gama baja y alta (ver [AutoCaptureGate]).
    val gate = remember { AutoCaptureGate() }
    LaunchedEffect(engine) {
        var prev: LiveDetection? = null
        var cooldownUntil = 0L
        engine.detection.collect { det ->
            smoothed.submit(det, System.currentTimeMillis())
            if (det != null && det.neuralAgree != neuralAgree) neuralAgree = det.neuralAgree
            val now = SystemClock.elapsedRealtime()
            // Encuadre IA: si la red discrepa del clásico, sólo se dispara con el clásico muy seguro (sin red: como siempre)
            val eligible = det != null && autoCapture && modeState != ScanMode.PHOTO && !busy &&
                now >= cooldownUntil && det.confidence >= 0.55f && normalizedArea(det) >= 0.12f &&
                (det.neuralAgree != false || det.confidence >= com.scannerpromax.imaging.LiveNeuralTracker.CLASSIC_SURE)
            val shift = if (det != null && prev != null) maxCornerShift(prev!!, det) else null
            prev = det
            val fire = gate.submit(eligible, shift, det?.let { normalizedArea(it) } ?: 0f, blurryState, now)
            stableProgress = gate.progress
            if (fire) {
                stableProgress = 0f
                cooldownUntil = now + 2_500L
                captureNow(auto = true)
            }
        }
    }

    // ---------------------------------------------------------------- UI
    // stableProgress cambia en cada detección (5-7 Hz): el cuerpo sólo lee este booleano derivado, así la
    // pantalla entera recompone únicamente cuando cambia el texto del aviso (no varias veces por segundo).
    val holdingStill by remember { derivedStateOf { stableProgress > 0.05f } }
    val hint = when {
        burstTotal > 0 && burstForGlare -> "Anti-reflejos · foto ${max(1, burstShot)} de $burstTotal · inclina un poco el móvil"
        burstTotal > 0 -> "Poca luz · foto ${max(1, burstShot)} de $burstTotal · no te muevas"
        mode == ScanMode.ID_CARD && idFront != null -> "Paso 2 de 2 · Gira la tarjeta y encuadra el REVERSO"
        mode == ScanMode.ID_CARD -> "Paso 1 de 2 · Encuadra el ANVERSO dentro del marco"
        tooDark && lowLight != LowLightSetting.OFF && !flashWillFire() -> "Poca luz · se tomarán varias fotos y se fusionarán"
        tooDark && hasFlash && flash == FlashSetting.OFF -> "Poca luz · toca aquí para encender la linterna"
        tooDark -> "Poca luz · busca una zona más iluminada"
        mode != ScanMode.PHOTO && quality.blurry && holdingStill -> "Imagen borrosa · sujeta firme el móvil"
        mode != ScanMode.PHOTO && quality.glare && lowLight != LowLightSetting.OFF && burstWanted() -> "Reflejo · se corregirá con varias fotos (anti-reflejos)"
        mode != ScanMode.PHOTO && quality.glare -> "Reflejo · inclina un poco el móvil"
        holdingStill -> "No te muevas… capturando"
        zoom.ratio > 1.05f -> "Zoom ${zoomLabel(zoom.ratio)} · si puedes, acércate: el zoom digital pierde nitidez"
        else -> modeHint(mode)
    }

    val hintArea: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(
                targetState = hint,
                transitionSpec = { (fadeIn(tween(220)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(150)) },
                label = "hint",
            ) { text ->
                val isDarkHint = text.startsWith("Poca luz") && burstTotal == 0
                val isWarn = isDarkHint || text.startsWith("Imagen borrosa") || text.startsWith("Reflejo")
                HintPill(
                    text = text,
                    icon = when {
                        isDarkHint -> Icons.Filled.Lightbulb
                        text.startsWith("Imagen borrosa") -> Icons.Filled.BlurOn
                        text.startsWith("Reflejo") -> Icons.Filled.WbSunny
                        else -> null
                    },
                    warning = isWarn,
                    onClick = if (isDarkHint && hasFlash) ({ flash = FlashSetting.TORCH }) else null,
                )
            }
            AnimatedVisibility(visible = mode == ScanMode.ID_CARD && idFront != null) {
                SkipBackButton(onClick = { skipBack() })
            }
        }
    }

    // Menú ••• de la cámara: poca luz / anti-reflejos (3 estados), cámara del teléfono y resolución (detalles).
    val menuGroups = listOf(
        LowLightSetting.entries.map { s ->
            MoreMenuItem(s.menuLabel, icon = if (s == lowLight) AppIcons.Check else null) {
                lowLight = s
                toast(s.label)
            }
        },
        listOf(MoreMenuItem("Cámara del teléfono", AppIcons.Phone) { launchSystemCamera() }),
        listOf(
            MoreMenuItem(
                captureInfo?.let { "Resolución: ${it.chipLabel}" } ?: "Resolución: —",
                AppIcons.Resolution,
                enabled = captureInfo != null,
            ) { captureInfo?.let { Toast.makeText(appContext, it.details, Toast.LENGTH_LONG).show() } },
        ),
    )

    CompositionLocalProvider(LocalCameraIconRotation provides CameraOrientation.iconRotation(deviceRotation)) {
    CameraScaffold(
        topBar = {
            CameraTopBar(
                onClose = { requestClose() },
                showAutoToggle = mode != ScanMode.PHOTO,
                autoCapture = settings.autoCapture,
                onAutoCapture = { newValue ->
                    workScope.launch { container.settings.update { it.copy(autoCapture = newValue) } }
                    toast(if (newValue) "Captura automática activada" else "Captura automática desactivada")
                },
                hasFlash = hasFlash,
                flash = flash,
                onFlash = {
                    flash = FlashSetting.entries[(flash.ordinal + 1) % FlashSetting.entries.size]
                    toast(flash.label)
                },
                lowLightActive = burstWanted(),
                menuGroups = menuGroups,
            )
        },
        preview = {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            Box(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewSize = it }
                    .pointerInput(Unit) {
                        // Pellizco = zoom. Se procesa en la pasada inicial y consume los eventos con 2+ dedos
                        // para que no cuenten como toque (enfoque) ni como deslizamiento (cambio de modo).
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pressed = event.changes.count { it.pressed }
                                if (pressed >= 2) {
                                    val factor = event.calculateZoom()
                                    if (factor != 1f && factor.isFinite()) {
                                        engine.setZoom(engine.zoom.value.ratio * factor)
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { off ->
                            engine.focusAt(previewView, off.x, off.y)
                            focusPoint = off
                            focusKey++
                        }
                    }
                    .pointerInput(Unit) {
                        // Deslizar horizontalmente sobre la vista previa cambia de modo, en el orden del selector
                        // (desactivado mientras hay un anverso de DNI pendiente).
                        var total = 0f
                        val threshold = with(density) { 70.dp.toPx() }
                        detectHorizontalDragGestures(
                            onDragStart = { total = 0f },
                            onHorizontalDrag = { change, amount -> total += amount; change.consume() },
                            onDragEnd = {
                                val modes = CameraModeOrder
                                val idx = modes.indexOf(modeState)
                                if (abs(total) > threshold && idFront == null) {
                                    val next = if (total < 0) idx + 1 else idx - 1
                                    if (next in modes.indices) changeMode(modes[next])
                                }
                            },
                        )
                    },
            ) {
                // Contorno verde si red y clásico coinciden, ámbar si discrepan; sin red, el color de siempre
                val quadColor = when (neuralAgree) {
                    true -> com.scannerpromax.ui.theme.SystemGreen
                    false -> com.scannerpromax.ui.theme.SystemOrange
                    null -> accent
                }
                DetectionOverlay(smoothed, mode, { stableProgress }, quadColor, quadColor)
                FocusRing(focusPoint, focusKey, CameraYellow)
            }
            ShutterFlashOverlay { shutterFlash.value }
            // Resolución REAL de la foto: si es baja en un equipo de gama alta, se avisa (tocar = detalles;
            // conviene usar la cámara del teléfono). Siempre consultable en el menú •••.
            captureInfo?.let { info ->
                val low = info.megapixels < 7.5 && (info.maxWidth ?: 0).toLong() * (info.maxHeight ?: 0) > 8_000_000L
                if (low) {
                    ResolutionWarningChip(
                        info.chipLabel,
                        onClick = { Toast.makeText(appContext, info.details, Toast.LENGTH_LONG).show() },
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
                    )
                }
            }
        },
        hintArea = hintArea,
        controls = {
            Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) {
                if (zoom.supported && ready) {
                    ZoomPills(ratio = zoom.ratio, min = zoom.min, max = zoom.max, onSelect = { engine.setZoom(it) })
                }
            }
            Spacer(Modifier.height(6.dp))
            ModeTextSelector(selected = mode, onSelect = { changeMode(it) }, onGeoPhoto = onGeoPhoto)
            Spacer(Modifier.height(8.dp))
            CameraBottomRow(
                gallery = {
                    GalleryButton(onClick = {
                        runCatching {
                            galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }.onFailure { toast("No hay una galería disponible") }
                    })
                },
                shutter = {
                    ShutterButton(
                        enabled = ready && !capturing && !finishing,
                        progress = { stableProgress },
                        busy = capturing,
                        onClick = { captureNow() },
                    )
                },
                batch = {
                    BatchButton(
                        count = pageCount,
                        processing = pendingJobs > 0 || idFront != null,
                        onDone = { finish() },
                        label = doneLabel?.let { "$it ($pageCount)" } ?: "Listo",
                        onThumbnail = onOpenBatch?.let { open -> { finish(open) } },
                    ) { LastPageThumbnail(container, doc) }
                },
            )
        },
        overlays = {
            cardReview?.let { r ->
                IdCardConfirmOverlay(
                    processor = processor,
                    draft = r.draft,
                    back = r.back,
                    common = cardFilter(),
                    onAccept = { side -> acceptCard(side) },
                    onRetake = { dropReview() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (cameraError != null) {
                CameraErrorCard(cameraError ?: "", Modifier.align(Alignment.Center))
            }
            ProgressHud(
                visible = finishing,
                message = if (pendingJobs > 0) "Mejorando $pendingJobs ${if (pendingJobs == 1) "captura" else "capturas"}…" else "Preparando documento…",
                modifier = Modifier.fillMaxSize(),
            )
        },
    )
    }

    if (showDiscard) {
        IosAlert(
            title = if (doneLabel != null) "¿$doneLabel el escaneo?" else "¿Guardar el escaneo?",
            message = if (doneLabel != null) {
                "Tienes páginas capturadas. Puedes enviarlas a la otra app o descartarlas."
            } else {
                "Tienes páginas capturadas. Puedes guardarlas en un documento o descartarlas."
            },
            onDismiss = { showDiscard = false },
            actions = listOf(
                AlertAction(doneLabel ?: "Guardar", bold = true) { finish() },
                AlertAction("Descartar", destructive = true) { discard() },
                AlertAction("Seguir escaneando") { },
            ),
        )
    }
}

/** Última página del lote (miniatura del cuadrado de 36 dp de [BatchButton]). */
@Composable
private fun LastPageThumbnail(container: AppContainer, doc: Document?) {
    val last = doc?.pages?.lastOrNull() ?: return
    // El archivo se resuelve en IO y sólo cuando cambia la página (thumbFile consulta el disco).
    val ctx = LocalContext.current
    val file by produceState<File?>(null, doc.id, last.id, last.thumbFile, last.processedFile) {
        value = withContext(Dispatchers.IO) {
            container.documents.thumbFile(doc.id, last) ?: container.documents.originalFile(doc.id, last)
        }
    }
    val thumbPx = with(LocalDensity.current) { 36.dp.roundToPx() }.coerceAtMost(160)
    val request = remember(file, thumbPx) {
        file?.let { ImageRequest.Builder(ctx).data(it).size(thumbPx).precision(Precision.INEXACT).build() }
    }
    if (request != null) {
        AsyncImage(model = request, contentDescription = "Última página", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}


private fun normalizedArea(det: LiveDetection): Float {
    val p = det.quad.points()
    var s = 0f
    for (i in p.indices) {
        val a = p[i]; val b = p[(i + 1) % p.size]
        s += a.x * b.y - b.x * a.y
    }
    val total = det.frameWidth.toFloat() * det.frameHeight
    return if (total <= 0f) 0f else abs(s) / 2f / total
}

/** Desplazamiento máximo de esquinas entre dos detecciones, relativo a la diagonal del frame. */
private fun maxCornerShift(a: LiveDetection, b: LiveDetection): Float {
    if (a.frameWidth != b.frameWidth || a.frameHeight != b.frameHeight) return 1f
    val diag = hypot(b.frameWidth.toFloat(), b.frameHeight.toFloat()).coerceAtLeast(1f)
    val pa = a.quad.points(); val pb = b.quad.points()
    var m = 0f
    for (i in 0 until 4) m = max(m, hypot(pa[i].x - pb[i].x, pa[i].y - pb[i].y))
    return m / diag
}

private fun modeHint(mode: ScanMode) = when (mode) {
    ScanMode.DOCUMENT -> "Encuadra el documento: los bordes se detectan solos"
    ScanMode.BOOK -> "Alinea el lomo del libro con la línea central"
    ScanMode.ID_CARD -> "Encuadra la tarjeta dentro del marco"
    ScanMode.RECEIPT -> "Acerca el recibo para leer bien la letra pequeña"
    ScanMode.WHITEBOARD -> "Colócate de frente a la pizarra"
    ScanMode.PHOTO -> "Foto a color, sin recorte automático"
}


/**
 * Volver a escanear: las páginas añadidas en esta sesión (las que no estaban en [before]) pasan al lugar de
 * [oldPageId], que se borra. Sin captura nueva, no se toca nada.
 */
private suspend fun replaceWithNew(container: AppContainer, docId: String, oldPageId: String, before: List<String>?) {
    val known = before ?: return
    val doc = container.documents.get(docId) ?: return
    val added = doc.pages.map { it.id }.filter { it !in known }
    if (added.isEmpty() || doc.pages.none { it.id == oldPageId }) return
    val order = doc.pages.map { it.id }.filter { it !in added }.flatMap { if (it == oldPageId) added + it else listOf(it) }
    container.documents.reorderPages(docId, order)
    container.documents.deletePage(docId, oldPageId)
}

/** B12: aviso al importar DNI desde la galería: cómo se emparejan las imágenes (en orden de selección). */
internal fun idCardGalleryNotice(count: Int): String = when {
    count <= 1 -> "Se añade solo una cara. Elige dos imágenes (anverso y reverso) para unirlas en una hoja."
    count == 2 -> "La 1.ª imagen se usa como anverso y la 2.ª como reverso."
    count % 2 == 0 -> "Se forman ${count / 2} tarjetas: cada par de imágenes, en el orden elegido, es anverso + reverso."
    else -> "Se forman ${count / 2} tarjetas en el orden elegido; la última imagen queda sola."
}
