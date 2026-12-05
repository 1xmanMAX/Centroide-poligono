package com.scannerpromax.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.scannerpromax.data.AppSettings
import com.scannerpromax.domain.Document
import com.scannerpromax.domain.Page
import com.scannerpromax.ui.components.DocumentActions
import com.scannerpromax.ui.home.HomeContent
import com.scannerpromax.ui.settings.AboutInfo
import com.scannerpromax.ui.settings.SettingsContent
import com.scannerpromax.ui.settings.SettingsPage
import com.scannerpromax.ui.theme.AccentPalette
import com.scannerpromax.ui.theme.EscanerTheme
import com.scannerpromax.ui.theme.LocalPerf
import com.scannerpromax.ui.theme.PerfConfig
import com.scannerpromax.ui.theme.ui
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Capturas de los temas (Ajustes › Apariencia e Inicio) en varias paletas, claro y oscuro. Solo con
 *
 *     ./gradlew testDebugUnitTest -Pscreenshots=DIR --tests '*ThemesScreenshotTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h1100dp-xhdpi", application = Application::class)
class ThemesScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir: File = File(System.getProperty("screenshots.out") ?: "build/screenshots", "temas").apply { mkdirs() }

    @Test fun apariencia_azul_claro() = shot("apariencia_azul_claro", false, AccentPalette.AZUL) { Apariencia(AccentPalette.AZUL, false) }
    @Test fun apariencia_azul_oscuro() = shot("apariencia_azul_oscuro", true, AccentPalette.AZUL) { Apariencia(AccentPalette.AZUL, true) }
    @Test fun apariencia_naranja_claro() = shot("apariencia_naranja_claro", false, AccentPalette.NARANJA) { Apariencia(AccentPalette.NARANJA, false) }
    @Test fun apariencia_naranja_oscuro() = shot("apariencia_naranja_oscuro", true, AccentPalette.NARANJA) { Apariencia(AccentPalette.NARANJA, true) }
    @Test fun apariencia_verde_claro() = shot("apariencia_verde_claro", false, AccentPalette.VERDE) { Apariencia(AccentPalette.VERDE, false) }
    @Test fun apariencia_verde_oscuro_amoled() = shot("apariencia_verde_oscuro_amoled", true, AccentPalette.VERDE, pureBlack = true) {
        Apariencia(AccentPalette.VERDE, true, pureBlack = true)
    }

    @Test fun ajustes_grafito_oscuro() = shot("ajustes_grafito_oscuro", true, AccentPalette.GRAFITO) { Ajustes(SettingsPage.MAIN, AccentPalette.GRAFITO, true) }

    @Test fun inicio_azul_claro() = shot("inicio_azul_claro", false, AccentPalette.AZUL) { Home() }
    @Test fun inicio_azul_oscuro() = shot("inicio_azul_oscuro", true, AccentPalette.AZUL) { Home() }
    @Test fun inicio_naranja_claro() = shot("inicio_naranja_claro", false, AccentPalette.NARANJA) { Home() }
    @Test fun inicio_naranja_oscuro() = shot("inicio_naranja_oscuro", true, AccentPalette.NARANJA) { Home() }
    @Test fun inicio_verde_claro() = shot("inicio_verde_claro", false, AccentPalette.VERDE) { Home() }
    @Test fun inicio_verde_oscuro() = shot("inicio_verde_oscuro", true, AccentPalette.VERDE) { Home() }
    @Test fun inicio_morado_oscuro() = shot("inicio_morado_oscuro", true, AccentPalette.MORADO) { Home() }

    @Composable
    private fun Apariencia(p: AccentPalette, dark: Boolean, pureBlack: Boolean = false) = Ajustes(SettingsPage.APPEARANCE, p, dark, pureBlack)

    @Composable
    private fun Ajustes(page: SettingsPage, p: AccentPalette, dark: Boolean, pureBlack: Boolean = false) {
        SettingsContent(
            settings = AppSettings(darkTheme = dark, accent = p, pureBlack = pureBlack),
            about = AboutInfo("1.13.0", "Teléfono · Android 14", "Gama media/alta", "8 núcleos", "12,0 MP"),
            onUpdate = {}, onBack = {}, onOpenAiModels = {}, onOpenCloudAi = {},
            initialPage = page,
        )
    }

    @Composable
    private fun Home() {
        HomeContent(
            documents = docs,
            filtered = docs,
            query = "",
            onQueryChange = {},
            gridMode = true,
            onToggleGrid = {},
            actionsFor = { DocumentActions(onRename = {}, onDuplicate = {}, onSharePdf = {}, onDelete = {}) },
            thumbnail = { doc, modifier -> FakePage(doc.id.hashCode(), modifier) },
            onOpenDocument = {},
            onScan = {},
            onPickImages = {},
            onCompressPdf = {},
            onSettings = {},
            snackbar = remember { SnackbarHostState() },
        )
    }

    @Composable
    private fun FakePage(seed: Int, modifier: Modifier) {
        val ui = MaterialTheme.ui
        val line = if (ui.isDark) Color(0xFF3A3A3C) else Color(0xFFE5E5EA)
        Canvas(modifier.background(if (ui.isDark) Color(0xFF2C2C2E) else Color.White).padding(horizontal = 6.dp, vertical = 8.dp)) {
            val u = size.height / 22f
            var y = 0f
            repeat(8) { i ->
                val f = 0.5f + ((seed shr i) and 3) * 0.12f
                drawRoundRect(line, Offset(0f, y), Size(size.width * f, u * 0.7f), CornerRadius(u / 3, u / 3)); y += u * 1.6f
            }
        }
    }

    private fun shot(name: String, dark: Boolean, accent: AccentPalette, pureBlack: Boolean = false, content: @Composable () -> Unit) {
        compose.runOnUiThread { compose.activity.actionBar?.hide() }
        compose.setContent {
            CompositionLocalProvider(LocalPerf provides PerfConfig(reduceMotion = true)) {
                EscanerTheme(darkTheme = dark, accent = accent, pureBlack = pureBlack) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.ui.groupedBackground)) {
                        Spacer(Modifier.fillMaxWidth().height(40.dp))
                        Box(Modifier.fillMaxWidth().weight(1f)) { content() }
                    }
                }
            }
        }
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        File(outDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val HOUR = 3_600_000L
        val now = System.currentTimeMillis()
        fun doc(id: String, title: String, pages: Int, ago: Long) = Document(
            id = id, title = title, createdAt = now - ago, updatedAt = now - ago,
            pages = List(pages) { Page(id = "$id-$it", originalFile = "p$it.jpg", width = 2480, height = 3508) },
        )
        val docs = listOf(
            doc("a", "Contrato de obra", 4, 2 * HOUR),
            doc("b", "Planos estructura", 12, 27 * HOUR),
            doc("c", "Factura cemento", 1, 30 * HOUR),
            doc("d", "DNI", 2, 72 * HOUR),
            doc("e", "Parte diario", 3, 200 * HOUR),
            doc("f", "Acta de entrega", 1, 260 * HOUR),
        )
    }
}
