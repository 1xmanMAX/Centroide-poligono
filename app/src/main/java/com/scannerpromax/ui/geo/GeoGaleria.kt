package com.scannerpromax.ui.geo

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.scannerpromax.geo.Etiqueta
import com.scannerpromax.geo.Etiquetas
import com.scannerpromax.geo.GeoExport
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.Periodo
import com.scannerpromax.geo.ProyectoDb

/**
 * Columnas de la galería de una obra (cuadrícula densa estilo Telegram; pellizcar = zoom): de [MIN] a [MAX],
 * [DEFECTO] = 4. La elección se guarda en `GeoSettings.columnasGaleria`.
 */
internal object GaleriaColumnas {
    const val MIN = 3
    const val MAX = 9
    const val DEFECTO = 4

    /** Valor guardado (o leído de un ajuste antiguo/corrupto) siempre dentro de [MIN]..[MAX]. */
    fun clamp(n: Int): Int = n.coerceIn(MIN, MAX)

    /** Con muchas columnas la miniatura es muy pequeña: se ocultan los indicadores secundarios (fecha editada). */
    fun compacta(columnas: Int): Boolean = columnas >= 7

    /** Ancho de referencia (dp) al que la preferencia guardada es literal (un teléfono normal). */
    const val ANCHO_REF_DP = 400f
    /** Tope de columnas en pantallas anchas (tabletas, horizontal). */
    const val MAX_ANCHO = 14

    /**
     * Columnas REALES para un ancho de [anchoDp]: la preferencia [pref] (3–9, la del pellizco) es la de un teléfono de
     * [ANCHO_REF_DP] y se escala con el ancho, así en horizontal o en una tableta las miniaturas mantienen su tamaño
     * (más columnas) en vez de volverse enormes.
     */
    fun porAncho(anchoDp: Float, pref: Int): Int {
        if (!anchoDp.isFinite() || anchoDp <= 0f) return clamp(pref)
        val n = Math.round(clamp(pref) * anchoDp / ANCHO_REF_DP)
        return n.coerceIn(MIN, maxOf(MAX_ANCHO, clamp(pref)))
    }
}

/**
 * Lógica del pellizco sobre la cuadrícula (pura, sin Compose). Se acumula el factor del pellizco; al pasar de
 * [UMBRAL] (abrir los dedos) hay una columna menos (miniaturas más grandes) y al bajar de 1/[UMBRAL] (juntarlos) una
 * más. [escala] es la escala visual provisional de la cuadrícula mientras se pellizca (vuelve a 1 al cambiar de
 * columnas o al soltar); en los extremos solo cede un poco (efecto goma).
 */
internal class PinchColumnas(columnas: Int) {
    var columnas: Int = GaleriaColumnas.clamp(columnas)
        private set
    var escala: Float = 1f
        private set

    /** Aplica un paso del pellizco ([zoom] > 1 = abrir los dedos). Devuelve true si cambió el número de columnas. */
    fun pellizco(zoom: Float): Boolean {
        if (!zoom.isFinite() || zoom <= 0f) return false
        escala *= zoom
        if (escala >= UMBRAL && columnas > GaleriaColumnas.MIN) {
            columnas--
            escala = 1f
            return true
        }
        if (escala <= 1f / UMBRAL && columnas < GaleriaColumnas.MAX) {
            columnas++
            escala = 1f
            return true
        }
        // en el límite (1 o 6 columnas) solo cede un poco
        val lo = if (columnas >= GaleriaColumnas.MAX) 1f / GOMA else 1f / UMBRAL
        val hi = if (columnas <= GaleriaColumnas.MIN) GOMA else UMBRAL
        escala = escala.coerceIn(lo, hi)
        return false
    }

    /** Fin del gesto: la cuadrícula vuelve a su tamaño. */
    fun soltar() { escala = 1f }

    /** Fija las columnas desde fuera (ajuste guardado que cambió). */
    fun fijar(n: Int) { columnas = GaleriaColumnas.clamp(n); escala = 1f }

    companion object {
        const val UMBRAL = 1.3f
        const val GOMA = 1.06f
    }
}

/**
 * Filtros extra de la galería (barra plegable del menú ⋮): periodo, partida, incidencia, solo con problema, solo sin
 * datos. `partida == ""` = «Sin partida». [activo] = hay alguno puesto (se avisa con «Filtro activo» si la barra de
 * filtros está plegada). La pestaña de etiqueta va aparte y convive con estos filtros.
 */
internal data class FiltrosGaleria(
    val periodo: String? = null,
    val partida: String? = null,
    val incidencia: String? = null,
    val soloProblema: Boolean = false,
    val soloSinDatos: Boolean = false,
) {
    val activo: Boolean get() = cuantos > 0
    val cuantos: Int get() = listOf(periodo, partida, incidencia).count { it != null } + (if (soloProblema) 1 else 0) + (if (soloSinDatos) 1 else 0)

    fun limpiar() = FiltrosGaleria()

    /**
     * Filtros que siguen existiendo en el proyecto (si se borró el periodo, la partida o la incidencia filtrada, ese
     * filtro se quita: si no, la galería quedaría vacía sin chip que lo explique).
     */
    fun validos(periodos: Collection<String>, partidas: Collection<String>, incidencias: Collection<String>) = copy(
        periodo = periodo?.takeIf { it in periodos },
        partida = partida?.takeIf { it == "" || it in partidas },
        incidencia = incidencia?.takeIf { it in incidencias },
    )

    fun aplica(f: GeoPhotoMeta, per: Periodo?): Boolean =
        (per == null || per.contiene(f.captureTimeMs)) &&
            (partida == null || (if (partida == "") f.partida.isNullOrBlank() else f.partida == partida)) &&
            (incidencia == null || f.incidenciaId == incidencia) &&
            (!soloProblema || f.incidenciaId != null) &&
            (!soloSinDatos || f.sinDatos)
}

