package com.scannerpromax.ui.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Borrado con «Deshacer»: los documentos se ocultan al instante y se borran de verdad cuando vence el plazo
 * ([undoWindowMs]), al salir de Inicio o al pasar la app a segundo plano ([commitAll]). Si el proceso muere antes, el
 * documento sigue ahí (fallo seguro: nunca se borra algo que el usuario quería deshacer).
 *
 * [scope] debe sobrevivir a la pantalla (el borrado se completa aunque Inicio desaparezca).
 */
class PendingDeletes(
    private val scope: CoroutineScope,
    private val undoWindowMs: Long = UNDO_WINDOW_MS,
    private val commit: suspend (List<String>) -> Unit,
) {
    private val _pending = MutableStateFlow<Set<String>>(emptySet())
    /** Documentos ocultos a la espera de borrarse. */
    val pending: StateFlow<Set<String>> = _pending.asStateFlow()

    private val timers = HashMap<List<String>, Job>()

    /** Oculta [ids] y programa su borrado. Devuelve el lote (para [undo]). */
    fun schedule(ids: Collection<String>): List<String> {
        val batch = ids.distinct().filter { it !in _pending.value }
        if (batch.isEmpty()) return batch
        _pending.update { it + batch }
        synchronized(timers) {
            timers[batch] = scope.launch {
                delay(undoWindowMs)
                commitBatch(batch)
            }
        }
        return batch
    }

    /** «Deshacer»: los documentos vuelven a la lista. */
    fun undo(batch: List<String>) {
        synchronized(timers) { timers.remove(batch)?.cancel() }
        _pending.update { it - batch.toSet() }
    }

    /** Borra ya todo lo pendiente (salir de Inicio, segundo plano). */
    fun commitAll() {
        val batches = synchronized(timers) { timers.keys.toList().also { list -> list.forEach { timers.remove(it)?.cancel() } } }
        batches.forEach { b -> scope.launch { commitBatch(b) } }
    }

    private suspend fun commitBatch(batch: List<String>) {
        synchronized(timers) { timers.remove(batch) }
        val still = batch.filter { it in _pending.value }
        if (still.isEmpty()) return
        try {
            commit(still)
        } finally {
            _pending.update { it - still.toSet() }
        }
    }

    companion object {
        /** Lo que dura el snackbar con «Deshacer». */
        const val UNDO_WINDOW_MS = 6_000L
    }
}

/** Selección múltiple de Inicio (ids en el orden de la lista visible al aplicar una acción). */
internal object HomeSelection {
    fun toggle(selected: Set<String>, id: String): Set<String> = if (id in selected) selected - id else selected + id

    /** «Seleccionar todo» con todo ya elegido = ninguno. */
    fun toggleAll(selected: Set<String>, visible: List<String>): Set<String> =
        if (visible.isNotEmpty() && selected.containsAll(visible)) selected - visible.toSet() else selected + visible

    /** La selección solo conserva documentos que siguen existiendo (borrados, movidos a la Bóveda…). */
    fun prune(selected: Set<String>, existing: Collection<String>): Set<String> {
        val e = existing.toHashSet()
        return selected.filterTo(LinkedHashSet()) { it in e }
    }

    /** Ids elegidos en el orden de [ordered]. */
    fun ordered(selected: Set<String>, ordered: List<String>): List<String> = ordered.filter { it in selected }

    fun title(n: Int): String = when (n) {
        0 -> "Selecciona documentos"
        1 -> "1 seleccionado"
        else -> "$n seleccionados"
    }
}
