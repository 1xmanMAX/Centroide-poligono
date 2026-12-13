package com.scannerpromax.ui.camera

import kotlin.math.sqrt

/**
 * Autocaptura por TIEMPO estable (lógica pura, probada en JVM). Antes se contaban cuadros (8 o 14) y, como el análisis
 * en vivo va de 70 a 1200 ms por cuadro según el equipo y la carga, la espera era de 0,6 s en gama alta y de hasta ~5 s en
 * gama baja con capturas procesándose. Ahora se exige que el documento siga quieto [requiredMs] (y al menos [minFrames]
 * detecciones seguidas, para no disparar con una sola), con una tolerancia de movimiento relativa a su tamaño.
 */
internal class AutoCaptureGate(
    private val requiredMs: Long = 750L,
    private val minFrames: Int = 3,
) {
    private var startAt = -1L
    private var frames = 0

    /** Progreso 0..1 del anillo del disparador. */
    var progress = 0f
        private set

    fun reset() { startAt = -1L; frames = 0; progress = 0f }

    /**
     * Nueva detección en [now] ms. [eligible] = cumple las condiciones (confianza, área, sin ocupación…); [shift] =
     * mayor desplazamiento de una esquina respecto a la detección anterior (normalizado; null = no hay anterior);
     * [area] = área normalizada del cuadrilátero; [blurry] = imagen movida (no se completa hasta que se sujete firme).
     * Devuelve true si hay que disparar ahora (y se reinicia).
     */
    fun submit(eligible: Boolean, shift: Float?, area: Float, blurry: Boolean, now: Long): Boolean {
        if (!eligible) { reset(); return false }
        if (startAt < 0 || shift == null || shift >= tolerance(area)) {
            startAt = now; frames = 1
        } else frames++
        val elapsed = (now - startAt).coerceAtLeast(0L)
        var p = minOf(elapsed.toFloat() / requiredMs, frames.toFloat() / minFrames).coerceIn(0f, 1f)
        if (blurry && p > 0.95f) p = 0.95f
        progress = p
        if (p >= 1f) { reset(); return true }
        return false
    }

    companion object {
        /** Movimiento tolerado: ~6 % del lado del documento (antes 0,022 fijo: muy estricto con hojas grandes). */
        fun tolerance(area: Float): Float = (0.06f * sqrt(area.coerceIn(0f, 1f))).coerceIn(0.012f, 0.03f)
    }
}