/**
 * Fotos de la galería: pestaña de etiqueta ([pestana] null = «Todo»; sin distinguir mayúsculas ni acentos) y filtros
 * extra, de la MÁS RECIENTE a la más antigua (por la fecha de la foto, editada o no; a igual fecha, la de N° mayor).
 * El visor recorre exactamente esta lista.
 */
internal fun fotosGaleria(db: ProyectoDb, pestana: String?, filtros: FiltrosGaleria): List<GeoPhotoMeta> {
    val per = db.proyecto.periodos.firstOrNull { it.id == filtros.periodo }
    return db.fotos.filter { f -> (pestana == null || Etiquetas.tiene(f.etiquetas, pestana)) && filtros.aplica(f, per) }
        .sortedWith(GeoExport.CRONOLOGICO.reversed())
}

/** Cuántas fotos hay en cada pestaña (con los filtros extra aplicados): «Todo» = null. */
internal fun contadoresPestanas(db: ProyectoDb, pestanas: List<String>, filtros: FiltrosGaleria): Map<String?, Int> {
    val per = db.proyecto.periodos.firstOrNull { it.id == filtros.periodo }
    val base = db.fotos.filter { filtros.aplica(it, per) }
    return mapOf<String?, Int>(null to base.size) + pestanas.associateWith { e -> base.count { Etiquetas.tiene(it.etiquetas, e) } }
}

/** Pestaña guardada que sigue siendo válida (etiqueta activa del proyecto); si no, «Todo» (null). */
internal fun pestanaValida(guardada: String?, etiquetas: List<Etiqueta>): String? =
    guardada?.let { Etiquetas.buscar(Etiquetas.activas(etiquetas), it)?.nombre }

/** Encabezado de mes de la cuadrícula («Diciembre 2026»), en la zona horaria de la foto. */
internal fun mesDe(f: GeoPhotoMeta): String {
    val d = java.time.Instant.ofEpochMilli(f.captureTimeMs).atZone(runCatching { java.time.ZoneId.of(f.timeZoneId) }.getOrDefault(java.time.ZoneId.systemDefault()))
    val mes = d.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale.forLanguageTag("es"))
    return mes.replaceFirstChar { it.titlecase(java.util.Locale.forLanguageTag("es")) } + " " + d.year
}

/** Agrupa la lista (ya ordenada) por mes, conservando el orden. */
internal fun porMes(fotos: List<GeoPhotoMeta>): List<Pair<String, List<GeoPhotoMeta>>> {
    val out = ArrayList<Pair<String, MutableList<GeoPhotoMeta>>>()
    for (f in fotos) {
        val m = mesDe(f)
        if (out.isEmpty() || out.last().first != m) out.add(m to mutableListOf())
        out.last().second.add(f)
    }
    return out
}

/**
 * Orden y filtro con los que se abrió el visor desde la cuadrícula (en memoria): el visor pasa de foto en foto en el
 * mismo orden. Si se perdió (proceso reiniciado) o la foto ya no está, el visor usa todas las fotos del proyecto.
 */
internal object VisorOrden {
    @Volatile private var ultimo: Pair<String, List<String>>? = null

    fun fijar(pid: String, ids: List<String>) { ultimo = pid to ids }

    fun ids(pid: String, fid: String, todas: List<GeoPhotoMeta>): List<String> {
        val existentes = todas.map { it.id }.toSet()
        val u = ultimo?.takeIf { it.first == pid }?.second?.filter { it in existentes }
        return if (u != null && fid in u) u else todas.sortedWith(GeoExport.CRONOLOGICO.reversed()).map { it.id }
    }
}

/**
 * Pellizco con dos dedos sobre la lista (pasada Initial: se ve antes que el scroll y los toques de las miniaturas).
 * Con un dedo no hace nada (scroll, toque y toque largo siguen igual); con dos consume el movimiento, así la lista
 * no se desplaza ni salta el toque largo mientras se hace zoom.
 */
internal fun Modifier.pellizcoColumnas(onPinch: (zoom: Float, centroid: Offset) -> Unit, onEnd: () -> Unit): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var pinching = false
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                if (ev.changes.none { it.pressed }) break
                if (ev.changes.count { it.pressed } >= 2) {
                    pinching = true
                    val z = ev.calculateZoom()
                    if (z != 1f) onPinch(z, ev.calculateCentroid(useCurrent = true))
                }
                if (pinching) ev.changes.forEach { it.consume() }
            }
            if (pinching) onEnd()
        }
    }
