package com.scannerpromax.ui.home

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.scannerpromax.domain.ScanMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Vista (cuadrícula/lista), orden y último modo de escaneo de Inicio se guardan entre arranques. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HomePrefsTest {
    private val repo = HomePrefsRepository(ApplicationProvider.getApplicationContext())

    @Test fun guardaYLeeVistaOrdenYModo() = runBlocking {
        assertEquals(HomePrefs(), repo.prefs.first())
        repo.update { it.copy(gridMode = false, sort = HomeSort.NAME, lastScanMode = ScanMode.ID_CARD) }
        // otra instancia (app reiniciada) lee lo mismo
        val again = HomePrefsRepository(ApplicationProvider.getApplicationContext()).prefs.first()
        assertFalse(again.gridMode)
        assertEquals(HomeSort.NAME, again.sort)
        assertEquals(ScanMode.ID_CARD, again.lastScanMode)
        assertEquals("caché para el primer frame", again, HomePrefsRepository.lastKnown)
        // cambiar una cosa no toca las demás
        repo.update { it.copy(gridMode = true) }
        assertEquals(HomeSort.NAME, repo.prefs.first().sort)
    }
}
