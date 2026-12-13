package com.scannerpromax.ui.camera

import com.scannerpromax.domain.ScanMode
import com.scannerpromax.imaging.DeviceTier
import com.scannerpromax.imaging.HeavyWork
import com.scannerpromax.imaging.LensFix
import com.scannerpromax.imaging.SensorLens
import java.io.File

/**
 * «Corregir distorsión de la lente»: corrige la foto recién capturada (o fusionada) ANTES del flujo del modo (detección,
 * recorte, perspectiva), con la calibración de la cámara ([SensorLens]) o, si no la hay, con el autocalibrado del
 * documento. Corre con el permiso pesado único ([HeavyWork]); no bloquea la cámara.
 */
internal object LensStep {

    /** Opciones según el modo: el autocalibrado sólo en hojas planas (en libro la curvatura es de la hoja, no de la lente). */
    fun options(mode: ScanMode, tier: DeviceTier): LensFix.Options = LensFix.Options(
        geometry = true,
        selfCal = mode == ScanMode.DOCUMENT || mode == ScanMode.RECEIPT || mode == ScanMode.WHITEBOARD,
        chroma = true,
        maxPixels = maxPixels(tier),
    )

    /**
     * Foto + salida en BGR (3 B/px cada una) dentro del presupuesto de memoria del equipo (ARGB, 4 B/px).
     * B43: en gama alta (presupuesto máximo de 20 MP, ≥ 7 GB) se corrigen también las fotos de 24-50 MP (modo de
     * alta resolución del sensor): ≈ 300 MB de memoria nativa en el peor caso, fuera del heap de Java. Antes se
     * dejaban sin corregir.
     */
    fun maxPixels(tier: DeviceTier): Int =
        if (!tier.isLowRam && tier.maxWorkingPixels >= HIGH_END_TIER_PIXELS) HIGH_RES_MAX_PIXELS
        else (tier.maxWorkingPixels.toLong() * 4 / 3).coerceIn(4_000_000L, 20_000_000L).toInt()

    private const val HIGH_END_TIER_PIXELS = 20_000_000
    const val HIGH_RES_MAX_PIXELS = 52_000_000

    suspend fun apply(file: File, lens: SensorLens?, mode: ScanMode, enabled: Boolean, tier: DeviceTier): File {
        if (!enabled || !file.exists()) return file
        HeavyWork.run { LensFix.processFile(file, lens, options(mode, tier)) }
        return file
    }
}
