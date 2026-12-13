package com.scannerpromax.ui.camera

import android.util.Log
import com.scannerpromax.di.AppContainer
import com.scannerpromax.domain.ScanMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Diario de capturas en proceso (B10). Cada foto se apunta ANTES de mejorarla y se borra del diario al terminar. Si
 * Android mata la app en medio (p. ej. se sale justo después de disparar), las entradas de otro proceso quedan
 * huérfanas: al volver se procesan otra vez y las páginas llegan a su documento (o a uno nuevo si aquel ya no existe).
 * Formato de cada línea (texto plano, sin datos sensibles): pid|modo|docId|ruta1;ruta2…
 */
internal object CaptureJournal {
    private const val TAG = "CaptureJournal"
    private val lock = Mutex()
    @Volatile private var recovered = false

    data class Entry(val pid: Int, val mode: ScanMode, val docId: String?, val files: List<String>) {
        fun line() = "$pid|${mode.name}|${docId.orEmpty()}|${files.joinToString(";")}"
        companion object {
            fun parse(l: String): Entry? {
                val p = l.split('|')
                if (p.size != 4) return null
                val mode = ScanMode.entries.firstOrNull { it.name == p[1] } ?: return null
                val files = p[3].split(';').filter { it.isNotBlank() }
                if (files.isEmpty()) return null
                return Entry(p[0].toIntOrNull() ?: return null, mode, p[2].ifBlank { null }, files)
            }
        }
    }

    /** Entradas de procesos que ya no existen (lógica pura). */
    fun orphans(entries: List<Entry>, currentPid: Int): List<Entry> = entries.filter { it.pid != currentPid }

    private fun file(c: AppContainer) = File(c.appContext.filesDir, "capture_journal.txt")
    private fun pid() = android.os.Process.myPid()

    private fun read(f: File): List<Entry> = runCatching { f.readLines().mapNotNull { Entry.parse(it) } }.getOrDefault(emptyList())
    private fun write(f: File, e: List<Entry>) {
        runCatching {
            if (e.isEmpty()) f.delete()
            else { val tmp = File(f.parentFile, f.name + ".tmp"); tmp.writeText(e.joinToString("\n") { it.line() }); tmp.renameTo(f) }
        }
    }

    suspend fun add(c: AppContainer, mode: ScanMode, docId: String?, files: List<File>): Entry {
        val e = Entry(pid(), mode, docId, files.map { it.absolutePath })
        withContext(NonCancellable + Dispatchers.IO) { lock.withLock { val f = file(c); write(f, read(f) + e) } }
        return e
    }

    suspend fun remove(c: AppContainer, e: Entry) {
        withContext(NonCancellable + Dispatchers.IO) { lock.withLock { val f = file(c); write(f, read(f).filter { it != e }) } }
    }

    /**
     * Una vez por proceso: reprocesa las capturas huérfanas que aún existen. Devuelve cuántas se recuperaron (para avisar).
     * Libro: se divide como siempre; el resto, como documento normal del modo (los DNI se recuperan como foto de la tarjeta).
     */
    suspend fun recover(c: AppContainer): Int {
        if (recovered) return 0
        recovered = true
        val orphan = withContext(Dispatchers.IO) {
            lock.withLock {
                val f = file(c)
                val all = read(f)
                val o = orphans(all, pid())
                write(f, all - o.toSet())
                o
            }
        }
        if (orphan.isEmpty()) return 0
        val processor = CaptureProcessor(c)
        var ok = 0
        for (e in orphan) {
            val shot = e.files.map(::File).firstOrNull { it.exists() && it.length() > 0 } ?: continue
            runCatching {
                val docId = e.docId?.takeIf { c.documents.get(it) != null } ?: c.documents.create(if (e.mode == ScanMode.ID_CARD) ScanMode.DOCUMENT else e.mode).id
                if (e.mode == ScanMode.BOOK) processor.addBook(docId, shot, CaptureProcessor.composedEdits(e.mode, runCatching { c.settings.settings.first() }.getOrDefault(com.scannerpromax.data.AppSettings())))
                else processor.addStandard(docId, shot, if (e.mode == ScanMode.ID_CARD) ScanMode.DOCUMENT else e.mode)
                ok++
            }.onFailure { Log.w(TAG, "No se pudo recuperar una captura", it) }
            withContext(Dispatchers.IO) { e.files.forEach { runCatching { File(it).delete() } } }
        }
        return ok
    }
}
