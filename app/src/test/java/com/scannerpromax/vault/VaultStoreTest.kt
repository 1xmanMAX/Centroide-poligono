package com.scannerpromax.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Clave maestra en memoria: hace de Android Keystore en la JVM (inyectada como Cipher, igual que en la app). */
class MemMasterKey {
    private val key = SecretKeySpec(VaultCrypto.newKey(), "AES")
    fun enc(): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
    fun dec(iv: ByteArray): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
}

class VaultStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private var now = 1_000_000L
    private val policy = KeyPolicy.of(34, allowDeviceCredential = true)
    private val master = MemMasterKey()

    private fun newStore() = VaultStore(File(tmp.root, "files/vault"), File(tmp.root, "cache/vault_tmp")) { now }

    private fun created(recovery: String? = null): VaultStore = newStore().also {
        it.create(master.enc(), "alias1", policy, recovery, recoveryIterations = 1_000)
    }

    private fun docDir(title: String = "DNI Juan Pérez"): File = tmp.newFolder().also { d ->
        File(d, "doc.json").writeText("""{"id":"abc","title":"$title","createdAt":1,"updatedAt":1}""")
        File(d, "processed").mkdirs(); File(d, "processed/p1.jpg").writeBytes(ByteArray(40_000) { (it % 251).toByte() })
        File(d, "thumb").mkdirs(); File(d, "thumb/p1.jpg").writeBytes(ByteArray(3_000) { 9 })
        File(d, "ocr").mkdirs(); File(d, "ocr/p1.json").writeText("""{"text":"REPUBLICA DEL PERU 12345678"}""")
    }

    private fun import(s: VaultStore, title: String = "DNI Juan Pérez") = s.importDirectory(
        docDir(title), title, VaultCategory.DNI, "ID_CARD", "abc", listOf(VaultPage("processed/p1.jpg", "thumb/p1.jpg")),
    )

    @Test fun crearBloquearYDesbloquear() {
        val s = created()
        assertEquals(VaultState.UNLOCKED, s.state.value)
        assertTrue(s.isCreated)
        import(s)
        s.lock()
        assertEquals(VaultState.LOCKED, s.state.value)
        assertTrue("la lista se vacía al bloquear", s.items.value.isEmpty())
        // Otra instancia (app reiniciada): bloqueada hasta autenticar.
        val s2 = newStore()
        assertEquals(VaultState.LOCKED, s2.state.value)
        try {
            s2.readBytes("x", "y"); fail()
        } catch (_: java.io.IOException) {
        }
        s2.unlock(master.dec(s2.keystoreIv()))
        assertEquals(1, s2.items.value.size)
        assertEquals("DNI Juan Pérez", s2.items.value[0].title)
    }

    @Test fun nombresYContenidoCifradosEnDisco() {
        val s = created()
        val item = import(s)
        s.lock()
        val all = File(tmp.root, "files/vault").walkTopDown().filter { it.isFile }.toList()
        for (f in all) {
            val text = String(f.readBytes(), Charsets.ISO_8859_1)
            assertFalse("${f.name} tiene el título en claro", text.contains("Juan"))
            assertFalse("${f.name} tiene el OCR en claro", text.contains("REPUBLICA"))
            assertFalse("${f.name} tiene rutas en claro", text.contains("processed/p1.jpg"))
        }
        // Los blobs no se llaman como los archivos originales.
        assertTrue(all.none { it.name == "p1.jpg" })
        assertEquals(6, all.size) // keys.json + index.bin + 4 blobs (doc.json, procesado, miniatura, OCR)
        assertTrue(File(tmp.root, "files/vault/keys.json").isFile)
        assertTrue(File(tmp.root, "files/vault/index.bin").isFile)
        assertEquals(4, File(tmp.root, "files/vault/blobs/${item.id}").listFiles()!!.size)
    }

    @Test fun claveMaestraEquivocadaNoAbre() {
        val s = created()
        s.lock()
        val other = MemMasterKey()
        try {
            s.unlock(other.dec(s.keystoreIv()))
            fail()
        } catch (_: VaultIntegrityException) {
        }
        assertEquals(VaultState.LOCKED, s.state.value)
        assertFalse(s.isUnlocked)
    }

    @Test fun temporalSeBorraAlBloquear() {
        val s = created()
        val item = import(s)
        val t = s.decryptToTemp(item.id, "processed/p1.jpg", "p1.jpg")
        assertTrue(t.isFile)
        assertArrayEquals(ByteArray(40_000) { (it % 251).toByte() }, t.readBytes())
        assertTrue(t.path.contains("vault_tmp"))
        s.lock()
        assertFalse(t.exists())
        assertTrue(File(tmp.root, "cache/vault_tmp").listFiles().orEmpty().isEmpty())
    }

    @Test fun compartirConservaElTemporalHastaElBorradoDiferido() {
        val s = created()
        val item = import(s)
        val t = s.decryptToTemp(item.id, "processed/p1.jpg", "p1.jpg")
        s.lockKeepingTemp()
        assertFalse(s.isUnlocked)
        assertTrue(t.exists())
        s.wipeTemp()
        assertFalse(t.exists())
    }

    @Test fun bloqueoPorInactividad() {
        val s = created()
        s.saveConfig(VaultConfig(lockTimeout = VaultLockTimeout.UN_MINUTO.name))
        s.touch(now)
        now += 59_000
        assertFalse(s.lockIfIdle(now))
        assertTrue(s.isUnlocked)
        s.touch(now) // actividad: reinicia la cuenta
        now += 59_000
        assertFalse(s.lockIfIdle(now))
        now += 2_000
        assertTrue(s.lockIfIdle(now))
        assertEquals(VaultState.LOCKED, s.state.value)

        s.unlock(master.dec(s.keystoreIv()))
        s.saveConfig(VaultConfig(lockTimeout = VaultLockTimeout.CINCO_MINUTOS.name))
        now += 299_000
        assertFalse(s.lockIfIdle(now))
        now += 1_000
        assertTrue(s.lockIfIdle(now))

        s.unlock(master.dec(s.keystoreIv()))
        s.saveConfig(VaultConfig(lockTimeout = VaultLockTimeout.INMEDIATO.name))
        assertTrue(VaultLockTimeout.INMEDIATO.lockOnLeave)
        now += 30_000
        assertTrue(s.lockIfIdle(now))
        // Bloqueada: no hay nada que vencer.
        assertFalse(s.idleExpired(now + 1_000_000))
    }

    @Test fun recuperacionYNuevaClaveDelTelefono() {
        val code = RecoveryKey.generate()
        val s = created(recovery = code)
        val item = import(s)
        s.lock()
        assertTrue(s.hasRecovery)
        // La clave del teléfono «se invalida»: se abre con la de recuperación…
        try {
            s.unlockWithRecovery(RecoveryKey.generate()); fail()
        } catch (_: VaultIntegrityException) {
        }
        s.unlockWithRecovery(code)
        assertTrue(s.isUnlocked)
        assertTrue(s.needsRewrap)
        assertEquals(item.id, s.items.value.single().id)
        // …y se protege con una clave nueva del Keystore.
        val nueva = MemMasterKey()
        s.rewrap(nueva.enc(), "alias2", policy)
        assertFalse(s.needsRewrap)
        assertEquals("alias2", s.keys()!!.keystoreAlias)
        s.lock()
        try {
            s.unlock(master.dec(s.keystoreIv())); fail("la clave antigua ya no sirve")
        } catch (_: VaultIntegrityException) {
        }
        s.unlock(nueva.dec(s.keystoreIv()))
        assertArrayEquals(ByteArray(3_000) { 9 }, s.readBytes(item.id, "thumb/p1.jpg"))
    }

    @Test fun ponerYQuitarClaveDeRecuperacion() {
        val s = created()
        assertFalse(s.hasRecovery)
        val code = RecoveryKey.generate()
        s.setRecovery(code, 1_000)
        assertTrue(s.hasRecovery)
        s.lock()
        s.unlockWithRecovery(code)
        s.setRecovery(null)
        assertFalse(s.hasRecovery)
    }

    @Test fun renombrarCategoriaYEliminar() {
        val s = created()
        val item = import(s)
        s.rename(item.id, "  DNI de mamá ")
        s.setCategory(item.id, VaultCategory.SALUD)
        assertEquals("DNI de mamá", s.item(item.id)!!.title)
        assertEquals("salud", s.item(item.id)!!.category)
        s.delete(item.id)
        assertNull(s.item(item.id))
        assertFalse(File(tmp.root, "files/vault/blobs/${item.id}").exists())
    }

    @Test fun blobMovidoDeSitioNoSeDescifra() {
        val s = created()
        val a = import(s, "A")
        val b = import(s, "B")
        val blobA = a.files.getValue("thumb/p1.jpg")
        val blobB = b.files.getValue("thumb/p1.jpg")
        File(tmp.root, "files/vault/blobs/${a.id}/$blobA").copyTo(File(tmp.root, "files/vault/blobs/${b.id}/$blobB"), overwrite = true)
        try {
            s.readBytes(b.id, "thumb/p1.jpg"); fail()
        } catch (_: VaultIntegrityException) {
        }
    }

    @Test fun restablecerBorraTodo() {
        val s = created()
        import(s)
        s.decryptToTemp(s.items.value[0].id, "thumb/p1.jpg", "t.jpg")
        s.reset()
        assertEquals(VaultState.NOT_CREATED, s.state.value)
        assertFalse(File(tmp.root, "files/vault").exists())
        assertTrue(File(tmp.root, "cache/vault_tmp").listFiles().orEmpty().isEmpty())
    }

    @Test fun bloqueadaNoOperaYCategoriasSugeridas() {
        val s = created()
        s.lock()
        try {
            import(s); fail()
        } catch (_: VaultLockedException) {
        }
        assertEquals(VaultCategory.DNI, VaultCategory.suggest("Mi DNI", null))
        assertEquals(VaultCategory.DNI, VaultCategory.suggest("Escaneo 3", "ID_CARD"))
        assertEquals(VaultCategory.PASAPORTE, VaultCategory.suggest("Pasaporte 2025", "DOCUMENT"))
        assertEquals(VaultCategory.LICENCIA, VaultCategory.suggest("Licencia de conducir", null))
        assertEquals(VaultCategory.TITULOS, VaultCategory.suggest("Título universitario", null))
        assertEquals(VaultCategory.CONTRATOS, VaultCategory.suggest("Contrato de alquiler", null))
        assertEquals(VaultCategory.SALUD, VaultCategory.suggest("Receta médica", null))
        assertEquals(VaultCategory.OTROS, VaultCategory.suggest("Factura luz", "DOCUMENT"))
    }
}
