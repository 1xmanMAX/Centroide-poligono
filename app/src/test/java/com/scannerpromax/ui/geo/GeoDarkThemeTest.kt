package com.scannerpromax.ui.geo

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.scannerpromax.BuildConfig
import com.scannerpromax.geo.CompresionExport
import com.scannerpromax.geo.ExportVariant
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.geo.TipoAlcance
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.geo.Incidencia
import com.scannerpromax.geo.Partida
import com.scannerpromax.geo.TipoIncidencia
import com.scannerpromax.ui.home.HomeActionBar
import com.scannerpromax.ui.home.homeTakePhotoAction
import com.scannerpromax.ui.theme.AccentPalette
import com.scannerpromax.ui.theme.EscanerTheme
import com.scannerpromax.ui.theme.LocalPerf
import com.scannerpromax.ui.theme.PerfConfig
import com.scannerpromax.ui.theme.ui
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.max
import kotlin.math.min

/**
 * Modo oscuro: los textos de Foto GPS (lista, tarjetas, formulario del lote, Normal/Problema, «Sin datos») se dibujan
 * con contraste ≥ 4,5:1 sobre su fondo (antes, los `Text` sin color salían NEGROS sobre negro/gris). Se mide en
 * píxeles: la vista se dibuja en un Bitmap y en el rectángulo de cada texto se compara el color más frecuente (fondo)
 * con el de mayor contraste (trazo). También: botón «Tomar foto» de Inicio solo en el canal libre.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1800dp-mdpi", application = Application::class)
class GeoDarkThemeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** Lo que se dibuja: se cambia sin volver a llamar a setContent (solo se puede una vez por test). */
    private data class Escena(val dark: Boolean, val accent: AccentPalette, val pureBlack: Boolean, val content: @Composable () -> Unit)
    private var escena: androidx.compose.runtime.MutableState<Escena>? = null

    private fun render(dark: Boolean, accent: AccentPalette = AccentPalette.DEFAULT, pureBlack: Boolean = false, content: @Composable () -> Unit): Bitmap {
        val nueva = Escena(dark, accent, pureBlack, content)
        val st = escena
        if (st == null) {
            val s = androidx.compose.runtime.mutableStateOf(nueva).also { escena = it }
            compose.runOnUiThread { compose.activity.actionBar?.hide() }
            compose.setContent {
                val e = s.value
                CompositionLocalProvider(LocalPerf provides PerfConfig(reduceMotion = true)) {
                    EscanerTheme(darkTheme = e.dark, accent = e.accent, pureBlack = e.pureBlack) {
                        // key: cada escena con su propio estado (remember) desde cero
                        androidx.compose.runtime.key(e) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.ui.groupedBackground)) { e.content() }
                        }
                    }
                }
            }
        } else {
            compose.runOnUiThread { st.value = nueva }
        }
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        return Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(android.graphics.Canvas(it)) }
    }

    private fun lum(c: Int) = Color(c).luminance()
    private fun ratio(a: Int, b: Int): Double { val x = lum(a) + 0.05; val y = lum(b) + 0.05; return max(x, y).toDouble() / min(x, y) }

    /** Contraste trazo/fondo dentro del rectángulo del texto [text] (en la ventana). */
    private fun contrastOf(bmp: Bitmap, text: String): Double =
        contrastIn(bmp, compose.onAllNodesWithText(text, substring = true)[0].fetchSemanticsNode().boundsInWindow)

    private fun contrastIn(bmp: Bitmap, r: androidx.compose.ui.geometry.Rect): Double {
        val x0 = r.left.toInt().coerceIn(0, bmp.width - 1); val x1 = r.right.toInt().coerceIn(x0 + 1, bmp.width)
        val y0 = r.top.toInt().coerceIn(0, bmp.height - 1); val y1 = r.bottom.toInt().coerceIn(y0 + 1, bmp.height)
        val px = IntArray((x1 - x0) * (y1 - y0)); bmp.getPixels(px, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0)
        val bg = px.toList().groupingBy { it }.eachCount().maxBy { it.value }.key
        return px.maxOf { ratio(it, bg) }
    }

    private val partidas = listOf(Partida("02.01", "Concreto en zapatas"), Partida("03.01", "Encofrado y desencofrado"))
    private val abierta = Incidencia("I1", 1, TipoIncidencia.LLUVIA, listOf("02.01"), "Lluvia", inicioMs = 0L)

    @Composable
    private fun FormaLote(problema: Boolean) {
        val st = remember { BatchFormState(partida = "02.01", problema = problema, incidencia = null, fase = FaseIncidencia.INICIO) }
        GeoListScreen(title = "Datos del lote", subtitle = "Obra · 3 foto(s)", onBack = {}) {
            item {
                SectionLabel("Tarjeta")
                Card { Text("Texto sin color en tarjeta"); SinDatosBadge() }
            }
            batchFormItems(st, partidas, listOf(abierta), onNewPartida = {}, frecuentes = listOf("Vaciado de concreto"))
        }
    }

    private fun checkAll(dark: Boolean) {
        val bmp = render(dark) { FormaLote(problema = true) }
        val textos = listOf(
            "Datos del lote", "Obra · 3 foto(s)", "TARJETA", "Texto sin color en tarjeta", "Sin datos", "PARTIDA / ACTIVIDAD",
            "Concreto en zapatas", "Encofrado y desencofrado", "Todo normal", "Hay un problema", "Nueva incidencia",
            "Tipo de problema", "Lluvia", "Fase que muestran estas fotos", "SEGUIMIENTO", "Vaciado de concreto",
        )
        val malos = textos.map { it to contrastOf(bmp, it) }.filter { it.second < 4.5 }
        assertTrue("Contraste < 4,5:1 (${if (dark) "oscuro" else "claro"}): " + malos.joinToString { "«${it.first}» %.2f".format(it.second) }, malos.isEmpty())
    }

    @Test fun formularioDelLoteLegibleEnOscuro() = checkAll(dark = true)

    @Test fun formularioDelLoteLegibleEnClaro() = checkAll(dark = false)

    /** «Todo normal» seleccionado (blanco sobre verde) y la cámara: botones sobre fondo oscuro translúcido. */
    @Test fun botonesNormalProblemaLegibles() {
        val bmp = render(dark = true) {
            androidx.compose.foundation.layout.Column {
                ProblemToggle(ShootControlsState(false, null, emptyList(), {}, {}), onDark = false)
                Box(Modifier.background(Color(0xFF6A7A50))) { // «foto» de fondo, como en la cámara
                    ProblemToggle(ShootControlsState(true, "I1", listOf(abierta), {}, {}), onDark = true)
                }
            }
        }
        for (t in listOf("Todo normal", "Hay un problema", "Nueva incidencia", "Sigue INC-001")) {
            compose.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().indices.forEach { i ->
                val r = compose.onAllNodesWithText(t, substring = true)[i].fetchSemanticsNode().boundsInWindow
                val c = contrastIn(bmp, r)
                assertTrue("«$t» %.2f".format(c), c >= 4.5)
            }
        }
    }

    /** Aviso de «Volver a estampar» (galería y Configurar proyecto) legible en claro y oscuro. */
    private fun bannerLegible(dark: Boolean) {
        val store = GeoPhotoStore(compose.activity.applicationContext)
        kotlinx.coroutines.runBlocking { store.restampAll("P-x", listOf("no-existe")) }
        val bmp = render(dark) { RestampBanner(store, "P-x") }
        val c = contrastOf(bmp, "Listo")
        assertTrue("«Listo» %.2f (${if (dark) "oscuro" else "claro"})".format(c), c >= 4.5)
    }

    @Test fun avisoVolverAEstamparLegibleEnOscuro() = bannerLegible(dark = true)

    @Test fun avisoVolverAEstamparLegibleEnClaro() = bannerLegible(dark = false)

    /** El color de texto por defecto del tema ya no es el negro de fábrica de Compose. */
    @Test fun colorDeTextoPorDefectoDelTema() {
        var c: Color? = null
        var bg: Color? = null
        render(dark = true) { c = LocalContentColor.current; bg = MaterialTheme.ui.card }
        assertEquals(MaterialTheme_onBackgroundDark, c)
        assertTrue(ratio(android.graphics.Color.WHITE, android.graphics.Color.rgb(0x1C, 0x1C, 0x1E)) > 4.5)
        assertNotNull(bg)
    }

    // ------------------------------------------------------------------ carpetas de obra en Inicio

    private fun carpetas(dark: Boolean) {
        val obras = listOf(
            ObraCard("P1", "Proyecto Z", fotos = 12, sinDatos = 3, incidenciasAbiertas = 1, actividadMs = 2, ultimo = true),
            ObraCard("P2", "Mejoramiento del Jr. Lima cuadra 5", fotos = 1, sinDatos = 0, incidenciasAbiertas = 0, actividadMs = 1, ultimo = false),
        )
        val bmp = render(dark) { ObrasSection(obras, onOpen = {}, onAll = {}, onNew = {}) }
        val textos = listOf("Obras · Foto GPS", "Ver todas", "Proyecto Z", "12 fotos", "3 sin datos", "Mejoramiento", "1 foto", "Nueva obra")
        // cada texto por separado (la tarjeta fusiona su semántica: se mide en el árbol sin fusionar)
        fun node(t: String) = compose.onAllNodesWithText(t, substring = true, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInWindow
        val malos = textos.map { it to contrastIn(bmp, node(it)) }.filter { it.second < 4.5 }
        assertTrue("Contraste < 4,5:1 (${if (dark) "oscuro" else "claro"}): " + malos.joinToString { "«${it.first}» %.2f".format(it.second) }, malos.isEmpty())
        // el nombre va GRANDE: su primera línea es más alta que el texto secundario
        val nombre = node("Mejoramiento").height
        val sub = node("12 fotos").height
        assertTrue("nombre $nombre > subtítulo $sub", nombre > sub * 1.3f)
    }

    @Test fun carpetasDeObraLegiblesEnOscuro() = carpetas(dark = true)

    @Test fun carpetasDeObraLegiblesEnClaro() = carpetas(dark = false)

    // ------------------------------------------------------------------ botón «Tomar foto» de Inicio por canal

    @Test fun botonTomarFotoEnCanalLibre() {
        val bmp = render(dark = true) { HomeActionBar(onPickImages = {}, onScan = {}, onTakePhoto = homeTakePhotoAction(libre = true) {}) }
        compose.onNodeWithText("Tomar foto").assertExists()
        compose.onNodeWithText("Escanear").assertExists()
        assertTrue(contrastOf(bmp, "Tomar foto") >= 4.5)
    }

    @Test fun botonTomarFotoOcultoEnPlayStore() {
        render(dark = false) { HomeActionBar(onPickImages = {}, onScan = {}, onTakePhoto = homeTakePhotoAction(libre = false) {}) }
        compose.onNodeWithText("Tomar foto").assertDoesNotExist()
        compose.onNodeWithText("Escanear").assertExists()
        // en esta compilación: visible solo si es el canal libre (Foto GPS habilitada)
        assertEquals(BuildConfig.LIBRE, GeoPhotoStore.enabled)
        if (BuildConfig.LIBRE) assertNotNull(homeTakePhotoAction(GeoPhotoStore.enabled) {}) else assertNull(homeTakePhotoAction(GeoPhotoStore.enabled) {})
    }

    // ------------------------------------------------------------------ pestañas de etiquetas y chips «# Etiqueta»

    private fun pestanas(dark: Boolean) {
        val bmp = render(dark) {
            androidx.compose.foundation.layout.Column {
                PestanasEtiquetas(
                    pestanas = listOf("MovTierras", "Nivelación"), contadores = mapOf(null to 5, "MovTierras" to 3, "Nivelación" to 2),
                    seleccion = "MovTierras", onSelect = {}, onRenombrar = {}, onArchivar = {}, onNueva = {},
                )
                EtiquetasSelector(listOf(com.scannerpromax.geo.Etiqueta("Encofrado"), com.scannerpromax.geo.Etiqueta("Zanjas")), listOf("Encofrado"), onToggle = {}, onNueva = {})
            }
        }
        val malos = listOf("Todo 5", "MovTierras 3", "Nivelación 2", "# Encofrado", "# Zanjas", "+ Nueva")
            .map { it to contrastOf(bmp, it) }.filter { it.second < 4.5 }
        assertTrue("Contraste < 4,5:1 (${if (dark) "oscuro" else "claro"}): " + malos.joinToString { "«${it.first}» %.2f".format(it.second) }, malos.isEmpty())
    }

    @Test fun pestanasDeEtiquetasLegiblesEnOscuro() = pestanas(dark = true)

    @Test fun pestanasDeEtiquetasLegiblesEnClaro() = pestanas(dark = false)

    // ------------------------------------------------------------------ hoja «Exportar» y barra de selección

    /** Color más frecuente (fondo) dentro del rectángulo del texto [t]. */
    private fun fondoDe(bmp: Bitmap, t: String): Int {
        val r = compose.onAllNodesWithText(t, substring = true)[0].fetchSemanticsNode().boundsInWindow
        val x0 = r.left.toInt().coerceIn(0, bmp.width - 1); val x1 = r.right.toInt().coerceIn(x0 + 1, bmp.width)
        val y0 = r.top.toInt().coerceIn(0, bmp.height - 1); val y1 = r.bottom.toInt().coerceIn(y0 + 1, bmp.height)
        val px = IntArray((x1 - x0) * (y1 - y0)); bmp.getPixels(px, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0)
        return px.toList().groupingBy { it }.eachCount().maxBy { it.value }.key
    }

    /**
     * La opción ELEGIDA del segmentado y de los chips se ve rellena (fondo de acento, contraste ≥ 3:1 con el fondo de las
     * no elegidas: WCAG 1.4.11) y todos los textos se leen (≥ 4,5:1), en claro y en oscuro. Antes, en oscuro, la elegida
     * parecía texto suelto sin borde y las demás con borde.
     */
    private fun hojaExportar(dark: Boolean, accent: AccentPalette = AccentPalette.DEFAULT, pureBlack: Boolean = false) {
        var acento = 0
        val bmp = render(dark, accent, pureBlack) {
            acento = MaterialTheme.ui.accent.let { android.graphics.Color.argb(255, (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) }
            androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 16.dp)) {
                ExportOpciones(
                    haySeleccion = true, nSeleccion = 3, tipo = TipoAlcance.SELECCION, onTipo = {},
                    periodos = listOf("p1" to "Noviembre 2026"), periodo = "p1", usarRango = false, rangoTxt = null, onPeriodo = {}, onRango = {},
                    etiquetas = listOf("MovTierras"), etiquetasElegidas = emptySet(), onEtiqueta = {},
                    resumen = "35 fotos · 0 incidencias", tamano = "~48 MB → ~9 MB",
                    sello = ExportVariant.STAMPED, onSello = {}, calidad = CompresionExport.HD, onCalidad = {},
                    masOpciones = false, onMasOpciones = {}, paraIa = true, onParaIa = {}, nombreZip = "Obra", onNombreZip = {},
                )
                SeleccionBar(n = 3, onCompartir = {}, onExportar = {}, onEtiquetar = {}, onFecha = {}, onCancelar = {})
            }
        }
        val modo = (if (dark) "oscuro" else "claro") + " · " + accent.label
        // el relleno de la opción elegida es el acento de la PALETA elegida (no un color fijo)
        val esperado = accent.roles(dark).primary
        assertEquals("acento del tema ($modo)", android.graphics.Color.argb(255, (esperado.red * 255).toInt(), (esperado.green * 255).toInt(), (esperado.blue * 255).toInt()), acento)
        val textos = listOf(
            "Qué exportar", "Seleccionadas (3)", "Todo", "Periodo", "Etiqueta", "35 fotos · 0 incidencias", "~48 MB → ~9 MB",
            "Sello", "Con sello", "Sin sello", "Ambas", "Calidad", "HD", "Estándar", "Original", "2560 px · ideal para informes",
            "Más opciones ▸", "3 seleccionadas", "Compartir (3)", "Exportar (3)", "Etiquetar (3)", "Fecha y hora",
        )
        val malos = textos.map { it to contrastOf(bmp, it) }.filter { it.second < 4.5 }
        assertTrue("Contraste < 4,5:1 ($modo): " + malos.joinToString { "«${it.first}» %.2f".format(it.second) }, malos.isEmpty())
        // elegida rellena de acento; las demás no: diferencia visible
        for ((elegida, otra) in listOf("Con sello" to "Sin sello", "HD" to "Estándar", "Seleccionadas (3)" to "Todo")) {
            val a = fondoDe(bmp, elegida); val b = fondoDe(bmp, otra)
            assertEquals("«$elegida» rellena de acento ($modo)", acento, a)
            val c = ratio(a, b)
            assertTrue("«$elegida» vs «$otra» fondo %.2f:1 ($modo)".format(c), c >= 3.0)
        }
        // ningún texto de la hoja dice «etiqueta» refiriéndose al sello
        compose.onAllNodesWithText("Con etiqueta", substring = true).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test fun hojaExportarSeleccionVisibleEnOscuro() = hojaExportar(dark = true)

    @Test fun hojaExportarSeleccionVisibleEnClaro() = hojaExportar(dark = false)

    // ------------------------------------------------------------------ temas: los componentes usan el acento elegido

    /** Cada paleta, en claro y en oscuro (y negro puro): la hoja Exportar se rellena con SU acento y todo se lee. */
    @Test fun hojaExportarConCadaPaleta() {
        for (p in AccentPalette.fixed) {
            hojaExportar(dark = false, accent = p)
            hojaExportar(dark = true, accent = p, pureBlack = p == AccentPalette.NARANJA)
        }
    }

    /** Formulario del lote (pestañas, chips, Normal/Problema) legible con paletas claras en oscuro y oscuras en claro. */
    @Test fun formularioYPestanasConOtrasPaletas() {
        for ((p, dark) in listOf(AccentPalette.NARANJA to true, AccentPalette.TURQUESA to true, AccentPalette.GRAFITO to false, AccentPalette.VERDE to false)) {
            val bmp = render(dark, p) {
                androidx.compose.foundation.layout.Column {
                    PestanasEtiquetas(
                        pestanas = listOf("MovTierras"), contadores = mapOf(null to 5, "MovTierras" to 3),
                        seleccion = "MovTierras", onSelect = {}, onRenombrar = {}, onArchivar = {}, onNueva = {},
                    )
                    HomeActionBar(onPickImages = {}, onScan = {}, onTakePhoto = null)
                }
            }
            val malos = listOf("Todo 5", "MovTierras 3", "Escanear").map { it to contrastOf(bmp, it) }.filter { it.second < 4.5 }
            assertTrue("${p.label} ${if (dark) "oscuro" else "claro"}: " + malos.joinToString { "«${it.first}» %.2f".format(it.second) }, malos.isEmpty())
            // la pestaña elegida y el botón Escanear van rellenos del acento de la paleta
            val esperado = p.roles(dark).primary.let { android.graphics.Color.argb(255, (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) }
            assertEquals("pestaña elegida ${p.label}", esperado, fondoDe(bmp, "MovTierras 3"))
            assertEquals("Escanear ${p.label}", esperado, fondoDe(bmp, "Escanear"))
        }
    }

    private companion object {
        val MaterialTheme_onBackgroundDark = Color(0xFFFFFFFF)
    }
}
