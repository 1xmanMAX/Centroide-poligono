package com.scannerpromax.ui.camera

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Capturas que aún se están mejorando en segundo plano, por documento (B8). «Listo» ya no espera a que terminen todas:
 * se abre la revisión al momento y allí se ven como hojas «Procesando…» que se convierten en páginas al acabar.
 */
internal object PendingCaptures {
    private val counts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val state: StateFlow<Map<String, Int>> = counts

    fun count(docId: String): Int = counts.value[docId] ?: 0

    /** Sigue [jobs] del documento [docId]: cuenta las pendientes y llama a [onAllDone] cuando terminan todas. */
    fun track(docId: String, jobs: List<Job>, onAllDone: () -> Unit = {}) {
        val live = jobs.filter { it.isActive }
        if (live.isEmpty()) { onAllDone(); return }
        counts.update { it + (docId to (it[docId] ?: 0) + live.size) }
        var left = live.size
        val lock = Any()
        for (j in live) j.invokeOnCompletion {
            counts.update { m ->
                val n = (m[docId] ?: 0) - 1
                if (n <= 0) m - docId else m + (docId to n)
            }
            val last = synchronized(lock) { --left == 0 }
            if (last) onAllDone()
        }
    }
}
