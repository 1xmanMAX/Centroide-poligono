package com.scannerpromax.vault

import kotlinx.serialization.Serializable

/** Estado de la Bóveda. */
enum class VaultState {
    /** Aún no se creó (no hay claves). */
    NOT_CREATED,
    LOCKED,
    UNLOCKED,
}

/** Bloqueo automático por inactividad (Ajustes › Bóveda). */
enum class VaultLockTimeout(val label: String, val idleMs: Long, val lockOnLeave: Boolean) {
    /** Se bloquea al salir de las pantallas de la Bóveda (y tras 30 s sin tocar la pantalla dentro de ella). */
    INMEDIATO("Inmediato", 30_000L, true),
    UN_MINUTO("1 minuto", 60_000L, false),
    CINCO_MINUTOS("5 minutos", 300_000L, false);

    companion object {
        fun fromName(n: String?) = entries.firstOrNull { it.name == n } ?: UN_MINUTO
    }
}

/** Ajustes de la Bóveda (no secretos; viven junto a ella en vault/config.json, fuera de las copias). */
@Serializable
data class VaultConfig(
    val lockTimeout: String = VaultLockTimeout.UN_MINUTO.name,
    /** Permitir el PIN/patrón/contraseña del teléfono además de la huella o la cara. */
    val allowDeviceCredential: Boolean = true,
) {
    val timeout: VaultLockTimeout get() = VaultLockTimeout.fromName(lockTimeout)
}

/** Claves de la Bóveda (vault/keys.json). Ninguna en claro: la DEK va envuelta por el Keystore y, opcional, la recuperación. */
@Serializable
data class VaultKeys(
    val version: Int = 1,
    /** Alias de la clave maestra del Android Keystore que envuelve la DEK. */
    val keystoreAlias: String,
    /** IV (12 B) ‖ DEK cifrada con AES-GCM por la clave del Keystore (hex). */
    val keystoreWrapped: String,
    /** DEK envuelta con la clave de recuperación (null = sin recuperación: avisado al crear). */
    val recovery: RecoveryKey.Wrapped? = null,
    /** Política con la que se creó la clave del Keystore (para mostrarla y decidir cómo autenticar). */
    val perUseAuth: Boolean = true,
    val deviceCredential: Boolean = true,
    val createdAt: Long = 0L,
)

/** Una página de un documento de la Bóveda: rutas relativas dentro del documento (claves de [VaultItem.files]). */
@Serializable
data class VaultPage(val image: String, val thumb: String? = null)

/**
 * Documento de la Bóveda. Todo esto va dentro del índice CIFRADO (index.bin): nombres, categorías y rutas no se ven
 * en disco. [files] = ruta relativa original (p. ej. «processed/abc.jpg») → nombre aleatorio del blob cifrado.
 */
@Serializable
data class VaultItem(
    val id: String,
    val title: String,
    val category: String = VaultCategory.OTROS.key,
    val createdAt: Long,
    val updatedAt: Long,
    /** ScanMode del documento original (para restaurarlo con su modo). */
    val mode: String? = null,
    /** Id del documento en la lista normal del que salió (para restaurarlo con el mismo id si está libre). */
    val sourceDocId: String? = null,
    val pages: List<VaultPage> = emptyList(),
    val files: Map<String, String> = emptyMap(),
)

@Serializable
data class VaultIndex(val version: Int = 1, val items: List<VaultItem> = emptyList())

/** Categorías sugeridas de la Bóveda. */
enum class VaultCategory(val key: String, val label: String) {
    DNI("dni", "DNI"),
    PASAPORTE("pasaporte", "Pasaporte"),
    LICENCIA("licencia", "Licencia"),
    TITULOS("titulos", "Títulos"),
    CONTRATOS("contratos", "Contratos"),
    SALUD("salud", "Salud"),
    OTROS("otros", "Otros");

    companion object {
        fun of(key: String?): VaultCategory = entries.firstOrNull { it.key == key } ?: OTROS

        /** Sugerencia por el modo de escaneo y el nombre del documento. */
        fun suggest(title: String, mode: String?): VaultCategory {
            val t = java.text.Normalizer.normalize(title.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
            return when {
                Regex("\\b(dni|cedula|documento de identidad|carne de extranjeria|ine)\\b").containsMatchIn(t) -> DNI
                "pasaporte" in t || "passport" in t -> PASAPORTE
                "licencia" in t || "brevete" in t || "carnet de conducir" in t || "permiso de conducir" in t -> LICENCIA
                Regex("titulo|diploma|certificado de estudios|grado|bachiller|constancia de estudios").containsMatchIn(t) -> TITULOS
                Regex("contrato|escritura|arrendamiento|alquiler|poder notarial").containsMatchIn(t) -> CONTRATOS
                Regex("salud|medic|receta|analisis|vacuna|seguro|historia clinica|essalud|sis\\b").containsMatchIn(t) -> SALUD
                mode == "ID_CARD" -> DNI
                else -> OTROS
            }
        }
    }
}
