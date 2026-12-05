package com.scannerpromax.data

import com.scannerpromax.domain.Document

/**
 * Qué documentos se ven fuera de la Bóveda. Los ya cifrados no están en el repositorio; los escaneados DENTRO de la
 * Bóveda que aún no se cifraron ([pending]) se ocultan en listas, búsqueda, selectores e integración con otras apps.
 */
object VaultVisibility {
    fun listed(all: List<Document>, pending: Set<String>): List<Document> =
        if (pending.isEmpty()) all else all.filter { it.id !in pending }

    /** Documento para otras apps (PinDesk / ACTION_EDIT / Adjuntar): null si no existe o va a la Bóveda. */
    fun forIntegration(doc: Document?, pending: Set<String>): Document? = doc?.takeIf { it.id !in pending }
}
