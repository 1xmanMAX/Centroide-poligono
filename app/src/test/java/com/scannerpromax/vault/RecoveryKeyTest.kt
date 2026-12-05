package com.scannerpromax.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Envoltura de la DEK con la clave de recuperación. */
class RecoveryKeyTest {
    private val fast = 1_000 // iteraciones bajas para el test (la app usa RecoveryKey.DEFAULT_ITERATIONS)

    @Test fun formatoYEntropia() {
        val k = RecoveryKey.generate()
        assertTrue(Regex("^([0-9A-HJKMNP-TV-Z]{4}-){5}[0-9A-HJKMNP-TV-Z]{4}$").matches(k))
        assertNotEquals(k, RecoveryKey.generate())
        assertTrue(RecoveryKey.DEFAULT_ITERATIONS >= 100_000)
    }

    @Test fun normalizaLoQueEscribeElUsuario() {
        val k = RecoveryKey.generate()
        val canon = RecoveryKey.normalize(k)!!
        assertEquals(canon, RecoveryKey.normalize(" " + k.lowercase().replace("-", " ") + " "))
        assertEquals(k, RecoveryKey.format(canon))
        assertEquals(RecoveryKey.normalize("0000-1111-0000-1111-0000-1111"), RecoveryKey.normalize("oooo-iiii-OOOO-llll-0000-1111"))
        assertNull(RecoveryKey.normalize("corta"))
        assertNull(RecoveryKey.normalize("UUUU-UUUU-UUUU-UUUU-UUUU-UUUU")) // U no está en Crockford
    }

    @Test fun envolverYDesenvolverLaDek() {
        val dek = VaultCrypto.newKey()
        val code = RecoveryKey.generate()
        val w = RecoveryKey.wrap(dek, code, fast)
        assertArrayEquals(dek, RecoveryKey.unwrap(w, code))
        // También escrita con minúsculas y espacios.
        assertArrayEquals(dek, RecoveryKey.unwrap(w, code.lowercase().replace('-', ' ')))
        // El JSON guardado no contiene la DEK.
        assertTrue(!w.blob.contains(Hex.encode(dek)))
    }

    @Test fun claveIncorrectaFalla() {
        val dek = VaultCrypto.newKey()
        val w = RecoveryKey.wrap(dek, RecoveryKey.generate(), fast)
        try {
            RecoveryKey.unwrap(w, RecoveryKey.generate())
            fail()
        } catch (e: VaultIntegrityException) {
            assertNotNull(e.message)
        }
        // Blob alterado
        val bad = w.copy(blob = w.blob.substring(0, w.blob.length - 2) + "00")
        assertNull(runCatching { RecoveryKey.unwrap(bad, "x") }.getOrNull())
    }

    /** PBKDF2-HMAC-SHA256 propio contra el vector de RFC 7914 (§11, P="passwd", S="salt", c=1). */
    @Test fun pbkdf2VectorConocido() {
        val dk = RecoveryKey.derive("passwd", "salt".toByteArray(), 1)
        assertEquals("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc", Hex.encode(dk))
        // Y contra la implementación del JDK con varias iteraciones.
        val spec = javax.crypto.spec.PBEKeySpec("ABCD".toCharArray(), "sal".toByteArray(), 4096, 256)
        val jdk = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        assertArrayEquals(jdk, RecoveryKey.derive("ABCD", "sal".toByteArray(), 4096))
    }
}
