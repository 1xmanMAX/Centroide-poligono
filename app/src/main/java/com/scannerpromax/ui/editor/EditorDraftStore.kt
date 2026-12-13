package com.scannerpromax.ui.editor

import com.scannerpromax.domain.PageEdits
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * B23: cambios del editor SIN GUARDAR, en disco, para que sobrevivan a que Android mate el proceso (app en segundo plano
 * mientras se edita). Se escriben con retardo mientras hay cambios, se borran al guardar o al salir del editor
 * (descartar es una decisión del usuario) y se ofrecen al volver a abrir la página si su base sigue siendo la misma.
 */
internal class EditorDraftStore(private val dir: File) {

    @Serializable
    data class Draft(val base: PageEdits, val edits: PageEdits, val savedAt: Long)

    private fun file(docId: String, pageId: String) = File(dir, "${safe(docId)}__${safe(pageId)}.json")

    fun write(docId: String, pageId: String, base: PageEdits, edits: PageEdits, now: Long = System.currentTimeMillis()) {
        runCatching {
            dir.mkdirs()
            val f = file(docId, pageId)
            val tmp = File(dir, f.name + ".tmp")
            tmp.writeText(json.encodeToString(Draft.serializer(), Draft(base, edits, now)))
            if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
        }
    }

    fun clear(docId: String, pageId: String) { runCatching { file(docId, pageId).delete() } }

    /**
     * Borrador aplicable a una página cuyas ediciones guardadas son [current]: solo si se hizo sobre ESAS ediciones
     * (si la página cambió por otro camino, el borrador ya no vale y se borra) y tiene cambios reales.
     */
    fun take(docId: String, pageId: String, current: PageEdits, now: Long = System.currentTimeMillis()): PageEdits? {
        val f = file(docId, pageId)
        if (!f.exists()) return null
        val d = runCatching { json.decodeFromString(Draft.serializer(), f.readText()) }.getOrNull()
        if (d == null || d.base != current || d.edits == current || now - d.savedAt > MAX_AGE_MS) {
            f.delete()
            return null
        }
        return d.edits
    }

    /** Borra borradores abandonados (páginas borradas, más de [MAX_AGE_MS]). */
    fun prune(now: Long = System.currentTimeMillis()) {
        runCatching { dir.listFiles()?.filter { now - it.lastModified() > MAX_AGE_MS }?.forEach { it.delete() } }
    }

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9_-]"), "_")

    companion object {
        const val MAX_AGE_MS = 7L * 24 * 3600 * 1000
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    }
}
