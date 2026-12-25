package com.scannerpromax.geo

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/**
 * Coordenada UTM (WGS84). [zone] 1..60, [band] letra de latitud (C..X, sin I ni O), [south] hemisferio sur
 * (falso norte 10 000 000 m). [easting]/[northing] en metros.
 */
data class UtmCoord(
    val zone: Int,
    val band: Char,
    val south: Boolean,
    val easting: Double,
    val northing: Double,
) {
    /** «18L» */
    val zoneLabel: String get() = "$zone$band"

    /** «18 Sur» / «18 Norte» (como lo piden los expedientes técnicos peruanos: «Zona 18 Sur»). */
    val zoneHemisphere: String get() = "$zone ${if (south) "Sur" else "Norte"}"

    /** «UTM 18L  E 279 123  N 8 664 321» (metros redondeados, miles separados por espacio fino). */
    fun stampLine(): String = "UTM $zoneHemisphere  E ${groupThousands(easting.roundToLong())}  N ${groupThousands(northing.roundToLong())}"

    companion object {
        fun groupThousands(v: Long): String {
            val s = abs(v).toString()
            val sb = StringBuilder()
            s.forEachIndexed { i, c ->
                if (i > 0 && (s.length - i) % 3 == 0) sb.append(' ')
                sb.append(c)
            }
            return (if (v < 0) "-" else "") + sb
        }
    }
}

/**
 * WGS84 lat/lon ⇄ UTM con la serie de Krüger de 6.º orden (Karney 2011, «Transverse Mercator with an accuracy of a few
 * nanometers»): error < 1 mm en toda la zona (y muy por debajo a ±3° del meridiano central). Sin dependencias.
 *
 * Datum: WGS84 únicamente (= SIRGAS/ITRF a efectos prácticos en Perú). PSAD56 NO se soporta (requeriría una
 * transformación de 7 parámetros o una rejilla del IGN): se indica en la interfaz.
 */
object Utm {
    private const val A = 6378137.0
    private const val F = 1 / 298.257223563
    private const val K0 = 0.9996
    private const val FALSE_EASTING = 500_000.0
    private const val FALSE_NORTHING_SOUTH = 10_000_000.0

    private val N = F / (2 - F)
    private val E2 = F * (2 - F)
    private val E = sqrt(E2)
    private val AA: Double
    private val ALPHA: DoubleArray
    private val BETA: DoubleArray

    init {
        val n = N
        val n2 = n * n; val n3 = n2 * n; val n4 = n3 * n; val n5 = n4 * n; val n6 = n5 * n
        AA = A / (1 + n) * (1 + n2 / 4 + n4 / 64 + n6 / 256)
        ALPHA = doubleArrayOf(
            n / 2 - 2 * n2 / 3 + 5 * n3 / 16 + 41 * n4 / 180 - 127 * n5 / 288 + 7891 * n6 / 37800,
            13 * n2 / 48 - 3 * n3 / 5 + 557 * n4 / 1440 + 281 * n5 / 630 - 1983433 * n6 / 1935360,
            61 * n3 / 240 - 103 * n4 / 140 + 15061 * n5 / 26880 + 167603 * n6 / 181440,
            49561 * n4 / 161280 - 179 * n5 / 168 + 6601661 * n6 / 7257600,
            34729 * n5 / 80640 - 3418889 * n6 / 1995840,
            212378941 * n6 / 319334400,
        )
        BETA = doubleArrayOf(
            n / 2 - 2 * n2 / 3 + 37 * n3 / 96 - n4 / 360 - 81 * n5 / 512 + 96199 * n6 / 604800,
            n2 / 48 + n3 / 15 - 437 * n4 / 1440 + 46 * n5 / 105 - 1118711 * n6 / 3870720,
            17 * n3 / 480 - 37 * n4 / 840 - 209 * n5 / 4480 + 5569 * n6 / 90720,
            4397 * n4 / 161280 - 11 * n5 / 504 - 830251 * n6 / 7257600,
            4583 * n5 / 161280 - 108847 * n6 / 3991680,
            20648693 * n6 / 638668800,
        )
    }

    private fun atanh(x: Double) = 0.5 * ln((1 + x) / (1 - x))

    /** Zona UTM estándar de un punto, con las excepciones de Noruega (32V) y Svalbard (31X/33X/35X/37X). */
    fun zoneOf(lat: Double, lon: Double): Int {
        val l = normalizeLon(lon)
        var z = floor((l + 180) / 6).toInt() + 1
        if (z > 60) z = 60
        if (lat >= 56 && lat < 64 && l >= 3 && l < 12) z = 32
        if (lat >= 72 && lat < 84) {
            z = when {
                l >= 0 && l < 9 -> 31
                l >= 9 && l < 21 -> 33
                l >= 21 && l < 33 -> 35
                l >= 33 && l < 42 -> 37
                else -> z
            }
        }
        return z
    }

    /** Letra de banda de latitud (C..X; X abarca 72..84). '?' fuera de −80..84. */
    fun bandOf(lat: Double): Char {
        if (lat < -80 || lat > 84) return '?'
        val letters = "CDEFGHJKLMNPQRSTUVWX"
        val i = floor((lat + 80) / 8).toInt().coerceIn(0, letters.length - 1)
        return letters[i]
    }

    private fun normalizeLon(lon: Double): Double {
        var l = (lon + 180) % 360
        if (l < 0) l += 360
        return l - 180
    }

