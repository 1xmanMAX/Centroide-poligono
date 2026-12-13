package com.scannerpromax.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.scannerpromax.album.AlbumPage
import com.scannerpromax.album.AlbumSlot
import com.scannerpromax.album.SheetBackground
import com.scannerpromax.album.BackgroundKind
import com.scannerpromax.album.Sticker
import com.scannerpromax.data.AppSettings
import com.scannerpromax.di.AppContainer
import com.scannerpromax.domain.CompressionLevel
import com.scannerpromax.domain.Document
import com.scannerpromax.domain.ExportQuality
import com.scannerpromax.domain.FilterType
import com.scannerpromax.domain.ImageFormat
import com.scannerpromax.domain.Page
import com.scannerpromax.domain.PageEdits
import com.scannerpromax.domain.PageSize
import com.scannerpromax.domain.PdfTextMode
import com.scannerpromax.domain.Quad
import com.scannerpromax.domain.ScanMode
import com.scannerpromax.domain.TextPlacement
import com.scannerpromax.geo.CaptureContext
import com.scannerpromax.geo.FuenteFoto
import com.scannerpromax.geo.GeoFix
import com.scannerpromax.geo.GeoLiveState
import com.scannerpromax.geo.Partida
import com.scannerpromax.pdf.CompressionResult
import com.scannerpromax.ui.album.AlbumEditorScreen
import com.scannerpromax.ui.camera.BatchButton
import com.scannerpromax.ui.camera.CameraBottomRow
import com.scannerpromax.ui.camera.CameraScaffold
import com.scannerpromax.ui.camera.CameraTopBar
import com.scannerpromax.ui.camera.FlashSetting
import com.scannerpromax.ui.camera.GalleryButton
import com.scannerpromax.ui.camera.HintPill
import com.scannerpromax.ui.camera.ModeTextSelector
import com.scannerpromax.ui.camera.ShutterButton
import com.scannerpromax.ui.camera.ZoomPills
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.components.DocumentActions
import com.scannerpromax.ui.components.MoreMenuItem
import com.scannerpromax.ui.components.PrimaryCapsuleButton
import com.scannerpromax.ui.components.SegmentedControl
import com.scannerpromax.ui.editor.CardToolButton
import com.scannerpromax.ui.editor.EditorBackground
import com.scannerpromax.ui.editor.EditorFrame
import com.scannerpromax.ui.editor.EditorLayout
import com.scannerpromax.ui.editor.EditorTool
import com.scannerpromax.ui.editor.EditorTopBar
import com.scannerpromax.ui.editor.FilterThumb
import com.scannerpromax.ui.editor.HoldForOriginal
import com.scannerpromax.ui.editor.TextAction
import com.scannerpromax.ui.editor.ToolTab
import com.scannerpromax.ui.editor.UndoRedoButton
import com.scannerpromax.ui.export.ExportKind
import com.scannerpromax.ui.export.ExportSheetContent
import com.scannerpromax.ui.geo.CameraStatusOverlay
import com.scannerpromax.ui.geo.GeoBatchScreen
import com.scannerpromax.ui.geo.GeoProjectEditScreen
import com.scannerpromax.ui.geo.GeoProjectScreen
import com.scannerpromax.ui.geo.GeoVisorScreen
import com.scannerpromax.ui.geo.GpsDot
import com.scannerpromax.ui.geo.ObraCard
import com.scannerpromax.ui.geo.OverlayChip
import com.scannerpromax.ui.geo.RoundIcon
import com.scannerpromax.ui.home.HomeContent
import com.scannerpromax.ui.review.ReviewContent
import com.scannerpromax.ui.review.ViewerPagerOverlay
import com.scannerpromax.ui.review.ViewerTopBar
import com.scannerpromax.ui.review.reviewSubtitle
import com.scannerpromax.ui.settings.AboutInfo
import com.scannerpromax.ui.settings.SettingsContent
import com.scannerpromax.ui.settings.SettingsPage
import com.scannerpromax.ui.theme.AccentPalette
import com.scannerpromax.ui.theme.EscanerTheme
import com.scannerpromax.ui.theme.ForcedDarkTheme
import com.scannerpromax.ui.theme.LocalPerf
import com.scannerpromax.ui.theme.PerfConfig
import com.scannerpromax.ui.theme.ui
import com.scannerpromax.ui.tools.CompressContent
import com.scannerpromax.ui.tools.CompressMode
import com.scannerpromax.ui.tools.PdfInfo
import com.scannerpromax.ui.vault.VAULT_PAGE_PX
import com.scannerpromax.ui.vault.VAULT_THUMB_PX
import com.scannerpromax.ui.vault.VaultImages
import com.scannerpromax.ui.vault.VaultItemActionState
import com.scannerpromax.ui.vault.VaultListPage
import com.scannerpromax.ui.vault.VaultLockedPage
import com.scannerpromax.ui.vault.VaultSetupPage
import com.scannerpromax.ui.vault.VaultViewer
import com.scannerpromax.vault.VaultItem
import com.scannerpromax.vault.VaultPage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.random.Random

