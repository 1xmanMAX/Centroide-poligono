package com.scannerpromax.geo

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Cómo cambiar la fecha y hora de una o varias fotos («Editar fecha y hora» / «Ajustar fecha y hora»). Siempre en la
 * zona horaria del dispositivo.
 */
sealed interface AjusteFecha {
    /**
     * Una foto: fecha y hora elegidas (DatePicker + TimePicker, al minuto). Se conservan los segundos y milisegundos
     * que tenía la foto (así no se pierde el orden de las fotos tomadas en el mismo minuto).
     */
    data class Fijar(val fecha: LocalDateTime) : AjusteFecha

    /** La MISMA fecha (día) para todas, cada una con su hora. */
    data class MismaFecha(val fecha: LocalDate) : AjusteFecha

    /** Desplazar todas ±días/horas/minutos (el reloj del teléfono estaba mal). */
    data class Desplazar(val dias: Long = 0, val horas: Long = 0, val minutos: Long = 0) : AjusteFecha {
        val vacio: Boolean get() = dias == 0L && horas == 0L && minutos == 0L
    }
}

/**
 * Edición NO destructiva de la fecha y hora de una foto (sin Android: probada en la JVM). La fecha elegida pasa a ser
 * la de la foto ([GeoPhotoMeta.captureTimeMs]: sello, EXIF, periodo, orden, índices) y la de captura real se guarda
 * aparte ([GeoPhotoMeta.fechaRealMs]) para que nunca se oculte que se editó. El original y la hora GNSS no cambian.
 */
object FechaEdit {
    /** Nueva hora (ms UTC) de [m] con [ajuste], en la zona [zone]. */
    fun nuevaHora(m: GeoPhotoMeta, ajuste: AjusteFecha, zone: ZoneId = ZoneId.systemDefault()): Long {
        val cur = Instant.ofEpochMilli(m.captureTimeMs)
        return when (ajuste) {
            is AjusteFecha.Fijar -> {
                val keep = cur.atZone(zoneOf(m)).let { it.second * 1000L + it.nano / 1_000_000 }
                ajuste.fecha.withSecond(0).withNano(0).atZone(zone).toInstant().toEpochMilli() + keep
            }
            is AjusteFecha.MismaFecha -> {
                // la hora que se VE en la foto (su zona), con el día nuevo, en la zona del dispositivo
                val t = cur.atZone(zoneOf(m)).toLocalTime()
                LocalDateTime.of(ajuste.fecha, t).atZone(zone).toInstant().toEpochMilli()
            }
            is AjusteFecha.Desplazar ->
                ZonedDateTime.ofInstant(cur, zone).plusDays(ajuste.dias).plusHours(ajuste.horas).plusMinutes(ajuste.minutos)
                    .toInstant().toEpochMilli()
        }
    }

    /**
     * [m] con la fecha [nuevoMs] (zona [zone]): la primera edición guarda la fecha real; las siguientes la conservan.
     * Volver exactamente a la fecha real = restaurar (deja de contar como editada).
     */
    fun aplicar(m: GeoPhotoMeta, nuevoMs: Long, zone: ZoneId = ZoneId.systemDefault(), ahoraMs: Long = System.currentTimeMillis()): GeoPhotoMeta {
        if (nuevoMs == m.capturaRealMs && zone.id == m.capturaRealZona) return restaurar(m)
        if (nuevoMs == m.captureTimeMs && zone.id == m.timeZoneId) return m
        return m.copy(
            captureTimeMs = nuevoMs,
            timeZoneId = zone.id,
            tzOffsetMinutes = offsetMin(nuevoMs, zone),
            fechaRealMs = m.capturaRealMs,
            fechaRealZona = m.capturaRealZona,
            fechaRealOffsetMin = m.capturaRealOffsetMin,
            fechaEditadaEnMs = ahoraMs,
        )
    }

    /** [m] con [ajuste] aplicado. */
    fun ajustar(m: GeoPhotoMeta, ajuste: AjusteFecha, zone: ZoneId = ZoneId.systemDefault(), ahoraMs: Long = System.currentTimeMillis()): GeoPhotoMeta =
        aplicar(m, nuevaHora(m, ajuste, zone), zone, ahoraMs)

