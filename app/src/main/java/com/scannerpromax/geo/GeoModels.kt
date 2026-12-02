package com.scannerpromax.geo

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Posición del momento de la foto (WGS84). [lastKnown] = no hubo posición nueva a tiempo y se usó la última conocida
 * (su antigüedad en [ageMs]). [fixTimeUtcMs] = hora de la posición (en GPS, hora GNSS). [provider] "gps", "network",
 * "fused" o "exif" (GPS que escribió la cámara del teléfono).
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

/** Partida / actividad del presupuesto de la obra («02.01.03 Concreto f'c=210 kg/cm² en zapatas»). */
@Serializable
data class Partida(val codigo: String, val nombre: String = "") {
    val etiqueta: String get() = if (nombre.isBlank()) codigo else "$codigo $nombre"
}

/** Periodo de valorización (mes o rango). Fechas en días desde 1970 (zona horaria local), ambos incluidos. */
@Serializable
data class Periodo(val id: String, val nombre: String, val desdeDia: Long, val hastaDia: Long) {
    fun contiene(ms: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()
        return d in desdeDia..hastaDia
    }
    val desde: LocalDate get() = LocalDate.ofEpochDay(desdeDia)
    val hasta: LocalDate get() = LocalDate.ofEpochDay(hastaDia)
}

/**
 * Qué se ve en el sello (configurable por proyecto): SOLO mapa, coordenada UTM, fecha y hora, lugar y logo. Todo lo
 * demás (proyecto, partida, N° de foto, incidencia, descripciones…) va únicamente en los metadatos y en la base de datos.
 */
@Serializable
data class StampFields(
    val map: Boolean = true,
    val logos: Boolean = true,
    val utm: Boolean = true,
    val dateTime: Boolean = true,
    /** Lugar: dirección del geocodificador o, si no hay, la ubicación del proyecto (distrito/provincia). */
    val location: Boolean = true,
)

@Serializable enum class StampPlacement(val label: String) { OVERLAY("Sobre la foto (parte inferior)"), BELOW("Franja debajo de la foto") }
@Serializable enum class StampSize(val label: String, val scale: Float) { SMALL("Pequeño", 0.8f), MEDIUM("Mediano", 1f), LARGE("Grande", 1.3f) }
@Serializable enum class LogoPosition(val label: String) { RIGHT("Derecha"), LEFT("Izquierda (junto al mapa)") }
@Serializable enum class StampTheme(val label: String, val background: Int, val text: Int, val accent: Int) {
    DARK("Oscuro", 0xD9101418.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFD60A.toInt()),
    LIGHT("Claro", 0xE6FFFFFF.toInt(), 0xFF111111.toInt(), 0xFF0A57C2.toInt()),
    BLUE("Azul institucional", 0xE60B2A4A.toInt(), 0xFFFFFFFF.toInt(), 0xFF7FD1FF.toInt()),
}

/** Aspecto del sello (por proyecto). */
@Serializable
data class StampConfig(
    val fields: StampFields = StampFields(),
    val placement: StampPlacement = StampPlacement.OVERLAY,
    val size: StampSize = StampSize.MEDIUM,
    val logoPosition: LogoPosition = LogoPosition.RIGHT,
    val theme: StampTheme = StampTheme.DARK,
    val mapZoom: Int = 17,
)

/** Proyecto / obra: datos del expediente, logos, partidas y periodos de valorización. */
@Serializable
data class Proyecto(
    val id: String,
    val nombre: String,
    val entidad: String = "",
    val contratista: String = "",
    val cui: String = "",
    val ubicacion: String = "",
    /** Logos (relativos a la carpeta del proyecto: logos/xxx.png), en el orden en que se dibujan. */
    val logos: List<String> = emptyList(),
    val partidas: List<Partida> = emptyList(),
    val periodos: List<Periodo> = emptyList(),
    val stamp: StampConfig = StampConfig(),
    val creadoMs: Long = 0L,
    /** Último N° de foto / de incidencia asignado (correlativos por proyecto). */
    val ultimoNumeroFoto: Int = 0,
    val ultimoNumeroIncidencia: Int = 0,
    /** Última partida elegida en el formulario del lote (se preselecciona en el siguiente). */
    val ultimaPartida: String? = null,
) {
    fun partida(codigo: String?): Partida? = codigo?.let { c -> partidas.firstOrNull { it.codigo == c } }
}

