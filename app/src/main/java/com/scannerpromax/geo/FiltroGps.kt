package com.scannerpromax.geo

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Una posición recibida (sin Android: el filtro se prueba en la JVM). [tMs] = reloj MONOTÓNICO (elapsedRealtime) del
 * instante de la posición; [ref] = el objeto original (android.location.Location) para construir la foto.
 */
data class MuestraGps(
    val lat: Double,
    val lon: Double,
    val accuracyM: Float?,
    val tMs: Long,
    val provider: String,
    val mock: Boolean = false,
    val ref: Any? = null,
) {
    val isGps: Boolean get() = provider == "gps"
    /** Precisión para comparar (sin dato = muy mala). */
    val acc: Float get() = accuracyM ?: 999f
}

/** Resultado del filtro: la muestra elegida (o el promedio), con su precisión y cuántas se promediaron. */
data class PosicionFiltrada(
    val base: MuestraGps,
    val lat: Double,
    val lon: Double,
    val accuracyM: Float?,
    /** > 1 = promedio ponderado de varias posiciones con el teléfono quieto. */
    val promediadas: Int = 1,
    /** Alguna de las posiciones usadas venía de una app de ubicación simulada. */
    val mock: Boolean = false,
)

/**
 * Filtro de posiciones para las fotos (puro, probado en la JVM):
 *  - VENTANA: guarda las posiciones de los últimos [ventanaMs] (15 s) y elige la mejor por «precisión + antigüedad»
 *    (una de ±4 m de hace 3 s gana a una de ±50 m recién llegada), no simplemente la última;
 *  - SALTOS: una posición que implicaría moverse a más de [vMaxMs] m/s (y más lejos de lo que explican las dos
 *    precisiones) se aparta; solo se acepta si la siguiente la confirma (era un desplazamiento real);
 *  - QUIETO: con ≥ 3 posiciones del GPS en los últimos 10 s todas dentro de su precisión, se promedian con peso
 *    1/precisión² (la coordenada de una foto de obra hecha parado mejora varios metros);
 *  - SIMULADA: si alguna posición usada es de una app de ubicación falsa, el resultado queda marcado.
 * El GPS manda si hay alguno reciente (≤ [gpsFrescoMs]) no mucho peor que la red; si no, la red (≤ [redFrescaMs]).
 */
class FiltroGps(
    private val ventanaMs: Long = 15_000L,
    private val gpsFrescoMs: Long = 10_000L,
    private val redFrescaMs: Long = 30_000L,
    private val vMaxMs: Double = 30.0,
) {
    private val muestras = ArrayList<MuestraGps>()
    private var sospechosa: MuestraGps? = null
    /** Posiciones descartadas por salto (diagnóstico / tests). */
    var descartadas: Int = 0
        private set

    /** Añade una posición. Devuelve false si se apartó como salto (de momento). */
    fun add(m: MuestraGps): Boolean {
        purge(m.tMs)
        val prev = muestras.filter { it.isGps == m.isGps || it.isGps }.maxByOrNull { it.tMs }
        if (prev != null && esSalto(prev, m)) {
            val s = sospechosa
            if (s != null && !esSalto(s, m)) {
                // la sospechosa queda confirmada por esta: hubo un desplazamiento real; lo de antes ya no vale
                muestras.clear(); muestras += s; muestras += m; sospechosa = null
                return true
            }
            sospechosa = m; descartadas++
            return false
        }
        sospechosa = null
        muestras += m
        return true
    }

    private fun esSalto(a: MuestraGps, b: MuestraGps): Boolean {
        val d = distanciaM(a.lat, a.lon, b.lat, b.lon)
        val dt = kotlin.math.abs(b.tMs - a.tMs) / 1000.0
        val margen = 3.0 * (a.acc + b.acc).coerceAtMost(500f)
        return d > margen && d > vMaxMs * dt + a.acc + b.acc
    }

    private fun purge(now: Long) { muestras.removeAll { now - it.tMs > ventanaMs.coerceAtLeast(redFrescaMs) } }

    /** Mejor posición en [ahoraMs] (null si no hay ninguna fresca). */
    fun mejor(ahoraMs: Long): PosicionFiltrada? {
        val gps = muestras.filter { it.isGps && ahoraMs - it.tMs in 0..gpsFrescoMs.coerceAtMost(ventanaMs) }
        val red = muestras.filter { !it.isGps && ahoraMs - it.tMs in 0..redFrescaMs }
        val bestGps = gps.minByOrNull { score(it, ahoraMs) }
        val bestRed = red.minByOrNull { score(it, ahoraMs) }
        val elegido = when {
            bestGps != null && (bestRed == null || bestGps.accuracyM == null || bestRed.accuracyM == null || bestGps.acc <= bestRed.acc * 1.5f) -> bestGps
            else -> bestRed ?: bestGps
        } ?: return null
        if (elegido.isGps) promedio(gps.filter { ahoraMs - it.tMs <= 10_000L }, elegido)?.let { return it }
        return PosicionFiltrada(elegido, elegido.lat, elegido.lon, elegido.accuracyM, 1, elegido.mock)
    }

    /** Precisión empeorada 1 m por segundo de antigüedad (alguien andando). */
    private fun score(m: MuestraGps, now: Long): Double = m.acc + (now - m.tMs) / 1000.0

    private fun promedio(gps: List<MuestraGps>, mejor: MuestraGps): PosicionFiltrada? {
        val con = gps.filter { it.accuracyM != null && it.acc <= max(mejor.acc * 3f, 15f) }
        if (con.size < 3) return null
        var sw = 0.0; var la = 0.0; var lo = 0.0
        for (m in con) { val w = 1.0 / (m.acc * m.acc).coerceAtLeast(0.25f); sw += w; la += m.lat * w; lo += m.lon * w }
        val lat = la / sw; val lon = lo / sw
        // quieto: todas dentro de su precisión respecto al promedio
        if (con.any { distanciaM(lat, lon, it.lat, it.lon) > max(it.acc.toDouble(), 3.0) }) return null
        val acc = max(mejor.acc * 0.7, 1.0 / sqrt(sw)).toFloat()
        return PosicionFiltrada(mejor, lat, lon, min(acc, mejor.acc), con.size, con.any { it.mock })
    }

    fun clear() { muestras.clear(); sospechosa = null }

    companion object {
        /** Distancia (m) entre dos puntos (haversine). */
        fun distanciaM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val p1 = lat1 * PI / 180; val p2 = lat2 * PI / 180
            val dp = (lat2 - lat1) * PI / 180; val dl = (lon2 - lon1) * PI / 180
            val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
            return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
        }
    }
}
