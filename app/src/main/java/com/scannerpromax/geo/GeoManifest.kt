package com.scannerpromax.geo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * `manifiesto.json` (legible por máquina, versionado) y `LEEME_PARA_IA.md` del ZIP de exportación: todo lo que una IA
 * externa necesita para redactar el panel fotográfico del informe mensual a partir de las fotos y sus metadatos.
 */
object GeoManifest {
    const val SCHEMA = "escanerpromax.fotogps.manifiesto"
    /** v2 (2026-12-05): «etiqueta» → «sello» en copias/archivos/compresion (`con_sello`, `sin_sello`) y bloque `alcance`. */
    const val SCHEMA_VERSION = 2

    private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

    private fun s(v: String?): JsonElement = if (v.isNullOrBlank()) JsonNull else JsonPrimitive(v)
    private fun n(v: Number?): JsonElement = if (v == null) JsonNull else JsonPrimitive(v)
    private fun isoDay(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toString()

    fun build(
        db: ProyectoDb,
        alcance: AlcanceExport,
        variant: ExportVariant,
        rows: List<IndexRow>,
        incs: List<Incidencia>,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        compresion: CompresionExport = CompresionExport.ORIGINAL,
    ): String {
        val p = db.proyecto
        val exported = rows.associateBy { it.meta.id }
        val range = alcance.rango(rows.map { it.meta }, zone)
        val obj = buildJsonObject {
            put("schema", JsonPrimitive(SCHEMA))
            put("schema_version", JsonPrimitive(SCHEMA_VERSION))
            put("generado", JsonPrimitive(GeoMetadata.isoTime(nowMs, TimeZone.getTimeZone(zone))))
            put("generador", JsonPrimitive("ESCÁNER PRO MAX · Foto GPS"))
            put("proyecto", buildJsonObject {
                put("obra", s(p.nombre)); put("entidad", s(p.entidad)); put("contratista", s(p.contratista)); put("supervision", s(p.supervision))
                put("cui", s(p.cui)); put("ubicacion", s(p.lugar))
            })
            // qué se exportó: todo, un periodo, unas etiquetas o una selección explícita de fotos
            put("alcance", buildJsonObject {
                put("tipo", JsonPrimitive(alcance.tipo.clave))
                put("nombre", JsonPrimitive(alcance.nombre))
                when (alcance) {
                    is AlcanceExport.PorEtiquetas -> put("etiquetas", JsonArray(alcance.etiquetas.map { JsonPrimitive(it) }))
                    is AlcanceExport.Seleccion -> {
                        put("fotos_ids", JsonArray(alcance.ids.map { JsonPrimitive(it) }))
                        put("fotos_codigos", JsonArray(rows.map { JsonPrimitive(it.meta.codigo) }))
                    }
                    else -> Unit
                }
                put("incidencias_incluidas", JsonPrimitive(
                    if (alcance.tipo == TipoAlcance.ETIQUETA || alcance.tipo == TipoAlcance.SELECCION) "las que tienen alguna foto exportada"
                    else "las que se solapan con el periodo (aunque no tengan fotos)",
                ))
            })
            put("periodo", buildJsonObject {
                put("nombre", s(range?.nombre ?: alcance.nombre))
                if (range != null && range != ExportRange.ALL) {
                    put("desde", JsonPrimitive(LocalDate.ofEpochDay(range.desdeDia).toString()))
                    put("hasta", JsonPrimitive(LocalDate.ofEpochDay(range.hastaDia).toString()))
                }
            })
            // copias con SELLO (texto UTM/fecha/mapa/logo sobre la foto) o sin él; las «etiquetas» son otra cosa (fotos[].etiquetas)
            put("copias", JsonPrimitive(variant.clave))
            put("compresion", buildJsonObject {
                val tot = ResumenCompresion.of(rows)
                put("modo", JsonPrimitive(compresion.clave))
                put("descripcion", JsonPrimitive(compresion.label + ": " + compresion.detalle))
                put("lado_largo_max_px", if (compresion.comprime) JsonPrimitive(compresion.ladoLargo) else JsonNull)
                put("calidad_jpeg", if (compresion.comprime) JsonPrimitive(compresion.calidad) else JsonNull)
                put("referencia", JsonPrimitive("Telegram Android: HD 2560 px / JPEG 99; normal 1280 px / JPEG 80. Aquí se conservan EXIF y XMP."))
                put("archivos", JsonPrimitive(tot.archivos))
                put("bytes_original_total", JsonPrimitive(tot.bytesOriginal))
                put("bytes_exportado_total", JsonPrimitive(tot.bytesExportado))
                put("ahorro_pct", JsonPrimitive(Math.round(tot.ahorroPct * 10) / 10.0))
                put("nota", JsonPrimitive("Fotos listas para el panel: original → recorte → reducción → sello a la resolución de salida → JPEG, con EXIF/XMP. Totales de las copias con y sin sello (para_ia/ aparte: 1600 px, JPEG 85). Las fotos de la app no se modifican."))
            })
            put("sistema_coordenadas", buildJsonObject {
                put("datum", JsonPrimitive("WGS84")); put("proyeccion", JsonPrimitive("UTM"))
                put("nota", JsonPrimitive("Zona UTM y hemisferio por foto. PSAD56 no soportado."))
            })
            put("partidas", buildJsonArray {
                p.partidas.forEach { pa -> add(buildJsonObject { put("codigo", s(pa.codigo)); put("nombre", s(pa.nombre)) }) }
            })
            // etiquetas de una palabra del proyecto (pestañas de la galería); cada foto lleva las suyas en fotos[].etiquetas
            put("etiquetas", buildJsonArray {
                p.etiquetas.forEach { e ->
                    add(buildJsonObject {
                        put("nombre", s(e.nombre)); put("archivada", JsonPrimitive(e.archivada))
                        put("fotos", JsonPrimitive(rows.count { Etiquetas.tiene(it.meta.etiquetas, e.nombre) }))
                    })
                }
            })
            put("incidencias", buildJsonArray {
                incs.forEach { i ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(i.codigo)); put("tipo", JsonPrimitive(i.tipo.label))
                        put("inicio", JsonPrimitive(isoDay(i.inicioMs, zone)))
                        put("fin", i.finMs?.let { JsonPrimitive(isoDay(it, zone)) } ?: JsonNull)
                        put("dias", JsonPrimitive(i.dias(nowMs, zone)))
                        put("estado", JsonPrimitive(if (i.abierta) "en_curso" else "cerrada"))
                        put("partidas_afectadas", JsonArray(i.partidas.map { JsonPrimitive(it) }))
                        put("descripcion", s(i.descripcion))
                        put("fotos", buildJsonArray {
                            db.fotos.filter { it.incidenciaId == i.id && it.id in exported }.sortedWith(GeoExport.CRONOLOGICO).forEach { f ->
                                add(buildJsonObject { put("id", JsonPrimitive(f.id)); put("n", JsonPrimitive(f.numero)); put("fase", s(f.fase?.label)) })
                            }
                        })
                    })
                }
            })
            // transparencia: fotos cuya fecha y hora se editó a mano (sello y EXIF con la fecha elegida)
            put("fotos_con_fecha_editada", buildJsonArray {
                rows.map { it.meta }.filter { it.fechaEditada }.forEach { m ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(m.id)); put("codigo", JsonPrimitive(m.codigo))
                        put("fecha_hora", JsonPrimitive(GeoMetadata.isoTime(m.captureTimeMs, TimeZone.getTimeZone(m.timeZoneId))))
                        put("fecha_captura_real", JsonPrimitive(GeoMetadata.isoTime(m.capturaRealMs, TimeZone.getTimeZone(m.capturaRealZona))))
                    })
                }
            })
            put("fotos", buildJsonArray {
                rows.forEach { r ->
                    val m = r.meta
                    val f = m.fix
                    val u = f?.utm
                    add(buildJsonObject {
                        put("id", JsonPrimitive(m.id)); put("n", JsonPrimitive(m.numero)); put("codigo", JsonPrimitive(m.codigo))
                        put("archivos", buildJsonObject {
                            put("con_sello", s(r.stampedPath)); put("sin_sello", s(r.originalPath)); put("para_ia", s(r.aiPath))
                        })
                        put("compresion", buildJsonObject {
                            put("con_sello", compJson(r.stampedComp)); put("sin_sello", compJson(r.originalComp))
                        })
                        put("fecha_hora", JsonPrimitive(GeoMetadata.isoTime(m.captureTimeMs, TimeZone.getTimeZone(m.timeZoneId))))
                        put("zona_horaria", JsonPrimitive(m.timeZoneId))
                        put("fecha_editada", JsonPrimitive(m.fechaEditada))
                        put("fecha_captura_real", if (!m.fechaEditada) JsonNull else JsonPrimitive(GeoMetadata.isoTime(m.capturaRealMs, TimeZone.getTimeZone(m.capturaRealZona))))
                        put("fecha_editada_en", m.fechaEditadaEnMs?.takeIf { m.fechaEditada }?.let { JsonPrimitive(GeoMetadata.isoTime(it, TimeZone.getTimeZone(m.timeZoneId))) } ?: JsonNull)
                        put("hora_gnss_utc", m.gnssTimeMs?.let { JsonPrimitive(GeoMetadata.isoTime(it, TimeZone.getTimeZone("UTC"))) } ?: JsonNull)
                        put("ubicacion", if (f == null) JsonNull else buildJsonObject {
                            put("lat", JsonPrimitive(f.lat)); put("lon", JsonPrimitive(f.lon))
                            put("utm_zona", JsonPrimitive(u!!.zoneLabel)); put("utm_hemisferio", JsonPrimitive(if (u.south) "S" else "N"))
                            put("utm_este", JsonPrimitive(Math.round(u.easting * 100) / 100.0)); put("utm_norte", JsonPrimitive(Math.round(u.northing * 100) / 100.0))
                            put("altitud_m", n(f.altitude?.let { Math.round(it * 10) / 10.0 }))
                            put("precision_m", n(f.accuracyM?.let { Math.round(it * 10) / 10.0 }))
                            put("fuente", JsonPrimitive(f.provider)); put("ultima_conocida", JsonPrimitive(f.lastKnown))
                            put("satelites", n(f.satellitesUsed))
                        })
                        put("rumbo_grados", n(m.headingDeg?.let { Math.round(it).toInt() }))
                        put("direccion", s(m.address))
                        put("partida", if (m.partida.isNullOrBlank()) JsonNull else buildJsonObject {
                            put("codigo", JsonPrimitive(m.partida)); put("nombre", s(p.partida(m.partida)?.nombre))
                        })
                        put("descripcion_corta", s(m.ref))
                        put("descripcion_detallada", s(m.descripcion))
                        put("progresiva", s(m.progresiva))
                        put("etiquetas", JsonArray(m.etiquetas.map { JsonPrimitive(it) }))
                        put("incidencia", if (r.inc == null) JsonNull else buildJsonObject {
                            put("id", JsonPrimitive(r.inc.codigo)); put("tipo", JsonPrimitive(r.inc.tipo.label)); put("fase", s(m.fase?.label))
                        })
                        // «nativa» = app de cámara del teléfono (con su HDR/noche/IA); «app» = cámara integrada
                        put("camara", JsonPrimitive(if (m.fuente == FuenteFoto.NATIVA) "nativa" else "app"))
                        put("origen_gps", JsonPrimitive(m.fix?.let { if (it.provider == "exif") "camara" else "app" } ?: "ninguno"))
                        put("formato", s(m.formato?.corto?.lowercase()))
                        put("recorte", recorteJson(m))
                        put("mapa_en_sello", JsonPrimitive(m.mapState.name.lowercase()))
                        put("lote", s(m.loteId))
                        put("sin_datos", JsonPrimitive(m.sinDatos))
                    })
                }
            })
        }
        return pretty.encodeToString(JsonObject.serializer(), obj)
    }

    /** Tamaños de una copia exportada (null = esa copia no va en el ZIP). */
    private fun compJson(c: FotoComprimida?): JsonElement = if (c == null) JsonNull else buildJsonObject {
        put("procesada", JsonPrimitive(c.procesada))
        put("recortada", JsonPrimitive(c.recortada))
        put("bytes_original", JsonPrimitive(c.bytesOriginal))
        put("bytes_exportado", JsonPrimitive(c.bytesExportado))
        put("ancho", n(c.ancho)); put("alto", n(c.alto))
        if (c.reestampada) put("sello_redibujado", JsonPrimitive(true))
    }

    /**
     * Recorte de la foto final (null = foto entera): fracciones de la foto original DERECHA (x, y = esquina superior
     * izquierda; ancho, alto), proporción y si fue automático (centrado) o ajustado a mano. El original no se recorta.
     */
    private fun recorteJson(m: GeoPhotoMeta): JsonElement {
        val r = m.recorte ?: return JsonNull
        fun f(v: Float) = JsonPrimitive(Math.round(v * 10_000) / 10_000.0)
        return buildJsonObject {
            put("x", f(r.left)); put("y", f(r.top)); put("ancho", f(r.width)); put("alto", f(r.height))
            put("proporcion", s(m.formato?.corto))
            put("modo", JsonPrimitive(if (m.recorteManual) "manual" else "automatico_centrado"))
            put("unidades", JsonPrimitive("fraccion_de_la_foto_original"))
        }
    }

    fun readmeForAi(
        p: Proyecto, r: ExportRange, v: ExportVariant, nFotos: Int, nInc: Int, paraIa: Boolean, nowMs: Long,
        compresion: CompresionExport = CompresionExport.ORIGINAL, resumen: ResumenCompresion? = null,
        /** Fotos exportadas con la fecha y hora editadas a mano (se listan para no ocultarlo). */
        fechasEditadas: List<GeoPhotoMeta> = emptyList(),
        alcance: AlcanceExport = AlcanceExport.Periodo(r),
    ): String {
        val comp = if (compresion.comprime) {
            "Compresión de las fotos: **${compresion.label}** (${compresion.detalle}; mismos parámetros que Telegram Android" +
                (resumen?.let { ", ${it.texto()}" } ?: "") + "). Los metadatos EXIF/XMP (GPS, fecha, descripciones) se conservan; " +
                "el sello se vuelve a dibujar a la resolución de salida (texto nítido). Tamaños por foto en `manifiesto.json` → `fotos[].compresion`."
        } else "Compresión de las fotos: **${compresion.label}** (archivos tal cual salen de la app)."
        val fecha = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(nowMs))
        val editadas = if (fechasEditadas.isEmpty()) "Fechas: ninguna foto tiene la fecha y hora editada (todas llevan la del reloj del teléfono al tomarla)." else
            "**Fechas editadas a mano (${fechasEditadas.size}):** " + fechasEditadas.sortedWith(GeoExport.CRONOLOGICO).joinToString("; ") { m ->
                "${m.codigo} → ${GeoMetadata.isoTime(m.captureTimeMs, TimeZone.getTimeZone(m.timeZoneId))} (captura real ${GeoMetadata.isoTime(m.capturaRealMs, TimeZone.getTimeZone(m.capturaRealZona))})"
            } + ". En ellas el sello, `fecha_hora` y el EXIF DateTimeOriginal llevan la fecha elegida; la real está en `fecha_captura_real` (manifiesto y XMP `geofoto:fecha_captura_real`, con `geofoto:fecha_editada=true` y `geofoto:fecha_editada_en`). La hora GPS (EXIF GPSTimeStamp, `hora_gnss_utc`) es la de los satélites y no se cambia."
        val periodo = r.nombre + if (r != ExportRange.ALL && r.hastaDia >= r.desdeDia && r.hastaDia > 0) " (${LocalDate.ofEpochDay(r.desdeDia)} a ${LocalDate.ofEpochDay(r.hastaDia)})" else ""
        val alcanceTxt = when (alcance) {
            is AlcanceExport.Seleccion -> "\nAlcance: **selección manual de fotos** (${alcance.ids.size}; ids en `manifiesto.json` → `alcance.fotos_ids`). Incidencias: solo las que tienen alguna foto en la selección."
            is AlcanceExport.PorEtiquetas -> "\nAlcance: **fotos con la etiqueta ${alcance.etiquetas.joinToString(" o ") { "#$it" }}**. Incidencias: solo las que tienen alguna foto exportada."
            else -> ""
        }
        return """
# Fotos de obra para el panel fotográfico — ${p.nombre}

Exportado el $fecha con ESCÁNER PRO MAX (Foto GPS). Periodo: **$periodo**. Fotos: **$nFotos**. Incidencias: **$nInc**.$alcanceTxt
$comp
$editadas
${if (p.cui.isNotBlank()) "CUI: ${p.cui}. " else ""}${if (p.entidad.isNotBlank()) "Entidad: ${p.entidad}. " else ""}${if (p.contratista.isNotBlank()) "Contratista: ${p.contratista}. " else ""}${if (p.supervision.isNotBlank()) "Supervisión: ${p.supervision}. " else ""}${if (p.lugar.isNotBlank()) "Ubicación: ${p.lugar}." else ""}

Este ZIP NO es el panel fotográfico: contiene las fotos y TODOS sus datos para que una IA (u otra persona) lo redacte.

## Estructura

| Ruta | Contenido |
|---|---|
| `manifiesto.json` | Datos completos y legibles por máquina (esquema `$SCHEMA` v$SCHEMA_VERSION). **Fuente principal.** |
| ${if (v == ExportVariant.BOTH) "`con_sello/…` y `sin_sello/…`" else "`Fotos/…`, `Incidencias/…`"} | Fotos ${if (v == ExportVariant.BOTH) "con y sin sello" else v.label.lowercase()}. Con sello = texto sobre la foto con UTM, fecha/hora y lugar, mapa pequeño y logo; sin sello = foto final sin texto (la de la cámara, recortada a horizontal si se tomó en vertical; ver `recorte`). No confundir con las etiquetas (`fotos[].etiquetas`, p. ej. #MovTierras), que solo agrupan fotos. |
| `Fotos/<partida>/` | Fotos de cada partida (`Sin partida/` si no se indicó). |
| `Incidencias/<ID tipo (inicio a fin)>/` | Fotos de cada incidencia o retraso (fases INICIO, SEGUIMIENTO, FIN). |
${if (paraIa) "| `para_ia/F0001.jpg…` | Copias reducidas (1600 px, JPEG 85) de la foto final sin sello (ya recortada), con los mismos metadatos, para subirlas a una IA. |\n" else ""}| `indice.xlsx`, `indice_fotos.csv` | Índice para personas (CSV en UTF-8 con BOM, separador «;»). |
| `incidencias.csv` | Resumen de incidencias: ID, tipo, inicio, fin, días, partidas, descripción, fotos. |
| `puntos.kmz` | Puntos de las fotos para Google Earth / QGIS. |

Nombre de archivo: `AAAAMMDD_F0001_<partida>[_INC-001-FASE].jpg`.

## Campos de `manifiesto.json`

- `proyecto`: obra, entidad, contratista, supervision, cui, ubicacion. `periodo`: nombre, desde, hasta (ISO; con una selección o una etiqueta, los días que abarcan sus fotos).
- `alcance`: tipo (todo, periodo, etiqueta, seleccion), nombre, etiquetas (si es por etiqueta), fotos_ids y fotos_codigos (si es una selección manual), incidencias_incluidas (criterio).
- `copias`: con_sello, sin_sello o ambas.
- `partidas[]`: codigo, nombre.
- `etiquetas[]`: etiquetas de una palabra de la obra (p. ej. MovTierras, Nivelación): nombre, archivada, fotos (cuántas fotos exportadas la llevan). Cada foto trae las suyas en `fotos[].etiquetas`; sirven para agrupar las fotos por frente o actividad.
- `incidencias[]`: id (INC-001), tipo (Lluvia, Falta de material, Paralización, Interferencia, Accidente, Otro), inicio, fin (null = en curso), dias, estado, partidas_afectadas, descripcion, fotos[] (id, n, fase) en orden cronológico.
- `fotos_con_fecha_editada[]`: id, codigo, fecha_hora (elegida) y fecha_captura_real de cada foto con la fecha editada.
- `compresion`: modo (hd, estandar, original), lado_largo_max_px, calidad_jpeg, bytes_original_total, bytes_exportado_total, ahorro_pct.
- `fotos[]`: id, n (N° correlativo), codigo (F0001), archivos (con_sello / sin_sello / para_ia, rutas relativas a esta carpeta), compresion (por copia: procesada, recortada, bytes_original = archivo en la app, bytes_exportado, ancho, alto, sello_redibujado), fecha_hora (ISO-8601 con desfase, hora local; si se editó, la fecha elegida), fecha_editada (true = la fecha y hora se corrigieron a mano en la app), fecha_captura_real (la del reloj del teléfono al tomarla; null si no se editó), fecha_editada_en (cuándo se editó), hora_gnss_utc (hora de los satélites, nunca se edita), ubicacion (lat, lon, utm_zona, utm_hemisferio, utm_este, utm_norte en metros WGS84, altitud_m, precision_m, fuente, ultima_conocida, satelites), rumbo_grados (hacia dónde miraba la cámara, 0 = norte), direccion, partida (codigo, nombre), descripcion_corta, descripcion_detallada, progresiva, etiquetas, incidencia (id, tipo, fase), camara (nativa = app de cámara del teléfono con su procesado; app = cámara integrada), origen_gps (camara = GPS del EXIF del teléfono, app = GPS de esta app, ninguno), mapa_en_sello, formato (4:3, 16:9 u original), recorte (null = foto entera; si no, x, y, ancho y alto en fracciones de la foto original, proporción y modo automatico_centrado o manual: las fotos verticales se recortan a horizontal y el sello se dibuja sobre la foto ya recortada), lote (fotos tomadas seguidas con la misma descripción), sin_datos (true = el usuario aún no rellenó sus datos: descríbela solo por lo que se ve).

Los mismos datos van DENTRO de cada JPEG: XMP (`dc:description` = descripción detallada; espacio `geofoto:` con UtmZone, UtmEasting, UtmNorthing, Partida, PartidaName, Ref, Sequence, Incident, IncidentPhase, IncidentStart, IncidentEnd…) y EXIF (GPS, DateTimeOriginal + OffsetTimeOriginal, ImageDescription, UserComment con el resumen en ASCII).

## Instrucción lista para usar (copiar y pegar a la IA junto con `manifiesto.json` y las fotos de `para_ia/`)

```
Eres asistente de supervisión de obras públicas en el Perú. Redacta el PANEL FOTOGRÁFICO del informe mensual
(valorización) de la obra «${p.nombre}» para el periodo «$periodo».

Usa SOLO: (1) el archivo manifiesto.json adjunto y (2) el contenido visible de cada foto (archivo indicado en
fotos[].archivos.para_ia o sin_sello). NO inventes datos: si algo no consta en el manifiesto ni se ve en la foto,
escribe «no consta». No cambies fechas, horas, coordenadas, códigos de partida ni números de foto.

1. Una ficha por foto, en el orden de fotos[].n:
   - N° de foto (codigo) y archivo.
   - Partida: código y nombre (fotos[].partida); si es null, propone la partida más probable de partidas[] según lo que
     se ve y márcala como «(sugerida)».
   - Fecha y hora (fecha_hora) y ubicación: UTM zona/hemisferio, Este y Norte (WGS84), progresiva si existe.
   - Descripción técnica detallada (3–6 líneas): qué trabajo se observa, elementos, materiales, equipos y personal
     visibles, estado de avance y calidad/seguridad apreciables. Integra descripcion_corta y descripcion_detallada
     del manifiesto (tienen prioridad sobre lo que interpretes de la imagen).
2. Sección «Incidencias y retrasos del periodo»: por cada incidencias[]: ID, tipo, inicio, fin (o «en curso»),
   días, partidas afectadas, descripción y las fotos de INICIO / SEGUIMIENTO / FIN que la documentan, con una breve
   valoración del impacto en el avance. Si no hay incidencias, indícalo.
3. Formato: título, datos de la obra (obra, entidad, contratista, CUI, ubicación, periodo), fichas numeradas y la
   sección de incidencias. Español técnico, impersonal, sin adornos.
```
""".trimStart()
    }
}
