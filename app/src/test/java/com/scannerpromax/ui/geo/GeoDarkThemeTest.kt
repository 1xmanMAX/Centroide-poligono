package com.scannerpromax.ui.geo

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import com.scannerpromax.BuildConfig
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.geo.GeoPhotoStore
import com.scannerpromax.geo.Incidencia
import com.scannerpromax.geo.Partida
import com.scannerpromax.geo.TipoIncidencia
import com.scannerpromax.ui.home.HomeActionBar
import com.scannerpromax.ui.home.homeTakePhotoAction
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

    private fun render(dark: Boolean, content: @Composable () -> Unit): Bitmap {
        compose.runOnUiThread { compose.activity.actionBar?.hide() }
        compose.setContent {
            CompositionLocalProvider(LocalPerf provides PerfConfig(reduceMotion = true)) {
                EscanerTheme(darkTheme = dark, dynamicColor = false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.ui.groupedBackground)) { content() }
                }
            }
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

    private companion object {
        val MaterialTheme_onBackgroundDark = Color(0xFFFFFFFF)
    }
}
