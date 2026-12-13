package com.scannerpromax.ui.settings

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scannerpromax.data.AppSettings
import com.scannerpromax.di.AppContainer
import com.scannerpromax.domain.ExportQuality
import com.scannerpromax.domain.FilterType
import com.scannerpromax.domain.PageSize
import com.scannerpromax.domain.PdfTextMode
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.components.CheckRow
import com.scannerpromax.ui.components.InfoRow
import com.scannerpromax.ui.components.InsetGroup
import com.scannerpromax.ui.components.LargeTitleHeader
import com.scannerpromax.ui.components.NavigationRow
import com.scannerpromax.ui.components.OptionsSheet
import com.scannerpromax.ui.components.SeparatorInsetPlain
import com.scannerpromax.ui.components.SpanishLocale
import com.scannerpromax.ui.components.ToggleRow
import com.scannerpromax.ui.theme.LocalPerf
import com.scannerpromax.ui.theme.SystemBlue
import com.scannerpromax.ui.theme.SystemGray
import com.scannerpromax.ui.theme.SystemGreen
import com.scannerpromax.ui.theme.SystemOrange
import com.scannerpromax.ui.theme.SystemPink
import com.scannerpromax.ui.theme.SystemPurple
import com.scannerpromax.ui.theme.SystemRed
import com.scannerpromax.ui.theme.SystemTeal
import com.scannerpromax.ui.theme.ui
import kotlinx.coroutines.launch

/** Qué selector (hoja inferior) está abierto. */
private enum class Picker { FILTER, PAGE_SIZE, QUALITY, PDF_TEXT, ID_CARD_SIZE }

/** Subpantallas de Ajustes (navegación interna, sin rutas nuevas). */
internal enum class SettingsPage { MAIN, EXPORT, APPEARANCE, INTEGRATION, PERFORMANCE, ABOUT }

/** Datos del dispositivo para "Acerca de" (se calculan fuera para poder usar datos falsos en las capturas). */
@Immutable
internal data class AboutInfo(
    val version: String,
    val device: String,
    val performance: String,
    val processor: String,
    val workingResolution: String,
)

/**
 * Ajustes (rediseño estilo Apple, maqueta "Ajustes"): lista agrupada con iconos de color.
 *  - ESCANEO: Filtro por defecto (hoja), Captura automática, Quitar rayas sueltas, Cámara del teléfono.
 *  - INTELIGENCIA ARTIFICIAL: Reconocimiento (Indra y maquetación opcional), IA en la nube.
 *  - APARIENCIA (arriba, visible): modo claro/oscuro, color de acento, negro puro y vista previa (subpantalla).
 *  - GENERAL: Exportación (subpantalla: tamaño, calidad, texto en PDF),
 *    Integración con otras apps (formato si piden cualquier archivo, guardar copia), Acerca de.
 */
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenAiModels: () -> Unit = {},
    onOpenCloudAi: () -> Unit = {},
    /** Ajustes › Bóveda (tiempo de bloqueo, PIN, clave de recuperación, restablecer). */
    onOpenVault: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Flow recordado: SettingsRepository.settings devuelve un Flow nuevo en cada acceso y collectAsState
    // reiniciaba la recolección en cada recomposición.
    val settingsFlow = remember(container) { container.settings.settings }
    val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = LatestSettings.orDefault())
    val about = remember(container) { aboutInfo(container, context) }
    // Valores reales en las filas (no textos fijos).
    val modelStates by container.models.states.collectAsStateWithLifecycle()
    val recognition = recognitionSummary(modelStates[com.scannerpromax.ai.ModelCatalog.FAST_READER.id])
    val cloud = remember(settings) {
        val on = com.scannerpromax.ai.cloud.CloudProviderId.entries.any { id ->
            settings.cloudConsent(id) && runCatching { container.cloudKeys.get(id) }.getOrNull() != null
        }
        if (on) "Activada" else "Desactivada"
    }
    val vaultState by container.vault.store.state.collectAsStateWithLifecycle()
    val vaultValue = remember(vaultState) {
        when (vaultState) {
            com.scannerpromax.vault.VaultState.NOT_CREATED -> "Sin crear"
            else -> if (container.vault.store.config().allowDeviceCredential) "Huella o PIN" else "Solo huella"
        }
    }

    SettingsContent(
        settings = settings,
        about = about,
        perfInfo = { com.scannerpromax.imaging.DevicePerf.diagnostics() },
        onUpdate = { transform -> scope.launch { runCatching { container.settings.update(transform) } } },
        onBack = onBack,
        onOpenAiModels = onOpenAiModels,
        onOpenCloudAi = onOpenCloudAi,
        onOpenVault = onOpenVault,
        recognitionValue = recognition,
        cloudValue = cloud,
        vaultValue = vaultValue,
        licenseText = { runCatching { context.assets.open("licenses/pdfsqueeze-LICENSE.txt").bufferedReader().use { it.readText() } }.getOrNull() },
    )
}