    /** «Restaurar fecha original»: vuelve a la fecha de captura real. */
    fun restaurar(m: GeoPhotoMeta): GeoPhotoMeta = m.comoCapturada()

    fun offsetMin(ms: Long, zone: ZoneId): Int = zone.rules.getOffset(Instant.ofEpochMilli(ms)).totalSeconds / 60

    private fun zoneOf(m: GeoPhotoMeta): ZoneId = runCatching { ZoneId.of(m.timeZoneId) }.getOrDefault(ZoneId.systemDefault())

    /** Vista previa «antes → después» (texto del sello) de [m] con [ajuste]. */
    fun vistaPrevia(m: GeoPhotoMeta, ajuste: AjusteFecha, zone: ZoneId = ZoneId.systemDefault()): Pair<String, String> {
        val n = nuevaHora(m, ajuste, zone)
        return StampRenderer.dateTimeText(m.captureTimeMs, m.timeZoneId) to StampRenderer.dateTimeText(n, zone.id)
    }

    /**
     * Inicio y fin de las incidencias que DEPENDEN de fotos cuya fecha cambió (de [antes] a [despues]): el inicio
     * se tomó de la primera foto (INICIO, o cualquiera si no hay de INICIO) y el fin de la última foto FIN al guardar
     * el lote; si siguen coincidiendo con esas fotos, se recalculan con las fechas nuevas. Las fechas puestas a mano
     * (no coinciden con ninguna foto) no se tocan.
     */
    fun recalcularIncidencias(incs: List<Incidencia>, antes: List<GeoPhotoMeta>, despues: List<GeoPhotoMeta>): List<Incidencia> {
        val prev = antes.associate { it.id to it.captureTimeMs }
        val cambiadas = despues.filter { prev[it.id] != null && prev[it.id] != it.captureTimeMs }.map { it.id }.toSet()
        if (cambiadas.isEmpty()) return incs
        fun inicioDe(fs: List<GeoPhotoMeta>) = fs.filter { it.fase == FaseIncidencia.INICIO }.ifEmpty { fs }.minOfOrNull { it.captureTimeMs }
        fun finDe(fs: List<GeoPhotoMeta>) = fs.filter { it.fase == FaseIncidencia.FIN }.maxOfOrNull { it.captureTimeMs }
        return incs.map { i ->
            val fa = antes.filter { it.incidenciaId == i.id }
            if (fa.none { it.id in cambiadas }) return@map i
            val fd = despues.filter { it.incidenciaId == i.id }
            var ini = i.inicioMs
            if (inicioDe(fa) == i.inicioMs) inicioDe(fd)?.let { ini = it }
            var fin = i.finMs
            if (fin != null && finDe(fa) == fin) finDe(fd)?.let { fin = it }
            if (fin != null && fin < ini) fin = ini
            if (ini == i.inicioMs && fin == i.finMs) i else i.copy(inicioMs = ini, finMs = fin)
        }
    }

    /**
     * Periodos del proyecto tras cambiar fechas a [fechasMs]: si el proyecto trabaja por MESES (sus periodos son los
     * mensuales automáticos) y una fecha nueva cae en un mes sin periodo, se añade ese mes (la foto no queda fuera de
     * toda valorización). Con periodos a medida no se inventa ninguno.
     */
    fun periodosCon(p: Proyecto, fechasMs: Collection<Long>, zone: ZoneId = ZoneId.systemDefault(), nombreMes: (YearMonth) -> String): List<Periodo> {
        if (p.periodos.isEmpty() || p.periodos.any { !it.id.startsWith("M") }) return p.periodos
        var out = p.periodos
        for (ms in fechasMs) {
            if (out.any { it.contiene(ms, zone) }) continue
            val ym = YearMonth.from(Instant.ofEpochMilli(ms).atZone(zone))
            val id = "M$ym"
            if (out.none { it.id == id }) out = (out + Periodo(id, nombreMes(ym), ym.atDay(1).toEpochDay(), ym.atEndOfMonth().toEpochDay())).sortedBy { it.desdeDia }
        }
        return out
    }

    /** Periodo (valorización) en el que cae la foto, o null. */
    fun periodoDe(p: Proyecto, m: GeoPhotoMeta, zone: ZoneId = ZoneId.systemDefault()): Periodo? =
        p.periodos.firstOrNull { it.contiene(m.captureTimeMs, zone) }
}
