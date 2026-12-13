package com.scannerpromax.ui.geo

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.OrientationEventListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import com.scannerpromax.geo.CropMath
import com.scannerpromax.geo.GeoLocationTracker

/**
 * Ubicación compartida por las pantallas de Foto GPS: la carpeta del proyecto ya la enciende (el GPS se «calienta»
 * mientras se mira la carpeta) y la cámara la recibe en marcha, sin volver a empezar a buscar satélites. Se apaga
 * [GRACE_MS] después de que la suelte la última pantalla (pasar de la carpeta a la cámara no la corta).
 */
internal object GeoTrackerHub {
    const val GRACE_MS = 60_000L
    private var tracker: GeoLocationTracker? = null
    private var refs = 0
    private val main = Handler(Looper.getMainLooper())
    private val stopper = Runnable { if (refs == 0) tracker?.stop() }

    fun acquire(ctx: Context): GeoLocationTracker {
        main.removeCallbacks(stopper)
        refs++
        val t = tracker ?: GeoLocationTracker(ctx.applicationContext).also { tracker = it }
        t.start()
        return t
    }

    fun release() {
        refs = (refs - 1).coerceAtLeast(0)
        if (refs == 0) { main.removeCallbacks(stopper); main.postDelayed(stopper, GRACE_MS) }
    }
}

/**
 * La ubicación compartida mientras esta pantalla esté en la composición. Con [calentarMs] (carpeta del proyecto) solo
 * se mantiene encendida ese rato: basta para que al pulsar «Tomar foto» ya haya posición, sin gastar batería ni usar
 * la ubicación mientras se miran fotos.
 */
@Composable
internal fun rememberGeoTracker(calentarMs: Long? = null): GeoLocationTracker {
    val ctx = LocalContext.current
    val t = remember { GeoTrackerHub.acquire(ctx) }
    var held by remember { mutableStateOf(true) }
    if (calentarMs != null) androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(calentarMs)
        if (held) { held = false; GeoTrackerHub.release() }
    }
    DisposableEffect(Unit) { onDispose { if (held) { held = false; GeoTrackerHub.release() } } }
    return t
}

/**
 * Botones de volumen como disparador: MainActivity pasa aquí cada tecla; mientras la cámara tiene un manejador, subir
 * o bajar volumen dispara (una vez por pulsación) y la tecla no cambia el volumen.
 */
object HardwareShutter {
    @Volatile private var handler: (() -> Unit)? = null

    fun set(h: (() -> Unit)?) { handler = h }

    fun handle(e: KeyEvent): Boolean {
        val h = handler ?: return false
        if (e.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN && e.keyCode != KeyEvent.KEYCODE_VOLUME_UP && e.keyCode != KeyEvent.KEYCODE_CAMERA) return false
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) h()
        return true
    }
}

internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/**
 * Fija la orientación de la ventana mientras esta composición exista (la cámara gira sus controles, no la ventana):
 * en teléfonos, vertical; en pantallas grandes (sw ≥ 600 dp: tabletas, plegables abiertos) la ACTUAL. Android 16
 * puede ignorar la petición en pantallas grandes: por eso los controles usan [uiRotation] (giro del teléfono RELATIVO
 * a la pantalla), que funciona tanto si se respeta como si no.
 */
@Composable
internal fun LockPortrait() {
    val ctx = LocalContext.current
    DisposableEffect(Unit) {
        val activity = ctx.findActivity()
        val previous = activity?.requestedOrientation
        val large = ctx.resources.configuration.smallestScreenWidthDp >= 600
        activity?.requestedOrientation = if (large) ActivityInfo.SCREEN_ORIENTATION_LOCKED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { if (activity != null && previous != null) activity.requestedOrientation = previous }
    }
}

/**
 * Giro del teléfono (0/90/180/270 grados en sentido horario respecto a su vertical natural) con histéresis; la
 * pantalla sigue fija. [onChange] se llama en cada cambio (p. ej. para la rotación de la foto de CameraX).
 */
