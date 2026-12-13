package com.scannerpromax.vault

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.biometric.BiometricManager
import com.scannerpromax.data.DocumentRepository
import com.scannerpromax.domain.ScanMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.crypto.Cipher

/**
 * Bóveda en la app: une [VaultStore] (cifrado), el Keystore ([KeystoreMasterKey]), la lista normal de documentos
 * ([DocumentRepository]) y el ciclo de vida (bloqueo al pasar a segundo plano y por inactividad).
 */
class VaultManager(private val context: Context, private val repo: () -> DocumentRepository) {
    val store = VaultStore(File(context.filesDir, VAULT_DIR), File(context.cacheDir, TMP_DIR))
    private val stagingRoot = File(context.filesDir, RESTORE_DIR)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ticker: Job? = null

    /** La autenticación (BiometricPrompt / PIN) está en pantalla: no bloquear por pasar a segundo plano. */
    @Volatile var authInProgress = false
    /** Hay una pantalla del sistema abierta a petición de la bóveda (elegir dónde guardar el PDF): no bloquear. */
    @Volatile var externalPickerOpen = false
    /** Se compartió algo hace poco: al bloquear, el temporal se conserva unos minutos para que la otra app lo lea. */
    @Volatile private var shareGraceUntil = 0L

    private val source = RepoSource()
    val mover = VaultMover(store, source, stagingRoot)

    init {
        store.onLocked = { ticker?.cancel(); ticker = null }
    }

    /** Al iniciar la app: temporales descifrados y restos de un «Sacar» interrumpido, fuera. */
    fun startupCleanup() {
        runCatching { store.wipeTemp() }
        runCatching { SecureDelete.wipeTree(stagingRoot) }
    }

    // ------------------------------------------------------------------ autenticación y claves

    /** Política para CREAR una clave nueva (según Ajustes › Bóveda › Permitir PIN). */
    fun newKeyPolicy(allowPin: Boolean = store.config().allowDeviceCredential): KeyPolicy =
        KeyPolicy.of(Build.VERSION.SDK_INT, allowPin)

    /** Política de la clave EXISTENTE (con la que se creó). */
    fun currentKeyPolicy(): KeyPolicy {
        val k = store.keys()
        return KeyPolicy.of(Build.VERSION.SDK_INT, k?.deviceCredential ?: store.config().allowDeviceCredential)
    }

