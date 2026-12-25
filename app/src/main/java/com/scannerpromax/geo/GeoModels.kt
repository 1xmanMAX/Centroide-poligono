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
    /** Venía de una app de ubicación SIMULADA (opción de desarrollador): se marca en metadatos y manifiesto. */
    val mock: Boolean = false,
    /** > 1 = promedio de varias posiciones con el teléfono quieto ([FiltroGps]). */
    val promediadas: Int? = null,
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

/** Partidas pegadas del presupuesto: una por línea, «código nombre» (código = hasta el primer espacio o tabulador). */
fun parsePartidas(text: String): List<Partida> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
    val i = line.indexOfFirst { it == ' ' || it == '\t' }
    if (i < 0) Partida(line) else Partida(line.substring(0, i).trim(), line.substring(i + 1).trim())
}.distinctBy { it.codigo }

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
    /** Coordenadas en decimal y GMS (línea pequeña bajo la UTM, como en iOS). */
    val coords: Boolean = true,
    val dateTime: Boolean = true,
    /** Lugar: dirección del geocodificador o, si no hay, la ubicación del proyecto (distrito/provincia). */
    val location: Boolean = true,
)

/** Esquina de la foto donde va el texto del sello (o el logo). */
@Serializable enum class StampCorner(val label: String) {
    BOTTOM_LEFT("Abajo izquierda"), BOTTOM_RIGHT("Abajo derecha"), TOP_LEFT("Arriba izquierda"), TOP_RIGHT("Arriba derecha");

    val bottom: Boolean get() = this == BOTTOM_LEFT || this == BOTTOM_RIGHT
    val left: Boolean get() = this == BOTTOM_LEFT || this == TOP_LEFT

    /** La esquina de arriba/abajo del mismo lado (para que el logo no tape el texto). */
    fun flippedVertically(): StampCorner = when (this) {
        BOTTOM_LEFT -> TOP_LEFT; BOTTOM_RIGHT -> TOP_RIGHT; TOP_LEFT -> BOTTOM_LEFT; TOP_RIGHT -> BOTTOM_RIGHT
    }
}

/** Tamaño del texto del sello: la unidad es el 1 % del lado corto de la foto × [scale]. */
@Serializable enum class StampSize(val label: String, val scale: Float) { SMALL("Pequeño", 0.8f), MEDIUM("Mediano", 1f), LARGE("Grande", 1.3f) }

/** Alto del mapa pequeño (en % del lado corto de la foto; ancho = 1,3 × alto). */
@Serializable enum class MapSize(val label: String, val units: Float) { SMALL("Pequeño", 13f), MEDIUM("Mediano", 17f), LARGE("Grande", 22f) }

/**
 * Aspecto del sello (por proyecto). El texto va ENCIMA de la foto (blanco con contorno y sombra oscuros; la imagen no
 * cambia de tamaño), en la esquina [textCorner], con el mapa pequeño al lado; el logo en [logoCorner]. [scrim] =
 * degradado translúcido suave detrás del texto siempre (sin él solo aparece, y más suave, cuando el fondo es claro o
 * muy recargado). (Los campos antiguos `placement`, `theme` y `logoPosition` se ignoran al leer.)
 */
@Serializable
data class StampConfig(
    val fields: StampFields = StampFields(),
    val size: StampSize = StampSize.MEDIUM,
    val textCorner: StampCorner = StampCorner.BOTTOM_LEFT,
    val logoCorner: StampCorner = StampCorner.TOP_RIGHT,
    val mapSize: MapSize = MapSize.MEDIUM,
    val scrim: Boolean = false,
    val mapZoom: Int = 17,
) {
    /** Esquina real del logo: nunca la misma que la del texto. */
    val effectiveLogoCorner: StampCorner get() = if (logoCorner == textCorner) logoCorner.flippedVertically() else logoCorner
}

