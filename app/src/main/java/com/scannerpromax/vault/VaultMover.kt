package com.scannerpromax.vault

import java.io.File
import java.io.IOException

/** Documento de la lista normal listo para cifrarlo (carpeta con doc.json, originales, procesados, miniaturas, OCR…). */
class PreparedDoc(
    val id: String,
    val title: String,
    val mode: String?,
    val dir: File,
    val pages: List<VaultPage>,
)

/** Lo que la Bóveda necesita de la lista normal de documentos (en la app, DocumentRepository; en los tests, un falso). */
interface VaultDocSource {
    /** Procesados y miniaturas al día y doc.json escrito; null si el documento no existe. */
    suspend fun prepare(docId: String): PreparedDoc?
    /** Borra de forma SEGURA el documento sin cifrar: carpeta, miniaturas, cachés y entradas en memoria. */
    suspend fun purge(docId: String)
    /** Adopta como documento normal la carpeta descifrada [staging] (Sacar de la Bóveda). Devuelve su id. */
    suspend fun adopt(staging: File): String
    /** Documentos escaneados dentro de la Bóveda aún sin cifrar. */
    fun pendingIds(): Set<String>
    /** Archivos que no se copian a la bóveda (marcas internas). */
    fun skip(relPath: String): Boolean = false
}

/**
 * Mover documentos entre la lista normal y la Bóveda (JVM puro: lo prueban los tests con un [VaultDocSource] falso).
 * Primero se cifra y SOLO si todo se guardó se borra el original (nunca se pierde el documento a medias).
 */
class VaultMover(private val store: VaultStore, private val source: VaultDocSource, private val stagingRoot: File) {

    suspend fun moveToVault(docId: String, category: VaultCategory? = null): VaultItem {
        if (!store.isUnlocked) throw VaultLockedException()
        val doc = source.prepare(docId) ?: throw IOException("Documento no encontrado")
        val item = store.importDirectory(
            src = doc.dir,
            title = doc.title,
            category = category ?: VaultCategory.suggest(doc.title, doc.mode),
            mode = doc.mode,
            sourceDocId = doc.id,
            pages = doc.pages,
            skip = source::skip,
        )
        source.purge(docId)
        return item
    }

    /** Cifra los documentos escaneados dentro de la Bóveda (los vacíos se descartan). Devuelve cuántos se guardaron. */
    suspend fun importPending(): Int {
        if (!store.isUnlocked) return 0
        var n = 0
        for (id in source.pendingIds()) {
            val doc = source.prepare(id)
            if (doc == null || doc.pages.isEmpty()) {
                source.purge(id)
                continue
            }
            moveToVault(id)
            n++
        }
        return n
    }

    /** «Sacar de la Bóveda»: descifra el documento, lo devuelve a la lista normal y lo borra de la bóveda. */
    suspend fun restore(itemId: String): String {
        if (!store.isUnlocked) throw VaultLockedException()
        val item = store.item(itemId) ?: throw IOException("Documento no encontrado en la Bóveda")
        if ("doc.json" !in item.files) throw IOException("Este archivo no se puede sacar como documento; usa «Exportar PDF»")
        val staging = File(stagingRoot, VaultStore.newId())
        try {
            store.exportItem(itemId, staging)
            val id = source.adopt(staging)
            store.delete(itemId)
            return id
        } finally {
            if (staging.exists()) SecureDelete.wipeTree(staging)
        }
    }
}
