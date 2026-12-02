package com.scannerpromax.ui.geo

import com.scannerpromax.geo.CropHandle
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.GeoSettings
import com.scannerpromax.geo.Incidencia
import com.scannerpromax.geo.Proyecto
import com.scannerpromax.geo.ProyectoDb
import com.scannerpromax.geo.Recorte
import com.scannerpromax.geo.TipoIncidencia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lógica de las carpetas de obra en Inicio, de «Tomar foto» sin preguntar y de la pantalla del lote (JVM puro). */
class GeoHomeLogicTest {
    private fun foto(id: String, t: Long, sinDatos: Boolean = false, ref: String = "", lote: String? = null) =
        GeoPhotoMeta(id = id, captureTimeMs = t, timeZoneId = "UTC", tzOffsetMinutes = 0, sinDatos = sinDatos, ref = ref, loteId = lote)

    private fun db(id: String, nombre: String = id, creado: Long = 0L, usado: Long = 0L, archivado: Boolean = false, fotos: List<GeoPhotoMeta> = emptyList(), incs: List<Incidencia> = emptyList()) =
        ProyectoDb(Proyecto(id, nombre, creadoMs = creado, usadoMs = usado, archivado = archivado), fotos = fotos, incidencias = incs)

    @Test fun carpetasOrdenadasPorActividadSinArchivadas() {
        val a = db("A", "Proyecto A", creado = 100)
        val b = db("B", "Proyecto Z", creado = 50, fotos = listOf(foto("f1", 500, sinDatos = true), foto("f2", 400)))
        val c = db("C", "Archivado", creado = 900, archivado = true)
        val d = db("D", "Usado hace poco", creado = 10, usado = 700, incs = listOf(Incidencia("I", 1, TipoIncidencia.LLUVIA, inicioMs = 0)))
        val obras = homeObras(listOf(a, b, c, d), GeoSettings(proyectoActivo = "D"))
        assertEquals(listOf("D", "B", "A"), obras.map { it.id })
        val z = obras.first { it.id == "B" }
        assertEquals("Proyecto Z", z.nombre); assertEquals(2, z.fotos); assertEquals(1, z.sinDatos)
        assertTrue(obras.first().ultimo)
        assertEquals(1, obras.first().incidenciasAbiertas)
        assertEquals("2 fotos", obraSubtitle(z))
        assertEquals("0 fotos · 1 incidencia abierta", obraSubtitle(obras.first()))
        assertTrue(homeObras(emptyList(), GeoSettings()).isEmpty())
    }

    @Test fun tomarFotoVaDirectoSinPreguntar() {
        val a = db("A"); val b = db("B"); val arch = db("X", archivado = true)
        // último usado (activo) → directo
        assertEquals(TakePhotoTarget.Direct("B"), takePhotoTarget(listOf(a, b), GeoSettings(proyectoActivo = "B")))
        // único activo (aunque no se usara) → directo
        assertEquals(TakePhotoTarget.Direct("A"), takePhotoTarget(listOf(a, arch), GeoSettings(proyectoActivo = "X")))
        // ninguno (o solo archivados) → proyecto nuevo rápido
        assertEquals(TakePhotoTarget.CreateQuick, takePhotoTarget(emptyList(), GeoSettings()))
        assertEquals(TakePhotoTarget.CreateQuick, takePhotoTarget(listOf(arch), GeoSettings(proyectoActivo = "X")))
        // varios y el último usado ya no existe → elegir una vez
        assertEquals(TakePhotoTarget.Pick, takePhotoTarget(listOf(a, b), GeoSettings(proyectoActivo = "borrado")))
        assertEquals(TakePhotoTarget.Pick, takePhotoTarget(listOf(a, b), GeoSettings()))
    }

    @Test fun sugerenciasDeDescripcion() {
        val fotos = listOf(
            foto("1", 100, ref = "Encofrado de muro"), foto("2", 300, ref = "Vaciado de losa"),
            foto("3", 200, ref = "vaciado de losa"), foto("4", 400, ref = "Pendiente", sinDatos = true), foto("5", 50, ref = " "),
        )
        assertEquals(listOf("Limpieza", "Vaciado de losa", "Encofrado de muro"), descripcionSugerencias(listOf("Limpieza", " "), fotos))
        assertEquals(listOf("Limpieza"), descripcionSugerencias(listOf("Limpieza"), fotos, max = 1))
    }

    @Test fun ultimosLotes() {
        val fotos = listOf(foto("1", 100, lote = "L1"), foto("2", 300, lote = "L2"), foto("3", 120, lote = "L1"), foto("4", 500))
        assertEquals(listOf("L2", "L1"), recentLotes(fotos).map { it.first })
        assertEquals(2, recentLotes(fotos)[1].second.size)
    }

    @Test fun arrastreDelRecuadro() {
        val r = Recorte(0.2f, 0.3f, 0.8f, 0.6f)
        assertEquals(CropDrag.Corner(CropHandle.TOP_LEFT), cropDragTarget(r, 0.21f, 0.31f, 0.05f, 0.05f))
        assertEquals(CropDrag.Corner(CropHandle.BOTTOM_RIGHT), cropDragTarget(r, 0.83f, 0.62f, 0.05f, 0.05f))
        assertEquals(CropDrag.Move, cropDragTarget(r, 0.5f, 0.45f, 0.05f, 0.05f))
        assertNull(cropDragTarget(r, 0.05f, 0.9f, 0.05f, 0.05f))
    }
}
