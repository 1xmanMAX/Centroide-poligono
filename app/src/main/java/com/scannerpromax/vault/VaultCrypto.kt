package com.scannerpromax.vault

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** El archivo cifrado no supera la comprobación de integridad (GCM): alterado, truncado, de otro sitio o clave errónea. */
class VaultIntegrityException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Cifrado de archivos de la Bóveda: AES-256-GCM por bloques (construcción tipo STREAM, como Tink/age).
 *
 * Formato (versión 1):
 * ```
 * cabecera (16 B) = "SPMV" | versión (1) | reservado (3) | prefijo de nonce aleatorio (8)
 * bloques         = AES-GCM(clave, nonce = prefijo ‖ contador (4 B, big-endian),
 *                           AAD = cabecera ‖ contexto ‖ contador ‖ esÚltimo) de 64 KiB de texto (el último, más corto)
 * ```
 * - Cada bloque se autentica (etiqueta de 128 bits); el contador evita reordenar bloques, el indicador «último» evita
 *   truncar el archivo en un límite de bloque y el [contexto] (p. ej. «item:ID/blob:NOMBRE») ata el archivo a su sitio:
 *   un blob copiado sobre otro o movido a otro documento no se descifra.
 * - Prefijo de nonce aleatorio (64 bits) + contador: con una clave por bóveda y < 2^32 bloques por archivo no hay
 *   reutilización de nonce en la práctica (probabilidad de colisión del prefijo despreciable para miles de archivos).
 * - Por bloques para no tener que cargar en memoria archivos de decenas de MB (el GCM de Android acumula todo el
 *   texto al descifrar hasta doFinal).
 *
 * Esta clase es JVM pura (sin Android): la usan los tests con una clave en memoria.
 */
object VaultCrypto {
    const val KEY_BYTES = 32
    const val CHUNK = 64 * 1024
    private const val TAG_BYTES = 16
    private const val PREFIX_BYTES = 8
    private const val VERSION: Byte = 1
    private val MAGIC = byteArrayOf('S'.code.toByte(), 'P'.code.toByte(), 'M'.code.toByte(), 'V'.code.toByte())
    const val HEADER_BYTES = 16

    private val random: SecureRandom by lazy { SecureRandom() }

