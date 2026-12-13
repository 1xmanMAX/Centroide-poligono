package com.scannerpromax.ui.review

import java.io.FileNotFoundException
import java.io.IOException

/**
 * B4: texto de error para el usuario SIEMPRE en español. Los mensajes del propio código (error()/require(), en español)
 * se muestran tal cual; los del sistema (en inglés: «ENOSPC», «Permission denied»…) se traducen por tipo o se
 * sustituyen por [fallback].
 */
object UserError {
    fun message(t: Throwable?, fallback: String): String {
        if (t == null) return fallback
        val chain = generateSequence(t) { it.cause }.take(6).toList()
        if (chain.any { it is OutOfMemoryError || it.javaClass.name.contains("OutOfMemory") }) {
            return "No hay memoria suficiente. Cierra otras apps o prueba con menos páginas."
        }
        val text = chain.mapNotNull { it.message }.joinToString(" ")
        if (text.contains("ENOSPC") || text.contains("No space left", ignoreCase = true)) {
            return "No queda espacio en el teléfono. Libera espacio y vuelve a intentarlo."
        }
        if (chain.any { it is SecurityException } || text.contains("EACCES") || text.contains("Permission denied", ignoreCase = true)) {
            return "Falta permiso para acceder al archivo."
        }
        if (chain.any { it is FileNotFoundException } || text.contains("ENOENT")) return "No se encontró el archivo."
        val own = t.message?.takeIf { (t is IllegalStateException || t is IllegalArgumentException) && it.isNotBlank() }
        if (own != null) return own
        if (t is IOException) return "$fallback (error de lectura o escritura)."
        return fallback
    }
}
