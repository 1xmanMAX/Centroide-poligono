package com.scannerpromax.ui.components

import java.io.FileNotFoundException
import java.io.IOException

/**
 * Mensaje de error para el usuario, en español y sin jerga. Las excepciones del sistema (Java/Android) traen mensajes en
 * inglés o técnicos («ENOSPC (No space left on device)», «open failed: EACCES…»): se traducen a algo accionable. Un
 * mensaje propio de la app (ya en español) se respeta.
 *
 * [action] = qué se intentaba («No se pudo duplicar el documento»), para el caso genérico.
 */
fun userMessage(t: Throwable, action: String = "No se pudo completar la acción"): String {
    val raw = generateSequence(t) { it.cause }.mapNotNull { it.message }.joinToString(" | ")
    val low = raw.lowercase()
    return when {
        "enospc" in low || "no space left" in low -> "No queda espacio en el teléfono. Libera espacio y vuelve a intentarlo."
        "eacces" in low || "permission denied" in low || t is SecurityException -> "$action: la app no tiene permiso para ese archivo."
        t is OutOfMemoryError -> "$action: el documento es demasiado grande para la memoria disponible. Prueba con menos páginas."
        t is FileNotFoundException -> "$action: no se encontró el archivo (¿se borró?)."
        looksSpanish(t.message) -> t.message!!
        t is IOException -> "$action: error al leer o escribir el archivo."
        else -> "$action."
    }
}

/** ¿El mensaje parece de la app (español) y no del sistema? (heurística: tildes, ñ, «¿», o palabras frecuentes). */
internal fun looksSpanish(msg: String?): Boolean {
    if (msg.isNullOrBlank() || msg.length > 240) return false
    if (msg.any { it in "áéíóúñÁÉÍÓÚÑ¿¡" }) return true
    val words = msg.lowercase().split(Regex("[^a-z]+")).toSet()
    return listOf("el", "la", "los", "las", "de", "del", "no", "hay", "se", "un", "una", "sin", "con").count { it in words } >= 2
}