    /** Clave de datos (DEK) nueva: 256 bits aleatorios. */
    fun newKey(): ByteArray = ByteArray(KEY_BYTES).also { random.nextBytes(it) }

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    /** Cifra todo [input] en [output] con [key] y el [context] dado (no cierra los flujos). */
    fun encrypt(key: ByteArray, input: InputStream, output: OutputStream, context: String) {
        require(key.size == KEY_BYTES) { "Clave de ${key.size} bytes" }
        val header = ByteArray(HEADER_BYTES)
        System.arraycopy(MAGIC, 0, header, 0, 4)
        header[4] = VERSION
        System.arraycopy(randomBytes(PREFIX_BYTES), 0, header, 8, PREFIX_BYTES)
        output.write(header)
        val ctx = context.toByteArray(Charsets.UTF_8)
        val keySpec = SecretKeySpec(key, "AES")
        val pin = PushbackInputStream(input, 1)
        val buf = ByteArray(CHUNK)
        var counter = 0
        while (true) {
            val n = readFully(pin, buf)
            val last = n < CHUNK || peekEof(pin)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_BYTES * 8, nonce(header, counter)))
            cipher.updateAAD(aad(header, ctx, counter, last))
            output.write(cipher.doFinal(buf, 0, n))
            if (last) break
            counter++
            if (counter < 0) throw IOException("Archivo demasiado grande")
        }
    }

    /**
     * Descifra [input] en [output] verificando cada bloque. Si algo no cuadra lanza [VaultIntegrityException]; los
     * bloques anteriores ya escritos en [output] deben descartarse (ver [decryptFile], que escribe a un temporal).
     */
    fun decrypt(key: ByteArray, input: InputStream, output: OutputStream, context: String) {
        require(key.size == KEY_BYTES) { "Clave de ${key.size} bytes" }
        val header = ByteArray(HEADER_BYTES)
        try {
            if (readFully(input, header) != HEADER_BYTES) throw EOFException()
        } catch (e: EOFException) {
            throw VaultIntegrityException("Archivo cifrado incompleto", e)
        }
        if (!header.copyOfRange(0, 4).contentEquals(MAGIC)) throw VaultIntegrityException("No es un archivo de la Bóveda")
        if (header[4] != VERSION) throw VaultIntegrityException("Versión de archivo cifrado desconocida (${header[4]})")
        val ctx = context.toByteArray(Charsets.UTF_8)
        val keySpec = SecretKeySpec(key, "AES")
        val pin = PushbackInputStream(input, 1)
        val buf = ByteArray(CHUNK + TAG_BYTES)
        var counter = 0
        while (true) {
            val n = readFully(pin, buf)
            if (n < TAG_BYTES) throw VaultIntegrityException("Archivo cifrado truncado")
            val last = n < buf.size || peekEof(pin)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(TAG_BYTES * 8, nonce(header, counter)))
            cipher.updateAAD(aad(header, ctx, counter, last))
            val plain = try {
                cipher.doFinal(buf, 0, n)
            } catch (e: AEADBadTagException) {
                throw VaultIntegrityException("El archivo cifrado está dañado o fue alterado", e)
            } catch (e: GeneralSecurityException) {
                throw VaultIntegrityException("No se pudo descifrar", e)
            }
            output.write(plain)
            plain.fill(0)
            if (last) break
            counter++
        }
    }

    fun encryptBytes(key: ByteArray, plain: ByteArray, context: String): ByteArray =
        ByteArrayOutputStream(plain.size + HEADER_BYTES + TAG_BYTES * (1 + plain.size / CHUNK)).also {
            encrypt(key, ByteArrayInputStream(plain), it, context)
        }.toByteArray()

    fun decryptBytes(key: ByteArray, sealed: ByteArray, context: String): ByteArray =
        ByteArrayOutputStream(sealed.size).also { decrypt(key, ByteArrayInputStream(sealed), it, context) }.toByteArray()

    /** Cifra [src] en [dst] de forma atómica (temporal + rename, con fsync). */
    fun encryptFile(key: ByteArray, src: File, dst: File, context: String) {
        writeAtomic(dst) { out -> src.inputStream().buffered(CHUNK).use { encrypt(key, it, out, context) } }
    }

    fun encryptBytesToFile(key: ByteArray, plain: ByteArray, dst: File, context: String) {
        writeAtomic(dst) { out -> encrypt(key, ByteArrayInputStream(plain), out, context) }
    }

    /** Descifra [src] en [dst]; si la integridad falla no deja nada en [dst]. */
    fun decryptFile(key: ByteArray, src: File, dst: File, context: String) {
        try {
            writeAtomic(dst) { out -> src.inputStream().buffered(CHUNK + TAG_BYTES).use { decrypt(key, it, out, context) } }
        } catch (t: Throwable) {
            dst.delete()
            throw t
        }
    }

    fun decryptFileToBytes(key: ByteArray, src: File, context: String): ByteArray =
        src.inputStream().buffered(CHUNK + TAG_BYTES).use { input ->
            ByteArrayOutputStream(maxOf(32, src.length().toInt())).also { decrypt(key, input, it, context) }.toByteArray()
        }

    private fun writeAtomic(dst: File, block: (OutputStream) -> Unit) {
        dst.parentFile?.mkdirs()
        val tmp = File(dst.parentFile, ".${dst.name}.tmp")
        try {
            java.io.FileOutputStream(tmp).use { fos ->
                val out = fos.buffered(CHUNK)
                block(out)
                out.flush()
                runCatching { fos.fd.sync() }
            }
            if (!tmp.renameTo(dst)) {
                dst.delete()
                if (!tmp.renameTo(dst)) throw IOException("No se pudo guardar ${dst.name}")
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    private fun nonce(header: ByteArray, counter: Int): ByteArray =
        ByteBuffer.allocate(12).put(header, 8, PREFIX_BYTES).putInt(counter).array()

    private fun aad(header: ByteArray, ctx: ByteArray, counter: Int, last: Boolean): ByteArray =
        ByteBuffer.allocate(header.size + ctx.size + 5).put(header).put(ctx).putInt(counter).put(if (last) 1 else 0).array()

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var off = 0
        while (off < buf.size) {
            val r = input.read(buf, off, buf.size - off)
            if (r < 0) break
            off += r
        }
        return off
    }

    private fun peekEof(input: PushbackInputStream): Boolean {
        val b = input.read()
        if (b < 0) return true
        input.unread(b)
        return false
    }
}

/** Hexadecimal (java.util.Base64 no existe en API 24-25). */
object Hex {
    private const val DIGITS = "0123456789abcdef"
    fun encode(b: ByteArray): String = buildString(b.size * 2) {
        for (x in b) { append(DIGITS[(x.toInt() shr 4) and 15]); append(DIGITS[x.toInt() and 15]) }
    }
    fun decode(s: String): ByteArray {
        if (s.length % 2 != 0) throw VaultIntegrityException("Hexadecimal inválido")
        return ByteArray(s.length / 2) { i ->
            val hi = Character.digit(s[2 * i], 16); val lo = Character.digit(s[2 * i + 1], 16)
            if (hi < 0 || lo < 0) throw VaultIntegrityException("Hexadecimal inválido")
            ((hi shl 4) or lo).toByte()
        }
    }
}