/** Valor de la fila «Reconocimiento»: estado real del lector Indra. */
internal fun recognitionSummary(state: com.scannerpromax.ai.ModelState?): String = when (state) {
    is com.scannerpromax.ai.ModelState.Ready -> if (state.warning != null) "Indra · revisar" else "Indra · listo"
    is com.scannerpromax.ai.ModelState.Downloading -> "Descargando ${(state.fraction * 100).toInt()} %"
    is com.scannerpromax.ai.ModelState.Queued -> if (state.waitingForNetwork) "Esperando Wi-Fi" else "En cola"
    is com.scannerpromax.ai.ModelState.Verifying -> "Comprobando…"
    is com.scannerpromax.ai.ModelState.Failed -> "Error en la descarga"
    is com.scannerpromax.ai.ModelState.Paused -> "En pausa"
    com.scannerpromax.ai.ModelState.NotDownloaded, null -> "Sin descargar"
}

/** Contenido de Ajustes sin el contenedor (lo usan [SettingsScreen] y las capturas de prueba). */
@Composable
internal fun SettingsContent(
    settings: AppSettings,
    about: AboutInfo,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
    onOpenAiModels: () -> Unit,
    onOpenCloudAi: () -> Unit,
    initialPage: SettingsPage = SettingsPage.MAIN,
    /** Diagnóstico de Ajustes › Rendimiento (procesador, núcleos, hilos, aceleradores, tiempos de la última página). */
    perfInfo: () -> List<Pair<String, String>> = { emptyList() },
    onOpenVault: (() -> Unit)? = null,
    recognitionValue: String = "Indra",
    cloudValue: String = "Opcional",
    vaultValue: String = "Huella o PIN",
    /** Texto de la licencia de pdfsqueeze (se lee al abrirla). */
    licenseText: () -> String? = { null },
) {
    val ui = MaterialTheme.ui
    val perf = LocalPerf.current
    var page by rememberSaveable { mutableStateOf(initialPage) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var showLicense by remember { mutableStateOf(false) }
    // Posición de desplazamiento de cada página: al volver de una subpágina, Ajustes sigue donde estaba.
    val scrolls = SettingsPage.entries.associateWith { p ->
        key(p) { rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) { androidx.compose.foundation.ScrollState(0) } }
    }
    val twoPane = com.scannerpromax.ui.components.windowSize().isExpandedWidth
    // En pantalla expandida (tablet, plegable abierto) Ajustes es lista + detalle: la subpágina se abre a la derecha.
    val subBack: (() -> Unit)? = if (twoPane) null else { { page = SettingsPage.MAIN } }
    BackHandler(enabled = !twoPane && page != SettingsPage.MAIN) { page = SettingsPage.MAIN }

    @Composable
    fun Page(current: SettingsPage) {
    when (current) {
        SettingsPage.MAIN -> SettingsPageScaffold(title = "Ajustes", backLabel = "Documentos", onBack = onBack, scroll = scrolls.getValue(SettingsPage.MAIN)) {
            InsetGroup(header = "Apariencia") {
                item {
                    NavigationRow(
                        "Tema y color",
                        icon = AppIcons.Palette,
                        iconTint = ui.accent,
                        value = appearanceSummary(settings),
                        onClick = { page = SettingsPage.APPEARANCE },
                    )
                }
            }
            InsetGroup(header = "Escaneo") {
                item {
                    NavigationRow(
                        "Filtro por defecto",
                        icon = AppIcons.FilterHalf,
                        iconTint = ui.accent,
                        value = settings.defaultFilter.uiFilter.label,
                        onClick = { picker = Picker.FILTER },
                    )
                }
                item {
                    NavigationRow(
                        // Título corto y subtítulo de una línea (antes ocupaba 4 líneas junto al valor).
                        "Tamaño del DNI",
                        icon = AppIcons.Page,
                        iconTint = SystemBlue,
                        value = settings.idCardSize.label,
                        subtitle = "Ambas caras en A4",
                        onClick = { picker = Picker.ID_CARD_SIZE },
                    )
                }
                item {
                    ToggleRow(
                        "Captura automática",
                        subtitle = "Dispara sola con el documento quieto y enfocado",
                        icon = AppIcons.Bolt,
                        iconTint = SystemOrange,
                        checked = settings.autoCapture,
                        onCheckedChange = { v -> onUpdate { it.copy(autoCapture = v) } },
                    )
                }
                item {
                    ToggleRow(
                        "Encuadre IA",
                        subtitle = "Una red neuronal (sin conexión) confirma o corrige el recorte",
                        icon = AppIcons.Crop,
                        iconTint = SystemGreen,
                        checked = settings.neuralFraming,
                        onCheckedChange = { v -> onUpdate { it.copy(neuralFraming = v) } },
                    )
                }
                item {
                    ToggleRow(
                        "Corregir distorsión de la lente",
                        subtitle = "Endereza líneas curvadas cerca de los bordes y quita franjas de color",
                        icon = AppIcons.Wand,
                        iconTint = SystemBlue,
                        checked = settings.lensCorrection,
                        onCheckedChange = { v -> onUpdate { it.copy(lensCorrection = v) } },
                    )
                }
                item {
                    ToggleRow(
                        "Quitar rayas sueltas",
                        subtitle = "Limpia dobleces, bolígrafo y bordes en las páginas nuevas",
                        icon = AppIcons.Eraser,
                        iconTint = SystemPurple,
                        checked = settings.autoRemoveLines,
                        onCheckedChange = { v -> onUpdate { it.copy(autoRemoveLines = v) } },
                    )
                }
                item {
                    ToggleRow(
                        "Usar la cámara del teléfono",
                        subtitle = "Abre la cámara del sistema (HDR y nitidez del fabricante)",
                        icon = AppIcons.Camera,
                        iconTint = SystemGray,
                        checked = settings.useSystemCamera,
                        onCheckedChange = { v -> onUpdate { it.copy(useSystemCamera = v) } },
                    )
                }
            }
            InsetGroup(header = "Inteligencia artificial") {
                item {
                    NavigationRow(
                        "Reconocimiento",
                        icon = AppIcons.Text,
                        iconTint = SystemBlue,
                        value = recognitionValue,
                        onClick = onOpenAiModels,
                    )
                }
                item {
                    NavigationRow(
                        "IA en la nube",
                        icon = AppIcons.Cloud,
                        iconTint = SystemTeal,
                        value = cloudValue,
                        onClick = onOpenCloudAi,
                    )
                }
            }
            if (onOpenVault != null) InsetGroup(header = "Privacidad") {
                item {
                    NavigationRow(
                        "Bóveda",
                        icon = AppIcons.Lock,
                        iconTint = SystemBlue,
                        value = vaultValue,
                        onClick = onOpenVault,
                    )
                }
            }
            InsetGroup(header = "General") {
                item {
                    NavigationRow(
                        "Exportación",
                        icon = AppIcons.Export,
                        iconTint = SystemPink,
                        value = "PDF · " + settings.pdfPageSize.label,
                        onClick = { page = SettingsPage.EXPORT },
                    )
                }
                item {
                    NavigationRow(
                        "Integración con otras apps",
                        icon = AppIcons.Share,
                        iconTint = SystemTeal,
                        value = settings.attachAnyFormat.shortLabel(),
                        onClick = { page = SettingsPage.INTEGRATION },
                    )
                }
                item {
                    NavigationRow(
                        "Rendimiento",
                        icon = AppIcons.Speed,
                        iconTint = SystemOrange,
                        value = settings.perfMode.label,
                        onClick = { page = SettingsPage.PERFORMANCE },
                    )
                }
                item {
                    NavigationRow(
                        "Acerca de",
                        icon = AppIcons.Info,
                        iconTint = SystemGray,
                        onClick = { page = SettingsPage.ABOUT },
                    )
                }
            }
        }

        SettingsPage.EXPORT -> SettingsPageScaffold(title = "Exportación", backLabel = "Ajustes", onBack = subBack, scroll = scrolls.getValue(SettingsPage.EXPORT)) {
            InsetGroup(
                header = "PDF",
                footer = "Se aplican al exportar y al compartir PDF desde Inicio. La app guarda siempre el escaneo a " +
                    "resolución completa: la calidad solo reduce el archivo exportado.",
            ) {
                item {
                    NavigationRow(
                        "Tamaño de página",
                        icon = AppIcons.Page,
                        iconTint = SystemBlue,
                        value = settings.pdfPageSize.label,
                        onClick = { picker = Picker.PAGE_SIZE },
                    )
                }
                item {
                    NavigationRow(
                        "Calidad",
                        icon = AppIcons.Quality,
                        iconTint = SystemOrange,
                        value = settings.exportQuality.label,
                        onClick = { picker = Picker.QUALITY },
                    )
                }
                item {
                    NavigationRow(
                        "Texto en el PDF",
                        icon = AppIcons.Text,
                        iconTint = SystemGreen,
                        value = settings.pdfTextMode.label.substringBefore(" ("),
                        onClick = { picker = Picker.PDF_TEXT },
                    )
                }
            }
        }

        SettingsPage.APPEARANCE -> SettingsPageScaffold(title = "Apariencia", backLabel = "Ajustes", onBack = subBack, scroll = scrolls.getValue(SettingsPage.APPEARANCE)) {
            AppearanceContent(settings = settings, onUpdate = onUpdate)
        }

        SettingsPage.INTEGRATION -> SettingsPageScaffold(title = "Integración", backLabel = "Ajustes", onBack = subBack, scroll = scrolls.getValue(SettingsPage.INTEGRATION)) {
            InsetGroup(
                header = "Cómo se usa",
                separatorInset = SeparatorInsetPlain,
                footer = "En cualquier app con «Adjuntar», «Subir archivo» o «Cámara» (correo, chats, formularios, " +
                    "PinDesk…), elige «ESCÁNER PRO MAX» en la lista. Se abre directamente la cámara del escáner; " +
                    "revisa las páginas y pulsa «Adjuntar a…»: el documento vuelve solo a esa app. " +
                    "Si la app pide imágenes se envían como JPG; si pide PDF, un único PDF con todas las páginas.",
            ) {
                item { InfoRow("1. En la otra app", "Adjuntar o Cámara", icon = AppIcons.Share, iconTint = SystemTeal) }
                item { InfoRow("2. Elige el escáner", "ESCÁNER PRO MAX", icon = AppIcons.Scan, iconTint = SystemBlue) }
                item { InfoRow("3. Escanea y adjunta", "Vuelve sola", icon = AppIcons.Check, iconTint = SystemGreen) }
            }
            InsetGroup(
                header = "Si la app acepta cualquier archivo",
                separatorInset = SeparatorInsetPlain,
                footer = "Cuando la app no indica el tipo (cualquier archivo), se envía en este formato.",
            ) {
                com.scannerpromax.integration.AnyFormatDefault.entries.forEach { f ->
                    item {
                        CheckRow(
                            title = f.label,
                            selected = settings.attachAnyFormat == f,
                            onClick = { onUpdate { it.copy(attachAnyFormat = f) } },
                        )
                    }
                }
            }
            InsetGroup(
                footer = "El escaneo queda también en Documentos, aunque se haya enviado a otra app. Las apps que usan " +
                    "la acción del escáner (p. ej. PinDesk) lo guardan siempre, para poder pulsar «Editar» más tarde. " +
                    "Calidad y tamaño de página: los de Exportación.",
            ) {
                item {
                    ToggleRow(
                        "Guardar también una copia en mis documentos",
                        icon = AppIcons.Document,
                        iconTint = SystemOrange,
                        checked = settings.attachSaveCopy,
                        onCheckedChange = { v -> onUpdate { it.copy(attachSaveCopy = v) } },
                    )
                }
            }
            InsetGroup(
                footer = "Desactivado: al pulsar «Adjuntar» en la cámara (o tras la foto, si la app pide una sola) el " +
                    "archivo vuelve a la otra app al instante. Activado: antes se muestra la revisión para recortar, " +
                    "girar o quitar páginas. Las apps conectadas al escáner, como PinDesk, deciden ellas si se revisa.",
            ) {
                item {
                    ToggleRow(
                        "Revisar antes de adjuntar",
                        icon = AppIcons.Crop,
                        iconTint = SystemBlue,
                        checked = settings.attachReview,
                        onCheckedChange = { v -> onUpdate { it.copy(attachReview = v) } },
                    )
                }
            }
        }

        SettingsPage.PERFORMANCE -> SettingsPageScaffold(title = "Rendimiento", backLabel = "Ajustes", onBack = subBack, scroll = scrolls.getValue(SettingsPage.PERFORMANCE)) {
            InsetGroup(
                header = "Velocidad del procesado",
                separatorInset = SeparatorInsetPlain,
                footer = "Máximo usa todos los núcleos del procesador con prioridad alta y pide frecuencias altas mientras " +
                    "procesas (la foto sale antes; gasta algo más de batería en ese momento). Equilibrado usa los núcleos " +
                    "rápidos. Ahorro de batería procesa en segundo plano con pocos hilos. El resultado es el mismo en los tres.",
            ) {
                com.scannerpromax.imaging.PerfMode.entries.forEach { m ->
                    item {
                        CheckRow(
                            title = m.label,
                            selected = settings.perfMode == m,
                            onClick = { onUpdate { it.copy(perfMode = m) } },
                        )
                    }
                }
            }
            // (se vuelve a leer al cambiar el modo: hilos y prioridad dependen de él)
            val diag = remember(settings.perfMode) { perfInfo() }
            if (diag.isNotEmpty()) {
                InsetGroup(
                    header = "Diagnóstico",
                    footer = "Procesador y grupos de núcleos detectados (grandes, medios y pequeños), hilos elegidos, " +
                        "aceleradores (GPU y NPU) y el tiempo de cada etapa de la última página procesada.",
                ) {
                    diag.forEach { (k, v) ->
                        item { InfoRow(k, v, icon = AppIcons.Chip, iconTint = SystemGreen, stacked = true) }
                    }
                }
            }
        }

        SettingsPage.ABOUT -> SettingsPageScaffold(title = "Acerca de", backLabel = "Ajustes", onBack = subBack, scroll = scrolls.getValue(SettingsPage.ABOUT)) {
            InsetGroup(header = "ESCÁNER PRO MAX") {
                item { InfoRow("Versión", about.version, icon = AppIcons.Info, iconTint = SystemGray) }
            }
            InsetGroup(
                header = "Este dispositivo",
                footer = "Privacidad: todo se procesa en tu teléfono, sin internet (salvo la IA en la nube, solo si la activas). " +
                    "El detalle del procesador y los tiempos de cada etapa están en Ajustes › Rendimiento.",
            ) {
                item { InfoRow("Dispositivo", about.device, icon = AppIcons.Phone, iconTint = SystemBlue, stacked = true) }
                item { InfoRow("Rendimiento", about.performance, icon = AppIcons.Speed, iconTint = SystemOrange, stacked = true) }
                item { InfoRow("Resolución de trabajo", about.workingResolution, icon = AppIcons.Resolution, iconTint = SystemPurple) }
            }
            InsetGroup(header = "Componentes de código abierto") {
                item {
                    NavigationRow(
                        "pdfsqueeze (compresión de PDF)",
                        subtitle = "Licencia MIT · © 2026 Max Antony",
                        icon = AppIcons.Compress,
                        iconTint = SystemRed,
                        onClick = { showLicense = true },
                    )
                }
            }
        }
    }
    }

    if (twoPane) {
        val right = if (page == SettingsPage.MAIN) SettingsPage.APPEARANCE else page
        androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().background(ui.groupedBackground)) {
            androidx.compose.foundation.layout.Box(Modifier.width(400.dp).fillMaxHeight()) { Page(SettingsPage.MAIN) }
            androidx.compose.material3.VerticalDivider(color = ui.separator, thickness = 0.5.dp)
            androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(targetState = right, transitionSpec = { fadeIn(tween(perf.duration(200))) togetherWith fadeOut(tween(perf.duration(120))) }, label = "settingsDetail") { Page(it) }
            }
        }
    } else AnimatedContent(
        targetState = page,
        transitionSpec = {
            val d = perf.duration(280)
            if (targetState != SettingsPage.MAIN) {
                (slideInHorizontally(tween(d)) { it } + fadeIn(tween(d))) togetherWith (slideOutHorizontally(tween(d)) { -it / 4 } + fadeOut(tween(d)))
            } else {
                (slideInHorizontally(tween(d)) { -it / 4 } + fadeIn(tween(d))) togetherWith (slideOutHorizontally(tween(d)) { it } + fadeOut(tween(d)))
            }
        },
        label = "settingsPage",
        modifier = Modifier
            .fillMaxSize()
            .background(ui.groupedBackground),
    ) { current -> Page(current) }


    if (showLicense) {
        val text = remember { licenseText() ?: "No se pudo leer el texto de la licencia." }
        com.scannerpromax.ui.components.IosSheet(onDismissRequest = { showLicense = false }) { dismiss ->
            com.scannerpromax.ui.components.SheetHeader(title = "Licencia de pdfsqueeze", onCancel = dismiss, cancelLabel = "Cerrar")
            androidx.compose.foundation.text.selection.SelectionContainer {
                androidx.compose.material3.Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = ui.label,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                        .navigationBarsPadding(),
                )
            }
        }
    }

    when (picker) {
        Picker.FILTER -> OptionsSheet(
            title = "Filtro por defecto",
            options = FilterType.visible,
            selected = settings.defaultFilter.uiFilter,
            label = { it.label },
            description = { it.description },
            onSelect = { v -> onUpdate { it.copy(defaultFilter = v) } },
            onDismiss = { picker = null },
        )
        Picker.ID_CARD_SIZE -> OptionsSheet(
            title = "Tamaño del DNI en la hoja",
            options = com.scannerpromax.imaging.IdCardSize.entries,
            selected = settings.idCardSize,
            label = { it.label },
            description = { it.description },
            onSelect = { v -> onUpdate { it.copy(idCardSize = v) } },
            onDismiss = { picker = null },
        )
        Picker.PAGE_SIZE -> OptionsSheet(
            title = "Tamaño de página",
            options = PageSize.entries,
            selected = settings.pdfPageSize,
            label = { it.label },
            description = { pageSizeDescription(it) },
            onSelect = { v -> onUpdate { it.copy(pdfPageSize = v) } },
            onDismiss = { picker = null },
        )
        Picker.QUALITY -> OptionsSheet(
            title = "Calidad",
            options = ExportQuality.entries,
            selected = settings.exportQuality,
            label = { it.label },
            description = { it.resolutionLabel.replaceFirstChar { c -> c.uppercase() } + (if (it.isFullResolution) "" else " · JPEG ${it.jpegQuality} %") + qualityHint(it) },
            onSelect = { v -> onUpdate { it.copy(exportQuality = v) } },
            onDismiss = { picker = null },
        )
        Picker.PDF_TEXT -> OptionsSheet(
            title = "Texto en el PDF",
            options = PdfTextMode.entries,
            selected = settings.pdfTextMode,
            label = { it.label },
            description = { it.description },
            onSelect = { v -> onUpdate { it.copy(pdfTextMode = v) } },
            onDismiss = { picker = null },
        )
        null -> Unit
    }
}

