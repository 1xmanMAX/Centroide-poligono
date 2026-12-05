package com.scannerpromax.ui.vault

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import android.security.keystore.UserNotAuthenticatedException
import android.view.WindowManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.scannerpromax.vault.KeyPolicy
import com.scannerpromax.vault.VaultManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** El usuario canceló la huella/PIN. */
class VaultAuthCancelled : Exception("Cancelado")

/** La autenticación falló (demasiados intentos, error del sensor…): [message] es para el usuario. */
class VaultAuthFailed(message: String) : Exception(message)

/**
 * Autoriza un Cipher del Keystore con BiometricPrompt según [policy]:
 *  - por uso: el Cipher se crea ANTES y va como CryptoObject (solo esa operación queda autorizada);
 *  - ventana de tiempo (Android 7-10 con PIN): primero la huella/PIN y luego se crea el Cipher (válido 15 s).
 * [cipher] puede lanzar VaultKeyInvalidatedException (clave invalidada): se propaga tal cual.
 */
suspend fun authorizeCipher(
    activity: FragmentActivity,
    manager: VaultManager,
    policy: KeyPolicy,
    title: String,
    subtitle: String,
    cipher: () -> Cipher,
): Cipher {
    manager.authInProgress = true
    try {
        return if (policy.perUse) {
            val c = withContext(Dispatchers.IO) { cipher() }
            activity.biometricPrompt(title, subtitle, policy, c) ?: c
        } else {
            activity.biometricPrompt(title, subtitle, policy, null)
            try {
                withContext(Dispatchers.IO) { cipher() }
            } catch (_: UserNotAuthenticatedException) {
                throw VaultAuthFailed("No se pudo confirmar tu identidad. Usa tu huella o el PIN del teléfono.")
            }
        }
    } finally {
        manager.authInProgress = false
    }
}

private suspend fun FragmentActivity.biometricPrompt(title: String, subtitle: String, policy: KeyPolicy, crypto: Cipher?): Cipher? =
    suspendCancellableCoroutine { cont ->
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (cont.isActive) cont.resume(result.cryptoObject?.cipher)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!cont.isActive) return
                    val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON || errorCode == BiometricPrompt.ERROR_CANCELED
                    cont.resumeWithException(if (cancelled) VaultAuthCancelled() else VaultAuthFailed(errString.toString()))
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(policy.promptAuthenticators)
            .setConfirmationRequired(false)
            .apply { if (policy.promptAuthenticators and KeyPolicy.DEVICE_CREDENTIAL == 0) setNegativeButtonText("Cancelar") }
            .build()
        if (crypto != null) prompt.authenticate(info, BiometricPrompt.CryptoObject(crypto)) else prompt.authenticate(info)
        cont.invokeOnCancellation { runCatching { prompt.cancelAuthentication() } }
    }

fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c != null) {
        if (c is FragmentActivity) return c
        c = (c as? ContextWrapper)?.baseContext
    }
    return null
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c != null) {
        if (c is Activity) return c
        c = (c as? ContextWrapper)?.baseContext
    }
    return null
}

/** Ajustes de seguridad del teléfono (bloqueo de pantalla, huellas). */
fun openSecuritySettings(context: Context) {
    val intents = listOf(Intent(Settings.ACTION_SECURITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))
    for (i in intents) {
        try {
            context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Throwable) {
        }
    }
}

/** Contador de pantallas que piden FLAG_SECURE (varias pueden solaparse durante una transición). */
private object SecureFlag {
    var count = 0
}

/**
 * FLAG_SECURE mientras esta pantalla esté compuesta: sin capturas ni grabación de pantalla y con la miniatura de
 * Recientes en negro (Android la toma del último frame, que ya lleva la marca).
 */
@Composable
fun SecureWindow() {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        val w = activity?.window
        if (w != null) {
            SecureFlag.count++
            w.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (w != null) {
                SecureFlag.count = (SecureFlag.count - 1).coerceAtLeast(0)
                if (SecureFlag.count == 0) w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}