@Composable
internal fun rememberDeviceRotation(onChange: (Int) -> Unit = {}): Int {
    val ctx = LocalContext.current
    var rot by remember { mutableIntStateOf(0) }
    val cb by rememberUpdatedState(onChange)
    DisposableEffect(Unit) {
        val l = object : OrientationEventListener(ctx.applicationContext) {
            override fun onOrientationChanged(orientation: Int) {
                val n = CropMath.deviceRotation(orientation, rot)
                if (n != rot) { rot = n; cb(n) }
            }
        }
        if (l.canDetectOrientation()) l.enable()
        onDispose { l.disable() }
    }
    return rot
}

/**
 * Giro de los controles respecto a la PANTALLA: el giro del teléfono ([deviceDeg], horario respecto a su vertical
 * natural) menos el de la ventana ([displayRotation] = Surface.ROTATION_*). En un teléfono con la ventana en
 * vertical coincide con el del teléfono; en una tableta de natural horizontal forzada a vertical, o si Android 16
 * ignora el bloqueo y la ventana gira, compensa la diferencia (sin girar dos veces).
 */
internal fun uiRotation(deviceDeg: Int, displayRotation: Int): Int {
    // ROTATION_90 = la ventana está girada como un teléfono girado 270° horario (y al revés)
    val displayDeg = CropMath.norm(360 - CropMath.norm(displayRotation * 90))
    return CropMath.norm(deviceDeg - displayDeg)
}

/** Rotación actual de la ventana (Surface.ROTATION_*): se vuelve a leer al cambiar la configuración. */
@Composable
internal fun rememberDisplayRotation(): Int {
    val view = androidx.compose.ui.platform.LocalView.current
    val conf = androidx.compose.ui.platform.LocalConfiguration.current
    return remember(conf.orientation, conf.screenWidthDp, conf.screenHeightDp) { view.display?.rotation ?: 0 }
}

/**
 * Modo noche AUTOMÁTICO de la cámara de Foto GPS (lógica pura, probada en la JVM): entra con poca luz sostenida
 * ([entrarMs]) una vez que la vista previa lleva [arranqueMs] emitiendo (no por los primeros cuadros negros ni con la
 * lente tapada al sacar el teléfono), sale con luz sostenida ([salirMs]), no vuelve a entrar en [pausaMs] tras salir
 * (sin parpadeos: la vista previa nocturna es más clara) y como mucho [maxEntradas] veces por sesión. Forzado en
 * Ajustes = siempre; sin extensión NOCHE = nunca.
 */
internal class NocheAuto(
    private val entrarMs: Long = 2_500L,
    private val salirMs: Long = 6_000L,
    private val arranqueMs: Long = 2_000L,
    private val pausaMs: Long = 30_000L,
    private val maxEntradas: Int = 3,
) {
    var noche = false
        private set
    private var oscuroDesde: Long? = null
    private var claroDesde: Long? = null
    private var salidaEn: Long? = null
    private var entradas = 0

    /** Estado deseado tras este paso. [emitiendoDesde] = desde cuándo hay imagen (null = sin imagen). */
    fun paso(ahora: Long, oscuro: Boolean, emitiendoDesde: Long?, forzada: Boolean, disponible: Boolean): Boolean {
        if (!disponible) { noche = false; oscuroDesde = null; claroDesde = null; return false }
        if (forzada) { noche = true; return true }
        if (emitiendoDesde == null || ahora - emitiendoDesde < arranqueMs) { oscuroDesde = null; claroDesde = null; return noche }
        if (oscuro) { claroDesde = null; if (oscuroDesde == null) oscuroDesde = ahora }
        else { oscuroDesde = null; if (claroDesde == null) claroDesde = ahora }
        if (!noche) {
            val enPausa = salidaEn?.let { ahora - it < pausaMs } == true
            val desde = oscuroDesde
            if (desde != null && !enPausa && entradas < maxEntradas && ahora - desde >= entrarMs) { noche = true; entradas++; claroDesde = null }
        } else {
            val desde = claroDesde
            if (desde != null && ahora - desde >= salirMs) { noche = false; salidaEn = ahora; oscuroDesde = null }
        }
        return noche
    }
}