/** Página de Ajustes: "‹ atrás", título grande y grupos separados 22 dp; centrada con ancho máximo en tablet. */
@Composable
private fun SettingsPageScaffold(
    title: String,
    backLabel: String,
    onBack: (() -> Unit)?,
    scroll: androidx.compose.foundation.ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val win = com.scannerpromax.ui.components.windowSize()
    val compact = win.isCompactHeight
    // Panel de detalle de la tablet (sin «‹ Ajustes»): más ancho, con márgenes laterales, y el título a la misma altura
    // que «Ajustes» en la lista (antes quedaba más arriba, estrecho y con mucho hueco a los lados).
    val detail = onBack == null && win.isExpandedWidth
    com.scannerpromax.ui.components.CenteredScrollPage(
        modifier = Modifier.background(MaterialTheme.ui.groupedBackground).then(if (detail) Modifier.padding(horizontal = 32.dp) else Modifier),
        scrollState = scroll,
        maxWidth = if (detail) 760.dp else com.scannerpromax.ui.components.ContentMaxWidth,
    ) {
        if (detail) androidx.compose.foundation.layout.Spacer(Modifier.height(26.dp))
        LargeTitleHeader(
            title = title,
            backLabel = backLabel,
            onBack = onBack,
            titleStyle = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.displaySmall,
        )
        content()
    }
}

