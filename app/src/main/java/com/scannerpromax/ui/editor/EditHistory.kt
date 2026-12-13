package com.scannerpromax.ui.editor

/**
 * Historial de deshacer/rehacer del editor (lógica pura, probada en JVM). Guarda estados completos (las ediciones de una
 * página son pequeñas). Los cambios seguidos del MISMO tipo en menos de [coalesceMs] se agrupan en una sola entrada: un
 * slider o el arrastre de una esquina cuentan como un paso, no como cien.
 */
internal class EditHistory<T>(private val capacity: Int = 60, private val coalesceMs: Long = 700L) {
    private val undo = ArrayDeque<T>()
    private val redo = ArrayDeque<T>()
    private var lastKind: String? = null
    private var lastAt = Long.MIN_VALUE / 2

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()
    val undoSize: Int get() = undo.size

    /** Registra que se pasó de [before] a otro estado con un cambio de tipo [kind] en el instante [now] (ms). */
    fun record(before: T, kind: String, now: Long) {
        val merge = kind == lastKind && now - lastAt in 0..coalesceMs && undo.isNotEmpty()
        if (!merge) {
            undo.addLast(before)
            while (undo.size > capacity) undo.removeFirst()
        }
        redo.clear()
        lastKind = kind
        lastAt = now
    }

    /** Estado anterior (o null); [current] pasa a rehacer. */
    fun undo(current: T): T? {
        val prev = undo.removeLastOrNull() ?: return null
        redo.addLast(current)
        breakMerge()
        return prev
    }

    /** Estado siguiente (o null); [current] vuelve a deshacer. */
    fun redo(current: T): T? {
        val next = redo.removeLastOrNull() ?: return null
        undo.addLast(current)
        breakMerge()
        return next
    }

    /** El próximo cambio abre una entrada nueva aunque sea del mismo tipo (tras soltar el dedo, deshacer…). */
    fun breakMerge() { lastKind = null }

    fun clear() { undo.clear(); redo.clear(); lastKind = null }
}