    /** ¿Se puede autenticar con [policy]? null = sí; si no, el motivo para mostrarlo. */
    fun authProblem(policy: KeyPolicy): AuthProblem? {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isDeviceSecure != true) return AuthProblem.NO_SECURE_LOCK
        val bm = BiometricManager.from(context)
        if (!policy.deviceCredential) {
            return when (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
                BiometricManager.BIOMETRIC_SUCCESS -> null
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> AuthProblem.NO_BIOMETRIC_ENROLLED
                else -> AuthProblem.NO_BIOMETRIC_HARDWARE
            }
        }
        return null
    }

    fun hasStrongBiometric(): Boolean =
        BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    /** Cipher para desbloquear (con clave por uso hay que pasarlo por BiometricPrompt antes de usarlo). */
    fun unlockCipher(): Cipher {
        val k = store.keys() ?: throw java.io.IOException("La Bóveda no existe")
        return KeystoreMasterKey.decryptCipher(k.keystoreAlias, store.keystoreIv())
    }

    fun unlock(cipher: Cipher) {
        store.unlock(cipher)
        onUnlocked()
    }

    fun unlockWithRecovery(code: String) {
        store.unlockWithRecovery(code)
        onUnlocked()
    }

    /** Crea una clave nueva del Keystore y devuelve su alias (el Cipher se pide con [encryptCipher] al autenticar). */
    fun newMasterKey(policy: KeyPolicy): String {
        val alias = KeystoreMasterKey.newAlias()
        KeystoreMasterKey.create(alias, policy)
        return alias
    }

    fun encryptCipher(alias: String): Cipher = KeystoreMasterKey.encryptCipher(alias)

    fun create(alias: String, cipher: Cipher, policy: KeyPolicy, recoveryCode: String?) {
        store.create(cipher, alias, policy, recoveryCode)
        KeystoreMasterKey.deleteAllExcept(alias)
        onUnlocked()
    }

    /** Envuelve la DEK con la clave nueva [alias] y borra las antiguas (tras recuperar o al cambiar «Permitir PIN»). */
    fun rewrap(alias: String, cipher: Cipher, policy: KeyPolicy) {
        store.rewrap(cipher, alias, policy)
        store.saveConfig(store.config().copy(allowDeviceCredential = policy.deviceCredential))
        KeystoreMasterKey.deleteAllExcept(alias)
    }

    fun discardKey(alias: String) = KeystoreMasterKey.delete(alias)

    private fun onUnlocked() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive && store.isUnlocked) {
                delay(TICK_MS)
                if (scanInProgress) store.touch()
                else if (!authInProgress && !externalPickerOpen) store.lockIfIdle()
            }
        }
    }

    // ------------------------------------------------------------------ bloqueo

    fun touch() = store.touch()

    fun lock() = store.lock()

    /** La app pasó a segundo plano (MainActivity.onStop). */
    fun onAppBackground() {
        if (authInProgress || externalPickerOpen || !store.isUnlocked) return
        // Con una operación en curso (cifrar, sacar, PDF) el bloqueo se aplaza hasta que termine: VaultStore.lockWhenIdle.
        if (System.currentTimeMillis() < shareGraceUntil) {
            // Compartiendo: la DEK se borra ya, el PDF temporal a los pocos minutos (o al volver a iniciar la app).
            store.lockWhenIdle(wipeTemp = false)
            scope.launch {
                delay(SHARE_GRACE_MS)
                if (!store.isUnlocked) store.wipeTemp()
            }
        } else {
            store.lockWhenIdle()
        }
    }

    /**
     * Escaneando DENTRO de la Bóveda (cámara → revisión → editor): no se bloquea al salir de sus pantallas ni por
     * inactividad, para no pedir la huella otra vez al volver. Salir de la app sí la bloquea ([onAppBackground]).
     */
    @Volatile var scanInProgress = false
        set(value) {
            field = value
            if (value) store.touch()
        }

    /** Se salió de las pantallas de la Bóveda (navegación dentro de la app). */
    fun onLeftVault() {
        if (scanInProgress) return
        if (store.config().timeout.lockOnLeave && !authInProgress && !externalPickerOpen) store.lockWhenIdle()
    }

    /** Operación larga con la DEK: no se bloquea a mitad (ni por inactividad, ni al salir de la app); al terminar, sí. */
    suspend fun <T> busy(block: suspend () -> T): T {
        store.beginBusy()
        try {
            return block()
        } finally {
            store.endBusy()
        }
    }

    fun markSharing() {
        shareGraceUntil = System.currentTimeMillis() + SHARE_GRACE_MS
    }

    /** Borra la bóveda entera y las claves del Keystore. */
    fun reset() {
        store.reset()
        KeystoreMasterKey.deleteAllExcept(null)
    }

    // ------------------------------------------------------------------ documentos

    /** Documento nuevo para escanear DENTRO de la bóveda (oculto en la lista normal). */
    suspend fun newScanDocument(mode: ScanMode): String = repo().createForVault(mode).id

    suspend fun moveToVault(docId: String): VaultItem = busy { withContext(Dispatchers.IO) { mover.moveToVault(docId) } }

    suspend fun importPending(): Int = busy {
        withContext(Dispatchers.IO) {
            runCatching { mover.importPending() }.onFailure { Log.w(TAG, "No se pudieron cifrar los escaneos pendientes", it) }.getOrDefault(0)
        }
    }

    suspend fun restore(itemId: String): String = busy { withContext(Dispatchers.IO) { mover.restore(itemId) } }

    /** Adaptador de la lista normal de documentos para [VaultMover]. */
    private inner class RepoSource : VaultDocSource {
        override suspend fun prepare(docId: String): PreparedDoc? {
            val r = repo()
            r.get(docId) ?: return null
            val doc = r.prepareForVault(docId)
            val dir = r.docDir(docId)
            return PreparedDoc(
                id = doc.id,
                title = doc.title,
                mode = doc.mode.name,
                dir = dir,
                pages = doc.pages.map { p ->
                    VaultPage(
                        image = p.processedFile?.takeIf { File(dir, it).isFile } ?: p.originalFile,
                        thumb = p.thumbFile?.takeIf { File(dir, it).isFile },
                    )
                },
            )
        }

        override suspend fun purge(docId: String) {
            val r = repo()
            val title = r.get(docId)?.title
            r.delete(docId, secure = true)
            purgeCaches(title)
        }

        override suspend fun adopt(staging: File): String = repo().adoptFromVault(staging).id

        override fun pendingIds(): Set<String> = repo().vaultPendingIds()

        override fun skip(relPath: String): Boolean = relPath == DocumentRepository.VAULT_PENDING
    }

    /** Miniaturas en la caché de Coil y PDF/imágenes compartidos antes con el mismo nombre. */
    private fun purgeCaches(title: String?) {
        runCatching {
            val loader = coil.Coil.imageLoader(context)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        if (title != null) {
            val base = com.scannerpromax.ui.components.safeFileName(title)
            listOf("share", "exports", "attach").map { File(context.cacheDir, it) }.forEach { d ->
                d.walkTopDown().filter { it.isFile && it.name.startsWith(base) }.forEach { SecureDelete.wipe(it) }
            }
        }
    }

    enum class AuthProblem(val message: String) {
        NO_SECURE_LOCK(
            "Este teléfono no tiene un bloqueo de pantalla seguro (PIN, patrón o contraseña). La Bóveda lo necesita para " +
                "proteger la clave de cifrado: configúralo en los Ajustes de seguridad y vuelve.",
        ),
        NO_BIOMETRIC_ENROLLED(
            "No hay ninguna huella o cara registrada. Regístrala en los Ajustes de seguridad o permite el PIN del teléfono " +
                "en Ajustes › Bóveda.",
        ),
        NO_BIOMETRIC_HARDWARE(
            "Este teléfono no tiene un lector biométrico seguro disponible. Permite el PIN del teléfono en Ajustes › Bóveda.",
        ),
    }

    companion object {
        private const val TAG = "Vault"
        const val VAULT_DIR = "vault"
        const val TMP_DIR = "vault_tmp"
        const val RESTORE_DIR = "vault_restore"
        private const val TICK_MS = 1_000L
        private const val SHARE_GRACE_MS = 3 * 60_000L
    }
}
