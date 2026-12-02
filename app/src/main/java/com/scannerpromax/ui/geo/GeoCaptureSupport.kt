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

/** La ubicación compartida mientras esta pantalla esté en la composición. */
@Composable
internal fun rememberGeoTracker(): GeoLocationTracker {
    val ctx = LocalContext.current
    val t = remember { GeoTrackerHub.acquire(ctx) }
    DisposableEffect(Unit) { onDispose { GeoTrackerHub.release() } }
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

/** Fija la pantalla en vertical mientras esta composición exista (la cámara gira sus controles, no la ventana). */
@Composable
internal fun LockPortrait() {
    val ctx = LocalContext.current
    DisposableEffect(Unit) {
        val activity = ctx.findActivity()
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { if (activity != null && previous != null) activity.requestedOrientation = previous }
    }
}

/**
 * Giro del teléfono (0/90/180/270 grados en sentido horario respecto a su vertical natural) con histéresis; la
 * pantalla sigue en vertical. [onChange] se llama en cada cambio (p. ej. para la rotación de la foto de CameraX).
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