    /** Meridiano central de la zona, en grados. */
    fun centralMeridian(zone: Int) = zone * 6.0 - 183.0

    /**
     * WGS84 → UTM. [forceZone] permite expresar el punto en una zona vecina (obras que cruzan el borde 17/18 o 18/19
     * se suelen dar en una sola zona). El hemisferio sale de la latitud.
     */
    fun fromLatLon(lat: Double, lon: Double, forceZone: Int? = null): UtmCoord {
        require(lat in -90.0..90.0) { "latitud fuera de rango: $lat" }
        val zone = forceZone ?: zoneOf(lat, lon)
        val phi = Math.toRadians(lat)
        var dl = normalizeLon(lon - centralMeridian(zone))
        val lam = Math.toRadians(dl)
        val sinPhi = sin(phi)
        val t = sinh(atanh(sinPhi) - E * atanh(E * sinPhi))
        val xiP = atan2(t, cos(lam))
        val etaP = atanh(sin(lam) / sqrt(1 + t * t))
        var xi = xiP
        var eta = etaP
        for (j in 1..6) {
            val a = ALPHA[j - 1]
            xi += a * sin(2 * j * xiP) * cosh(2 * j * etaP)
            eta += a * cos(2 * j * xiP) * sinh(2 * j * etaP)
        }
        val south = lat < 0
        val easting = FALSE_EASTING + K0 * AA * eta
        val northing = K0 * AA * xi + if (south) FALSE_NORTHING_SOUTH else 0.0
        return UtmCoord(zone, bandOf(lat), south, easting, northing)
    }

    /** UTM → WGS84 (lat, lon) en grados. */
    fun toLatLon(zone: Int, south: Boolean, easting: Double, northing: Double): Pair<Double, Double> {
        val xi = (northing - if (south) FALSE_NORTHING_SOUTH else 0.0) / (K0 * AA)
        val eta = (easting - FALSE_EASTING) / (K0 * AA)
        var xiP = xi
        var etaP = eta
        for (j in 1..6) {
            val b = BETA[j - 1]
            xiP -= b * sin(2 * j * xi) * cosh(2 * j * eta)
            etaP -= b * cos(2 * j * xi) * sinh(2 * j * eta)
        }
        val sinhEta = sinh(etaP)
        val cosXi = cos(xiP)
        val tauP = sin(xiP) / hypot(sinhEta, cosXi)
        val lam = atan2(sinhEta, cosXi)
        // τ a partir de τ' (Newton, converge en 2–3 iteraciones)
        var tau = tauP
        repeat(5) {
            val sigma = sinh(E * atanh(E * tau / sqrt(1 + tau * tau)))
            val tauI = tau * sqrt(1 + sigma * sigma) - sigma * sqrt(1 + tau * tau)
            val d = (tauP - tauI) / sqrt(1 + tauI * tauI) * (1 + (1 - E2) * tau * tau) / ((1 - E2) * sqrt(1 + tau * tau))
            tau += d
            if (abs(d) < 1e-14) return@repeat
        }
        val lat = Math.toDegrees(atan(tau))
        val lon = normalizeLon(centralMeridian(zone) + Math.toDegrees(lam))
        return lat to lon
    }
}

/** Formatos de latitud/longitud para el sello y los metadatos. */
object LatLonFormat {
    /**
     * Línea de coordenadas del sello, igual que en iOS: «-12.046822, -77.042255  ·  12°02'48.6"S 077°02'32.1"W»
     * (GMS con grados de latitud a 2 cifras, de longitud a 3, y W/E internacional).
     */
    fun stampCoords(lat: Double, lon: Double): String =
        "${decimal(lat)}, ${decimal(lon)}  ·  ${gmsFixed(lat, true)} ${gmsFixed(lon, false)}"

    private fun gmsFixed(v: Double, isLat: Boolean): String {
        val ref = if (isLat) (if (v >= 0) 'N' else 'S') else (if (v >= 0) 'E' else 'W')
        var t = Math.round(abs(v) * 36000).toDouble() // décimas de segundo
        val d = (t / 36000).toInt(); t -= d * 36000.0
        val m = (t / 600).toInt(); t -= m * 600.0
        return String.format(java.util.Locale.US, if (isLat) "%02d°%02d'%04.1f\"%c" else "%03d°%02d'%04.1f\"%c", d, m, t / 10, ref)
    }

    /** «-12.045667°» con [decimals] decimales (6 ≈ 0,11 m). */
    fun decimal(v: Double, decimals: Int = 6): String = String.format(java.util.Locale.US, "%.${decimals}f", v)

    /** «12°02'44.4"S» (DMS con hemisferio). */
    fun dms(v: Double, isLat: Boolean, secDecimals: Int = 1): String {
        val hemi = if (isLat) (if (v < 0) 'S' else 'N') else (if (v < 0) 'O' else 'E')
        var a = abs(v)
        var d = floor(a).toInt()
        var m = floor((a - d) * 60).toInt()
        val scale = Math.pow(10.0, secDecimals.toDouble())
        var s = Math.round(((a - d) * 60 - m) * 60 * scale) / scale
        if (s >= 60) { s -= 60; m += 1 }
        if (m >= 60) { m -= 60; d += 1 }
        a = s
        return String.format(java.util.Locale.US, "%d°%02d'%0${3 + secDecimals}.${secDecimals}f\"%c", d, m, a, hemi)
    }
}
