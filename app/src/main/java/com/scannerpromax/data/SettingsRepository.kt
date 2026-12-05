package com.scannerpromax.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.scannerpromax.domain.ExportQuality
import com.scannerpromax.domain.FilterType
import com.scannerpromax.domain.PageSize
import com.scannerpromax.domain.PdfTextMode
import com.scannerpromax.ui.theme.AccentPalette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Preferencias (DataStore). Los enums se guardan por su name. */
class SettingsRepository(private val context: Context) {
    private val store get() = context.settingsDataStore

    val settings: Flow<AppSettings>
        get() = store.data
            .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
            .map { it.toSettings() }
            .distinctUntilChanged()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val old = prefs.toSettings()
            val updated = transform(old).let { u ->
                // API antigua: si solo cambió el interruptor "PDF buscable", se traduce al modo de texto.
                if (u.pdfTextMode == old.pdfTextMode && u.searchablePdf != old.searchablePdf) {
                    u.copy(pdfTextMode = if (u.searchablePdf) PdfTextMode.BUSCABLE else PdfTextMode.SOLO_IMAGEN)
                } else u
            }
            prefs[Keys.DEFAULT_FILTER] = updated.defaultFilter.name
            prefs[Keys.AUTO_CAPTURE] = updated.autoCapture
            prefs[Keys.AUTO_REMOVE_LINES] = updated.autoRemoveLines
            prefs[Keys.NEURAL_FRAMING] = updated.neuralFraming
            prefs[Keys.PDF_PAGE_SIZE] = updated.pdfPageSize.name
            prefs[Keys.EXPORT_QUALITY] = updated.exportQuality.name
            prefs[Keys.PDF_TEXT_MODE] = updated.pdfTextMode.name
            prefs[Keys.SEARCHABLE_PDF] = updated.pdfTextMode != PdfTextMode.SOLO_IMAGEN
            prefs[Keys.DARK_THEME] = when (updated.darkTheme) {
                null -> THEME_SYSTEM
                true -> THEME_DARK
                false -> THEME_LIGHT
            }
            prefs[Keys.ACCENT] = updated.accent.name
            prefs[Keys.PURE_BLACK] = updated.pureBlack
            prefs[Keys.USE_SYSTEM_CAMERA] = updated.useSystemCamera
            prefs[Keys.AI_WIFI_ONLY] = updated.aiWifiOnly
            prefs[Keys.CLOUD_WIFI_ONLY] = updated.cloudWifiOnly
            prefs[Keys.CLOUD_CONSENT_DEEPSEEK] = updated.cloudConsentDeepSeek
            prefs[Keys.CLOUD_CONSENT_CLAUDE] = updated.cloudConsentClaude
            prefs[Keys.ATTACH_ANY_FORMAT] = updated.attachAnyFormat.name
            prefs[Keys.ATTACH_SAVE_COPY] = updated.attachSaveCopy
            prefs[Keys.ATTACH_REVIEW] = updated.attachReview
            prefs[Keys.USER_VOCABULARY] = updated.userVocabulary.joinToString("\n")
            prefs[Keys.SPELL_CHECK] = updated.spellCheck
            prefs[Keys.LENS_CORRECTION] = updated.lensCorrection
            prefs[Keys.ID_CARD_SIZE] = updated.idCardSize.name
            prefs[Keys.PERF_MODE] = updated.perfMode.name
        }
    }

    /** Lectura de las preferencias (internal para los tests de migración). */
    internal fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        // Migración: antes solo existía "searchable_pdf" (true -> BUSCABLE, false -> SOLO_IMAGEN).
        val textMode = enumOrNull<PdfTextMode>(this[Keys.PDF_TEXT_MODE])
            ?: when (this[Keys.SEARCHABLE_PDF]) {
                false -> PdfTextMode.SOLO_IMAGEN
                true -> PdfTextMode.BUSCABLE
                null -> d.pdfTextMode
            }
        return AppSettings(
            // Sólo hay 4 filtros en la interfaz: un ajuste antiguo (Auto, Mágico Pro, Grises...) se mapea al visible
            defaultFilter = enumOr(this[Keys.DEFAULT_FILTER], d.defaultFilter).uiFilter,
            autoCapture = this[Keys.AUTO_CAPTURE] ?: d.autoCapture,
            autoRemoveLines = this[Keys.AUTO_REMOVE_LINES] ?: d.autoRemoveLines,
            neuralFraming = this[Keys.NEURAL_FRAMING] ?: d.neuralFraming,
            pdfPageSize = enumOr(this[Keys.PDF_PAGE_SIZE], d.pdfPageSize),
            exportQuality = enumOr(this[Keys.EXPORT_QUALITY], d.exportQuality),
            searchablePdf = textMode != PdfTextMode.SOLO_IMAGEN,
            pdfTextMode = textMode,
            darkTheme = when (this[Keys.DARK_THEME]) {
                THEME_DARK -> true
                THEME_LIGHT -> false
                else -> null
            },
            // Migración: antes solo existía el interruptor «Color dinámico» (true -> paleta Dinámico).
            accent = AccentPalette.fromName(this[Keys.ACCENT])
                ?: if (this[Keys.DYNAMIC_COLOR] == true) AccentPalette.DINAMICO else d.accent,
            pureBlack = this[Keys.PURE_BLACK] ?: d.pureBlack,
            useSystemCamera = this[Keys.USE_SYSTEM_CAMERA] ?: d.useSystemCamera,
            aiWifiOnly = this[Keys.AI_WIFI_ONLY] ?: d.aiWifiOnly,
            cloudWifiOnly = this[Keys.CLOUD_WIFI_ONLY] ?: d.cloudWifiOnly,
            cloudConsentDeepSeek = this[Keys.CLOUD_CONSENT_DEEPSEEK] ?: d.cloudConsentDeepSeek,
            cloudConsentClaude = this[Keys.CLOUD_CONSENT_CLAUDE] ?: d.cloudConsentClaude,
            attachAnyFormat = enumOr(this[Keys.ATTACH_ANY_FORMAT], d.attachAnyFormat),
            attachSaveCopy = this[Keys.ATTACH_SAVE_COPY] ?: d.attachSaveCopy,
            attachReview = this[Keys.ATTACH_REVIEW] ?: d.attachReview,
            userVocabulary = this[Keys.USER_VOCABULARY]?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: d.userVocabulary,
            spellCheck = this[Keys.SPELL_CHECK] ?: d.spellCheck,
            lensCorrection = this[Keys.LENS_CORRECTION] ?: d.lensCorrection,
            idCardSize = enumOr(this[Keys.ID_CARD_SIZE], d.idCardSize),
            perfMode = enumOr(this[Keys.PERF_MODE], d.perfMode),
        )
    }

    private inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    private object Keys {
        val DEFAULT_FILTER = stringPreferencesKey("default_filter")
        val AUTO_CAPTURE = booleanPreferencesKey("auto_capture")
        val AUTO_REMOVE_LINES = booleanPreferencesKey("auto_remove_lines")
        val NEURAL_FRAMING = booleanPreferencesKey("neural_framing")
        val PDF_PAGE_SIZE = stringPreferencesKey("pdf_page_size")
        val EXPORT_QUALITY = stringPreferencesKey("export_quality")
        val SEARCHABLE_PDF = booleanPreferencesKey("searchable_pdf")
        val PDF_TEXT_MODE = stringPreferencesKey("pdf_text_mode")
        val DARK_THEME = stringPreferencesKey("dark_theme")
        /** Solo lectura (migración al [ACCENT]). */
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT = stringPreferencesKey("accent_palette")
        val PURE_BLACK = booleanPreferencesKey("pure_black")
        val USE_SYSTEM_CAMERA = booleanPreferencesKey("use_system_camera")
        val AI_WIFI_ONLY = booleanPreferencesKey("ai_wifi_only")
        val CLOUD_WIFI_ONLY = booleanPreferencesKey("cloud_wifi_only")
        val CLOUD_CONSENT_DEEPSEEK = booleanPreferencesKey("cloud_consent_deepseek")
        val CLOUD_CONSENT_CLAUDE = booleanPreferencesKey("cloud_consent_claude")
        val ATTACH_ANY_FORMAT = stringPreferencesKey("attach_any_format")
        val ATTACH_SAVE_COPY = booleanPreferencesKey("attach_save_copy")
        val ATTACH_REVIEW = booleanPreferencesKey("attach_review")
        val USER_VOCABULARY = stringPreferencesKey("user_vocabulary")
        val SPELL_CHECK = booleanPreferencesKey("spell_check")
        val LENS_CORRECTION = booleanPreferencesKey("lens_correction")
        val ID_CARD_SIZE = stringPreferencesKey("id_card_size")
        val PERF_MODE = stringPreferencesKey("perf_mode")
    }

    private companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"
    }
}