/**
 * Revisión visual completa (2026-12-13): capturas de las pantallas principales en teléfono vertical, teléfono horizontal y
 * tablet, claro y oscuro, con datos de ejemplo verosímiles (miniaturas y fotos sintéticas: degradados y formas, nunca
 * fotos reales). Foto GPS y el Álbum usan su almacén REAL (en el almacenamiento de Robolectric); el resto, el contenido
 * sin estado de cada pantalla. Solo con -Pscreenshots:
 *   ./gradlew testDebugUnitTest -Pscreenshots=DIR --tests '*RevisionCompleta*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RevisionCompletaScreenshotTest.PHONE, application = Application::class)
class RevisionCompletaScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir: File = File(System.getProperty("screenshots.out") ?: "build/screenshots").apply { mkdirs() }

    // ===================================================================================== Inicio
    @Test fun inicio_cuadricula_vertical_claro() = shot("01_inicio_cuadricula_vertical_claro", false) { Home(grid = true) }
    @Test fun inicio_cuadricula_vertical_oscuro() = shot("01_inicio_cuadricula_vertical_oscuro", true) { Home(grid = true) }
    @Test fun inicio_lista_vertical_claro() = shot("02_inicio_lista_vertical_claro", false) { Home(grid = false) }
    @Test fun inicio_seleccion_vertical_claro() = shot("03_inicio_seleccion_vertical_claro", false) { Home(grid = true, selection = setOf("a", "c", "g")) }
    @Test fun inicio_deshacer_vertical_oscuro() = shot("04_inicio_deshacer_vertical_oscuro", true) { Home(grid = true, undo = "«Factura de luz» eliminado") }
    @Test fun inicio_menu_vertical_claro() = shot("05_inicio_menu_vertical_claro", false) { Home(grid = true, menu = true) }

    @Config(qualifiers = LAND)
    @Test fun inicio_cuadricula_horizontal_claro() = shot("06_inicio_cuadricula_horizontal_claro", false) { Home(grid = true) }

    @Config(qualifiers = LAND)
    @Test fun inicio_seleccion_horizontal_oscuro() = shot("06_inicio_seleccion_horizontal_oscuro", true) { Home(grid = true, selection = setOf("b", "d")) }

    @Config(qualifiers = TABLET)
    @Test fun inicio_cuadricula_tablet_claro() = shot("07_inicio_cuadricula_tablet_claro", false) { Home(grid = true) }

    @Config(qualifiers = TABLET)
    @Test fun inicio_lista_tablet_oscuro() = shot("07_inicio_lista_tablet_oscuro", true) { Home(grid = false) }

    @Test fun inicio_verde_oscuro() = shot("08_inicio_cuadricula_vertical_verde_oscuro", true, AccentPalette.VERDE) { Home(grid = true) }

    // ===================================================================================== Ajustes
    @Test fun ajustes_vertical_claro() = shot("10_ajustes_vertical_claro", false) { Settings(SettingsPage.MAIN) }
    @Test fun ajustes_vertical_oscuro() = shot("10_ajustes_vertical_oscuro", true) { Settings(SettingsPage.MAIN) }

    @Config(qualifiers = LAND)
    @Test fun ajustes_horizontal_claro() = shot("11_ajustes_horizontal_claro", false) { Settings(SettingsPage.MAIN) }

    @Config(qualifiers = TABLET)
    @Test fun ajustes_tablet_claro() = shot("12_ajustes_lista_detalle_tablet_claro", false) { Settings(SettingsPage.EXPORT) }

    @Config(qualifiers = TABLET)
    @Test fun ajustes_tablet_oscuro() = shot("12_ajustes_lista_detalle_tablet_oscuro", true) { Settings(SettingsPage.APPEARANCE) }

    @Test fun apariencia_vertical_claro() = shot("13_apariencia_vertical_claro", false) { Settings(SettingsPage.APPEARANCE) }
    @Test fun apariencia_vertical_naranja_oscuro() = shot("13_apariencia_vertical_naranja_oscuro", true, AccentPalette.NARANJA) {
        Settings(SettingsPage.APPEARANCE, accent = AccentPalette.NARANJA, dark = true)
    }

    @Config(qualifiers = LAND)
    @Test fun apariencia_horizontal_claro() = shot("13_apariencia_horizontal_claro", false) { Settings(SettingsPage.APPEARANCE) }

    // ===================================================================================== Bóveda
    @Test fun boveda_bloqueada_vertical_oscuro() = shot("20_boveda_bloqueada_vertical_oscuro", true) {
        VaultLockedPage(onBack = {}, onUnlock = {}, onSettings = {}, hasRecovery = true, onRecovery = {}, autoPrompt = false)
    }

    @Config(qualifiers = LAND)
    @Test fun boveda_bloqueada_horizontal_claro() = shot("20_boveda_bloqueada_horizontal_claro", false) {
        VaultLockedPage(onBack = {}, onUnlock = {}, onSettings = {}, hasRecovery = true, onRecovery = {}, autoPrompt = false)
    }

    @Test fun boveda_cuadricula_vertical_claro() = shot("21_boveda_cuadricula_vertical_claro", false) { VaultList() }
    @Test fun boveda_cuadricula_vertical_oscuro() = shot("21_boveda_cuadricula_vertical_oscuro", true) { VaultList() }

    @Config(qualifiers = TABLET)
    @Test fun boveda_cuadricula_tablet_oscuro() = shot("22_boveda_cuadricula_tablet_oscuro", true) { VaultList() }

    @Config(qualifiers = LAND)
    @Test fun boveda_cuadricula_horizontal_claro() = shot("22_boveda_cuadricula_horizontal_claro", false) { VaultList() }

    @Test fun boveda_visor_vertical_oscuro() = shot("23_boveda_visor_vertical_oscuro", true) { VaultView() }

    @Test fun boveda_crear_vertical_claro() = shot("24_boveda_crear_clave_vertical_claro", false) { VaultSetupPage(onBack = {}, onCreate = { _, _ -> }) }

    @Test fun boveda_crear_vertical_oscuro() = shot("24_boveda_crear_clave_vertical_oscuro", true, scroll = 900) { VaultSetupPage(onBack = {}, onCreate = { _, _ -> }) }

    // ===================================================================================== Documento (Revisión) y visor
    @Test fun documento_procesando_vertical_claro() = shot("30_documento_procesando_vertical_claro", false) { Review(pending = 2, pages = reviewPages.take(3)) }
    @Test fun documento_procesando_vertical_oscuro() = shot("30_documento_procesando_vertical_oscuro", true) { Review(pending = 2, pages = reviewPages.take(3)) }

    @Config(qualifiers = LAND)
    @Test fun documento_horizontal_claro() = shot("31_documento_horizontal_claro", false) { Review(pending = 1) }

    @Config(qualifiers = TABLET)
    @Test fun documento_tablet_claro() = shot("32_documento_tablet_claro", false) { Review(pending = 0) }

    @Test fun visor_pagina_vertical() = shot("33_visor_pagina_vertical_oscuro", true, statusColor = Color.Black) { Viewer() }

    @Config(qualifiers = LAND)
    @Test fun visor_pagina_horizontal() = shot("33_visor_pagina_horizontal_oscuro", true, statusColor = Color.Black) { Viewer() }

    // ===================================================================================== Editor, DNI, álbum
    @Test fun editor_vertical() = shot("34_editor_vertical", true, statusColor = EditorBackground) { Editor() }

    @Config(qualifiers = LAND)
    @Test fun editor_horizontal() = shot("35_editor_horizontal_dos_paneles", true, statusColor = EditorBackground) { Editor() }

    @Config(qualifiers = TABLET)
    @Test fun editor_tablet() = shot("36_editor_tablet_dos_paneles", true, statusColor = EditorBackground) { Editor() }

    @Config(qualifiers = LAND)
    @Test fun dni_horizontal() = shot("37_editar_dni_horizontal", true, statusColor = Color.Black) { IdCardEditor() }

    @Test fun dni_vertical() = shot("37_editar_dni_vertical", true, statusColor = Color.Black) { IdCardEditor() }

    @Config(qualifiers = LAND)
    @Test fun album_horizontal() = albumShot("38_album_editor_horizontal_claro", dark = false)

    @Test fun album_vertical() = albumShot("38_album_editor_vertical_oscuro", dark = true)

    @Config(qualifiers = TABLET)
    @Test fun album_tablet() = albumShot("38_album_editor_tablet_claro", dark = false)

    // ===================================================================================== Exportar, Comprimir, cámara
    @Test fun exportar_vertical_claro() = shot("40_exportar_vertical_claro", false, statusColor = Color(0xFF1C1C1E)) { Export() }
    @Test fun exportar_vertical_oscuro() = shot("40_exportar_vertical_oscuro", true, statusColor = Color(0xFF1C1C1E)) { Export() }

    @Config(qualifiers = LAND)
    @Test fun exportar_horizontal_claro() = shot("41_exportar_horizontal_claro", false, statusColor = Color(0xFF1C1C1E)) { Export() }

    @Config(qualifiers = TABLET)
    @Test fun exportar_tablet_oscuro() = shot("41_exportar_tablet_oscuro", true, statusColor = Color(0xFF1C1C1E)) { Export() }

    @Test fun comprimir_vertical_claro() = shot("42_comprimir_pdf_vertical_claro", false) { Compress(result = false) }
    @Test fun comprimir_resultado_vertical_oscuro() = shot("42_comprimir_pdf_resultado_vertical_oscuro", true) { Compress(result = true) }

    @Config(qualifiers = LAND)
    @Test fun comprimir_horizontal_claro() = shot("43_comprimir_pdf_horizontal_claro", false) { Compress(result = false) }

    @Test fun camara_escaneo_vertical() = shot("44_camara_escaneo_vertical", true, statusColor = Color.Black) { ScanCamera() }

    @Config(qualifiers = TABLET)
    @Test fun camara_escaneo_tablet() = shot("44_camara_escaneo_tablet", true, statusColor = Color.Black) { ScanCamera() }

    // ===================================================================================== Foto GPS
    @Test fun geo_galeria_vertical_claro() = geoShot("50_fotogps_obra_galeria_vertical_claro", false) { c, pid -> GeoProject(c, pid) }
    @Test fun geo_galeria_vertical_oscuro() = geoShot("50_fotogps_obra_galeria_vertical_oscuro", true) { c, pid -> GeoProject(c, pid) }

    @Config(qualifiers = LAND)
    @Test fun geo_galeria_horizontal() = geoShot("51_fotogps_obra_galeria_horizontal_claro", false) { c, pid -> GeoProject(c, pid) }

    @Config(qualifiers = TABLET)
    @Test fun geo_galeria_tablet() = geoShot("52_fotogps_obra_galeria_tablet_oscuro", true) { c, pid -> GeoProject(c, pid) }

    @Test fun geo_pestana_etiqueta() = geoShot("53_fotogps_pestana_etiqueta_vertical_claro", false, act = {
        compose.onAllNodesWithText("Excavación", substring = true)[0].performClick()
    }) { c, pid -> GeoProject(c, pid) }

    @Test fun geo_seleccion() = geoShot("54_fotogps_seleccion_vertical_claro", false, act = {
        val tiles = compose.onAllNodes(fotoTile)
        tiles[1].performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        tiles[2].performClick(); tiles[4].performClick()
    }) { c, pid -> GeoProject(c, pid) }

    @Config(qualifiers = LAND)
    @Test fun geo_seleccion_horizontal() = geoShot("54_fotogps_seleccion_horizontal_oscuro", true, act = {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))[0]
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 700f) }
        compose.waitForIdle()
        val tiles = compose.onAllNodes(fotoTile)
        tiles[0].performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        tiles[3].performClick()
    }) { c, pid -> GeoProject(c, pid) }

    @Test fun geo_visor_vertical() = geoShot("55_fotogps_visor_vertical", true, statusColor = Color.Black) { c, pid -> GeoVisor(c, pid) }

    @Test fun geo_visor_panel_vertical() = geoShot("55_fotogps_visor_panel_inferior_vertical", false, statusColor = Color.Black, act = abrirDetalles) { c, pid -> GeoVisor(c, pid) }

    @Config(qualifiers = LAND)
    @Test fun geo_visor_sin_panel_horizontal() = geoShot("56_fotogps_visor_horizontal", true, statusColor = Color.Black) { c, pid -> GeoVisor(c, pid) }

    @Config(qualifiers = LAND)
    @Test fun geo_visor_horizontal() = geoShot("56_fotogps_visor_panel_lateral_horizontal", true, statusColor = Color.Black, act = abrirDetalles) { c, pid -> GeoVisor(c, pid) }

    @Config(qualifiers = TABLET)
    @Test fun geo_visor_tablet() = geoShot("57_fotogps_visor_panel_lateral_tablet", false, statusColor = Color.Black, act = abrirDetalles) { c, pid -> GeoVisor(c, pid) }

    @Test fun geo_lote_vertical() = geoShot("58_fotogps_lote_vertical_claro", false) { c, pid -> GeoBatch(c, pid) }

    @Config(qualifiers = LAND)
    @Test fun geo_lote_horizontal() = geoShot("58_fotogps_lote_horizontal_oscuro", true) { c, pid -> GeoBatch(c, pid) }

    @Test fun geo_exportar_vertical() = geoShot("59_fotogps_hoja_exportar_vertical_claro", false, act = {
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Exportar…").performClick()
    }) { c, pid -> GeoProject(c, pid) }

    @Config(qualifiers = LAND)
    @Test fun geo_exportar_horizontal() = geoShot("59_fotogps_hoja_exportar_horizontal_oscuro", true, act = {
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Exportar…").performClick()
    }) { c, pid -> GeoProject(c, pid) }

    @Test fun geo_menu_vertical() = geoShot("59_fotogps_menu_obra_vertical_claro", false, act = {
        compose.onNodeWithContentDescription("Más opciones").performClick()
    }) { c, pid -> GeoProject(c, pid) }

    @Test fun geo_configurar_vertical() = geoShot("60_fotogps_configurar_obra_vertical_claro", false) { c, pid -> GeoProjectEditScreen(c, pid, onBack = {}, onDeleted = {}) }

    @Config(qualifiers = TABLET)
    @Test fun geo_configurar_tablet() = geoShot("60_fotogps_configurar_obra_tablet_oscuro", true) { c, pid -> GeoProjectEditScreen(c, pid, onBack = {}, onDeleted = {}) }

    @Test fun geo_camara_abriendo() = shot("61_fotogps_camara_abriendo", true, statusColor = Color.Black) { GeoCamera(GeoCamState.ABRIENDO) }
    @Test fun geo_camara_error() = shot("62_fotogps_camara_error_reintentar", true, statusColor = Color.Black) { GeoCamera(GeoCamState.ERROR) }
    @Test fun geo_camara_obra() = shot("63_fotogps_camara_aviso_obra", true, statusColor = Color.Black) { GeoCamera(GeoCamState.OBRA) }

    @Test fun inicio_con_obras_vertical() = shot("09_inicio_con_obras_vertical_claro", false) { Home(grid = true, obras = true) }

    @Config(qualifiers = LAND)
    @Test fun inicio_con_obras_horizontal() = shot("09_inicio_con_obras_horizontal_oscuro", true) { Home(grid = true, obras = true) }

    // ===================================================================================== Inicio: piezas

    private val now = System.currentTimeMillis()

    private fun doc(id: String, title: String, pages: Int, ago: Long, kind: Int, category: String? = null, mode: ScanMode = ScanMode.DOCUMENT) = Document(
        id = id, title = title, createdAt = now - ago, updatedAt = now - ago, mode = mode, category = category,
        pages = List(pages) { Page(id = "$id-$it", originalFile = "p$it.jpg", width = 2480, height = 3508, edits = PageEdits(), ocrText = "x") },
    ).also { docKinds[id] = kind }

    private val docKinds = HashMap<String, Int>()

    private val docs by lazy {
        listOf(
            doc("a", "Contrato de alquiler — Av. Arequipa", 4, 2 * HOUR, K_CONTRATO, "contrato"),
            doc("b", "Apuntes de Cálculo II", 12, DAY + 3 * HOUR, K_APUNTES),
            doc("c", "Boleta Plaza Vea", 1, DAY + 6 * HOUR, K_BOLETA, "factura"),
            doc("d", "Tarjeta de ejemplo", 1, 3 * DAY, K_TARJETA, mode = ScanMode.ID_CARD),
            doc("e", "Movimiento de almacén", 3, 8 * DAY, K_TABLA),
            doc("f", "Pizarra reunión de obra", 1, 11 * DAY, K_PIZARRA, mode = ScanMode.WHITEBOARD),
            doc("g", "Factura de luz", 2, 15 * DAY, K_FACTURA, "factura"),
            doc("h", "Receta médica", 1, 20 * DAY, K_CONTRATO),
            doc("i", "Certificado de estudios", 2, 34 * DAY, K_CONTRATO, "contrato"),
            doc("j", "Ticket estacionamiento", 1, 40 * DAY, K_BOLETA),
        )
    }

    private val thumbCache = HashMap<String, androidx.compose.ui.graphics.ImageBitmap>()

    private fun docThumb(kind: Int, seed: Int, w: Int = 360, h: Int = 480): androidx.compose.ui.graphics.ImageBitmap =
        thumbCache.getOrPut("$kind/$seed/$w") { Synth.document(kind, seed, w, h).asImageBitmap() }

    @Composable
    private fun Home(
        grid: Boolean,
        selection: Set<String>? = null,
        undo: String? = null,
        menu: Boolean = false,
        obras: Boolean = false,
    ) {
        val snackbar = remember { SnackbarHostState() }
        if (undo != null) LaunchedEffect(Unit) { snackbar.showSnackbar(undo, actionLabel = "Deshacer", duration = SnackbarDuration.Indefinite) }
        val obraCards = if (!obras) emptyList() else listOf(
            ObraCard("o1", "Mejoramiento Av. Los Próceres", 128, 3, 1, now - HOUR, ultimo = true, portada = geoJpeg(1)),
            ObraCard("o2", "Losa deportiva San Gabriel", 46, 0, 0, now - 2 * DAY, ultimo = false, portada = geoJpeg(5)),
            ObraCard("o3", "Canal de riego Huaycán", 12, 0, 0, now - 9 * DAY, ultimo = false, portada = geoJpeg(9)),
        )
        HomeContent(
            documents = docs,
            filtered = docs,
            query = "",
            onQueryChange = {},
            gridMode = grid,
            onToggleGrid = {},
            actionsFor = { DocumentActions(onRename = {}, onDuplicate = {}, onSharePdf = {}, onDelete = {}, onMoveToVault = {}) },
            thumbnail = { d, m -> Image(docThumb(docKinds[d.id] ?: 0, d.id.hashCode()), null, m, contentScale = ContentScale.Crop) },
            onOpenDocument = {},
            onScan = {},
            onPickImages = {},
            onCompressPdf = {},
            onSettings = {},
            snackbar = snackbar,
            menuInitiallyOpen = menu,
            folders = listOf("factura" to "Facturas (2)", "contrato" to "Contratos (2)"),
            onAlbums = {},
            onGeoPhoto = {},
            onTakePhoto = {},
            obras = obraCards,
            onOpenObra = if (obras) ({ _: String -> }) else null,
            onVault = {},
            scanLabel = "Escanear DNI",
            onSort = {},
            selection = selection,
            onStartSelection = {},
            onMoveSelected = {},
            now = now,
        )
    }

    // ===================================================================================== Ajustes: piezas

    @Composable
    private fun Settings(page: SettingsPage, accent: AccentPalette = AccentPalette.DEFAULT, dark: Boolean? = null) {
        SettingsContent(
            settings = AppSettings(autoCapture = true, autoRemoveLines = true, pdfPageSize = PageSize.A4, exportQuality = ExportQuality.HIGH, accent = accent, darkTheme = dark),
            about = AboutInfo("1.16.0", "Samsung SM-A155M · Android 14", "Gama media/alta · máxima calidad", "8 núcleos · 256 MB por app", "12,0 MP"),
            onUpdate = {}, onBack = {}, onOpenAiModels = {}, onOpenCloudAi = {},
            initialPage = page,
            onOpenVault = {},
        )
    }

    // ===================================================================================== Bóveda: piezas

    private val vaultItems by lazy {
        listOf(
            VaultItem("v1", "DNI de Ana", "dni", now - DAY, now - DAY, pages = listOf(VaultPage("p/1.jpg", "t/1.jpg"), VaultPage("p/2.jpg", "t/2.jpg"))),
            VaultItem("v2", "Pasaporte", "pasaporte", now - 5 * DAY, now - 5 * DAY, pages = listOf(VaultPage("p/1.jpg", "t/1.jpg"))),
            VaultItem("v3", "Título universitario", "titulo", now - 30 * DAY, now - 30 * DAY, pages = listOf(VaultPage("p/1.jpg", "t/1.jpg"))),
            VaultItem("v4", "Licencia de conducir A-I", "licencia", now - 60 * DAY, now - 60 * DAY, pages = listOf(VaultPage("p/1.jpg", "t/1.jpg"), VaultPage("p/2.jpg", "t/2.jpg"))),
            VaultItem("v5", "Partida de nacimiento", "otros", now - 90 * DAY, now - 90 * DAY, pages = listOf(VaultPage("p/1.jpg", "t/1.jpg"))),
        )
    }

    private fun vaultImages(): VaultImages = VaultImages().also { imgs ->
        val kinds = mapOf("v1" to K_TARJETA, "v2" to K_TARJETA, "v3" to K_CONTRATO, "v4" to K_TARJETA, "v5" to K_CONTRATO)
        vaultItems.forEach { it ->
            it.pages.forEachIndexed { i, p ->
                val bytes = jpegBytes(Synth.document(kinds.getValue(it.id), i + it.id.hashCode(), 900, 1200))
                imgs.load(it.id, p.thumb!!, VAULT_THUMB_PX) { bytes.copyOf() }
                imgs.load(it.id, p.image, VAULT_PAGE_PX) { bytes.copyOf() }
            }
        }
    }

    private fun container(): AppContainer = AppContainer(ApplicationProvider.getApplicationContext<Application>())

    @Composable
    private fun VaultList() {
        val c = remember { container() }
        val images = remember { vaultImages() }
        VaultListPage(
            container = c, items = vaultItems, images = images, actions = remember { VaultItemActionState() },
            needsRewrap = false, onRewrap = {}, onBack = {}, onLock = {}, onSettings = {}, onOpen = {}, onScan = {},
        )
    }

    @Composable
    private fun VaultView() {
        val c = remember { container() }
        val images = remember { vaultImages() }
        VaultViewer(c, vaultItems[0], images, onBack = {}, onShare = {}, menu = listOf(listOf(MoreMenuItem("Sacar de la Bóveda", AppIcons.Export) {})))
    }

    // ===================================================================================== Documento: piezas

    private val reviewPages = List(6) { i ->
        Page(id = "p$i", originalFile = "p$i.jpg", width = 2480, height = 3508, edits = PageEdits(filter = if (i == 2) FilterType.BLACK_WHITE else FilterType.NATURAL), ocrText = "texto")
    }

    @Composable
    private fun Review(pending: Int, pages: List<Page> = reviewPages) {
        ReviewContent(
            title = "Contrato de alquiler — Av. Arequipa",
            subtitle = reviewSubtitle(pages, ScanMode.DOCUMENT),
            pages = pages,
            loading = false,
            showEmpty = false,
            gridState = rememberLazyGridState(),
            pendingCaptures = pending,
            draggingKey = null,
            displacementFor = { null },
            gridGestures = Modifier,
            docMenuGroups = listOf(listOf(MoreMenuItem("Renombrar", AppIcons.Rename) {})),
            onBack = {},
            pageThumbnail = { _, n, m -> Image(docThumb(if (n == 3) K_TABLA else K_CONTRATO, n * 7), null, m.padding(horizontal = 8.dp, vertical = 10.dp), contentScale = ContentScale.Fit) },
            onPageClick = {},
            onAddCamera = {}, onAddGallery = {}, onFilter = {}, onExport = {},
            snackbar = remember { SnackbarHostState() },
            onQuickShare = {},
        )
    }

    @Composable
    private fun Viewer() {
        val img = remember { Synth.document(K_CONTRATO, 3, 1240, 1754).asImageBitmap() }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            ViewerTopBar(rebuiltLabel = null, onToggleRebuilt = {}, onClose = {}, onEdit = {}, onRetake = {}, onRotate = {}, onDelete = {})
            ViewerPagerOverlay(1, 6, {}, {})
        }
    }

    // ===================================================================================== Editor: piezas

    @Composable
    private fun Editor() = ForcedDarkTheme {
        val page = remember { Synth.document(K_CONTRATO, 5, 1240, 1754).asImageBitmap() }
        Box(Modifier.fillMaxSize().background(EditorBackground)) {
            EditorFrame(
                topBar = {
                    EditorTopBar(
                        title = "Página 2 de 4", canPrev = true, canNext = true, showPager = true, onPrev = {}, onNext = {},
                        onCancel = {}, onDone = {}, doneEnabled = true, saving = false,
                    )
                },
                preview = { m -> Box(m.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Image(page, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } },
                hint = {
                    Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                        HoldForOriginal(false) {}
                        UndoRedoButton(AppIcons.Undo, "Deshacer", true, Modifier.align(Alignment.CenterStart).padding(start = 8.dp)) {}
                        UndoRedoButton(AppIcons.Redo, "Rehacer", false, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) {}
                    }
                },
                idChips = {},
                panel = {
                    Box(Modifier.fillMaxWidth().widthIn(max = 520.dp).padding(top = 4.dp), contentAlignment = Alignment.Center) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                FilterThumb("Blanco y negro", docThumb(K_CONTRATO, 1, 144, 184), false, {})
                                FilterThumb("Color natural", docThumb(K_CONTRATO, 2, 144, 184), true, {})
                                FilterThumb("Color original", Synth.tinted(K_CONTRATO, 144, 184).asImageBitmap(), false, {})
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                Text("Fotos:", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                                listOf("Auto", "Recortar", "Como el resto").forEachIndexed { i, l ->
                                    Text(
                                        l, color = if (i == 0) Color.Black else Color.White.copy(alpha = 0.75f), fontSize = 13.sp,
                                        modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(14.dp))
                                            .background(if (i == 0) Color.White else Color.White.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            TextAction("Editar imágenes de la página…", {})
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                TextAction("Ajustes finos", {})
                                Text("·", color = Color.White.copy(alpha = 0.5f), fontSize = 13.sp)
                                TextAction("Aplicar a todas", {})
                            }
                        }
                    }
                },
                tools = { wide ->
                    Row(
                        Modifier.fillMaxWidth().then(if (wide) Modifier else Modifier.navigationBarsPadding()).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) { EditorTool.entries.forEach { t -> ToolTab(t, selected = t == EditorTool.FILTERS, enabled = true) {} } }
                },
            )
        }
    }

    /** «Editar DNI»: maqueta con las piezas reales (cabecera, segmentado, herramientas de cara, botones) en la misma disposición. */
    @Composable
    private fun IdCardEditor() = ForcedDarkTheme {
        val card = remember { Synth.document(K_TARJETA, 1, 856, 540).asImageBitmap() }
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val wide = EditorLayout.isWide(maxWidth.value, maxHeight.value)
            val sideW = EditorLayout.sidePanelWidth(maxWidth.value).dp
            val shortH = com.scannerpromax.ui.components.windowSize().isCompactHeight
            val main: @Composable (Modifier) -> Unit = { m ->
                Box(m.padding(16.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.aspectRatio(856f / 540f).border(2.dp, MaterialTheme.ui.accent, RoundedCornerShape(10.dp)).padding(2.dp)) {
                        Image(card, null, Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Fit)
                    }
                }
            }
            val header: @Composable () -> Unit = {
                Text("Editar DNI", color = Color.White.copy(alpha = 0.9f), fontSize = 17.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = if (shortH) 6.dp else 12.dp))
                SegmentedControl(options = listOf("Hoja", "Anverso", "Reverso"), selectedIndex = 1, onSelect = {}, modifier = Modifier.padding(horizontal = 16.dp))
                Spacer(Modifier.height(8.dp))
            }
            val tools: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (shortH) 2.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(card, null, (if (shortH) Modifier.height(50.dp).width(80.dp) else Modifier.height(84.dp).width(134.dp)).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Fit)
                    Spacer(Modifier.width(12.dp))
                    Text("Anverso · así quedará en la hoja", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                }
                com.scannerpromax.ui.editor.CardSideTools(
                    side = com.scannerpromax.domain.IdCardSide(quad = Quad.full(1, 1)),
                    common = null, onSide = {},
                    extra = {
                        CardToolButton("Auto", onClick = {})
                        CardToolButton("Reemplazar", onClick = {})
                    },
                )
            }
            val buttons: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (shortH) 8.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryCapsuleButton("Cancelar", onClick = {}, tonal = true, modifier = Modifier.weight(1f))
                    PrimaryCapsuleButton("Listo", onClick = {}, modifier = Modifier.weight(1f))
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    main(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.width(sideW).fillMaxHeight()) {
                        header()
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) { tools() }
                        buttons()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    header(); main(Modifier.weight(1f).fillMaxWidth()); tools(); buttons()
                }
            }
        }
    }

    private fun albumShot(name: String, dark: Boolean) {
        val c = container()
        val id = runBlocking {
            val store = c.albums
            val a = store.create("Álbum de la promoción 2026")
            fun img(seed: Int, w: Int, h: Int): Pair<String, Bitmap> {
                val (f, rel) = store.newFile(a.id, "stk", "s", "jpg")
                val b = Synth.photo(seed, w, h)
                f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                return rel to b
            }
            val slots = listOf(
                Triple(0.28f, 0.22f, 1), Triple(0.72f, 0.22f, 2), Triple(0.28f, 0.52f, 3), Triple(0.72f, 0.52f, 4),
            ).mapIndexed { i, (cx, cy, s) ->
                val (rel, b) = img(s, 600, 760)
                AlbumSlot(
                    id = "s$i", cx = cx, cy = cy, w = 0.36f, h = 0.24f, label = "Cromo ${i + 1}",
                    sticker = Sticker(source = rel, quad = Quad.full(1, 1), rendered = rel, renderedW = b.width, renderedH = b.height),
                )
            } + listOf(AlbumSlot(id = "s9", cx = 0.5f, cy = 0.82f, w = 0.6f, h = 0.2f, label = "Foto de grupo"))
            val page = AlbumPage(id = "pg1", widthMm = 210f, heightMm = 297f, background = SheetBackground(BackgroundKind.BLANK), slots = slots)
            store.update(a.id) { it.copy(pages = listOf(page, page.copy(id = "pg2", slots = slots.take(2)))) }
            a.id
        }
        shot(name, dark) { AlbumEditorScreen(c, id, onBack = {}, onScanSlot = { _, _ -> }, onCropSlot = { _, _, _ -> }, onOpenDocument = {}) }
    }

    // ===================================================================================== Exportar / Comprimir / cámara

    @Composable
    private fun Export() {
        ExportSheetContent(
            title = "Contrato de alquiler — Av. Arequipa",
            pages = reviewPages.take(4),
            kind = ExportKind.PDF, onKind = {},
            textMode = PdfTextMode.BUSCABLE, onTextMode = {},
            textPlacement = TextPlacement.AFTER_EACH_PAGE, onTextPlacement = {},
            quality = ExportQuality.BALANCED, onQuality = {},
            pageSize = PageSize.A4, onPageSize = {},
            imageFormat = ImageFormat.JPEG, onImageFormat = {},
            usePassword = false, onUsePassword = {},
            password = "", onPassword = {},
            showPassword = false, onShowPassword = {},
            fileName = "Contrato de alquiler — Av. Arequipa", onFileName = {},
            estimateBytes = 1_260_000L,
            aiPages = 0,
            missingOcr = 0,
            lastSaved = null,
            canOpenSaved = false,
            onOpenSaved = {}, onShareSaved = {},
            ocrWarningCount = null, onRetry = {},
            busy = false,
            onCancel = {}, onSave = {}, onShare = {},
            thumbnail = { _, i, m -> Image(docThumb(K_CONTRATO, i + 11), null, m.padding(horizontal = 4.dp, vertical = 6.dp), contentScale = ContentScale.Fit) },
        )
    }

    @Composable
    private fun Compress(result: Boolean) {
        CompressContent(
            hasFile = true,
            info = PdfInfo("Tesis_final_v3.pdf", 18_400_000L, 64, false),
            loadingInfo = false,
            mode = CompressMode.LEVEL, onModeChange = {},
            level = CompressionLevel.RECOMMENDED, onLevelChange = {},
            targetMb = 5f, onTargetChange = {},
            progress = null,
            result = if (result) CompressionResult(File("x.pdf"), 18_400_000L, 5_100_000L, 64) else null,
            error = null, saving = false, busy = false,
            onBack = {}, onPick = {}, onCompress = {}, onCancel = {}, onSave = {}, onShare = {}, onAgain = {},
            snackbar = remember { SnackbarHostState() },
        )
    }

    @Composable
    private fun ScanCamera() {
        val scene = remember { Synth.desk(900, 1200).asImageBitmap() }
        CameraScaffold(
            topBar = {
                CameraTopBar(
                    onClose = {}, showAutoToggle = true, autoCapture = true, onAutoCapture = {},
                    hasFlash = true, flash = FlashSetting.AUTO, onFlash = {}, lowLightActive = false,
                    menuGroups = listOf(listOf(MoreMenuItem("Cámara del teléfono", AppIcons.Phone) {})),
                )
            },
            preview = { Image(scene, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) },
            hintArea = { HintPill("No te muevas… capturando", icon = null, warning = false, onClick = null) },
            controls = {
                Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) { ZoomPills(1f, 0.5f, 8f, {}) }
                Spacer(Modifier.height(6.dp))
                ModeTextSelector(ScanMode.DOCUMENT, {})
                Spacer(Modifier.height(8.dp))
                CameraBottomRow(
                    gallery = { GalleryButton {} },
                    shutter = { ShutterButton(enabled = true, progress = { 0.6f }, busy = false, onClick = {}) },
                    batch = { BatchButton(count = 3, processing = false, onDone = {}) { Image(docThumb(K_CONTRATO, 9), null, Modifier.fillMaxSize()) } },
                )
            },
        )
    }

    // ===================================================================================== Foto GPS: datos y piezas

    /** Miniaturas de la galería: pulsación larga y sin texto (las pestañas también tienen pulsación larga). */
    private val fotoTile = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and
        SemanticsMatcher.keyNotDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)

    private val abrirDetalles: () -> Unit = { compose.onAllNodesWithText("Detalles", substring = true)[0].performClick() }

    private var geoPid = ""
    private var geoFoto = ""
    private var geoLote = ""

    /** Obra de ejemplo con 18 fotos sintéticas (3 etiquetas, 2 meses) y un lote de 3 fotos «Sin datos». */
    private fun seedGeo(c: AppContainer) = runBlocking {
        val store = c.geoPhotos
        store.tiles.offlineOnly = true
        val p = store.createProject("Mejoramiento Av. Los Próceres")
        store.updateProject(p.id) {
            it.copy(
                entidad = "Municipalidad de Santa Anita", cui = "2487316", contratista = "Consorcio Vial Lima Este",
                distrito = "Santa Anita", provincia = "Lima", region = "Lima",
                partidas = listOf(Partida("01.02", "Excavación de zanjas"), Partida("02.01", "Concreto f'c=210"), Partida("03.04", "Encofrado de veredas")),
            )
        }
        val tags = listOf("Excavación", "Concreto", "Encofrado")
        tags.forEach { store.createEtiqueta(p.id, it) }
        val t0 = now - 58 * DAY
        val ids = ArrayList<String>()
        for (i in 0 until 18) {
            val f = store.newShotFile(p.id)
            Synth.photo(i, 1200, 900).let { b -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
            val fix = GeoFix(-12.0432 + i * 0.0003, -76.9712 + i * 0.0002, altitude = 241.0, accuracyM = 4f + (i % 3), fixTimeUtcMs = t0 + i * 3 * DAY)
            val m = store.registerPhoto(
                p.id, f,
                CaptureContext(fix, 120f, 0L, t0 + i * 3 * DAY + i * 600_000L, partida = listOf("01.02", "02.01", "03.04")[i % 3],
                    descripcion = listOf("Excavación de zanja en progresiva 0+120", "Vaciado de concreto en losa", "Encofrado de vereda lado norte")[i % 3],
                    fuente = FuenteFoto.INTERNA),
            )
            ids += m.id
        }
        ids.forEach { store.processInBackground(p.id, it) }
        store.awaitProcessing(ids)
        tags.forEachIndexed { k, t -> store.tagPhotos(p.id, ids.filterIndexed { i, _ -> i % 3 == k }, listOf(t)) }
        // lote «tomar ahora, datos después»
        val lote = store.newLoteId()
        val loteIds = (0 until 3).map { i ->
            val f = store.newShotFile(p.id)
            Synth.photo(40 + i, 1200, 900).let { b -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
            store.registerPhoto(p.id, f, CaptureContext(GeoFix(-12.044, -76.970, accuracyM = 6f), null, null, now - HOUR + i * 60_000L, fuente = FuenteFoto.INTERNA, loteId = lote, sinDatos = true)).id
        }
        loteIds.forEach { store.processInBackground(p.id, it) }
        store.awaitProcessing(loteIds)
        geoPid = p.id
        geoFoto = ids[16]
        geoLote = lote
    }

    private fun geoShot(
        name: String,
        dark: Boolean,
        statusColor: Color? = null,
        act: () -> Unit = {},
        content: @Composable (AppContainer, String) -> Unit,
    ) {
        val c = container()
        seedGeo(c)
        shot(name, dark, statusColor = statusColor, act = act) { content(c, geoPid) }
    }

    @Composable
    private fun GeoProject(c: AppContainer, pid: String) =
        GeoProjectScreen(c, pid, onBack = {}, onCapture = {}, onPhoto = {}, onIncidents = {}, onEdit = {})

    @Composable
    private fun GeoVisor(c: AppContainer, pid: String) = GeoVisorScreen(c, pid, geoFoto, onBack = {})

    @Composable
    private fun GeoBatch(c: AppContainer, pid: String) =
        GeoBatchScreen(c, pid, geoLote, fromCamera = true, onBack = {}, onContinue = {}, onFinish = {})

    private enum class GeoCamState { ABRIENDO, ERROR, OBRA }

    /** Cámara de Foto GPS: maqueta con las piezas reales (botones, punto GPS, aviso de obra, estado) sobre una escena sintética. */
    @Composable
    private fun GeoCamera(state: GeoCamState) = ForcedDarkTheme {
        val scene = remember { Synth.photo(3, 900, 1200).asImageBitmap() }
        val live = GeoLiveState(permission = true, fix = GeoFix(-12.0432, -76.9712, accuracyM = 4f, fixTimeUtcMs = System.currentTimeMillis()), satellitesUsed = 14, satellitesVisible = 22)
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (state == GeoCamState.OBRA) Image(scene, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else CameraStatusOverlay(
                error = if (state == GeoCamState.ERROR) "La cámara no da imagen" else null,
                diag = if (state == GeoCamState.ERROR) "CameraX: sin cuadros en 6 s · extensión AUTO desactivada · análisis desactivado" else "",
                nativaDisponible = true, onRetry = {}, onNative = {}, modifier = Modifier.align(Alignment.Center),
            )
            Column(
                Modifier.fillMaxWidth().align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent)))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoundIcon(AppIcons.Close, "Cerrar") {}
                    Spacer(Modifier.weight(1f))
                    RoundIcon(AppIcons.Moon, "Modo noche") {}
                    RoundIcon(com.scannerpromax.ui.camera.flashIcon(FlashSetting.AUTO), "Flash automático") {}
                }
                GpsDot(live, true, {})
                if (state != GeoCamState.ERROR) OverlayChip("Obra: Mejoramiento Av. Los Próceres · cambiar") {}
            }
            Column(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                    .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OverlayChip("0.6×"); OverlayChip("1×", active = true); OverlayChip("2×"); OverlayChip("5×")
                }
                Box(Modifier.fillMaxWidth().height(84.dp)) {
                    if (state == GeoCamState.OBRA) Box(Modifier.align(Alignment.CenterStart).size(56.dp).clip(RoundedCornerShape(10.dp))) {
                        Image(remember { Synth.photo(7, 200, 200).asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Box(Modifier.align(Alignment.Center).offset(x = (-76).dp)) { RoundIcon(AppIcons.Phone, "Cámara del teléfono (HDR, noche…)", big = true) {} }
                    Box(
                        Modifier.align(Alignment.Center).size(78.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).padding(7.dp).clip(CircleShape)
                            .background(if (state == GeoCamState.OBRA) Color.White else Color.White.copy(alpha = 0.5f)),
                    )
                    if (state == GeoCamState.OBRA) Box(Modifier.align(Alignment.CenterEnd)) { Button(onClick = {}) { Text("Siguiente (3)", maxLines = 1) } }
                }
            }
        }
    }

    private fun geoJpeg(seed: Int): File {
        val dir = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "revision").apply { mkdirs() }
        return File(dir, "obra_$seed.jpg").also { f -> if (!f.isFile) f.outputStream().use { Synth.photo(seed, 480, 360).compress(Bitmap.CompressFormat.JPEG, 85, it) } }
    }

    private fun jpegBytes(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()

    // ===================================================================================== infraestructura

    private fun shot(
        name: String,
        dark: Boolean,
        accent: AccentPalette = AccentPalette.DEFAULT,
        statusColor: Color? = null,
        scroll: Int = 0,
        act: () -> Unit = {},
        content: @Composable () -> Unit,
    ) {
        compose.runOnUiThread { compose.activity.actionBar?.hide() }
        compose.setContent {
            CompositionLocalProvider(LocalPerf provides PerfConfig(reduceMotion = true)) {
                EscanerTheme(darkTheme = dark, dynamicColor = false, accent = accent) {
                    val cfg = LocalConfiguration.current
                    val bar = if (cfg.screenHeightDp < 480) 24.dp else if (cfg.screenWidthDp >= 840) 28.dp else 47.dp
                    Column(Modifier.fillMaxSize().background(statusColor ?: MaterialTheme.ui.groupedBackground)) {
                        // Barra de estado simulada (Robolectric no tiene).
                        Spacer(Modifier.fillMaxWidth().height(bar))
                        Box(Modifier.fillMaxWidth().weight(1f)) { content() }
                    }
                }
            }
        }
        compose.waitForIdle()
        act()
        compose.waitForIdle()
        if (scroll > 0) {
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))[0]
                .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, scroll.toFloat()) }
            compose.waitForIdle()
        }
        // Animaciones (hojas inferiores, menús): reloj adelantado y a esperar.
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        File(outDir, "$name.png").outputStream().use { captureAllWindows().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * Dibuja la ventana principal y, encima, las demás (diálogos, menús, hojas inferiores), cada una en su posición y
     * con el velo de las que oscurecen lo de detrás. captureToImage() no funciona con Robolectric.
     */
    private fun captureAllWindows(): Bitmap {
        val root = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        root.draw(canvas)
        val wmg = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        fun <T> field(n: String): List<T> = wmg.javaClass.getDeclaredField(n).apply { isAccessible = true }.get(wmg).let {
            @Suppress("UNCHECKED_CAST") (it as List<T>).toList()
        }
        val views = field<android.view.View>("mViews")
        val params = field<android.view.WindowManager.LayoutParams>("mParams")
        val activity = compose.activity
        fun android.content.Context.activityOrNull(): android.app.Activity? {
            var c: android.content.Context? = this
            while (c is android.content.ContextWrapper) { if (c is android.app.Activity) return c; c = c.baseContext }
            return null
        }
        views.forEachIndexed { i, v ->
            if (v === root || v.width == 0 || v.height == 0 || !v.isShown) return@forEachIndexed
            // Solo las ventanas de ESTA actividad: WindowManagerGlobal es estático y puede conservar ventanas (menús,
            // hojas) de pruebas anteriores; dibujar una de esas vistas huérfanas lanzaba a veces «performMeasureAndLayout
            // called during measure layout» (geo_menu_vertical inestable en la serie completa).
            if (!v.isAttachedToWindow || v.context.activityOrNull() !== activity) return@forEachIndexed
            val lp = params.getOrNull(i)
            if (lp != null && (lp.flags and android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0) {
                canvas.drawColor(android.graphics.Color.argb((lp.dimAmount * 255).toInt(), 0, 0, 0))
            }
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            canvas.save()
            canvas.translate(loc[0].toFloat(), loc[1].toFloat())
            v.draw(canvas)
            canvas.restore()
        }
        return bitmap
    }

    companion object {
        const val PHONE = "w390dp-h844dp-xxhdpi"
        const val LAND = "w844dp-h390dp-land-xxhdpi"
        const val TABLET = "w1280dp-h800dp-land-hdpi"
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
        const val K_CONTRATO = 0
        const val K_APUNTES = 1
        const val K_BOLETA = 2
        const val K_TARJETA = 3
        const val K_TABLA = 4
        const val K_PIZARRA = 5
        const val K_FACTURA = 6
    }
}

/** Imágenes sintéticas (sin fotos reales): páginas de documento, tarjeta genérica, fotos de obra y un escritorio. */
private object Synth {
    private val ink = android.graphics.Color.rgb(40, 40, 46)
    private val soft = android.graphics.Color.rgb(170, 172, 180)

    private fun p(color: Int, size: Float = 0f, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; textSize = size; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.SERIF
    }

    fun document(kind: Int, seed: Int, w: Int, h: Int): Bitmap {
        val r = Random(seed)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val u = w / 30f
        fun lines(y0: Float, n: Int, gap: Float = u * 1.25f, x0: Float = u * 2.5f, maxW: Float = w - u * 5f, color: Int = soft): Float {
            var y = y0
            val pp = p(color).apply { strokeWidth = u * 0.42f; strokeCap = Paint.Cap.ROUND }
            repeat(n) { i -> c.drawLine(x0, y, x0 + maxW * (if (i == n - 1) 0.55f else 0.82f + r.nextFloat() * 0.18f), y, pp); y += gap }
            return y
        }
        when (kind) {
            RevisionCompletaScreenshotTest.K_TARJETA -> {
                c.drawColor(android.graphics.Color.rgb(226, 234, 242))
                val card = RectF(w * 0.04f, h * 0.06f, w * 0.96f, h * 0.94f)
                val cp = p(android.graphics.Color.WHITE).apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), android.graphics.Color.rgb(214, 232, 247), android.graphics.Color.rgb(246, 230, 214), Shader.TileMode.CLAMP) }
                c.drawRoundRect(card, w * 0.04f, w * 0.04f, cp)
                c.drawText("TARJETA DE EJEMPLO", card.left + w * 0.05f, card.top + h * 0.13f, p(android.graphics.Color.rgb(30, 60, 110), h * 0.07f, true))
                // silueta genérica (no es una persona real)
                val ph = RectF(card.left + w * 0.05f, card.top + h * 0.22f, card.left + w * 0.30f, card.bottom - h * 0.12f)
                c.drawRoundRect(ph, 12f, 12f, p(android.graphics.Color.rgb(200, 208, 220)))
                val sil = p(android.graphics.Color.rgb(150, 160, 178))
                c.drawCircle(ph.centerX(), ph.top + ph.height() * 0.36f, ph.width() * 0.22f, sil)
                c.drawOval(RectF(ph.left + ph.width() * 0.12f, ph.top + ph.height() * 0.62f, ph.right - ph.width() * 0.12f, ph.bottom + ph.height() * 0.2f), sil)
                var y = card.top + h * 0.30f
                val lab = p(android.graphics.Color.rgb(90, 100, 120), h * 0.045f)
                val v = p(ink, h * 0.06f, true)
                listOf("Apellidos" to "EJEMPLO MUESTRA", "Nombres" to "ANA LUCÍA", "Nacimiento" to "01 01 1990", "Número" to "00000000").forEach { (l, value) ->
                    c.drawText(l, card.left + w * 0.35f, y, lab); c.drawText(value, card.left + w * 0.35f, y + h * 0.07f, v); y += h * 0.15f
                }
            }
            RevisionCompletaScreenshotTest.K_BOLETA -> {
                c.drawColor(android.graphics.Color.rgb(236, 236, 240))
                val pr = RectF(w * 0.2f, h * 0.02f, w * 0.8f, h * 0.98f)
                c.drawRect(pr, p(android.graphics.Color.rgb(252, 252, 248)))
                c.drawText("PLAZA VEA", pr.left + u, pr.top + u * 3f, p(ink, u * 2.2f, true))
                var y = pr.top + u * 6f
                val tp = p(ink, u * 1.1f).apply { typeface = Typeface.MONOSPACE }
                listOf("ARROZ 5KG      24.90", "LECHE x6       27.60", "PAN MOLDE       8.50", "HUEVOS x15     13.20", "ACEITE 1L      11.90", "DETERGENTE     19.80", "------------------", "TOTAL S/     105.90").forEach {
                    c.drawText(it, pr.left + u * 0.8f, y, tp); y += u * 1.8f
                }
                lines(y + u, 6, x0 = pr.left + u, maxW = pr.width() - u * 2)
            }
            RevisionCompletaScreenshotTest.K_APUNTES -> {
                c.drawColor(android.graphics.Color.rgb(250, 250, 244))
                val grid = p(android.graphics.Color.rgb(200, 220, 236)).apply { strokeWidth = 1.5f }
                var y = u * 2f
                while (y < h) { c.drawLine(0f, y, w.toFloat(), y, grid); y += u * 1.2f }
                c.drawText("∫ x² dx = x³/3 + C", u * 2f, u * 5f, p(android.graphics.Color.rgb(20, 50, 140), u * 2f))
                val pen = p(android.graphics.Color.rgb(20, 50, 140)).apply { style = Paint.Style.STROKE; strokeWidth = u * 0.25f }
                repeat(9) { k ->
                    val path = Path(); val yy = u * (8f + k * 2.4f); path.moveTo(u * 2f, yy)
                    var x = u * 2f
                    while (x < w - u * 4f) { x += u * 0.8f; path.lineTo(x, yy + (r.nextFloat() - 0.5f) * u * 0.9f) }
                    c.drawPath(path, pen)
                }
            }
            RevisionCompletaScreenshotTest.K_TABLA, RevisionCompletaScreenshotTest.K_FACTURA -> {
                c.drawColor(android.graphics.Color.WHITE)
                c.drawText(if (kind == RevisionCompletaScreenshotTest.K_FACTURA) "FACTURA ELECTRÓNICA" else "MOVIMIENTO DE ALMACÉN", u * 2.5f, u * 4f, p(ink, u * 1.7f, true))
                lines(u * 6.5f, 3)
                val tl = p(android.graphics.Color.rgb(120, 124, 134)).apply { strokeWidth = 2f; style = Paint.Style.STROKE }
                val top = u * 11f; val bottom = h * 0.78f
                c.drawRect(u * 2.5f, top, w - u * 2.5f, bottom, tl)
                c.drawRect(u * 2.5f, top, w - u * 2.5f, top + u * 2f, p(android.graphics.Color.rgb(226, 232, 242)))
                var y = top + u * 2f
                while (y < bottom) { c.drawLine(u * 2.5f, y, w - u * 2.5f, y, tl); y += u * 1.8f }
                listOf(0.45f, 0.62f, 0.8f).forEach { f -> c.drawLine(w * f, top, w * f, bottom, tl) }
                lines(bottom + u * 2f, 2)
            }
            RevisionCompletaScreenshotTest.K_PIZARRA -> {
                c.drawColor(android.graphics.Color.rgb(246, 248, 246))
                val m1 = p(android.graphics.Color.rgb(20, 90, 180)).apply { style = Paint.Style.STROKE; strokeWidth = u * 0.35f }
                val m2 = p(android.graphics.Color.rgb(200, 40, 40)).apply { style = Paint.Style.STROKE; strokeWidth = u * 0.35f }
                c.drawText("Cronograma", u * 3f, u * 5f, p(android.graphics.Color.rgb(20, 90, 180), u * 2.4f))
                c.drawRoundRect(RectF(u * 3f, u * 8f, w * 0.45f, u * 14f), u, u, m1)
                c.drawRoundRect(RectF(w * 0.55f, u * 8f, w - u * 3f, u * 14f), u, u, m1)
                c.drawLine(w * 0.45f, u * 11f, w * 0.55f, u * 11f, m2)
                c.drawCircle(w * 0.5f, h * 0.6f, w * 0.18f, m2)
            }
            else -> {
                c.drawColor(android.graphics.Color.WHITE)
                c.drawText("CONTRATO DE ARRENDAMIENTO", u * 2.5f, u * 4f, p(ink, u * 1.55f, true))
                var y = lines(u * 7f, 6, color = android.graphics.Color.rgb(120, 122, 130))
                c.drawText("PRIMERA.- Objeto", u * 2.5f, y + u, p(ink, u * 1.1f, true))
                y = lines(y + u * 2.6f, 5, color = android.graphics.Color.rgb(120, 122, 130))
                c.drawText("SEGUNDA.- Plazo", u * 2.5f, y + u, p(ink, u * 1.1f, true))
                y = lines(y + u * 2.6f, 7, color = android.graphics.Color.rgb(120, 122, 130))
                val sig = p(android.graphics.Color.rgb(30, 50, 140)).apply { style = Paint.Style.STROKE; strokeWidth = u * 0.2f }
                val path = Path().apply { moveTo(w * 0.6f, y + u * 3f); cubicTo(w * 0.7f, y, w * 0.75f, y + u * 5f, w * 0.88f, y + u * 2f) }
                c.drawPath(path, sig)
            }
        }
        return b
    }

    /** Miniatura «color original»: el documento sobre papel amarillento. */
    fun tinted(kind: Int, w: Int, h: Int): Bitmap {
        val b = document(kind, 2, w, h)
        val c = android.graphics.Canvas(b)
        c.drawColor(android.graphics.Color.argb(60, 190, 160, 100))
        return b
    }

    /** Foto de obra sintética: cielo, terreno y formas (zanja, losa, encofrado, maquinaria), sin personas. */
    fun photo(seed: Int, w: Int, h: Int): Bitmap {
        val r = Random(seed * 31 + 7)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val horizon = h * (0.38f + r.nextFloat() * 0.12f)
        val sky = p(android.graphics.Color.BLACK).apply { shader = LinearGradient(0f, 0f, 0f, horizon, android.graphics.Color.rgb(96 + r.nextInt(30), 150 + r.nextInt(30), 214), android.graphics.Color.rgb(214, 228, 240), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), horizon, sky)
        // edificios lejanos
        var x = 0f
        while (x < w) {
            val bw = w * (0.06f + r.nextFloat() * 0.08f); val bh = h * (0.05f + r.nextFloat() * 0.12f)
            c.drawRect(x, horizon - bh, x + bw, horizon, p(android.graphics.Color.rgb(150 + r.nextInt(40), 150 + r.nextInt(30), 160 + r.nextInt(30))))
            x += bw + w * 0.01f
        }
        val ground = p(android.graphics.Color.BLACK).apply { shader = LinearGradient(0f, horizon, 0f, h.toFloat(), android.graphics.Color.rgb(176, 150, 112), android.graphics.Color.rgb(122, 98, 70), Shader.TileMode.CLAMP) }
        c.drawRect(0f, horizon, w.toFloat(), h.toFloat(), ground)
        when (seed % 3) {
            0 -> { // zanja + excavadora
                val path = Path().apply { moveTo(w * 0.1f, h.toFloat()); lineTo(w * 0.42f, horizon + h * 0.04f); lineTo(w * 0.52f, horizon + h * 0.04f); lineTo(w * 0.55f, h.toFloat()); close() }
                c.drawPath(path, p(android.graphics.Color.rgb(84, 62, 44)))
                val ex = w * (0.6f + r.nextFloat() * 0.15f); val ey = horizon + h * 0.12f
                c.drawRect(ex, ey, ex + w * 0.18f, ey + h * 0.1f, p(android.graphics.Color.rgb(240, 180, 30)))
                c.drawRect(ex + w * 0.02f, ey - h * 0.08f, ex + w * 0.1f, ey, p(android.graphics.Color.rgb(230, 170, 25)))
                c.drawRect(ex - w * 0.01f, ey + h * 0.1f, ex + w * 0.2f, ey + h * 0.14f, p(android.graphics.Color.rgb(50, 50, 52)))
                val arm = p(android.graphics.Color.rgb(220, 160, 20)).apply { strokeWidth = w * 0.015f }
                c.drawLine(ex + w * 0.17f, ey, ex + w * 0.26f, ey - h * 0.1f, arm); c.drawLine(ex + w * 0.26f, ey - h * 0.1f, ex + w * 0.3f, ey + h * 0.06f, arm)
            }
            1 -> { // losa de concreto y fierros
                val slab = Path().apply { moveTo(w * 0.05f, h * 0.95f); lineTo(w * 0.25f, horizon + h * 0.06f); lineTo(w * 0.85f, horizon + h * 0.06f); lineTo(w * 0.98f, h * 0.95f); close() }
                c.drawPath(slab, p(android.graphics.Color.rgb(170, 172, 168)))
                val bar = p(android.graphics.Color.rgb(120, 70, 50)).apply { strokeWidth = w * 0.004f }
                for (k in 0..10) { val t = k / 10f; c.drawLine(w * (0.05f + 0.2f * t), h * (0.95f - 0.5f * t) , w * (0.98f - 0.13f * t), h * (0.95f - 0.5f * t), bar) }
                c.drawRect(w * 0.7f, horizon - h * 0.05f, w * 0.78f, horizon + h * 0.08f, p(android.graphics.Color.rgb(240, 120, 30)))
            }
            else -> { // encofrado de madera
                for (k in 0 until 6) {
                    val left = w * (0.08f + k * 0.14f)
                    c.drawRect(left, horizon + h * 0.08f, left + w * 0.12f, h * 0.82f, p(android.graphics.Color.rgb(186 - k * 6, 140 - k * 4, 86)))
                    c.drawLine(left, horizon + h * 0.08f, left, h * 0.82f, p(android.graphics.Color.rgb(110, 80, 50)).apply { strokeWidth = 3f })
                }
                c.drawRect(0f, h * 0.82f, w.toFloat(), h * 0.86f, p(android.graphics.Color.rgb(90, 90, 92)))
            }
        }
        // conos de seguridad
        repeat(2 + r.nextInt(3)) {
            val cx = w * r.nextFloat(); val cy = horizon + (h - horizon) * (0.5f + r.nextFloat() * 0.45f); val s = h * 0.05f
            val cone = Path().apply { moveTo(cx, cy - s); lineTo(cx - s * 0.45f, cy); lineTo(cx + s * 0.45f, cy); close() }
            c.drawPath(cone, p(android.graphics.Color.rgb(250, 110, 20)))
            c.drawRect(cx - s * 0.3f, cy - s * 0.5f, cx + s * 0.3f, cy - s * 0.38f, p(android.graphics.Color.WHITE))
        }
        return b
    }

    /** Escritorio con una hoja (vista previa simulada del escáner). */
    fun desk(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        c.drawPaint(p(android.graphics.Color.BLACK).apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), android.graphics.Color.rgb(112, 92, 70), android.graphics.Color.rgb(64, 50, 38), Shader.TileMode.CLAMP) })
        val page = document(RevisionCompletaScreenshotTest.K_CONTRATO, 4, (w * 0.7f).toInt(), (w * 0.7f * 1.414f).toInt())
        c.save(); c.rotate(-4f, w / 2f, h / 2f)
        c.drawBitmap(page, (w - page.width) / 2f, (h - page.height) / 2f, null)
        val accent = p(android.graphics.Color.rgb(10, 132, 255)).apply { style = Paint.Style.STROKE; strokeWidth = 6f }
        c.drawRoundRect(RectF((w - page.width) / 2f - 4, (h - page.height) / 2f - 4, (w + page.width) / 2f + 4, (h + page.height) / 2f + 4), 10f, 10f, accent)
        c.restore()
        return b
    }
}
