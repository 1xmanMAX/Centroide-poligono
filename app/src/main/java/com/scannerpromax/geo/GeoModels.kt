package com.scannerpromax.geo

import kotlinx.serialization.Serializable

/**
 * Posición del momento de la foto (WGS84). [lastKnown] = no hubo posición nueva a tiempo y se usó la última conocida
 * (su antigüedad en [ageMs]). [fixTimeUtcMs] = hora de la posición (en GPS, hora GNSS).
 */
@Serializable
data class GeoFix(
    val lat: Double,
    val lon: Double,
    val altitude: Double? = null,
    val accuracyM: Float? = null,
    val altitudeAccuracyM: Float? = null,
    val provider: String = "gps",
    val fixTimeUtcMs: Long = 0L,
    val satellitesUsed: Int? = null,
    val satellitesVisible: Int? = null,
    val lastKnown: Boolean = false,
    val ageMs: Long = 0L,
) {
    val utm: UtmCoord get() = Utm.fromLatLon(lat, lon)
}

/** Estado del mapa del sello: dibujado con teselas OSM, panel sin conexión (re-estampable) o desactivado. */
@Serializable
enum class MapState { OK, OFFLINE, OFF }

/** Datos de una foto georreferenciada (`filesDir/geofoto/<id>/meta.json`). */
@Serializable
data class GeoPhotoMeta(
    val id: String,
    /** Hora del dispositivo al disparar (ms UTC). */
    val captureTimeMs: Long,
    val timeZoneId: String,
    /** Desfase de la zona horaria en ese instante, en minutos (Perú: −300). */
    val tzOffsetMinutes: Int,
    /** Hora GNSS estimada en el instante del disparo (si hubo posición del GPS). */
    val gnssTimeMs: Long? = null,
    val fix: GeoFix? = null,
    /** Rumbo de la cámara (grados, 0 = norte geográfico) si había brújula. */
    val headingDeg: Float? = null,
    val shortDescription: String = "",
    val detailedDescription: String = "",
    val institution: String = "",
    val project: String = "",
    val address: String? = null,
    val mapState: MapState = MapState.OFF,
    /** Archivo con el sello (relativo a la carpeta de la foto). */
    val stampedFile: String = "foto.jpg",
    /** Original sin sello (null si el ajuste está desactivado). */
    val originalFile: String? = "original.jpg",
    val galleryUri: String? = null,
) {
    /** Diferencia reloj del dispositivo − hora GNSS (ms); null sin hora GNSS. */
    val clockDiffMs: Long? get() = gnssTimeMs?.let { captureTimeMs - it }
}

/** Qué datos lleva el sello. */
@Serializable
data class StampFields(
    val map: Boolean = true,
    val logo: Boolean = true,
    val institution: Boolean = true,
    val project: Boolean = true,
    val dateTime: Boolean = true,
    val utm: Boolean = true,
    val latLon: Boolean = true,
    val altitude: Boolean = true,
    val accuracy: Boolean = true,
    val heading: Boolean = true,
    val address: Boolean = false,
    val description: Boolean = true,
)

@Serializable enum class StampPlacement(val label: String) { OVERLAY("Sobre la foto (parte inferior)"), BELOW("Franja debajo de la foto") }
@Serializable enum class StampSize(val label: String, val scale: Float) { SMALL("Pequeño", 0.8f), MEDIUM("Mediano", 1f), LARGE("Grande", 1.3f) }
@Serializable enum class LogoPosition(val label: String) { RIGHT("Derecha"), LEFT("Izquierda (junto al mapa)") }
@Serializable enum class StampTheme(val label: String, val background: Int, val text: Int, val accent: Int) {
    DARK("Oscuro", 0xD9101418.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFD60A.toInt()),
    LIGHT("Claro", 0xE6FFFFFF.toInt(), 0xFF111111.toInt(), 0xFF0A57C2.toInt()),
    BLUE("Azul institucional", 0xE60B2A4A.toInt(), 0xFFFFFFFF.toInt(), 0xFF7FD1FF.toInt()),
}

/** Ajustes de «Foto GPS» (SharedPreferences "geofoto", JSON). */
@Serializable
data class GeoSettings(
    val institution: String = "",
    val project: String = "",
    val defaultDescription: String = "",
    val fields: StampFields = StampFields(),
    val placement: StampPlacement = StampPlacement.OVERLAY,
    val size: StampSize = StampSize.MEDIUM,
    val logoPosition: LogoPosition = LogoPosition.RIGHT,
    val theme: StampTheme = StampTheme.DARK,
    val mapZoom: Int = 17,
    val keepOriginal: Boolean = true,
    val saveToGallery: Boolean = true,
    /** Espera máxima de una posición nueva antes de ofrecer la última conocida (s). */
    val fixTimeoutSec: Int = 30,
    /** Ya se explicó el uso de la ubicación y de OpenStreetMap. */
    val disclosureAccepted: Boolean = false,
)
