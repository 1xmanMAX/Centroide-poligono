package com.scannerpromax.geo

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** Una tesela del mapa (esquema XYZ «slippy map» de OSM). */
data class Tile(val z: Int, val x: Int, val y: Int)

/** Tesela a dibujar en [left],[top] (píxeles del mapa lógico). */
data class PlacedTile(val tile: Tile, val left: Double, val top: Double)

/**
 * Matemática Web Mercator (EPSG:3857) de las teselas de 256 px de OpenStreetMap.
 * https://wiki.openstreetmap.org/wiki/Slippy_map_tilenames
 */
object TileMath {
    const val TILE = 256
    const val MAX_LAT = 85.05112878

    fun worldSize(z: Int): Double = TILE.toDouble() * (1 shl z)

    /** Píxel «mundial» (x, y) de un punto a un zoom. */
    fun worldPixel(lat: Double, lon: Double, z: Int): Pair<Double, Double> {
        val la = lat.coerceIn(-MAX_LAT, MAX_LAT)
        val s = worldSize(z)
        val x = (lon + 180.0) / 360.0 * s
        val r = Math.toRadians(la)
        val y = (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * s
        return x to y
    }

    fun latLonOfWorldPixel(x: Double, y: Double, z: Int): Pair<Double, Double> {
        val s = worldSize(z)
        val lon = x / s * 360.0 - 180.0
        val n = PI - 2 * PI * y / s
        val lat = Math.toDegrees(atan(0.5 * (exp(n) - exp(-n))))
        return lat to lon
    }

    fun tileOf(lat: Double, lon: Double, z: Int): Tile {
        val (x, y) = worldPixel(lat, lon, z)
        val n = 1 shl z
        return Tile(z, floor(x / TILE).toInt().mod(n), floor(y / TILE).toInt().coerceIn(0, n - 1))
    }

    /** Metros por píxel del mapa a esa latitud y zoom (para el círculo de precisión y la escala). */
    fun metersPerPixel(lat: Double, z: Int): Double = 156543.03392804097 * cos(Math.toRadians(lat)) / (1 shl z)

    /**
     * Teselas que cubren un mapa de [w]×[h] px centrado en el punto: solo las imprescindibles (política de uso de
     * OSM). La x se envuelve en el antimeridiano; filas fuera del mundo se omiten.
     */
    fun tilesFor(lat: Double, lon: Double, z: Int, w: Int, h: Int): List<PlacedTile> {
        val (cx, cy) = worldPixel(lat, lon, z)
        val left = cx - w / 2.0
        val top = cy - h / 2.0
        val n = 1 shl z
        val tx0 = floor(left / TILE).toInt()
        val tx1 = floor((left + w - 1e-9) / TILE).toInt()
        val ty0 = floor(top / TILE).toInt()
        val ty1 = floor((top + h - 1e-9) / TILE).toInt()
        val out = ArrayList<PlacedTile>()
        for (ty in ty0..ty1) {
            if (ty < 0 || ty >= n) continue
            for (tx in tx0..tx1) {
                out += PlacedTile(Tile(z, tx.mod(n), ty), tx * TILE - left, ty * TILE - top)
            }
        }
        return out
    }

    /** Posición en el mapa (px) de otro punto, para un mapa de [w]×[h] centrado en (lat0, lon0). */
    fun markerPosition(lat0: Double, lon0: Double, z: Int, w: Int, h: Int, lat: Double, lon: Double): Pair<Double, Double> {
        val (cx, cy) = worldPixel(lat0, lon0, z)
        val (x, y) = worldPixel(lat, lon, z)
        return (x - cx + w / 2.0) to (y - cy + h / 2.0)
    }
}
