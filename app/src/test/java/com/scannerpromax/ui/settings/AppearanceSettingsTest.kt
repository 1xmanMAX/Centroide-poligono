package com.scannerpromax.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.scannerpromax.data.AppSettings
import com.scannerpromax.ui.theme.AccentPalette
import com.scannerpromax.ui.theme.EscanerTheme
import com.scannerpromax.ui.theme.LocalPerf
import com.scannerpromax.ui.theme.PerfConfig
import com.scannerpromax.ui.theme.ui
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ajustes › Apariencia: tocar una muestra o un modo cambia el ajuste y el tema de TODA la app al instante (sin reiniciar),
 * con ✓ en la muestra elegida.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h2000dp-mdpi", application = Application::class)
class AppearanceSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var settings by mutableStateOf(AppSettings())
    private var accentNow: Color = Color.Unspecified
    private var darkNow: Boolean? = null

    private fun show() {
        compose.runOnUiThread { compose.activity.actionBar?.hide() }
        compose.setContent {
            CompositionLocalProvider(LocalPerf provides PerfConfig(reduceMotion = true)) {
                // como MainActivity: el tema se lee de los ajustes en cada recomposición
                EscanerTheme(darkTheme = settings.darkTheme, accent = settings.accent, pureBlack = settings.pureBlack) {
                    accentNow = MaterialTheme.ui.accent
                    darkNow = MaterialTheme.ui.isDark
                    Column(Modifier.fillMaxSize().background(MaterialTheme.ui.groupedBackground).verticalScroll(rememberScrollState())) {
                        AppearanceContent(settings = settings, onUpdate = { t -> settings = t(settings) }, dynamicAvailable = false)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun elegirColorCambiaElTemaAlInstante() {
        show()
        assertEquals(AccentPalette.AZUL.roles(false).primary, accentNow)
        compose.onNodeWithContentDescription("Color Azul, elegido").assertExists()

        compose.onNodeWithContentDescription("Color Verde obra").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(AccentPalette.VERDE, settings.accent)
        assertEquals(AccentPalette.VERDE.roles(false).primary, accentNow)
        compose.onNodeWithContentDescription("Color Verde obra, elegido").assertExists()

        compose.onNodeWithContentDescription("Color Morado").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(AccentPalette.MORADO.roles(false).primary, accentNow)
    }

    @Test fun modoOscuroYNegroPuro() {
        show()
        compose.onNodeWithText("Oscuro").performClick()
        compose.waitForIdle()
        assertEquals(true, settings.darkTheme)
        assertEquals(true, darkNow)
        assertEquals(AccentPalette.AZUL.roles(true).primary, accentNow)

        compose.onNodeWithText("Negro puro (AMOLED)").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(settings.pureBlack)

        compose.onNodeWithText("Claro").performClick()
        compose.waitForIdle()
        assertEquals(false, darkNow)
        compose.onNodeWithText("Sistema").performClick()
        compose.waitForIdle()
        assertEquals(null, settings.darkTheme)
    }

    @Test fun dinamicoSoloEnAndroid12() {
        assertTrue(AccentPalette.DINAMICO !in visiblePalettes(dynamicAvailable = false))
        assertTrue(AccentPalette.DINAMICO in visiblePalettes(dynamicAvailable = true))
        assertEquals(8, visiblePalettes(dynamicAvailable = true).size)
        assertEquals("Oscuro · Turquesa", appearanceSummary(AppSettings(darkTheme = true, accent = AccentPalette.TURQUESA)))
    }
}
