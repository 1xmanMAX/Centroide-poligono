package com.scannerpromax.ui.theme

import android.app.Application
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.scannerpromax.data.AppSettings
import com.scannerpromax.data.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La elección de Apariencia (modo, acento, negro puro) se guarda en DataStore y se lee igual; migración del antiguo «Color dinámico». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ThemePersistenceTest {

    private val repo = SettingsRepository(ApplicationProvider.getApplicationContext())

    @Test fun guardaYLeeModoAcentoYNegroPuro() = runBlocking {
        for ((mode, accent, black) in listOf(
            Triple(true, AccentPalette.NARANJA, true),
            Triple(false, AccentPalette.GRAFITO, false),
            Triple(null, AccentPalette.DINAMICO, false),
            Triple(true, AccentPalette.MORADO, false),
        )) {
            repo.update { it.copy(darkTheme = mode, accent = accent, pureBlack = black) }
            val s = repo.settings.first()
            assertEquals(mode, s.darkTheme)
            assertEquals(accent, s.accent)
            assertEquals(black, s.pureBlack)
        }
        // cambiar otro ajuste no toca la apariencia
        repo.update { it.copy(autoCapture = !it.autoCapture) }
        assertEquals(AccentPalette.MORADO, repo.settings.first().accent)
    }

    @Test fun valoresPorDefectoYMigracion() {
        with(repo) {
            val d = emptyPreferences().toSettings()
            assertEquals(null, d.darkTheme)
            assertEquals(AccentPalette.AZUL, d.accent)
            assertFalse(d.pureBlack)
            assertEquals(AppSettings().accent, d.accent)
            // antes: interruptor «Color dinámico» activado -> paleta Dinámico
            assertEquals(AccentPalette.DINAMICO, preferencesOf(booleanPreferencesKey("dynamic_color") to true).toSettings().accent)
            assertEquals(AccentPalette.AZUL, preferencesOf(booleanPreferencesKey("dynamic_color") to false).toSettings().accent)
            // la elección nueva manda sobre el interruptor antiguo
            assertEquals(
                AccentPalette.VERDE,
                preferencesOf(booleanPreferencesKey("dynamic_color") to true, stringPreferencesKey("accent_palette") to "VERDE").toSettings().accent,
            )
            // nombre desconocido (versión futura) -> por defecto
            assertEquals(AccentPalette.AZUL, preferencesOf(stringPreferencesKey("accent_palette") to "ROSA").toSettings().accent)
            assertEquals(true, preferencesOf(stringPreferencesKey("dark_theme") to "dark").toSettings().darkTheme)
        }
    }
}
