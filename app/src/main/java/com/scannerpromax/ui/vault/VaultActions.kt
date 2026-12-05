package com.scannerpromax.ui.vault

import androidx.fragment.app.FragmentActivity
import com.scannerpromax.di.AppContainer
import com.scannerpromax.domain.PdfOptions
import com.scannerpromax.domain.PdfTextMode
import com.scannerpromax.pdf.PdfPageInput
import com.scannerpromax.ui.components.safeFileName
import com.scannerpromax.vault.KeyPolicy
import com.scannerpromax.vault.VaultItem
import com.scannerpromax.vault.VaultKeyInvalidatedException
import com.scannerpromax.vault.VaultManager
import com.scannerpromax.vault.VaultState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Texto de la petición de huella según la política. */
internal fun promptSubtitle(policy: KeyPolicy) =
    if (policy.deviceCredential) "Usa tu huella, tu cara o el PIN del teléfono" else "Usa tu huella o tu cara"

/** Problema que impide autenticar (bloqueo de pantalla, sin huella): se muestra con «Abrir ajustes de seguridad». */
class VaultSetupProblem(val problem: VaultManager.AuthProblem) : Exception(problem.message)

/**
 * Desbloquea la Bóveda con la huella/PIN si está bloqueada (true si queda abierta). Lanza [VaultSetupProblem],
 * [VaultKeyInvalidatedException], [VaultAuthFailed] o [VaultAuthCancelled].
 */
suspend fun unlockVault(activity: FragmentActivity, vault: VaultManager): Boolean {
    when (vault.store.state.value) {
        VaultState.UNLOCKED -> return true
        VaultState.NOT_CREATED -> return false
        VaultState.LOCKED -> Unit
    }
    val policy = vault.currentKeyPolicy()
    vault.authProblem(policy)?.let { throw VaultSetupProblem(it) }
    val cipher = authorizeCipher(activity, vault, policy, "Abrir la Bóveda", promptSubtitle(policy)) { vault.unlockCipher() }
    withContext(Dispatchers.IO) { vault.unlock(cipher) }
    return true
}

/** Crea la Bóveda: clave nueva del Keystore + huella/PIN + DEK envuelta (y clave de recuperación si se da). */
suspend fun createVault(activity: FragmentActivity, vault: VaultManager, allowPin: Boolean, recoveryCode: String?) {
    val policy = vault.newKeyPolicy(allowPin)
    vault.authProblem(policy)?.let { throw VaultSetupProblem(it) }
    withContext(Dispatchers.IO) { vault.store.saveConfig(vault.store.config().copy(allowDeviceCredential = allowPin)) }
    val alias = withContext(Dispatchers.IO) { vault.newMasterKey(policy) }
    try {
        val cipher = authorizeCipher(activity, vault, policy, "Crear la Bóveda", promptSubtitle(policy)) { vault.encryptCipher(alias) }
        withContext(Dispatchers.IO) { vault.create(alias, cipher, policy, recoveryCode) }
    } catch (t: Throwable) {
        vault.discardKey(alias)
        throw t
    }
}

/**
 * Vuelve a proteger la DEK (ya abierta) con una clave nueva del Keystore: tras entrar con la clave de recuperación o
 * al cambiar «Permitir el PIN del teléfono».
 */
suspend fun rewrapVault(activity: FragmentActivity, vault: VaultManager, allowPin: Boolean) {
    val policy = vault.newKeyPolicy(allowPin)
    vault.authProblem(policy)?.let { throw VaultSetupProblem(it) }
    val alias = withContext(Dispatchers.IO) { vault.newMasterKey(policy) }
    try {
        val cipher = authorizeCipher(activity, vault, policy, "Proteger la Bóveda", promptSubtitle(policy)) { vault.encryptCipher(alias) }
        withContext(Dispatchers.IO) { vault.rewrap(alias, cipher, policy) }
    } catch (t: Throwable) {
        vault.discardKey(alias)
        throw t
    }
}

/**
 * PDF SIN cifrar de un documento de la Bóveda en su carpeta temporal (cacheDir/vault_tmp, se borra al bloquear): solo
 * para compartir o exportar a petición del usuario.
 */
suspend fun buildVaultPdf(container: AppContainer, item: VaultItem, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
    val store = container.vault.store
    if (item.pages.isEmpty()) throw IOException("Este documento no tiene páginas")
    val settings = container.settings.settings.first()
    val dir = store.newTempDir()
    val inputs = item.pages.mapIndexed { i, p ->
        val ext = p.image.substringAfterLast('.', "jpg")
        val f = File(dir, "p${i + 1}.$ext")
        f.writeBytes(store.readBytes(item.id, p.image))
        progress(0.4f * (i + 1) / item.pages.size)
        PdfPageInput(f, null)
    }
    val out = File(dir, safeFileName(item.title) + ".pdf")
    val options = PdfOptions(
        pageSize = settings.pdfPageSize,
        quality = settings.exportQuality,
        searchable = false,
        textMode = PdfTextMode.SOLO_IMAGEN,
    )
    container.pdfExporter.export(inputs, options, out) { p -> progress(0.4f + 0.6f * p) }
    inputs.forEach { com.scannerpromax.vault.SecureDelete.wipe(it.imageFile) }
    out
}