data class AppSettings(
    /** Filtro de las páginas nuevas: uno de [FilterType.visible] ("Color natural" por defecto; un "Texto resaltado" guardado se lee como él). */
    val defaultFilter: FilterType = FilterType.DEFAULT,
    val autoCapture: Boolean = true,
    val autoRemoveLines: Boolean = false,
    /**
     * «Encuadre IA»: la red DocAligner (incluida en la app) arbitra el recorte automático en la captura y en
     * Editar › Recortar › Auto-detectar. Necesita ONNX Runtime, que llega con la descarga de Indra; sin él no actúa.
     */
    val neuralFraming: Boolean = true,
    val pdfPageSize: PageSize = PageSize.AUTO,
    val exportQuality: ExportQuality = ExportQuality.HIGH,
    /** Compatibilidad: true si el modo de texto lleva OCR. Cambiarlo con copy() se traduce a [pdfTextMode]. */
    val searchablePdf: Boolean = true,
    val darkTheme: Boolean? = null, // null = seguir el sistema
    /** Color de acento (Ajustes › Apariencia). [AccentPalette.DINAMICO] = Material You (Android 12+). */
    val accent: AccentPalette = AccentPalette.DEFAULT,
    /** «Negro puro (AMOLED)»: en oscuro, fondo #000. */
    val pureBlack: Boolean = false,
    /** Modo de texto por defecto de los PDF (Exportar y Compartir PDF desde Inicio). */
    val pdfTextMode: PdfTextMode = PdfTextMode.BUSCABLE,
    /**
     * Al abrir el escáner, lanzar directamente la app de cámara del teléfono (su procesado multi-cuadro, HDR y
     * nitidez) y procesar la foto devuelta en el flujo normal del modo. La cámara propia sigue disponible.
     */
    val useSystemCamera: Boolean = false,
    /** Descargar el lector de texto (Indra) y la maquetación solo con Wi-Fi (red no medida). */
    val aiWifiOnly: Boolean = true,
    /** IA en la nube: enviar páginas solo con Wi-Fi / red no medida (si no, esperan en la cola). */
    val cloudWifiOnly: Boolean = false,
    /** Consentimiento explícito (una vez por proveedor) para enviar páginas a sus servidores. */
    val cloudConsentDeepSeek: Boolean = false,
    val cloudConsentClaude: Boolean = false,
    /**
     * Integración con otras apps: formato que se devuelve cuando la otra app acepta cualquier tipo de archivo
     * (Adjuntar con "cualquier archivo"). Si pide solo imágenes o solo PDF, se respeta lo que pide.
     */
    val attachAnyFormat: com.scannerpromax.integration.AnyFormatDefault = com.scannerpromax.integration.AnyFormatDefault.PDF,
    /** Integración con otras apps: guardar también el escaneo en la biblioteca (Documentos). */
    val attachSaveCopy: Boolean = true,
    /**
     * Integración con otras apps ("Adjuntar"/"Cámara" del sistema): pasar por la pantalla de revisión antes de
     * entregar. false (por defecto) = directo: al terminar en la cámara se adjunta al instante.
     */
    val attachReview: Boolean = false,
    /**
     * "Mi vocabulario" (Ajustes › Reconocimiento): términos propios (nombres, cursos, términos técnicos) con prioridad
     * en la corrección del OCR y en el modelo de lenguaje de Indra.
     */
    val userVocabulary: List<String> = emptyList(),
    /** Corregir palabras mal leídas con el diccionario español (solo correcciones claras). */
    val spellCheck: Boolean = true,
    /**
     * «Corregir distorsión de la lente»: distorsión geométrica (barril/cojín) y franjas de color de los bordes de la foto,
     * con la corrección del propio ISP si la cámara la ofrece, su calibración o, si no, la estimada con el documento.
     */
    val lensCorrection: Boolean = true,
    /** «Tamaño del DNI en la hoja»: escala de las caras al componer la hoja A4 (cámara, galería y Recortar DNI). */
    val idCardSize: com.scannerpromax.imaging.IdCardSize = com.scannerpromax.imaging.IdCardSize.DEFAULT,
    /**
     * «Rendimiento» (Ajustes): Máximo (por defecto: todos los núcleos, prioridad alta y frecuencias altas mientras se procesa),
     * Equilibrado o Ahorro de batería ([com.scannerpromax.imaging.DevicePerf]). No cambia el resultado, solo la velocidad.
     */
    val perfMode: com.scannerpromax.imaging.PerfMode = com.scannerpromax.imaging.PerfMode.MAX,
) {
    fun cloudConsent(id: com.scannerpromax.ai.cloud.CloudProviderId): Boolean = when (id) {
        com.scannerpromax.ai.cloud.CloudProviderId.DEEPSEEK -> cloudConsentDeepSeek
        com.scannerpromax.ai.cloud.CloudProviderId.CLAUDE_HAIKU -> cloudConsentClaude
    }

    fun withCloudConsent(id: com.scannerpromax.ai.cloud.CloudProviderId, v: Boolean): AppSettings = when (id) {
        com.scannerpromax.ai.cloud.CloudProviderId.DEEPSEEK -> copy(cloudConsentDeepSeek = v)
        com.scannerpromax.ai.cloud.CloudProviderId.CLAUDE_HAIKU -> copy(cloudConsentClaude = v)
    }
}
