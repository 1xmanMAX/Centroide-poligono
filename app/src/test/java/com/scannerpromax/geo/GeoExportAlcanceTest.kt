package com.scannerpromax.geo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipFile

/**
 * Exportación por ALCANCE (JVM pura): lista explícita de fotos (solo esas e incidencias con alguna foto en la
 * selección, manifiesto con `alcance: seleccion` y los ids), por etiqueta, carpetas `con_sello/`/`sin_sello/` (antes
 * «Con etiqueta/»: confundía con las etiquetas), estimación de tamaño, nombre del ZIP y opciones recordadas (nunca
 * «Seleccionadas»).
 */
class GeoExportAlcanceTest {
    @get:Rule val tmp = TemporaryFolder()

    private val lima: ZoneId = ZoneId.of("America/Lima")
    // 2026-11-03 12:00 Lima
    private val t0 = LocalDate.of(2026, 11, 3).atTime(12, 0).atZone(lima).toInstant().toEpochMilli()
    private val dia = 86_400_000L

    private val inc1 = Incidencia("I1", 1, TipoIncidencia.LLUVIA, descripcion = "Lluvia", inicioMs = t0, finMs = t0 + 2 * dia)
    private val inc2 = Incidencia("I2", 2, TipoIncidencia.FALTA_MATERIAL, descripcion = "Sin cemento", inicioMs = t0 + dia, finMs = t0 + 3 * dia)

    private fun foto(n: Int, offsetDias: Int, etiquetas: List<String> = emptyList(), inc: Incidencia? = null) = GeoPhotoMeta(
        id = "F$n", proyectoId = "P", numero = n, captureTimeMs = t0 + offsetDias * dia + n * 60_000L, timeZoneId = "America/Lima",
        tzOffsetMinutes = -300, ref = "Foto $n", etiquetas = etiquetas, incidenciaId = inc?.id, fase = inc?.let { FaseIncidencia.INICIO },
    )

    private val db = ProyectoDb(
        proyecto = Proyecto("P", "Obra Jr. Lima", etiquetas = listOf(Etiqueta("MovTierras"), Etiqueta("Zanjas"))),
        fotos = listOf(
            foto(1, 0, listOf("MovTierras")),
            foto(2, 0, inc = inc1),
            foto(3, 1, listOf("Zanjas")),
            foto(4, 2, listOf("movtierras"), inc = inc2),
            foto(5, 20),
        ),
        incidencias = listOf(inc1, inc2),
    )

    /** Escribe el ZIP con archivos falsos (bytes) y devuelve (filas, nombres de entradas, manifiesto). */
    private fun zip(alcance: AlcanceExport, variant: ExportVariant = ExportVariant.BOTH): Triple<List<IndexRow>, List<String>, JsonObject> {
        val dir = tmp.newFolder()
        fun f(m: GeoPhotoMeta, s: String) = File(dir, "${m.id}_$s.jpg").apply { if (!isFile) writeBytes(ByteArray(100 + m.numero) { 7 }) }
        val out = File(dir, "x.zip")
        val rows = out.outputStream().use { o ->
            GeoExport.writeZip(db, alcance, variant, o, { f(it, "s") }, { f(it, "o") }, zone = lima, nowMs = t0 + 30 * dia)
        }
        ZipFile(out).use { z ->
            val names = z.entries().toList().map { it.name }
            val man = names.first { it.endsWith("manifiesto.json") }
            return Triple(rows, names, Json.parseToJsonElement(String(z.getInputStream(z.getEntry(man)).readBytes(), Charsets.UTF_8)) as JsonObject)
        }
    }

    private fun JsonObject.str(k: String) = this[k]!!.jsonPrimitive.content

