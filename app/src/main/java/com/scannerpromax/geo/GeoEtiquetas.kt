package com.scannerpromax.geo

import kotlinx.serialization.Serializable
import java.text.Normalizer
import java.util.Locale

/**
 * Etiqueta de una palabra del proyecto («MovTierras», «Nivelación», «Encofrado»): sirve para agrupar rápido las fotos
 * en la galería (pestañas «Todo · MovTierras · …»). Es un concepto aparte de las partidas del presupuesto. El orden
 * de la lista del proyecto es el de las pestañas; [archivada] = no sale en las pestañas ni en los chips para elegir
 * (sus fotos la conservan y siguen en «Todo»).
 */
@Serializable
data class Etiqueta(val nombre: String, val archivada: Boolean = false)

/** Reglas y operaciones (puras) de las etiquetas de una palabra. */
object Etiquetas {
    const val MAX_LARGO = 24

    /** Clave para comparar: sin acentos y en minúsculas («Nivelación» = «nivelacion»). */
    fun clave(s: String): String =
        Normalizer.normalize(s.trim(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)

    /**
     * Normaliza lo escrito a UNA palabra: se quitan los caracteres no válidos (se permiten letras, números, guion y
     * guion bajo); varias palabras se juntan en CamelCase («mov tierras» → «MovTierras») y la primera letra va en
     * mayúscula («nivelación» → «Nivelación»). null si no queda nada.
     */
    fun normalizar(raw: String): String? {
        val partes = raw.trim().split(Regex("\\s+"))
            .map { p -> p.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.trim('-', '_') }
            .filter { it.isNotEmpty() }
        if (partes.isEmpty()) return null
        val junta = partes.joinToString("") { p -> p.replaceFirstChar { it.titlecase(Locale.forLanguageTag("es")) } }
        return junta.take(MAX_LARGO).trimEnd('-', '_').ifEmpty { null }
    }

    sealed interface Validacion {
        data class Ok(val nombre: String) : Validacion
        data class Error(val mensaje: String) : Validacion
    }

    /**
     * Valida una etiqueta nueva o renombrada contra la lista del proyecto. [excepto] = la que se está renombrando (puede
     * quedarse con el mismo nombre o cambiar solo mayúsculas/acentos).
     */
    fun validar(raw: String, lista: List<Etiqueta>, excepto: String? = null): Validacion {
        val n = normalizar(raw) ?: return Validacion.Error("Escribe una palabra (p. ej. MovTierras, Nivelación).")
        val k = clave(n)
        val choca = lista.firstOrNull { clave(it.nombre) == k && (excepto == null || clave(it.nombre) != clave(excepto)) }
        if (choca != null) return Validacion.Error(
            if (choca.archivada) "Ya existe «${choca.nombre}» (archivada): desarchívala en Etiquetas." else "Ya existe «${choca.nombre}».",
        )
        return Validacion.Ok(n)
    }

    fun buscar(lista: List<Etiqueta>, nombre: String?): Etiqueta? = nombre?.let { n -> clave(n).let { k -> lista.firstOrNull { clave(it.nombre) == k } } }

    fun activas(lista: List<Etiqueta>): List<Etiqueta> = lista.filterNot { it.archivada }

    /** Añade al final (si no existía; si existía archivada se desarchiva). */
    fun crear(lista: List<Etiqueta>, nombre: String): List<Etiqueta> {
        val n = normalizar(nombre) ?: return lista
        val e = buscar(lista, n)
        return when {
            e == null -> lista + Etiqueta(n)
            e.archivada -> lista.map { if (it === e) it.copy(archivada = false) else it }
            else -> lista
        }
    }

    fun renombrar(lista: List<Etiqueta>, viejo: String, nuevo: String): List<Etiqueta> {
        val k = clave(viejo)
        return lista.map { if (clave(it.nombre) == k) it.copy(nombre = nuevo) else it }
    }

    fun archivar(lista: List<Etiqueta>, nombre: String, archivada: Boolean): List<Etiqueta> {
        val k = clave(nombre)
        return lista.map { if (clave(it.nombre) == k) it.copy(archivada = archivada) else it }
    }

    fun eliminar(lista: List<Etiqueta>, nombre: String): List<Etiqueta> {
        val k = clave(nombre)
        return lista.filterNot { clave(it.nombre) == k }
    }

    /** Sube ([delta] < 0) o baja una posición (orden de las pestañas). */
    fun mover(lista: List<Etiqueta>, nombre: String, delta: Int): List<Etiqueta> {
        val i = lista.indexOfFirst { clave(it.nombre) == clave(nombre) }
        val j = i + delta
        if (i < 0 || j !in lista.indices) return lista
        return lista.toMutableList().also { it.add(j, it.removeAt(i)) }
    }

    /** ¿La foto lleva la etiqueta (sin distinguir mayúsculas ni acentos)? */
    fun tiene(etiquetasFoto: List<String>, nombre: String): Boolean = clave(nombre).let { k -> etiquetasFoto.any { clave(it) == k } }

    /** Etiquetas de una foto sin repetidas (comparando por [clave]; se queda la primera escritura). */
    fun sinRepetir(etiquetasFoto: List<String>): List<String> =
        etiquetasFoto.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { clave(it) }

    fun renombrarEnFoto(etiquetasFoto: List<String>, viejo: String, nuevo: String): List<String> {
        val k = clave(viejo)
        return sinRepetir(etiquetasFoto.map { if (clave(it) == k) nuevo else it })
    }

    fun quitarDeFoto(etiquetasFoto: List<String>, nombre: String): List<String> {
        val k = clave(nombre)
        return etiquetasFoto.filterNot { clave(it) == k }
    }

    /** Añade [poner] y quita [quitar] (por [clave]). */
    fun cambiarEnFoto(etiquetasFoto: List<String>, poner: List<String>, quitar: List<String>): List<String> {
        val fuera = quitar.map { clave(it) }.toSet()
        return sinRepetir(etiquetasFoto.filterNot { clave(it) in fuera } + poner)
    }

    /**
     * Etiquetas sugeridas desde las partidas («02.01 Movimiento de tierras» → «MovimientoDeTierras»; sin nombre, el
     * código). Solo las que aún no existen.
     */
    fun desdePartidas(partidas: List<Partida>, lista: List<Etiqueta>): List<String> {
        val usadas = lista.map { clave(it.nombre) }.toMutableSet()
        return partidas.mapNotNull { pa -> normalizar(pa.nombre.ifBlank { pa.codigo }) }
            .filter { usadas.add(clave(it)) }
    }
}
