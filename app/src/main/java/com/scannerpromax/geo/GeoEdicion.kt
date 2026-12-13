package com.scannerpromax.geo

/**
 * Ediciones de una foto desde el panel de detalles del visor (se guardan al momento, solo en los metadatos y en la BD;
 * el original nunca se toca). Cualquier edición deja la foto «con datos».
 */
sealed interface CambioFoto {
    fun aplicar(m: GeoPhotoMeta): GeoPhotoMeta

    /** Descripción corta (ref), detallada y progresiva (recortadas). */
    data class Textos(val ref: String, val descripcion: String, val progresiva: String) : CambioFoto {
        override fun aplicar(m: GeoPhotoMeta) = m.copy(ref = ref.trim(), descripcion = descripcion.trim(), progresiva = progresiva.trim(), sinDatos = false)
    }

    data class Partida(val codigo: String?) : CambioFoto {
        override fun aplicar(m: GeoPhotoMeta) = m.copy(partida = codigo?.takeIf { it.isNotBlank() }, sinDatos = false)
    }

    /** Normal (null) o problema con su incidencia y fase (por defecto SEGUIMIENTO). */
    data class Estado(val incidenciaId: String?, val fase: FaseIncidencia? = null) : CambioFoto {
        override fun aplicar(m: GeoPhotoMeta) = m.copy(
            incidenciaId = incidenciaId,
            fase = if (incidenciaId == null) null else (fase ?: m.fase ?: FaseIncidencia.SEGUIMIENTO),
            sinDatos = false,
        )
    }

    /** Pone y quita etiquetas (por clave, sin repetir). */
    data class EtiquetasFoto(val poner: List<String> = emptyList(), val quitar: List<String> = emptyList()) : CambioFoto {
        override fun aplicar(m: GeoPhotoMeta) = m.copy(etiquetas = Etiquetas.cambiarEnFoto(m.etiquetas, poner, quitar), sinDatos = false)
    }
}

/** ¿Hay que guardar los textos (lo escrito difiere de lo guardado, sin contar espacios de los extremos)? */
fun textosCambiados(m: GeoPhotoMeta, ref: String, descripcion: String, progresiva: String): Boolean =
    ref.trim() != m.ref || descripcion.trim() != m.descripcion || progresiva.trim() != m.progresiva

/**
 * Textos del panel de detalles de UNA foto mientras se escriben (visor). Se guardan solos 700 ms después de dejar de
 * escribir; si antes se cambia de foto, se cierra el panel o se sale del visor, [alSalir] da el cambio que falta
 * por guardar (antes se perdía).
 */
class BorradorTextos(val fotoId: String, ref: String, descripcion: String, progresiva: String) {
    var ref: String = ref; private set
    var descripcion: String = descripcion; private set
    var progresiva: String = progresiva; private set

    fun poner(ref: String = this.ref, descripcion: String = this.descripcion, progresiva: String = this.progresiva) {
        this.ref = ref; this.descripcion = descripcion; this.progresiva = progresiva
    }

    /** Cambio pendiente respecto a lo guardado en [actual] (la foto como está ahora en la base), o null. */
    fun alSalir(actual: GeoPhotoMeta?): CambioFoto.Textos? {
        if (actual == null || actual.id != fotoId) return null
        return if (textosCambiados(actual, ref, descripcion, progresiva)) CambioFoto.Textos(ref, descripcion, progresiva) else null
    }
}