    @Test fun exportarListaDeIdsSoloEsasFotosEIncidenciasRelacionadas() {
        val (rows, names, man) = zip(AlcanceExport.Seleccion(listOf("F4", "F1")))
        assertEquals(listOf("F1", "F4"), rows.map { it.meta.id }) // orden cronológico
        // solo las fotos elegidas (dos copias cada una) en con_sello/ y sin_sello/
        val jpgs = names.filter { it.endsWith(".jpg") }
        assertEquals(4, jpgs.size)
        assertTrue(jpgs.none { "F0002" in it || "F0003" in it || "F0005" in it })
        // incidencias: solo INC-002 (la foto F4 está en ella); INC-001 se solapa pero no tiene fotos en la selección
        val incs = (man["incidencias"] as JsonArray).map { (it as JsonObject).str("id") }
        assertEquals(listOf("INC-002"), incs)
        val alcance = man["alcance"] as JsonObject
        assertEquals("seleccion", alcance.str("tipo"))
        assertEquals(listOf("F4", "F1"), (alcance["fotos_ids"] as JsonArray).map { it.jsonPrimitive.content })
        assertEquals(listOf("F0001", "F0004"), (alcance["fotos_codigos"] as JsonArray).map { it.jsonPrimitive.content })
        assertTrue(alcance.str("incidencias_incluidas").contains("alguna foto"))
        // periodo = días que abarcan las fotos elegidas
        val periodo = man["periodo"] as JsonObject
        assertEquals("2026-11-03", periodo.str("desde")); assertEquals("2026-11-05", periodo.str("hasta"))
        assertEquals("2", man.str("schema_version"))
        // carpeta raíz con el nombre del alcance
        assertTrue(names.first().startsWith("Obra Jr. Lima - Selección de 2 fotos/"))
    }

    @Test fun seleccionVaciaOConIdsInexistentesNoExportaNada() {
        val (rows, names, man) = zip(AlcanceExport.Seleccion(listOf("NO-EXISTE")))
        assertTrue(rows.isEmpty())
        assertTrue(names.none { it.endsWith(".jpg") })
        assertTrue((man["incidencias"] as JsonArray).isEmpty())
        assertTrue(GeoExport.photosOf(db, AlcanceExport.Seleccion(emptyList())).isEmpty())
    }

    @Test fun exportarPorEtiqueta() {
        val (rows, _, man) = zip(AlcanceExport.PorEtiquetas(listOf("MovTierras")))
        // «movtierras» (minúsculas) cuenta como la misma etiqueta
        assertEquals(listOf("F1", "F4"), rows.map { it.meta.id })
        assertEquals(listOf("INC-002"), (man["incidencias"] as JsonArray).map { (it as JsonObject).str("id") })
        val a = man["alcance"] as JsonObject
        assertEquals("etiqueta", a.str("tipo"))
        assertEquals(listOf("MovTierras"), (a["etiquetas"] as JsonArray).map { it.jsonPrimitive.content })
        // varias etiquetas = unión
        assertEquals(listOf("F1", "F3", "F4"), GeoExport.photosOf(db, AlcanceExport.PorEtiquetas(listOf("MovTierras", "Zanjas")), lima).map { it.id })
    }

    @Test fun periodoYTodoMantienenElCriterioDeSolape() {
        val nov = ExportRange("Nov 3–4", LocalDate.of(2026, 11, 3).toEpochDay(), LocalDate.of(2026, 11, 4).toEpochDay())
        val fotos = GeoExport.photosOf(db, AlcanceExport.Periodo(nov), lima)
        assertEquals(listOf("F1", "F2", "F3"), fotos.map { it.id })
        // INC-002 empieza el 4: se solapa aunque su foto (día 5) no entre
        assertEquals(listOf("I1", "I2"), GeoExport.incidentsOf(db, AlcanceExport.Periodo(nov), fotos, lima).map { it.id })
        assertEquals(5, GeoExport.photosOf(db, AlcanceExport.Todo, lima).size)
        assertEquals(TipoAlcance.TODO, AlcanceExport.Periodo(ExportRange.ALL).tipo)
    }

