package com.scannerpromax.geo

/**
 * Opciones de la hoja «Exportar»: alcance (tipo), sello, calidad y copias para IA. Se recuerdan las últimas (en
 * [GeoSettings]) salvo el alcance «Seleccionadas», que depende de la selección del momento y nunca se guarda.
 */
data class OpcionesExport(
    val alcance: TipoAlcance,
    val sello: ExportVariant,
    val calidad: CompresionExport,
    val paraIa: Boolean,
) {
    companion object {
        /**
         * Opciones al abrir la hoja: con fotos seleccionadas ([seleccionadas] > 0) el alcance es «Seleccionadas»; si no,
         * el último recordado, siempre que exista en el proyecto (sin periodos → Todo; sin etiquetas → Periodo/Todo).
         */
        fun iniciales(s: GeoSettings, seleccionadas: Int, hayPeriodos: Boolean, hayEtiquetas: Boolean): OpcionesExport {
            val alcance = when {
                seleccionadas > 0 -> TipoAlcance.SELECCION
                s.alcanceExport == TipoAlcance.ETIQUETA && hayEtiquetas -> TipoAlcance.ETIQUETA
                s.alcanceExport == TipoAlcance.TODO -> TipoAlcance.TODO
                hayPeriodos -> TipoAlcance.PERIODO
                else -> TipoAlcance.TODO
            }
            return OpcionesExport(alcance, s.selloExport, s.compresionExport, s.paraIaExport)
        }

        /** Ajustes con estas opciones recordadas (el alcance «Seleccionadas» no se recuerda: queda el anterior). */
        fun recordar(s: GeoSettings, o: OpcionesExport): GeoSettings = s.copy(
            selloExport = o.sello,
            compresionExport = o.calidad,
            paraIaExport = o.paraIa,
            alcanceExport = if (o.alcance == TipoAlcance.SELECCION) s.alcanceExport else o.alcance,
        )
    }
}

/** Línea de ayuda corta bajo la calidad elegida. */
val CompresionExport.ayuda: String
    get() = when (this) {
        CompresionExport.HD -> "2560 px · ideal para informes"
        CompresionExport.ESTANDAR -> "1280 px · ligero, para WhatsApp o correo"
        CompresionExport.ORIGINAL -> "Sin comprimir · resolución completa, más pesado"
    }

/** Nombre corto para el segmentado (HD | Estándar | Original). */
val CompresionExport.corto: String
    get() = when (this) {
        CompresionExport.HD -> "HD"
        CompresionExport.ESTANDAR -> "Estándar"
        CompresionExport.ORIGINAL -> "Original"
    }

/** Línea de ayuda corta bajo el sello elegido. */
val ExportVariant.ayuda: String
    get() = when (this) {
        ExportVariant.STAMPED -> "Con UTM, fecha, mapa y logo dibujados sobre la foto"
        ExportVariant.ORIGINAL -> "Foto limpia, sin texto encima"
        ExportVariant.BOTH -> "Dos carpetas: con_sello/ y sin_sello/"
    }
