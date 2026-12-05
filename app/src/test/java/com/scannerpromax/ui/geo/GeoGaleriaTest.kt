package com.scannerpromax.ui.geo

import com.scannerpromax.geo.DatosLote
import com.scannerpromax.geo.Etiqueta
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.Periodo
import com.scannerpromax.geo.Proyecto
import com.scannerpromax.geo.ProyectoDb
import com.scannerpromax.ui.camera.FlashSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Galería de la obra: columnas y pellizco, filtros, pestañas, orden, visor y cámara sencilla (lógica pura). */
class GeoGaleriaTest {
    @Test fun columnasDentroDeLimites() {
        assertEquals(3, GaleriaColumnas.clamp(1))
        assertEquals(9, GaleriaColumnas.clamp(40))
        assertEquals(4, GaleriaColumnas.clamp(GaleriaColumnas.DEFECTO))
        assertEquals(4, com.scannerpromax.geo.GeoSettings().columnasGaleria) // por defecto 4
        assertEquals(3, PinchColumnas(0).columnas) // un ajuste guardado fuera de rango se corrige
    }

    @Test fun pellizcoCambiaColumnasPasoAPaso() {
        val p = PinchColumnas(4)
        assertFalse(p.pellizco(1.1f)); assertEquals(4, p.columnas); assertEquals(1.1f, p.escala, 1e-4f)
        assertTrue(p.pellizco(1.2f)) // 1,32 ≥ 1,3: abrir los dedos = una columna menos (miniaturas más grandes)
        assertEquals(3, p.columnas); assertEquals(1f, p.escala, 1e-4f)
        // ya en el mínimo: solo cede un poco (goma) y no baja de 3
        assertFalse(p.pellizco(2f)); assertEquals(3, p.columnas); assertEquals(PinchColumnas.GOMA, p.escala, 1e-4f)
        p.soltar(); assertEquals(1f, p.escala, 1e-4f)
        // juntar los dedos = más columnas, hasta 9
        repeat(20) { p.pellizco(0.7f) }
        assertEquals(9, p.columnas)
        assertFalse(p.pellizco(Float.NaN)); assertFalse(p.pellizco(0f))
        p.fijar(12); assertEquals(9, p.columnas)
    }

    @Test fun filtroActivoYCuantos() {
        val f = FiltrosGaleria()
        assertFalse(f.activo); assertEquals(0, f.cuantos)
        val g = f.copy(periodo = "R1", soloSinDatos = true)
        assertTrue(g.activo); assertEquals(2, g.cuantos)
        assertFalse(g.limpiar().activo)
        // un filtro de algo que ya no existe se quita (si no, la galería quedaría vacía sin explicación)
        val h = FiltrosGaleria(periodo = "borrado", partida = "", incidencia = "I9").validos(listOf("R1"), listOf("02.01"), listOf("I1"))
        assertNull(h.periodo); assertEquals("", h.partida); assertNull(h.incidencia); assertTrue(h.activo)
    }

    private val zone = ZoneId.of("America/Lima")
    private fun ms(d: String, h: Int = 12) = LocalDate.parse(d).atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun foto(id: String, n: Int, t: Long, etqs: List<String> = emptyList(), inc: String? = null, sinDatos: Boolean = false) =
        GeoPhotoMeta(id = id, numero = n, captureTimeMs = t, timeZoneId = "America/Lima", tzOffsetMinutes = -300, etiquetas = etqs, incidenciaId = inc, sinDatos = sinDatos)

    private val db = ProyectoDb(
        Proyecto(
            "P1", "Obra", etiquetas = listOf(Etiqueta("MovTierras"), Etiqueta("Nivelación"), Etiqueta("Viejo", archivada = true)),
            periodos = listOf(Periodo("R11", "Noviembre", LocalDate.parse("2026-11-01").toEpochDay(), LocalDate.parse("2026-11-30").toEpochDay())),
        ),
        fotos = listOf(
            foto("a", 1, ms("2026-11-02"), listOf("movtierras")),
            foto("b", 2, ms("2026-12-01"), listOf("Nivelacion"), inc = "I1"),
            foto("c", 3, ms("2026-11-20"), listOf("MovTierras", "Viejo"), sinDatos = true),
            foto("d", 4, ms("2026-11-20"), emptyList()), // misma hora que c: N° mayor primero
        ),
    )