    @Test fun carpetasConSelloYSinSello() {
        val (_, names, man) = zip(AlcanceExport.Todo)
        val root = names.first().substringBefore("/") + "/"
        assertTrue(names.toString(), names.contains(root + "con_sello/Fotos/Sin partida/20261103_F0001.jpg"))
        assertTrue(names.toString(), names.contains(root + "sin_sello/Fotos/Sin partida/20261103_F0001.jpg"))
        assertTrue(names.any { it.startsWith(root + "con_sello/Incidencias/INC-001 Lluvia") })
        assertTrue(names.none { "etiqueta" in it.lowercase() })
        assertEquals("ambas", man.str("copias"))
        val f1 = (man["fotos"] as JsonArray).map { it as JsonObject }.first { it.str("id") == "F1" }
        val arch = f1["archivos"] as JsonObject
        assertEquals("con_sello/Fotos/Sin partida/20261103_F0001.jpg", arch.str("con_sello"))
        assertEquals("sin_sello/Fotos/Sin partida/20261103_F0001.jpg", arch.str("sin_sello"))
        assertFalse(arch.containsKey("con_etiqueta"))
        assertTrue((f1["compresion"] as JsonObject).containsKey("con_sello"))
        // una sola variante: sin carpeta de variante
        val (_, solo, man2) = zip(AlcanceExport.Todo, ExportVariant.STAMPED)
        assertTrue(solo.none { "/con_sello/" in it || "/sin_sello/" in it })
        assertEquals("con_sello", man2.str("copias"))
        assertEquals("Con sello", ExportVariant.STAMPED.label)
        assertEquals("Sin sello", ExportVariant.ORIGINAL.label)
    }

    @Test fun leemeHablaDeSelloYDeLaSeleccion() {
        val p = db.proyecto
        val r = ExportRange("Selección de 2 fotos", 0, 1)
        val txt = GeoManifest.readmeForAi(p, r, ExportVariant.BOTH, 2, 1, true, t0, alcance = AlcanceExport.Seleccion(listOf("F1", "F4")))
        assertTrue(txt.contains("`con_sello/…` y `sin_sello/…`"))
        assertTrue(txt.contains("selección manual de fotos"))
        assertTrue(txt.contains("con_sello / sin_sello / para_ia"))
        assertFalse(txt.contains("con_etiqueta"))
        assertFalse(txt.contains("Con etiqueta"))
    }

    // ------------------------------------------------------------------ estimación de tamaño

    @Test fun estimacionDeTamano() {
        // 4000×3000 (12 MP) a JPEG 100 ≈ 9 MB
        val f = FuenteCopia(9_000_000, 4000, 3000)
        val hd = EstimacionTamano.copia(f, CompresionExport.HD)
        // 2560×1920 ≈ 4,9 MP × 0,45 B/px ≈ 2,2 MB
        assertEquals(2560.0 * 1920 * EstimacionTamano.BPP_HD, hd.toDouble(), 2.0)
        val est = EstimacionTamano.copia(f, CompresionExport.ESTANDAR)
        assertEquals(1280.0 * 960 * EstimacionTamano.BPP_ESTANDAR, est.toDouble(), 2.0)
        assertTrue(est < hd)
        assertEquals(9_000_000, EstimacionTamano.copia(f, CompresionExport.ORIGINAL))
        // foto pequeña ya ligera: nunca más que el archivo de la app
        val chica = FuenteCopia(50_000, 800, 600)
        assertTrue(EstimacionTamano.copia(chica, CompresionExport.HD) <= 50_000)
        // dimensiones desconocidas: proporción del archivo
        assertTrue(EstimacionTamano.copia(FuenteCopia(1_000_000), CompresionExport.HD) in 1..999_999)

        val copias = listOf(f to f, f to null, null to f)
        val (antesAmbas, despuesAmbas) = EstimacionTamano.total(copias, ExportVariant.BOTH, CompresionExport.HD, paraIa = false)
        assertEquals(4 * 9_000_000L, antesAmbas)
        assertEquals(4 * hd, despuesAmbas)
        val (antesSello, _) = EstimacionTamano.total(copias, ExportVariant.STAMPED, CompresionExport.HD, paraIa = false)
        assertEquals(2 * 9_000_000L, antesSello)
        // para_ia/ suma algo (no existe «antes»)
        val (a2, d2) = EstimacionTamano.total(copias, ExportVariant.BOTH, CompresionExport.HD, paraIa = true)
        assertEquals(antesAmbas, a2); assertTrue(d2 > despuesAmbas)
        // Original sin IA: mismo tamaño → un solo número
        assertEquals("~34 MB", EstimacionTamano.texto(EstimacionTamano.total(copias, ExportVariant.BOTH, CompresionExport.ORIGINAL, false)))
        assertEquals("~8,4 MB · ahorra ~26 MB (−75 %)", EstimacionTamano.texto(antesAmbas to despuesAmbas))
        // mayor o igual (p. ej. copias para IA con Original): solo el resultado, sin flecha que suba
        assertEquals("~4,8 MB", EstimacionTamano.texto(4_194_304L to 5_033_165L))
    }