/** Valor corto de la fila «Integración con otras apps». */
internal fun com.scannerpromax.integration.AnyFormatDefault.shortLabel(): String = when (this) {
    com.scannerpromax.integration.AnyFormatDefault.PDF -> "PDF"
    com.scannerpromax.integration.AnyFormatDefault.JPEG -> "JPG"
}

private fun aboutInfo(container: AppContainer, context: Context): AboutInfo {
    val tier = container.deviceTier
    val version = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
    } catch (_: Throwable) {
        "1.0"
    }
    val memoryClass = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.memoryClass ?: 0
    return AboutInfo(
        version = version,
        device = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
        performance = if (tier.isLowRam) "Gama baja · modo ligero activado (procesado optimizado)" else "Gama media/alta · máxima calidad",
        processor = com.scannerpromax.imaging.DevicePerf.soc.let { soc -> "${soc.name} · ${soc.clustersText()} · $memoryClass MB por app" },
        workingResolution = String.format(SpanishLocale, "%.1f MP", tier.maxWorkingPixels / 1_000_000f),
    )
}

private fun pageSizeDescription(p: PageSize): String = when (p) {
    PageSize.AUTO -> "Cada página toma el tamaño de su imagen"
    PageSize.A4 -> "210 × 297 mm"
    PageSize.LETTER -> "216 × 279 mm"
    PageSize.LEGAL -> "216 × 356 mm"
}

private fun qualityHint(q: ExportQuality): String = when (q) {
    ExportQuality.SMALL -> " · ideal para enviar por chat"
    ExportQuality.BALANCED -> " · buena calidad y tamaño moderado"
    ExportQuality.HIGH -> " · recomendada"
    ExportQuality.MAX -> " · para imprimir o archivar"
}