    @Test fun pestanaYFiltrosMasRecientePrimero() {
        assertEquals(listOf("b", "d", "c", "a"), fotosGaleria(db, null, FiltrosGaleria()).map { it.id })
        assertEquals(listOf("c", "a"), fotosGaleria(db, "MovTierras", FiltrosGaleria()).map { it.id })
        assertEquals(listOf("b"), fotosGaleria(db, "nivelación", FiltrosGaleria()).map { it.id })
        // la pestaña convive con los filtros extra
        assertEquals(listOf("c"), fotosGaleria(db, "MovTierras", FiltrosGaleria(soloSinDatos = true)).map { it.id })
        assertEquals(listOf("b"), fotosGaleria(db, null, FiltrosGaleria(soloProblema = true)).map { it.id })
        assertEquals(listOf("d", "c", "a"), fotosGaleria(db, null, FiltrosGaleria(periodo = "R11")).map { it.id })
        // las fotos con una etiqueta archivada siguen en «Todo»
        assertTrue(fotosGaleria(db, null, FiltrosGaleria()).any { it.id == "c" })
    }

    @Test fun contadoresYPestanaGuardada() {
        val c = contadoresPestanas(db, listOf("MovTierras", "Nivelación"), FiltrosGaleria())
        assertEquals(4, c[null]); assertEquals(2, c["MovTierras"]); assertEquals(1, c["Nivelación"])
        assertEquals("Nivelación", pestanaValida("nivelacion", db.proyecto.etiquetas))
        assertNull(pestanaValida("Viejo", db.proyecto.etiquetas)) // archivada → «Todo»
        assertNull(pestanaValida("Borrada", db.proyecto.etiquetas))
        assertNull(pestanaValida(null, db.proyecto.etiquetas))
    }

    @Test fun cabecerasPorMes() {
        val g = porMes(fotosGaleria(db, null, FiltrosGaleria()))
        assertEquals(listOf("Diciembre 2026", "Noviembre 2026"), g.map { it.first })
        assertEquals(listOf("d", "c", "a"), g[1].second.map { it.id })
    }

    @Test fun visorRecorreElMismoOrdenQueLaCuadricula() {
        val lista = fotosGaleria(db, "MovTierras", FiltrosGaleria())
        VisorOrden.fijar("P1", lista.map { it.id })
        assertEquals(listOf("c", "a"), VisorOrden.ids("P1", "a", db.fotos))
        // borrada una foto: se salta
        assertEquals(listOf("a"), VisorOrden.ids("P1", "a", db.fotos.filterNot { it.id == "c" }))
        // foto fuera del orden guardado (p. ej. desde Incidencias) u otro proyecto: todas, la más reciente primero
        assertEquals(listOf("b", "d", "c", "a"), VisorOrden.ids("P1", "b", db.fotos))
        assertEquals(listOf("b", "d", "c", "a"), VisorOrden.ids("P2", "a", db.fotos))
    }

    @Test fun camaraSencilla() {
        assertFalse(CamaraUi.mostrarSiguiente(0))
        assertTrue(CamaraUi.mostrarSiguiente(1))
        assertEquals("Siguiente (3)", CamaraUi.textoSiguiente(3))
        assertEquals(FlashSetting.ON, CamaraUi.siguienteFlash(FlashSetting.AUTO))
        assertEquals(FlashSetting.OFF, CamaraUi.siguienteFlash(FlashSetting.ON))
        assertEquals(FlashSetting.AUTO, CamaraUi.siguienteFlash(FlashSetting.OFF))
        assertEquals(FlashSetting.AUTO, CamaraUi.siguienteFlash(FlashSetting.TORCH))
        assertEquals(CamaraUi.NivelGps.ROJO, CamaraUi.nivelGps(false, true, 3f, true))
        assertEquals(CamaraUi.NivelGps.AMARILLO, CamaraUi.nivelGps(true, true, null, false))
        assertEquals(CamaraUi.NivelGps.VERDE, CamaraUi.nivelGps(true, true, 4f, true))
        assertEquals(CamaraUi.NivelGps.AMARILLO, CamaraUi.nivelGps(true, true, 25f, true))
        assertEquals(CamaraUi.NivelGps.ROJO, CamaraUi.nivelGps(true, true, 80f, true))
        assertEquals("±4 m", CamaraUi.textoGps(true, true, 4.2f, true))
        assertEquals("GPS…", CamaraUi.textoGps(true, true, null, false))
    }

    @Test fun loteEtiquetaYProblemaMarcadoDespues() {
        val st = BatchFormState(partida = null, problema = false, incidencia = null, fase = null)
        st.toggleEtiqueta("MovTierras"); st.toggleEtiqueta("Nivelación"); st.toggleEtiqueta("movtierras")
        assertEquals(listOf("Nivelación"), st.etiquetas())
        // por defecto todo normal; el interruptor «Hay un problema» del lote crea la incidencia (INICIO)
        assertNull(st.toDatos().problema)
        st.problema = true
        val d: DatosLote = st.toDatos()
        assertNotNull(d.problema); assertNull(d.problema!!.incidenciaId); assertEquals(FaseIncidencia.INICIO, d.problema!!.fase)
        assertEquals(listOf("Nivelación"), d.etiquetas)
    }
}