    // ------------------------------------------------------------------ nombre del ZIP

    @Test fun nombreDelZip() {
        val p = db.proyecto
        val hoy = LocalDate.of(2026, 12, 5)
        assertEquals("Obra Jr. Lima - Noviembre 2026", GeoExport.nombreZipPorDefecto(p, AlcanceExport.Periodo(ExportRange("Noviembre 2026", 1, 2)), hoy))
        assertEquals("Obra Jr. Lima - Selección de 3 fotos - 2026-12-05", GeoExport.nombreZipPorDefecto(p, AlcanceExport.Seleccion(listOf("a", "b", "c")), hoy))
        assertEquals("Obra Jr. Lima - Todo - 2026-12-05", GeoExport.nombreZipPorDefecto(p, AlcanceExport.Todo, hoy))
        assertEquals("Panel nov.zip", GeoExport.archivoZip("Panel nov.zip", "x"))
        assertEquals("a-b.zip", GeoExport.archivoZip("a/b", "x"))
        assertEquals("defecto.zip", GeoExport.archivoZip("   ", "defecto"))
    }

    // ------------------------------------------------------------------ opciones recordadas

    @Test fun recuerdaSelloCalidadEIaPeroNoSeleccionadas() {
        val s0 = GeoSettings()
        // por defecto: Ambas, HD, IA, periodo
        assertEquals(OpcionesExport(TipoAlcance.PERIODO, ExportVariant.BOTH, CompresionExport.HD, true), OpcionesExport.iniciales(s0, 0, true, true))
        // con selección: «Seleccionadas» preseleccionado
        assertEquals(TipoAlcance.SELECCION, OpcionesExport.iniciales(s0, 3, true, true).alcance)

        val elegidas = OpcionesExport(TipoAlcance.SELECCION, ExportVariant.STAMPED, CompresionExport.ESTANDAR, false)
        val s1 = OpcionesExport.recordar(s0, elegidas)
        assertEquals(ExportVariant.STAMPED, s1.selloExport)
        assertEquals(CompresionExport.ESTANDAR, s1.compresionExport)
        assertFalse(s1.paraIaExport)
        assertEquals(TipoAlcance.PERIODO, s1.alcanceExport) // «Seleccionadas» no se recuerda
        // al volver a abrir sin selección: sello/calidad/IA recordados, alcance NO es «Seleccionadas»
        val again = OpcionesExport.iniciales(s1, 0, true, true)
        assertEquals(OpcionesExport(TipoAlcance.PERIODO, ExportVariant.STAMPED, CompresionExport.ESTANDAR, false), again)

        // por etiqueta sí se recuerda; si el proyecto no tiene etiquetas, vuelve a periodo (o Todo sin periodos)
        val s2 = OpcionesExport.recordar(s1, again.copy(alcance = TipoAlcance.ETIQUETA))
        assertEquals(TipoAlcance.ETIQUETA, OpcionesExport.iniciales(s2, 0, true, true).alcance)
        assertEquals(TipoAlcance.PERIODO, OpcionesExport.iniciales(s2, 0, true, false).alcance)
        assertEquals(TipoAlcance.TODO, OpcionesExport.iniciales(s2, 0, false, false).alcance)

        // sobrevive a la serialización de los ajustes (SharedPreferences en JSON)
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val back = json.decodeFromString(GeoSettings.serializer(), json.encodeToString(GeoSettings.serializer(), s2))
        assertEquals(s2, back)
        // ajustes antiguos sin estos campos: valores por defecto
        val viejo = json.decodeFromString(GeoSettings.serializer(), """{"compresionExport":"ESTANDAR"}""")
        assertEquals(ExportVariant.BOTH, viejo.selloExport); assertTrue(viejo.paraIaExport); assertEquals(TipoAlcance.PERIODO, viejo.alcanceExport)
        assertNull(GeoSettings().proyectoActivo)
    }
}
