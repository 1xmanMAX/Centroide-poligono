package com.scannerpromax.vault

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** La clave del Keystore ya no sirve (huella nueva con bóveda «solo huella», bloqueo de pantalla quitado…). */
class VaultKeyInvalidatedException(cause: Throwable? = null) :
    java.io.IOException("La clave de la Bóveda en este teléfono dejó de ser válida", cause)

/**
 * Clave maestra AES-256-GCM del Android Keystore que envuelve la DEK de la Bóveda. Nunca sale del hardware seguro
 * (TEE o StrongBox si el teléfono lo tiene) y solo se puede usar tras autenticar al usuario según [KeyPolicy].
 */
object KeystoreMasterKey {
    private const val PROVIDER = "AndroidKeyStore"
    const val ALIAS_PREFIX = "vault_master_"

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    fun newAlias(): String = ALIAS_PREFIX + System.currentTimeMillis()

    /** Crea la clave [alias] con la política dada (StrongBox si está disponible). Devuelve si quedó en StrongBox. */
    fun create(alias: String, policy: KeyPolicy): Boolean {
        val strongBox = Build.VERSION.SDK_INT >= 28
        if (strongBox) {
            try {
                generate(alias, policy, strongBox = true)
                return true
            } catch (_: Throwable) {
                // StrongBoxUnavailableException (o un StrongBox que no admite esta combinación): TEE normal.
                runCatching { keyStore().deleteEntry(alias) }
            }
        }
        generate(alias, policy, strongBox = false)
        return false
    }

    private fun generate(alias: String, policy: KeyPolicy, strongBox: Boolean) {
        val b = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= 30) {
            b.setUserAuthenticationParameters(policy.timeoutSeconds, policy.keystoreAuthTypes)
        } else {
            @Suppress("DEPRECATION")
            b.setUserAuthenticationValidityDurationSeconds(if (policy.perUse) -1 else policy.timeoutSeconds)
        }
        b.setInvalidatedByBiometricEnrollment(policy.invalidatedByBiometricEnrollment)
        if (strongBox && Build.VERSION.SDK_INT >= 28) b.setIsStrongBoxBacked(true)
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(b.build()) }.generateKey()
    }

    private fun key(alias: String): SecretKey =
        keyStore().getKey(alias, null) as? SecretKey ?: throw VaultKeyInvalidatedException()

    /** Cipher de cifrado (IV del Keystore). Con clave por uso, se autoriza en BiometricPrompt (CryptoObject). */
    fun encryptCipher(alias: String): Cipher = wrapInvalidation {
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(alias)) }
    }

    fun decryptCipher(alias: String, iv: ByteArray): Cipher = wrapInvalidation {
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(alias), GCMParameterSpec(128, iv)) }
    }

    fun delete(alias: String) {
        runCatching { keyStore().deleteEntry(alias) }
    }

    /** Borra todas las claves de la Bóveda menos [keep]. */
    fun deleteAllExcept(keep: String?) {
        runCatching {
            val ks = keyStore()
            ks.aliases().toList().filter { it.startsWith(ALIAS_PREFIX) && it != keep }.forEach { ks.deleteEntry(it) }
        }
    }

    private inline fun <T> wrapInvalidation(block: () -> T): T = try {
        block()
    } catch (e: KeyPermanentlyInvalidatedException) {
        throw VaultKeyInvalidatedException(e)
    }
}
