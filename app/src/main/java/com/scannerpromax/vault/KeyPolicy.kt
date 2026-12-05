package com.scannerpromax.vault

/**
 * Cómo se protege la clave maestra del Keystore y cómo se pide la autenticación, según la versión de Android y si se
 * permite el PIN del teléfono. Función pura (testeable en la JVM).
 *
 * Decisiones (ver PROGRESO.md › Bóveda › Diseño de seguridad):
 *  - Siempre que se puede, autenticación POR USO: la clave solo descifra la DEK dentro de la operación criptográfica que
 *    la huella/PIN acaba de autorizar (CryptoObject en BiometricPrompt). Ni malware ni otra pantalla pueden reutilizar
 *    una «ventana» de autenticación.
 *      · Solo biometría (cualquier API): setUserAuthenticationRequired + validez -1 / parámetros (0, BIOMETRIC_STRONG).
 *      · Biometría o PIN en Android 11+ (API 30): setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG or
 *        AUTH_DEVICE_CREDENTIAL): por uso y con CryptoObject también para el PIN.
 *  - Biometría o PIN en Android 7-10 (API 24-29): el Keystore no admite claves por uso desbloqueables con el PIN; se usa
 *    una ventana CORTA ([LEGACY_WINDOW_S] s) tras la autenticación y la clave se usa en el acto.
 *  - setInvalidatedByBiometricEnrollment:
 *      · true si la bóveda es «solo huella/cara»: quien conozca el PIN no puede registrar SU huella y abrirla.
 *      · false si se permite el PIN: el PIN ya abre la bóveda, invalidar la clave al añadir una huella no protege de nada
 *        y solo arriesga perder los datos.
 *    En ambos casos la clave se invalida si se quita el bloqueo seguro del teléfono (lo hace Android). Para eso está
 *    la clave de recuperación.
 */
data class KeyPolicy(
    /** true = autenticación por uso con CryptoObject; false = ventana de [timeoutSeconds] s sin CryptoObject. */
    val perUse: Boolean,
    val timeoutSeconds: Int,
    /** Autenticadores para BiometricPrompt (valores de androidx.biometric.BiometricManager.Authenticators). */
    val promptAuthenticators: Int,
    /** Tipos para KeyGenParameterSpec.setUserAuthenticationParameters (API 30+; KeyProperties.AUTH_*). */
    val keystoreAuthTypes: Int,
    val invalidatedByBiometricEnrollment: Boolean,
    val deviceCredential: Boolean,
) {
    companion object {
        // androidx.biometric.BiometricManager.Authenticators
        const val BIOMETRIC_STRONG = 0x000F
        const val BIOMETRIC_WEAK = 0x00FF
        const val DEVICE_CREDENTIAL = 0x8000
        // android.security.keystore.KeyProperties
        const val AUTH_DEVICE_CREDENTIAL = 1
        const val AUTH_BIOMETRIC_STRONG = 2
        const val LEGACY_WINDOW_S = 15

        fun of(sdk: Int, allowDeviceCredential: Boolean): KeyPolicy = when {
            !allowDeviceCredential -> KeyPolicy(
                perUse = true, timeoutSeconds = 0,
                promptAuthenticators = BIOMETRIC_STRONG,
                keystoreAuthTypes = AUTH_BIOMETRIC_STRONG,
                invalidatedByBiometricEnrollment = true,
                deviceCredential = false,
            )
            sdk >= 30 -> KeyPolicy(
                perUse = true, timeoutSeconds = 0,
                promptAuthenticators = BIOMETRIC_STRONG or DEVICE_CREDENTIAL,
                keystoreAuthTypes = AUTH_BIOMETRIC_STRONG or AUTH_DEVICE_CREDENTIAL,
                invalidatedByBiometricEnrollment = false,
                deviceCredential = true,
            )
            else -> KeyPolicy(
                perUse = false, timeoutSeconds = LEGACY_WINDOW_S,
                // androidx.biometric no admite BIOMETRIC_STRONG | DEVICE_CREDENTIAL en API 28-29.
                promptAuthenticators = if (sdk in 28..29) BIOMETRIC_WEAK or DEVICE_CREDENTIAL else BIOMETRIC_STRONG or DEVICE_CREDENTIAL,
                keystoreAuthTypes = AUTH_BIOMETRIC_STRONG or AUTH_DEVICE_CREDENTIAL,
                invalidatedByBiometricEnrollment = false,
                deviceCredential = true,
            )
        }
    }
}
