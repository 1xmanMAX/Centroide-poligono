package com.scannerpromax.vault

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.crypto.Cipher

/**
 * Almacén cifrado de la Bóveda (JVM puro: sin Keystore ni Android; la clave maestra llega como [Cipher] ya autorizado).
 *
 * Disco (filesDir/vault, excluido de las copias de seguridad):
 *  - config.json  ajustes no secretos ([VaultConfig]).
 *  - keys.json    DEK envuelta por el Keystore (y opcionalmente por la clave de recuperación) ([VaultKeys]).
 *  - index.bin    índice CIFRADO ([VaultIndex]: títulos, categorías, páginas, rutas → blobs).
 *  - blobs/ID/X   cada archivo del documento cifrado con la DEK (contexto «item:ID/blob:X»).
 * Temporales descifrados: [tmpDir] (cacheDir/vault_tmp), se borran al bloquear y al iniciar la app.
 *
 * La DEK solo vive en memoria mientras la bóveda está desbloqueada ([lock] la sobrescribe con ceros).
 */
class VaultStore(
    val root: File,
    val tmpDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val configFile get() = File(root, "config.json")
    private val keysFile get() = File(root, "keys.json")
    private val indexFile get() = File(root, "index.bin")
    private val blobsDir get() = File(root, "blobs")

    @Volatile private var dek: ByteArray? = null
    @Volatile private var lastActivity: Long = 0L
    /** La DEK se abrió con la clave de recuperación: hay que volver a envolverla con una clave nueva del Keystore. */
    @Volatile var needsRewrap: Boolean = false
        private set

    private val _state = MutableStateFlow(if (keysFile.isFile) VaultState.LOCKED else VaultState.NOT_CREATED)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    private val _items = MutableStateFlow<List<VaultItem>>(emptyList())
    /** Documentos de la bóveda (vacío mientras está bloqueada: el índice está cifrado). */
    val items: StateFlow<List<VaultItem>> = _items.asStateFlow()

    /** Se llama al bloquear (la UI borra sus miniaturas descifradas en memoria). */
    @Volatile var onLocked: (() -> Unit)? = null

    val isCreated: Boolean get() = keysFile.isFile
    val isUnlocked: Boolean get() = dek != null

    // ------------------------------------------------------------------ ajustes y claves

    fun config(): VaultConfig = runCatching { json.decodeFromString(VaultConfig.serializer(), configFile.readText()) }
        .getOrDefault(VaultConfig())

    fun saveConfig(c: VaultConfig) = synchronized(lock) {
        root.mkdirs()
        writeAtomic(configFile, json.encodeToString(VaultConfig.serializer(), c).toByteArray())
    }

    fun keys(): VaultKeys? = runCatching { json.decodeFromString(VaultKeys.serializer(), keysFile.readText()) }.getOrNull()

    val hasRecovery: Boolean get() = keys()?.recovery != null

    /** IV con el que se envolvió la DEK en el Keystore (para preparar el Cipher de descifrado). */
    fun keystoreIv(): ByteArray {
        val k = keys() ?: throw IOException("La Bóveda no existe")
        return Hex.decode(k.keystoreWrapped).copyOfRange(0, GCM_IV)
    }

    /**
     * Crea la bóveda: DEK nueva envuelta con [encryptCipher] (clave del Keystore, ya autorizada) y, si se da, con la
     * clave de recuperación [recoveryCode]. Queda DESBLOQUEADA.
     */
    fun create(
        encryptCipher: Cipher, alias: String, policy: KeyPolicy, recoveryCode: String?,
        recoveryIterations: Int = RecoveryKey.DEFAULT_ITERATIONS,
    ) = synchronized(lock) {
        if (isCreated) throw IOException("La Bóveda ya existe")
        root.mkdirs()
        val newDek = VaultCrypto.newKey()
        val keys = VaultKeys(
            keystoreAlias = alias,
            keystoreWrapped = wrapWith(encryptCipher, newDek),
            recovery = recoveryCode?.let { RecoveryKey.wrap(newDek, it, recoveryIterations) },
            perUseAuth = policy.perUse,
            deviceCredential = policy.deviceCredential,
            createdAt = clock(),
        )
        dek = newDek
        writeIndex(VaultIndex())
        writeAtomic(keysFile, json.encodeToString(VaultKeys.serializer(), keys).toByteArray())
        _items.value = emptyList()
        needsRewrap = false
        touch()
        _state.value = VaultState.UNLOCKED
    }

    /** Desbloquea con el Cipher de descifrado del Keystore ya autorizado (CryptoObject o ventana de tiempo). */
    fun unlock(decryptCipher: Cipher) = synchronized(lock) {
        val k = keys() ?: throw IOException("La Bóveda no existe")
        val wrapped = Hex.decode(k.keystoreWrapped)
        decryptCipher.updateAAD(KEYSTORE_AAD)
        val plain = try {
            decryptCipher.doFinal(wrapped, GCM_IV, wrapped.size - GCM_IV)
        } catch (e: javax.crypto.AEADBadTagException) {
            throw VaultIntegrityException("La clave del teléfono no abre esta Bóveda", e)
        }
        openWith(plain)
    }

    /** Desbloquea con la clave de recuperación. Después hay que llamar a [rewrap] con una clave nueva del Keystore. */
    fun unlockWithRecovery(code: String) = synchronized(lock) {
        val k = keys() ?: throw IOException("La Bóveda no existe")
        val w = k.recovery ?: throw IOException("Esta Bóveda no tiene clave de recuperación")
        openWith(RecoveryKey.unwrap(w, code))
        needsRewrap = true
    }

    /** Vuelve a envolver la DEK (abierta) con otra clave del Keystore (tras recuperar o al cambiar «Permitir PIN»). */
    fun rewrap(encryptCipher: Cipher, alias: String, policy: KeyPolicy) = synchronized(lock) {
        val k = keys() ?: throw IOException("La Bóveda no existe")
        val d = dek ?: throw VaultLockedException()
        val updated = k.copy(
            keystoreAlias = alias, keystoreWrapped = wrapWith(encryptCipher, d),
            perUseAuth = policy.perUse, deviceCredential = policy.deviceCredential,
        )
        writeAtomic(keysFile, json.encodeToString(VaultKeys.serializer(), updated).toByteArray())
        needsRewrap = false
    }

    /** Pone (o quita con null) la clave de recuperación. Requiere la bóveda abierta. */
    fun setRecovery(code: String?, iterations: Int = RecoveryKey.DEFAULT_ITERATIONS) = synchronized(lock) {
        val k = keys() ?: throw IOException("La Bóveda no existe")
        val d = dek ?: throw VaultLockedException()
        val updated = k.copy(recovery = code?.let { RecoveryKey.wrap(d, it, iterations) })
        writeAtomic(keysFile, json.encodeToString(VaultKeys.serializer(), updated).toByteArray())
    }

    private fun openWith(plainDek: ByteArray) {
        if (plainDek.size != VaultCrypto.KEY_BYTES) throw VaultIntegrityException("Clave de datos inválida")
        val idx = try {
            readIndex(plainDek)
        } catch (t: Throwable) {
            plainDek.fill(0)
            throw t
        }
        dek = plainDek
        _items.value = idx.items
        touch()
        _state.value = VaultState.UNLOCKED
    }

    /** Bloquea: borra la DEK de memoria, los temporales descifrados y la lista. */
    fun lock() = lock(wipeTemp = true)

    // ------------------------------------------------------------------ operaciones en curso

    private val busyCount = java.util.concurrent.atomic.AtomicInteger(0)
    /** Bloqueo pedido (segundo plano, inactividad, salir) durante una operación: se aplica al terminarla. */
    @Volatile private var deferredLock: Boolean? = null

    /** Hay una operación que usa la DEK (cifrar, descifrar, generar un PDF…): no se bloquea hasta que termine. */
    val isBusy: Boolean get() = busyCount.get() > 0

    /** Marca el comienzo de una operación larga (emparejar SIEMPRE con [endBusy] en un finally). */
    fun beginBusy() {
        busyCount.incrementAndGet()
        touch()
    }

    /** Fin de la operación: si mientras tanto se pidió bloquear, se bloquea ahora. */
    fun endBusy() {
        val left = busyCount.decrementAndGet().coerceAtLeast(0)
        if (left == 0) busyCount.set(0)
        touch()
        if (left == 0) {
            val pending = deferredLock
            deferredLock = null
            if (pending != null && isUnlocked) lock(wipeTemp = pending)
        }
    }

    /** Ejecuta [block] como operación en curso ([beginBusy] / [endBusy]). */
    inline fun <T> busy(block: () -> T): T {
        beginBusy()
        try {
            return block()
        } finally {
            endBusy()
        }
    }

    /**
     * Bloqueo «automático» (segundo plano, inactividad, salir de la Bóveda): si hay una operación en curso se aplaza hasta
     * que termine (bloquear a mitad borraría la DEK y la operación fallaría). Devuelve true si bloqueó ya.
     */
    fun lockWhenIdle(wipeTemp: Boolean = true): Boolean {
        if (!isUnlocked) return false
        if (isBusy) {
            // se borra el temporal si alguna de las peticiones lo pide (lo más seguro)
            deferredLock = (deferredLock ?: false) || wipeTemp
            return false
        }
        lock(wipeTemp)
        return true
    }

    /** Bloquea pero deja los temporales (se acaba de compartir uno: quien llama los borra a los pocos minutos). */
    fun lockKeepingTemp() = lock(wipeTemp = false)

    private fun lock(wipeTemp: Boolean) {
        deferredLock = null
        synchronized(lock) {
            dek?.fill(0)
            dek = null
            _items.value = emptyList()
            if (isCreated) _state.value = VaultState.LOCKED
        }
        if (wipeTemp) wipeTemp()
        runCatching { onLocked?.invoke() }
    }

    // ------------------------------------------------------------------ inactividad

    fun touch(now: Long = clock()) {
        lastActivity = now
    }

    /** ¿Pasó el tiempo de inactividad configurado? (false si está bloqueada). */
    fun idleExpired(now: Long = clock(), timeout: VaultLockTimeout = config().timeout): Boolean =
        isUnlocked && now - lastActivity >= timeout.idleMs

    /** Bloquea si venció la inactividad; devuelve true si bloqueó. */
    fun lockIfIdle(now: Long = clock(), timeout: VaultLockTimeout = config().timeout): Boolean {
        if (isBusy) {
            // una operación larga (sin toques: la capa de progreso los bloquea) cuenta como actividad
            touch(now)
            return false
        }
        if (!idleExpired(now, timeout)) return false
        lock()
        return true
    }

    // ------------------------------------------------------------------ documentos

    /**
     * Cifra todos los archivos de [src] (recursivo, salvo los que [skip] descarta) como un documento nuevo de la bóveda.
     * No borra [src]: lo hace quien llama tras comprobar que se guardó (borrado seguro).
     */
    fun importDirectory(
        src: File,
        title: String,
        category: VaultCategory,
        mode: String?,
        sourceDocId: String?,
        pages: List<VaultPage>,
        skip: (String) -> Boolean = { false },
    ): VaultItem {
        val id = newId()
        val dir = File(blobsDir, id)
        val files = LinkedHashMap<String, String>()
        try {
            withKey { key ->
                src.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.relativeTo(src).invariantSeparatorsPath
                    if (skip(rel) || f.name.endsWith(".tmp")) return@forEach
                    val blob = newId()
                    VaultCrypto.encryptFile(key, f, File(dir, blob), blobContext(id, blob))
                    files[rel] = blob
                }
            }
            val now = clock()
            val item = VaultItem(
                id = id, title = title, category = category.key, createdAt = now, updatedAt = now, mode = mode,
                sourceDocId = sourceDocId, pages = pages.filter { it.image in files }
                    .map { p -> if (p.thumb != null && p.thumb !in files) p.copy(thumb = null) else p },
                files = files,
            )
            mutateIndex { it + item }
            return item
        } catch (t: Throwable) {
            SecureDelete.wipeTree(dir)
            throw t
        }
    }

    /** Cifra bytes sueltos como un documento nuevo (p. ej. importar un PDF). [name] = ruta relativa. */
    fun importBytes(title: String, category: VaultCategory, name: String, bytes: ByteArray, page: VaultPage? = null): VaultItem {
        val id = newId()
        val blob = newId()
        try {
            withKey { key -> VaultCrypto.encryptBytesToFile(key, bytes, File(File(blobsDir, id), blob), blobContext(id, blob)) }
            val now = clock()
            val item = VaultItem(id, title, category.key, now, now, pages = listOfNotNull(page), files = mapOf(name to blob))
            mutateIndex { it + item }
            return item
        } catch (t: Throwable) {
            SecureDelete.wipeTree(File(blobsDir, id))
            throw t
        }
    }

    fun item(id: String): VaultItem? = _items.value.firstOrNull { it.id == id }

    /** Descifra en memoria un archivo de un documento (miniaturas, páginas para ver). */
    fun readBytes(itemId: String, relPath: String): ByteArray {
        val item = item(itemId) ?: throw IOException("Documento no encontrado en la Bóveda")
        val blob = item.files[relPath] ?: throw IOException("Archivo no encontrado: $relPath")
        return withKey { key -> VaultCrypto.decryptFileToBytes(key, File(File(blobsDir, itemId), blob), blobContext(itemId, blob)) }
    }

    /** Descifra todo el documento en [dst] (Sacar de la Bóveda). */
    fun exportItem(itemId: String, dst: File) {
        val item = item(itemId) ?: throw IOException("Documento no encontrado en la Bóveda")
        withKey { key ->
            item.files.forEach { (rel, blob) ->
                val out = safeChild(dst, rel)
                VaultCrypto.decryptFile(key, File(File(blobsDir, itemId), blob), out, blobContext(itemId, blob))
            }
        }
    }

    /** Descifra un archivo a un temporal en [tmpDir] (ver / compartir). Se borra al bloquear. */
    fun decryptToTemp(itemId: String, relPath: String, fileName: String): File {
        val item = item(itemId) ?: throw IOException("Documento no encontrado en la Bóveda")
        val blob = item.files[relPath] ?: throw IOException("Archivo no encontrado: $relPath")
        val out = File(newTempDir(), fileName)
        withKey { key -> VaultCrypto.decryptFile(key, File(File(blobsDir, itemId), blob), out, blobContext(itemId, blob)) }
        return out
    }

    /** Carpeta temporal nueva dentro de [tmpDir]. */
    fun newTempDir(): File = File(tmpDir, newId()).apply { mkdirs() }

    fun rename(itemId: String, title: String) {
        val clean = title.trim().ifEmpty { return }
        mutateIndex { list -> list.map { if (it.id == itemId) it.copy(title = clean, updatedAt = clock()) else it } }
    }

    fun setCategory(itemId: String, category: VaultCategory) =
        mutateIndex { list -> list.map { if (it.id == itemId) it.copy(category = category.key, updatedAt = clock()) else it } }

    /** Elimina un documento de la bóveda (índice y blobs). */
    fun delete(itemId: String) {
        mutateIndex { list -> list.filterNot { it.id == itemId } }
        SecureDelete.wipeTree(File(blobsDir, itemId))
    }

    /** Borra la bóveda ENTERA (claves, índice, documentos, temporales). La clave del Keystore la borra quien llama. */
    fun reset() {
        synchronized(lock) {
            dek?.fill(0)
            dek = null
            _items.value = emptyList()
            SecureDelete.wipeTree(root)
            needsRewrap = false
            _state.value = VaultState.NOT_CREATED
        }
        wipeTemp()
        runCatching { onLocked?.invoke() }
    }

    fun wipeTemp() {
        SecureDelete.wipeContents(tmpDir)
    }

    // ------------------------------------------------------------------ internos

    private inline fun <T> withKey(block: (ByteArray) -> T): T {
        val copy = dek?.copyOf() ?: throw VaultLockedException()
        try {
            return block(copy)
        } finally {
            copy.fill(0)
        }
    }

    private fun mutateIndex(transform: (List<VaultItem>) -> List<VaultItem>) = synchronized(lock) {
        val d = dek ?: throw VaultLockedException()
        val updated = transform(readIndex(d).items)
        writeIndex(VaultIndex(items = updated))
        _items.value = updated
        touch()
    }

    private fun readIndex(key: ByteArray): VaultIndex {
        if (!indexFile.isFile) return VaultIndex()
        val plain = VaultCrypto.decryptFileToBytes(key, indexFile, INDEX_CONTEXT)
        try {
            return json.decodeFromString(VaultIndex.serializer(), plain.toString(Charsets.UTF_8))
        } finally {
            plain.fill(0)
        }
    }

    private fun writeIndex(index: VaultIndex) {
        val d = dek ?: throw VaultLockedException()
        val plain = json.encodeToString(VaultIndex.serializer(), index).toByteArray(Charsets.UTF_8)
        try {
            VaultCrypto.encryptBytesToFile(d, plain, indexFile, INDEX_CONTEXT)
        } finally {
            plain.fill(0)
        }
    }

    private fun wrapWith(encryptCipher: Cipher, key: ByteArray): String {
        encryptCipher.updateAAD(KEYSTORE_AAD)
        val ct = encryptCipher.doFinal(key)
        val iv = encryptCipher.iv ?: throw IOException("El Keystore no devolvió IV")
        if (iv.size != GCM_IV) throw IOException("IV inesperado (${iv.size} B)")
        return Hex.encode(iv + ct)
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        java.io.FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
            runCatching { out.fd.sync() }
        }
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) throw IOException("No se pudo guardar ${target.name}")
        }
    }

    companion object {
        const val GCM_IV = 12
        private val KEYSTORE_AAD = "vault-dek-keystore-v1".toByteArray()
        private const val INDEX_CONTEXT = "vault-index-v1"
        fun blobContext(itemId: String, blob: String) = "item:$itemId/blob:$blob"
        fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20)

        /** Hijo de [dir] por una ruta relativa; rechaza rutas absolutas o con «..» (defensa en profundidad). */
        fun safeChild(dir: File, rel: String): File {
            if (rel.startsWith("/") || rel.split('/', '\\').any { it == ".." }) throw IOException("Ruta no válida: $rel")
            val f = File(dir, rel)
            if (!f.canonicalPath.startsWith(dir.canonicalPath + File.separator)) throw IOException("Ruta no válida: $rel")
            return f
        }
    }
}

class VaultLockedException : IOException("La Bóveda está bloqueada")