@Serializable enum class TipoIncidencia(val label: String) {
    LLUVIA("Lluvia"), FALTA_MATERIAL("Falta de material"), PARALIZACION("Paralización"),
    INTERFERENCIA("Interferencia"), ACCIDENTE("Accidente"), OTRO("Otro"),
}

/** Momento de una incidencia que documenta una foto. */
@Serializable enum class FaseIncidencia(val label: String) { INICIO("INICIO"), SEGUIMIENTO("SEGUIMIENTO"), FIN("FIN") }

/** Problema o retraso de la obra; abierta mientras [finMs] es null. */
@Serializable
data class Incidencia(
    val id: String,
    val numero: Int,
    val tipo: TipoIncidencia,
    val partidas: List<String> = emptyList(),
    val descripcion: String = "",
    val inicioMs: Long,
    val finMs: Long? = null,
) {
    val codigo: String get() = "INC-%03d".format(numero)
    val abierta: Boolean get() = finMs == null

    /** Días naturales afectados (inicio y fin incluidos); abierta = hasta [ahoraMs]. */
    fun dias(ahoraMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Long {
        val a = Instant.ofEpochMilli(inicioMs).atZone(zone).toLocalDate()
        val b = Instant.ofEpochMilli(finMs ?: ahoraMs).atZone(zone).toLocalDate()
        return maxOf(1L, b.toEpochDay() - a.toEpochDay() + 1)
    }

    /** ¿Se solapa con el rango de días [desdeDia, hastaDia]? */
    fun solapa(desdeDia: Long, hastaDia: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val a = Instant.ofEpochMilli(inicioMs).atZone(zone).toLocalDate().toEpochDay()
        val b = finMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toEpochDay() } ?: Long.MAX_VALUE
        return a <= hastaDia && b >= desdeDia
    }
}

/** Origen de la imagen: cámara del teléfono (con su HDR/noche/IA) o la cámara integrada (respaldo). */
@Serializable enum class FuenteFoto { NATIVA, INTERNA }

/** Foto georreferenciada (en el db.json del proyecto; archivos en fotos/<id>/). */
@Serializable
data class GeoPhotoMeta(
    val id: String,
    val proyectoId: String = "",
    /** N° correlativo de la foto en el proyecto. */
    val numero: Int = 0,
    /** Hora de la toma (ms UTC): la de la cámara (EXIF) si es coherente, si no la del regreso de la cámara. */
    val captureTimeMs: Long,
    val timeZoneId: String,
    /** Desfase de la zona horaria en ese instante, en minutos (Perú: −300). */
    val tzOffsetMinutes: Int,
    /** Hora GNSS estimada en el instante de la toma (si hubo posición del GPS). */
    val gnssTimeMs: Long? = null,
    val fix: GeoFix? = null,
    /** Rumbo de la cámara (grados, 0 = norte geográfico) si había brújula. */
    val headingDeg: Float? = null,
    val partida: String? = null,
    /** Descripción corta / referencia (frente, eje, elemento…): solo metadatos. */
    val ref: String = "",
    /** Descripción detallada: solo metadatos y base de datos, nunca en el sello. */
    val descripcion: String = "",
    val progresiva: String = "",
    val etiquetas: List<String> = emptyList(),
    val incidenciaId: String? = null,
    val fase: FaseIncidencia? = null,
    val address: String? = null,
    val mapState: MapState = MapState.OFF,
    val fuente: FuenteFoto = FuenteFoto.NATIVA,
    /** Archivo con el sello / original intacto (relativos a la carpeta de la foto). */
    val stampedFile: String = "foto.jpg",
    val originalFile: String = "original.jpg",
    /** Textos del proyecto en el momento de la foto (para el EXIF/XMP). */
    val institution: String = "",
    val project: String = "",
    /** Lote de fotos (las tomadas seguidas hasta «Siguiente»: comparten descripción, partida e incidencia). */
    val loteId: String? = null,
    /** Aún sin datos (el formulario del lote no se rellenó): se avisa en la galería para completarlo. */
    val sinDatos: Boolean = false,
) {
    /** Diferencia reloj del dispositivo − hora GNSS (ms); null sin hora GNSS. */
    val clockDiffMs: Long? get() = gnssTimeMs?.let { captureTimeMs - it }
    val codigo: String get() = "F%04d".format(numero)
}