/** Proyecto / obra: datos del expediente, logos, partidas y periodos de valorización. */
@Serializable
data class Proyecto(
    val id: String,
    val nombre: String,
    val entidad: String = "",
    val contratista: String = "",
    val supervision: String = "",
    val cui: String = "",
    /** Ubicación en texto («Distrito, Provincia, Región»): se recompone desde los tres campos al editarlos. */
    val ubicacion: String = "",
    val distrito: String = "",
    val provincia: String = "",
    val region: String = "",
    /**
     * Logos ACTUALES (relativos a la carpeta del proyecto: logos/xxx.png), en el orden en que se dibujan. Cambiar,
     * recortar o quitar un logo crea un archivo nuevo y sube [logoVersion]; los archivos antiguos se conservan mientras
     * alguna foto los use (cada foto guarda en [GeoPhotoMeta.stampLogos] los logos con los que se estampó).
     */
    val logos: List<String> = emptyList(),
    /** Versión de los logos (sube con cada cambio); se anota en los metadatos de cada foto estampada. */
    val logoVersion: Int = 1,
    val partidas: List<Partida> = emptyList(),
    val periodos: List<Periodo> = emptyList(),
    val stamp: StampConfig = StampConfig(),
    val creadoMs: Long = 0L,
    /** Último N° de foto / de incidencia asignado (correlativos por proyecto). */
    val ultimoNumeroFoto: Int = 0,
    val ultimoNumeroIncidencia: Int = 0,
    /** Última partida elegida en el formulario del lote (se preselecciona en el siguiente). */
    val ultimaPartida: String? = null,
    /** Descripciones frecuentes: se ofrecen con un toque en el formulario del lote. */
    val descripcionesFrecuentes: List<String> = emptyList(),
    /** Archivado: no sale al elegir proyecto para tomar fotos (sus fotos se conservan). */
    val archivado: Boolean = false,
    /**
     * Formato de salida de las fotos NUEVAS (por defecto horizontal 4:3, como van en los informes): una foto tomada en
     * vertical se recorta centrada a esa proporción (ajustable); el original se conserva siempre.
     */
    val formato: FormatoFoto = FormatoFoto.HORIZONTAL_4_3,
    /** Última vez que se tomaron fotos o se abrió el proyecto (orden de las carpetas en Inicio). */
    val usadoMs: Long = 0L,
    /**
     * Etiquetas de una palabra de la obra (pestañas de la galería), en orden; las archivadas no salen en las pestañas.
     * db.json antiguos: lista vacía.
     */
    val etiquetas: List<Etiqueta> = emptyList(),
    /** Última etiqueta elegida en el formulario del lote (se preselecciona en el siguiente si sigue activa). */
    val ultimaEtiqueta: String? = null,
) {
    fun partida(codigo: String?): Partida? = codigo?.let { c -> partidas.firstOrNull { it.codigo == c } }

    /** Lugar del proyecto para el sello: distrito, provincia y región si se rellenaron; si no, [ubicacion]. */
    val lugar: String get() = joinLugar(distrito, provincia, region).ifBlank { ubicacion.trim() }

    companion object {
        fun joinLugar(distrito: String, provincia: String, region: String): String =
            listOf(distrito, provincia, region).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ")
    }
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
    /**
     * Sello con el que se estampó (o se estampará) esta foto: logos, ajustes y versión del logo del proyecto en ese
     * momento. Así, cambiar el logo o el sello del proyecto no altera las fotos ya tomadas (ni al re-estamparlas por
     * el mapa) salvo que el usuario elija «Volver a estampar». null = foto antigua: se usa lo del proyecto.
     */
    val stampLogos: List<String>? = null,
    val stampCfg: StampConfig? = null,
    val logoVersion: Int? = null,
    /**
     * Formato de salida con el que se tomó (null = foto antigua: sin recorte) y recorte aplicado a la foto final, en
     * fracciones de la foto DERECHA (null = foto entera). El sello se dibuja DESPUÉS, sobre la foto recortada; el
     * original queda intacto. [recorteManual] = lo ajustó el usuario («Ajustar encuadre»; si no, centrado automático).
     */
    val formato: FormatoFoto? = null,
    val recorte: Recorte? = null,
    val recorteManual: Boolean = false,
    /** Foto final SIN sello (recortada, con metadatos) cuando hay [recorte]; sin recorte es el original. */
    val cleanFile: String = "recorte.jpg",
    /**
     * Fecha y hora EDITADAS por el usuario («Editar fecha y hora»): [captureTimeMs], [timeZoneId] y [tzOffsetMinutes]
     * pasan a ser la fecha elegida (sello, EXIF DateTimeOriginal, periodo, orden, ZIP) y aquí se guarda la de captura
     * REAL (hora del reloj del teléfono al tomarla) con su zona y desfase, y cuándo se editó. null = sin editar (fotos
     * antiguas: db.json sin estos campos). El original y la hora GNSS nunca cambian.
     */
    val fechaRealMs: Long? = null,
    val fechaRealZona: String? = null,
    val fechaRealOffsetMin: Int? = null,
    val fechaEditadaEnMs: Long? = null,
    /**
     * La posición aún se está esperando (la foto se registra al instante y la posición del GPS se le pone en cuanto
     * llega, hasta 5 s). Si el proceso muere esperando, al recuperar queda sin posición (false).
     */
    val gpsPendiente: Boolean = false,
) {
    /** ¿La fecha y hora se editaron a mano? */
    val fechaEditada: Boolean get() = fechaRealMs != null

    /** Hora REAL de la toma (reloj del teléfono), aunque se haya editado la fecha. */
    val capturaRealMs: Long get() = fechaRealMs ?: captureTimeMs
    val capturaRealZona: String get() = fechaRealZona ?: timeZoneId
    val capturaRealOffsetMin: Int get() = fechaRealOffsetMin ?: tzOffsetMinutes

    /** La foto con la fecha con la que se TOMÓ (para los metadatos del original, que no se editan). */
    fun comoCapturada(): GeoPhotoMeta = if (!fechaEditada) this else copy(
        captureTimeMs = capturaRealMs, timeZoneId = capturaRealZona, tzOffsetMinutes = capturaRealOffsetMin,
        fechaRealMs = null, fechaRealZona = null, fechaRealOffsetMin = null, fechaEditadaEnMs = null,
    )

    /** Diferencia reloj del dispositivo − hora GNSS (ms) en la toma REAL; null sin hora GNSS. */
    val clockDiffMs: Long? get() = gnssTimeMs?.let { capturaRealMs - it }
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
    /** Última compresión elegida al exportar el ZIP (por defecto HD, como Telegram). */
    val compresionExport: CompresionExport = CompresionExport.HD,
    /** Últimas copias elegidas al exportar (con sello / sin sello / ambas). */
    val selloExport: ExportVariant = ExportVariant.BOTH,
    /** Última elección de «Copias para IA (para_ia/)». */
    val paraIaExport: Boolean = true,
    /** Último alcance elegido al exportar (todo, periodo o etiqueta; la selección de fotos NUNCA se recuerda). */
    val alcanceExport: TipoAlcance = TipoAlcance.PERIODO,
    /** Ajuste avanzado: modo noche del fabricante SIEMPRE (si la cámara lo ofrece); por defecto automático con poca luz. */
    val nocheForzada: Boolean = false,
    /** Ajuste avanzado: vista previa del sello encima de la cámara (por defecto no: cámara limpia). */
    val selloEnCamara: Boolean = false,
    /** Columnas de la galería de la obra (pellizcar = zoom; 3–9, por defecto 4). */
    val columnasGaleria: Int = 4,
    /** Pestaña elegida en la galería de cada proyecto (id de proyecto → etiqueta; sin entrada = «Todo»). */
    val pestanaGaleria: Map<String, String> = emptyMap(),
)

/**
 * Compresión de las fotos SOLO al exportar el ZIP (las fotos guardadas en la app no se tocan). Parámetros de Telegram
 * Android (DrKLO/Telegram): `AndroidUtilities.getPhotoSize(highQuality)` = 2560 px (HD) o 1280 px (normal) de lado
 * largo máximo, y `SendMessagesHelper.generatePhotoSizes` codifica en JPEG con calidad 99 (HD) u 80 (normal).
 * [ladoLargo] 0 = sin reducir; [calidad] 0 = sin recodificar (copia byte a byte).
 */
@Serializable
enum class CompresionExport(val label: String, val ladoLargo: Int, val calidad: Int, val clave: String) {
    HD("HD (como Telegram)", 2560, 99, "hd"),
    ESTANDAR("Estándar", 1280, 80, "estandar"),
    ORIGINAL("Original (sin comprimir)", 0, 0, "original");

    val comprime: Boolean get() = calidad > 0
    val detalle: String get() = if (comprime) "lado largo ≤ $ladoLargo px, JPEG $calidad" else "archivos tal cual, con todos sus metadatos"
}
