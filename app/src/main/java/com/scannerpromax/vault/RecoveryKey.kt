package com.scannerpromax.vault

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Clave de recuperación de la Bóveda: 24 símbolos Crockford base32 (120 bits aleatorios), en grupos de 4
 * («7KQ2-M9XA-…»). La GENERA la app (nunca la elige el usuario: así siempre tiene 120 bits de entropía y no se puede
 * adivinar por diccionario). Envuelve la DEK con AES-256-GCM bajo una clave derivada con PBKDF2-HMAC-SHA256.
 *
 * Sirve para no perder los documentos si la clave del Keystore se invalida (huella nueva con bóveda «solo huella»,
 * bloqueo de pantalla quitado, restablecimiento del Keystore) o para pasar los datos tras restaurar la app.
 */
object RecoveryKey {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val SYMBOLS = 24
    /** PBKDF2: con 120 bits de entropía la fuerza bruta es inviable; las iteraciones solo añaden margen. */
    const val DEFAULT_ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val CONTEXT = "vault-dek-recovery-v1"

    fun generate(random: SecureRandom = SecureRandom()): String {
        val sb = StringBuilder()
        repeat(SYMBOLS) { i ->
            if (i > 0 && i % 4 == 0) sb.append('-')
            sb.append(ALPHABET[random.nextInt(ALPHABET.length)])
        }
        return sb.toString()
    }

    /**
     * Forma canónica (sin guiones ni espacios, mayúsculas; O→0, I/L→1 como en Crockford) o null si no es una clave
     * válida. Tolera que el usuario la escriba en minúsculas o con espacios.
     */
    fun normalize(input: String): String? {
        val s = input.uppercase().filter { !it.isWhitespace() && it != '-' }
            .map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }.joinToString("")
        if (s.length != SYMBOLS || s.any { it !in ALPHABET }) return null
        return s
    }

    fun format(canonical: String): String = canonical.chunked(4).joinToString("-")

    @Serializable
    data class Wrapped(val salt: String, val iterations: Int, val blob: String)

    fun wrap(dek: ByteArray, code: String, iterations: Int = DEFAULT_ITERATIONS): Wrapped {
        val canonical = normalize(code) ?: throw IllegalArgumentException("Clave de recuperación no válida")
        val salt = VaultCrypto.randomBytes(SALT_BYTES)
        val kek = derive(canonical, salt, iterations)
        try {
            val blob = VaultCrypto.encryptBytes(kek, dek, CONTEXT)
            return Wrapped(Hex.encode(salt), iterations, Hex.encode(blob))
        } finally {
            kek.fill(0)
        }
    }

    /** DEK envuelta con la clave; [VaultIntegrityException] si la clave no es la correcta. */
    fun unwrap(wrapped: Wrapped, code: String): ByteArray {
        val canonical = normalize(code) ?: throw VaultIntegrityException("La clave de recuperación no tiene el formato correcto")
        val kek = derive(canonical, Hex.decode(wrapped.salt), wrapped.iterations)
        try {
            return try {
                VaultCrypto.decryptBytes(kek, Hex.decode(wrapped.blob), CONTEXT)
            } catch (e: VaultIntegrityException) {
                throw VaultIntegrityException("La clave de recuperación no es correcta", e)
            }
        } finally {
            kek.fill(0)
        }
    }

    /** PBKDF2-HMAC-SHA256 (RFC 8018) con 32 bytes de salida; propio porque PBKDF2WithHmacSHA256 no existe en API 24-25. */
    fun derive(canonical: String, salt: ByteArray, iterations: Int): ByteArray {
        require(iterations >= 1)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(canonical.toByteArray(Charsets.US_ASCII), "HmacSHA256"))
        mac.update(salt)
        mac.update(ByteBuffer.allocate(4).putInt(1).array())
        var u = mac.doFinal()
        val out = u.copyOf()
        for (i in 1 until iterations) {
            u = mac.doFinal(u)
            for (j in out.indices) out[j] = (out[j].toInt() xor u[j].toInt()).toByte()
        }
        return out
    }
}
