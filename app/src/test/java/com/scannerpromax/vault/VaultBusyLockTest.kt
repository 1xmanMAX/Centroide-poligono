package com.scannerpromax.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Operaciones largas (cifrar, sacar, PDF): el bloqueo automático (inactividad, segundo plano, salir de la Bóveda) se
 * aplaza hasta que terminan; antes borraba la DEK a mitad y la operación fallaba.
 */
class VaultBusyLockTest {
    @get:Rule val tmp = TemporaryFolder()

    private var now = 1_000_000L
    private val master = MemMasterKey()
    private val timeout = VaultLockTimeout.INMEDIATO

    private fun created(): VaultStore = VaultStore(File(tmp.root, "files/vault"), File(tmp.root, "cache/vault_tmp")) { now }.also {
        it.create(master.enc(), "alias1", KeyPolicy.of(34, allowDeviceCredential = true), null, recoveryIterations = 1_000)
    }

    @Test fun inactividadNoBloqueaDuranteUnaOperacion() {
        val s = created()
        s.beginBusy()
        now += timeout.idleMs * 3
        assertFalse("con una operación en curso no se bloquea por inactividad", s.lockIfIdle(now, timeout))
        assertTrue(s.isUnlocked)
        s.endBusy()
        // al terminar, la operación cuenta como actividad: el plazo empieza de nuevo
        assertFalse(s.lockIfIdle(now, timeout))
        now += timeout.idleMs
        assertTrue(s.lockIfIdle(now, timeout))
        assertEquals(VaultState.LOCKED, s.state.value)
    }

    @Test fun segundoPlanoDuranteUnaOperacionBloqueaAlTerminar() {
        val s = created()
        s.busy {
            assertFalse("se aplaza", s.lockWhenIdle())
            assertTrue("la DEK sigue en memoria mientras se cifra", s.isUnlocked)
        }
        assertFalse("al terminar se aplica el bloqueo pedido", s.isUnlocked)
        assertEquals(VaultState.LOCKED, s.state.value)
    }

    @Test fun operacionesAnidadasYExcepcion() {
        val s = created()
        try {
            s.busy {
                s.busy { s.lockWhenIdle() }
                assertTrue("aún queda una operación en curso", s.isUnlocked)
                throw IllegalStateException("fallo a mitad")
            }
        } catch (_: IllegalStateException) {
        }
        assertFalse("el finally libera la operación y aplica el bloqueo", s.isUnlocked)
        assertFalse(s.isBusy)
    }

    @Test fun sinOperacionBloqueaEnElActo() {
        val s = created()
        assertTrue(s.lockWhenIdle())
        assertFalse(s.isUnlocked)
        assertFalse("ya bloqueada: nada que hacer", s.lockWhenIdle())
    }

    @Test fun bloqueoAplazadoSeDescartaSiSeBloqueoAMano() {
        val s = created()
        s.beginBusy()
        s.lockWhenIdle()
        s.lock() // «Bloquear» explícito
        s.unlock(master.dec(s.keystoreIv()))
        s.endBusy()
        assertTrue("el bloqueo aplazado ya se aplicó con el manual: no vuelve a bloquear tras desbloquear", s.isUnlocked)
    }
}
