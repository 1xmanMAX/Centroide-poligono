package com.scannerpromax.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.random.Random

/** Cifrado de archivos de la Bóveda con una clave en memoria (el Keystore no existe en la JVM). */
class VaultCryptoTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = VaultCrypto.newKey()

    private fun roundTrip(size: Int) {
        val plain = Random(size).nextBytes(size)
        val sealed = VaultCrypto.encryptBytes(key, plain, "ctx")
        assertArrayEquals("tamaño $size", plain, VaultCrypto.decryptBytes(key, sealed, "ctx"))
        // El texto cifrado no contiene el claro (salvo tamaños triviales).
        if (size >= 16) assertFalse(String(sealed, Charsets.ISO_8859_1).contains(String(plain.copyOfRange(0, 16), Charsets.ISO_8859_1)))
    }

    @Test fun idaYVueltaEnVariosTamanos() {
        for (n in listOf(0, 1, 15, 16, 1000, VaultCrypto.CHUNK - 1, VaultCrypto.CHUNK, VaultCrypto.CHUNK + 1, 3 * VaultCrypto.CHUNK, 200_000)) {
            roundTrip(n)
        }
    }

    @Test fun cifrarYDescifrarArchivos() {
        val src = tmp.newFile("pagina.jpg").apply { writeBytes(Random(1).nextBytes(150_000)) }
        val enc = java.io.File(tmp.root, "blob.bin")
        val out = java.io.File(tmp.root, "salida.jpg")
        VaultCrypto.encryptFile(key, src, enc, "item:a/blob:b")
        assertTrue(enc.length() > src.length())
        VaultCrypto.decryptFile(key, enc, out, "item:a/blob:b")
        assertArrayEquals(src.readBytes(), out.readBytes())
        // Sin temporales sueltos.
        assertTrue(tmp.root.listFiles()!!.none { it.name.endsWith(".tmp") })
    }

    @Test fun nonceDistintoCadaVez() {
        val a = VaultCrypto.encryptBytes(key, "hola".toByteArray(), "c")
        val b = VaultCrypto.encryptBytes(key, "hola".toByteArray(), "c")
        assertFalse(a.contentEquals(b))
    }

    private fun assertIntegrityFails(sealed: ByteArray, context: String = "ctx", k: ByteArray = key) {
        try {
            VaultCrypto.decryptBytes(k, sealed, context)
            fail("Debió fallar la integridad")
        } catch (_: VaultIntegrityException) {
        }
    }

    @Test fun integridadGcmFallaSiSeAlteraUnByte() {
        val plain = Random(7).nextBytes(3 * VaultCrypto.CHUNK + 100)
        val sealed = VaultCrypto.encryptBytes(key, plain, "ctx")
        // Un bit en la cabecera, en el primer bloque, en uno intermedio y en la etiqueta final.
        for (pos in listOf(10, VaultCrypto.HEADER_BYTES + 5, VaultCrypto.HEADER_BYTES + VaultCrypto.CHUNK + 40, sealed.size - 1)) {
            val bad = sealed.copyOf()
            bad[pos] = (bad[pos].toInt() xor 0x01).toByte()
            assertIntegrityFails(bad)
        }
    }

    @Test fun integridadFallaSiSeTruncaOSeAlargaOSeReordena() {
        val plain = Random(8).nextBytes(2 * VaultCrypto.CHUNK + 10)
        val sealed = VaultCrypto.encryptBytes(key, plain, "ctx")
        val block = VaultCrypto.CHUNK + 16
        // Truncado justo en el límite de un bloque (el último bloque «falso» no lleva la marca de final).
        assertIntegrityFails(sealed.copyOfRange(0, VaultCrypto.HEADER_BYTES + block))
        assertIntegrityFails(sealed.copyOfRange(0, sealed.size - 3))
        assertIntegrityFails(sealed + byteArrayOf(0))
        // Bloques 0 y 1 intercambiados.
        val h = VaultCrypto.HEADER_BYTES
        val swapped = sealed.copyOfRange(0, h) + sealed.copyOfRange(h + block, h + 2 * block) +
            sealed.copyOfRange(h, h + block) + sealed.copyOfRange(h + 2 * block, sealed.size)
        assertIntegrityFails(swapped)
        assertIntegrityFails(ByteArray(0))
    }

    @Test fun integridadFallaConOtroContextoOClave() {
        val sealed = VaultCrypto.encryptBytes(key, "DNI 12345678".toByteArray(), "item:A/blob:1")
        assertIntegrityFails(sealed, context = "item:B/blob:1")
        assertIntegrityFails(sealed, context = "item:A/blob:1", k = VaultCrypto.newKey())
    }

    @Test fun archivoAlteradoNoDejaSalida() {
        val src = tmp.newFile("a.jpg").apply { writeBytes(Random(2).nextBytes(100_000)) }
        val enc = java.io.File(tmp.root, "a.bin")
        VaultCrypto.encryptFile(key, src, enc, "c")
        val bytes = enc.readBytes()
        bytes[bytes.size - 20] = (bytes[bytes.size - 20].toInt() xor 0x80).toByte()
        enc.writeBytes(bytes)
        val out = java.io.File(tmp.root, "out.jpg")
        try {
            VaultCrypto.decryptFile(key, enc, out, "c")
            fail()
        } catch (_: VaultIntegrityException) {
        }
        assertFalse(out.exists())
    }

    @Test fun hexIdaYVuelta() {
        val b = Random(3).nextBytes(33)
        assertArrayEquals(b, Hex.decode(Hex.encode(b)))
        assertEquals("00ff10", Hex.encode(byteArrayOf(0, -1, 16)))
    }

    @Test fun borradoSeguroSobrescribeYBorra() {
        val d = tmp.newFolder("doc")
        val f = java.io.File(d, "processed/p.jpg").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(5000) { 7 }) }
        assertTrue(SecureDelete.wipeTree(d))
        assertFalse(f.exists())
        assertFalse(d.exists())
    }

    @Test fun rutaRelativaSegura() {
        val d = tmp.newFolder("x")
        assertNotNull(VaultStore.safeChild(d, "processed/a.jpg"))
        for (bad in listOf("../a", "processed/../../a", "/etc/passwd")) {
            assertNull(runCatching { VaultStore.safeChild(d, bad) }.getOrNull())
        }
    }
}
