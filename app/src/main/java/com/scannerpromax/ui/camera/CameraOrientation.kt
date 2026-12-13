package com.scannerpromax.ui.camera

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.OrientationEventListener
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.scannerpromax.geo.CropMath

/**
 * Giro de la cámara de escaneo (B6). En TELÉFONOS la pantalla se fija en vertical mientras la cámara está abierta (girar
 * no cambia la disposición: el disparador y la vista previa siguen donde estaban) y solo los iconos giran para quedar
 * derechos; la foto se guarda con la orientación real del móvil. En tablets (sw ≥ 600 dp) se gira normalmente y la
 * cámara usa un rail lateral en horizontal ([CameraScaffold]).
 */
internal object CameraOrientation {
    /** Grados (0/90/180/270) del móvil → giro de los iconos por el camino corto (-90, 0, 90, 180). */
    fun iconRotation(deviceDeg: Int): Float = when (((deviceDeg % 360) + 360) % 360) {
        90 -> -90f
        180 -> 180f
        270 -> 90f
        else -> 0f
    }

    /** ¿Fijar en vertical? Solo teléfonos (ancho mínimo < 600 dp). */
    fun lockPortrait(smallestWidthDp: Int): Boolean = smallestWidthDp in 1 until 600
}

/** Giro de los iconos de la cámara (grados, ya por el camino corto). */
internal val LocalCameraIconRotation = compositionLocalOf { 0f }

/**
 * Fija la cámara en vertical en teléfonos y devuelve la posición del móvil (0/90/180/270, con histéresis). [onRotation]
 * recibe cada cambio (para la rotación de la foto).
 */
@Composable
internal fun rememberCameraDeviceRotation(onRotation: (Int) -> Unit = {}): Int {
    val context = LocalContext.current
    val lock = CameraOrientation.lockPortrait(LocalConfiguration.current.smallestScreenWidthDp)
    var rot by remember { mutableIntStateOf(0) }
    val cb by rememberUpdatedState(onRotation)
    DisposableEffect(context, lock) {
        val activity = context.findActivityForCamera()
        val previous = activity?.requestedOrientation
        if (lock) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val l = object : OrientationEventListener(context.applicationContext) {
            override fun onOrientationChanged(orientation: Int) {
                val n = CropMath.deviceRotation(orientation, rot)
                if (n != rot) { rot = n; cb(n) }
            }
        }
        if (lock && l.canDetectOrientation()) l.enable()
        onDispose {
            l.disable()
            if (lock && previous != null) activity.requestedOrientation = previous
        }
    }
    return if (lock) rot else 0
}

/** Mantiene derecho un icono de la cámara cuando el móvil se gira (animado). */
internal fun Modifier.cameraUpright(): Modifier = composed {
    val target = LocalCameraIconRotation.current
    val r by animateFloatAsState(target, tween(220), label = "upright")
    graphicsLayer { rotationZ = r }
}

private tailrec fun Context.findActivityForCamera(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityForCamera()
    else -> null
}