/**
 * Lote de fotos en curso o pendiente de datos. [problema] = el usuario marcó «Hay un problema» en la cámara;
 * [incidenciaId] = continuar esa incidencia abierta (null = incidencia NUEVA); [fase] = fase propuesta (p. ej. al
 * venir de «Cerrar con foto FIN»). Se borra al guardar el formulario del lote.
 */
@Serializable
data class Lote(
    val id: String,
    val creadoMs: Long,
    val problema: Boolean = false,
    val incidenciaId: String? = null,
    val fase: FaseIncidencia? = null,
)

/** Base de datos de un proyecto (un JSON por proyecto). */
@Serializable
data class ProyectoDb(
    val proyecto: Proyecto,
    val fotos: List<GeoPhotoMeta> = emptyList(),
    val incidencias: List<Incidencia> = emptyList(),
    val lotes: List<Lote> = emptyList(),
) {
    /** Fotos pendientes de datos, agrupadas por lote (las de lote desconocido juntas), el más antiguo primero. */
    fun lotesSinDatos(): List<Pair<String, List<GeoPhotoMeta>>> = fotos.filter { it.sinDatos }
        .groupBy { it.loteId ?: "" }.entries.sortedBy { e -> e.value.minOf { it.captureTimeMs } }
        .map { it.key to it.value.sortedBy { f -> f.numero } }
}

/** Problema marcado en un lote: incidencia nueva ([incidenciaId] null) o continuación de una abierta. */
data class ProblemaLote(
    val tipo: TipoIncidencia = TipoIncidencia.OTRO,
    val incidenciaId: String? = null,
    val fase: FaseIncidencia = if (incidenciaId == null) FaseIncidencia.INICIO else FaseIncidencia.SEGUIMIENTO,
    val partidas: List<String> = emptyList(),
    val descripcion: String = "",
)

/** Datos del formulario de un lote: se aplican iguales a todas sus fotos (solo metadatos; el sello no cambia). */
data class DatosLote(
    val partida: String? = null,
    val ref: String = "",
    val descripcion: String = "",
    val progresiva: String = "",
    val etiquetas: List<String> = emptyList(),
    /** null = «Todo normal». */
    val problema: ProblemaLote? = null,
)

/** Ajustes generales de «Foto GPS» (SharedPreferences "geofoto", JSON). */
@Serializable
data class GeoSettings(
    val proyectoActivo: String? = null,
    /**
     * «Usar la cámara del teléfono» (ACTION_IMAGE_CAPTURE, una foto por apertura, con pantalla intermedia). Por defecto
     * NO: la cámara de la app (CameraX con las extensiones del fabricante) muestra los botones Normal/Problema y
     * Siguiente encima de la imagen. (El antiguo `camaraNativa` se ignora: el flujo cambió.)
     */
    val camaraTelefono: Boolean = false,
    /** Con la cámara del teléfono: tras cada foto, volver a abrirla (atrás en la cámara = pantalla intermedia). */
    val rafaga: Boolean = true,
    val copiarAGaleria: Boolean = false,
    val fixTimeoutSec: Int = 30,
    /** Ya se explicó el uso de la ubicación y de OpenStreetMap. */
    val disclosureAccepted: Boolean = false,
)
