package com.scannerpromax.ui.home

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scannerpromax.data.VersionedFile
import com.scannerpromax.di.AppContainer
import com.scannerpromax.domain.Document
import com.scannerpromax.domain.ScanMode
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.components.DocumentActions
import com.scannerpromax.ui.components.DocumentCard
import com.scannerpromax.ui.components.DocumentCellMin
import com.scannerpromax.ui.components.DocumentListItem
import com.scannerpromax.ui.components.DocumentRowMin
import com.scannerpromax.ui.components.ConfirmDialog
import com.scannerpromax.ui.components.FloatingBar
import com.scannerpromax.ui.components.FloatingBarContentPadding
import com.scannerpromax.ui.components.FloatingBarItem
import com.scannerpromax.ui.components.GridMaxWidth
import com.scannerpromax.ui.components.IconCircleButton
import com.scannerpromax.ui.components.LargeTitleHeader
import com.scannerpromax.ui.components.ListPosition
import com.scannerpromax.ui.components.MenuScrim
import com.scannerpromax.ui.components.MinTouchTarget
import com.scannerpromax.ui.components.MoreMenu
import com.scannerpromax.ui.components.MoreMenuItem
import com.scannerpromax.ui.components.OptionsSheet
import com.scannerpromax.ui.components.PillChip
import com.scannerpromax.ui.components.PrimaryCapsuleButton
import com.scannerpromax.ui.components.ProgressHud
import com.scannerpromax.ui.components.RenameDialog
import com.scannerpromax.ui.components.SearchField
import com.scannerpromax.ui.components.Thumbnail
import com.scannerpromax.ui.components.centeredSidePadding
import com.scannerpromax.ui.components.safeHorizontalInsets
import com.scannerpromax.ui.components.userMessage
import com.scannerpromax.ui.components.windowSize
import com.scannerpromax.ui.theme.LocalPerf
import com.scannerpromax.ui.theme.ui
import com.scannerpromax.ui.vault.findFragmentActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.floor
import kotlin.math.max

/**
 * Inicio (rediseño estilo Apple): título grande "Documentos" con menú •••, buscador, carpetas, Bóveda, "Todos" +
 * recuento, cuadrícula adaptativa (o lista) y cápsula flotante Galería | Escanear.
 *
 * - «Escanear» abre la cámara en el último modo usado desde Inicio ([HomePrefs.lastScanMode]).
 * - Pulsación larga en un documento = selección múltiple (Compartir, Mover a la Bóveda, Eliminar); ••• = menú.
 * - Eliminar no pregunta: oculta al instante y ofrece «Deshacer» unos segundos ([PendingDeletes]).
 * - Vista (cuadrícula/lista) y orden se recuerdan entre arranques ([HomePrefsRepository]).
 */
@Composable
fun HomeScreen(
    container: AppContainer,
    onScan: (ScanMode) -> Unit,
    onOpenDocument: (String) -> Unit,
    onImportImages: (List<Uri>) -> Unit,
    onCompressPdf: () -> Unit,
    onSettings: () -> Unit,
    onAlbums: () -> Unit = {},
    /** «Foto GPS» (fotos georreferenciadas de obra; solo canal libre). null = sin entrada. */
    onGeoPhoto: (() -> Unit)? = null,
    /** «Tomar foto» junto a Escanear (Foto GPS: elegir proyecto y disparar). null = sin botón (Google Play). */
    onTakePhoto: (() -> Unit)? = null,
    /** Abrir la carpeta de un proyecto de Foto GPS (sección «Obras»; solo canal libre). */
    onOpenObra: ((String) -> Unit)? = null,
    /** Abrir la Bóveda (documentos esenciales cifrados). null = sin entrada. */
    onVault: (() -> Unit)? = null,
    /** «Mover a la Bóveda» sin Bóveda creada: abrirla para crearla y completar el traslado de [docId] después. */
    onCreateVaultAndMove: ((docId: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val prefsRepo = remember { HomePrefsRepository(context.applicationContext) }
    val prefsFlow = remember(prefsRepo) { prefsRepo.prefs }
    val prefs by prefsFlow.collectAsStateWithLifecycle(initialValue = HomePrefsRepository.lastKnown)
    fun updatePrefs(t: (HomePrefs) -> HomePrefs) {
        scope.launch { runCatching { prefsRepo.update(t) } }
    }

    val allDocuments by container.documents.listed.collectAsStateWithLifecycle()
    // Borrado con «Deshacer»: el ámbito sobrevive a la pantalla para completar el borrado aunque se salga de Inicio.
    val deletes = remember {
        PendingDeletes(CoroutineScope(SupervisorJob() + Dispatchers.IO)) { ids ->
            ids.forEach { id -> runCatching { container.documents.delete(id) } }
        }
    }
    val pending by deletes.pending.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) deletes.commitAll() }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            deletes.commitAll()
        }
    }
    val documents = remember(allDocuments, pending, prefs.sort) {
        homeSorted(if (pending.isEmpty()) allDocuments else allDocuments.filter { it.id !in pending }, prefs.sort)
    }

    // Carpetas de obra (Foto GPS, solo canal libre): encima de los documentos
    val obras = if (onOpenObra != null) {
        val geo = container.geoPhotos
        val dbs by geo.dbs.collectAsStateWithLifecycle()
        val geoSettings by geo.settings.collectAsStateWithLifecycle()
        remember(dbs, geoSettings) {
            com.scannerpromax.ui.geo.homeObras(dbs.values, geoSettings) { db ->
                db.fotos.maxByOrNull { it.captureTimeMs }?.let { com.scannerpromax.ui.geo.thumbFile(geo, it) }
            }
        }
    } else emptyList()
    var newObra by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    /** Carpeta elegida en la fila de carpetas (null = todas). */
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Document?>(null) }
    var vaultTargets by remember { mutableStateOf<List<Document>?>(null) }
    var sortPicker by remember { mutableStateOf(false) }

    // B10: capturas que quedaron a medias si Android cerró la app (una vez por proceso), también al entrar por Inicio.
    LaunchedEffect(Unit) {
        val app = context.applicationContext
        val n = runCatching { com.scannerpromax.ui.camera.CaptureJournal.recover(container) }.getOrDefault(0)
        if (n > 0) Toast.makeText(app, if (n == 1) "Se recuperó 1 captura que quedó a medias" else "Se recuperaron $n capturas que quedaron a medias", Toast.LENGTH_LONG).show()
    }

    // Selección múltiple (sobrevive a giros y a la muerte del proceso).
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable(stateSaver = stringSetSaver) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(documents) {
        // fuera de la selección lo que ya no está (borrado, movido a la Bóveda…)
        val pruned = HomeSelection.prune(selected, documents.map { it.id })
        if (pruned.size != selected.size) selected = pruned
    }
    fun exitSelection() {
        selecting = false
        selected = emptySet()
    }
    BackHandler(enabled = selecting) { exitSelection() }
    BackHandler(enabled = !selecting && query.isNotEmpty()) { query = "" }

    // Tarea larga en curso (compartir PDF / duplicar) con su progreso.
    var busyMessage by remember { mutableStateOf<String?>(null) }
    var busyProgress by remember { mutableFloatStateOf(-1f) }
    var busyJob by remember { mutableStateOf<Job?>(null) }

    // «Ahora» para las fechas relativas («Hace 5 min»): se actualiza cada minuto mientras Inicio está visible.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = System.currentTimeMillis()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) onImportImages(uris)
    }
    val pickImages: () -> Unit = {
        try {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No hay una galería disponible", Toast.LENGTH_SHORT).show()
        }
    }

    // Búsqueda por título y por texto reconocido (OCR) en segundo plano con un pequeño retardo.
    var filtered by remember { mutableStateOf(documents) }
    val folders = remember(documents) { homeFolders(documents) }
    LaunchedEffect(folders) { if (folder != null && folders.none { it.first == folder }) folder = null }
    LaunchedEffect(documents, query, folder) {
        val q = query.trim()
        val inFolder = folder?.let { f -> documents.filter { it.category == f } } ?: documents
        val result = if (q.isEmpty()) {
            inFolder
        } else {
            delay(SEARCH_DEBOUNCE_MS)
            withContext(Dispatchers.Default) { homeSearch(inFolder, q) }
        }
        filtered = result
    }

    fun runBusy(message: String, failure: String = "No se pudo completar la acción", block: suspend (progress: (Float) -> Unit) -> Unit) {
        if (busyJob != null) return
        busyJob = scope.launch {
            busyMessage = message
            busyProgress = -1f
            try {
                block { p -> busyProgress = p }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                snackbar.showSnackbar(userMessage(t, failure))
            } finally {
                busyMessage = null
                busyJob = null
            }
        }
    }

    /** Elimina con «Deshacer» (sin diálogo): oculta ya y borra al vencer el aviso. */
    fun deleteWithUndo(docs: List<Document>) {
        if (docs.isEmpty()) return
        val batch = deletes.schedule(docs.map { it.id })
        if (batch.isEmpty()) return
        val text = if (docs.size == 1) "«${docs[0].title}» eliminado" else "${docs.size} documentos eliminados"
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = withTimeoutOrNull(PendingDeletes.UNDO_WINDOW_MS) {
                snackbar.showSnackbar(text, actionLabel = "Deshacer", duration = SnackbarDuration.Indefinite)
            }
            if (r == null) snackbar.currentSnackbarData?.dismiss()
            if (r == SnackbarResult.ActionPerformed) deletes.undo(batch)
        }
    }

    fun shareDocs(docs: List<Document>) {
        val withPages = docs.filter { it.pages.isNotEmpty() }
        if (withPages.isEmpty()) {
            scope.launch { snackbar.showSnackbar("Los documentos elegidos no tienen páginas") }
            return
        }
        runBusy(if (withPages.size == 1) "Generando PDF…" else "Generando ${withPages.size} PDF…", "No se pudo generar el PDF") { progress ->
            val names = uniqueShareNames(withPages.map { it.title })
            val files = withPages.mapIndexed { i, d ->
                buildSharePdf(container, d, { p -> progress((i + p) / withPages.size) }, names[i])
            }
            val intent = container.imageExporter.shareChooser(files, "application/pdf", "Compartir PDF")
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                snackbar.showSnackbar("No hay apps para compartir")
            }
        }
    }

    fun actionsFor(doc: Document) = DocumentActions(
        onRename = { renameTarget = doc },
        onDuplicate = {
            runBusy("Duplicando documento…", "No se pudo duplicar el documento") {
                container.documents.duplicate(doc.id)
                snackbar.showSnackbar("Documento duplicado")
            }
        },
        onSharePdf = if (doc.pages.isEmpty()) null else { { shareDocs(listOf(doc)) } },
        onDelete = { deleteWithUndo(listOf(doc)) },
        onMoveToVault = if (onVault != null) { { vaultTargets = listOf(doc) } } else null,
    )

    Box(Modifier.fillMaxSize()) {
        HomeContent(
            documents = documents,
            filtered = filtered,
            query = query,
            onQueryChange = { query = it },
            folders = folders,
            folder = folder,
            onFolderChange = { folder = it },
            gridMode = prefs.gridMode,
            onToggleGrid = { updatePrefs { it.copy(gridMode = !it.gridMode) } },
            actionsFor = { doc -> actionsFor(doc) },
            thumbnail = { doc, modifier ->
                // Miniatura del procesado ACTUAL de la primera página (con su versión para la caché), en IO.
                val first = doc.pages.firstOrNull()
                val thumb by produceState<VersionedFile?>(null, doc.id, first?.id, first?.thumbFile, first?.processedFile, first?.edits) {
                    value = first?.let { p -> withContext(Dispatchers.IO) { container.documents.displayThumb(doc.id, p) } }
                }
                Thumbnail(thumb, doc.mode, modifier, sizePx = if (prefs.gridMode) 0 else 200)
            },
            onOpenDocument = { id ->
                if (selecting) selected = HomeSelection.toggle(selected, id) else onOpenDocument(id)
            },
            onScan = { onScan(prefs.lastScanMode) },
            scanLabel = homeScanLabel(prefs.lastScanMode),
            onPickImages = pickImages,
            onCompressPdf = onCompressPdf,
            onSettings = onSettings,
            snackbar = snackbar,
            onAlbums = onAlbums,
            onGeoPhoto = onGeoPhoto,
            onTakePhoto = onTakePhoto,
            obras = obras,
            onOpenObra = onOpenObra,
            onNewObra = { newObra = true },
            onVault = onVault,
            sort = prefs.sort,
            onSort = { sortPicker = true },
            selection = if (selecting) selected else null,
            onStartSelection = { id ->
                selecting = true
                selected = if (id != null) setOf(id) else emptySet()
            },
            onSelectAll = { selected = HomeSelection.toggleAll(selected, filtered.map { it.id }) },
            onExitSelection = ::exitSelection,
            onShareSelected = { shareDocs(HomeSelection.ordered(selected, filtered.map { it.id }).mapNotNull { id -> documents.firstOrNull { it.id == id } }) },
            onMoveSelected = if (onVault != null) {
                { vaultTargets = HomeSelection.ordered(selected, documents.map { it.id }).mapNotNull { id -> documents.firstOrNull { it.id == id } } }
            } else null,
            onDeleteSelected = {
                val docs = documents.filter { it.id in selected }
                exitSelection()
                deleteWithUndo(docs)
            },
            now = now,
        )
        ProgressHud(
            visible = busyMessage != null,
            message = busyMessage.orEmpty(),
            progress = busyProgress.takeIf { it >= 0f },
            onCancel = { busyJob?.cancel() },
        )
    }

    if (sortPicker) OptionsSheet(
        title = "Ordenar por",
        options = HomeSort.entries.toList(),
        selected = prefs.sort,
        label = { it.label },
        description = { it.description },
        onSelect = { s -> updatePrefs { it.copy(sort = s) } },
        onDismiss = { sortPicker = false },
    )
    if (newObra && onOpenObra != null) RenameDialog(
        initial = "",
        title = "Nueva obra",
        label = "Nombre de la obra",
        onDismiss = { newObra = false },
        onConfirm = { name ->
            newObra = false
            scope.launch {
                try {
                    val geo = container.geoPhotos
                    val p = geo.createProject(name)
                    geo.addMonth(p.id, java.time.YearMonth.now())
                    geo.markUsed(p.id)
                    onOpenObra(p.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    snackbar.showSnackbar(userMessage(t, "No se pudo crear la obra"))
                }
            }
        },
    )
    renameTarget?.let { doc ->
        RenameDialog(
            initial = doc.title,
            onConfirm = { name ->
                scope.launch {
                    runCatching { container.documents.rename(doc.id, name) }
                        .onFailure { t -> if (t !is CancellationException) snackbar.showSnackbar(userMessage(t, "No se pudo renombrar")) }
                }
            },
            onDismiss = { renameTarget = null },
        )
    }
    vaultTargets?.let { docs ->
        val one = docs.singleOrNull()
        ConfirmDialog(
            title = if (one != null) "¿Mover a la Bóveda?" else "¿Mover ${docs.size} documentos a la Bóveda?",
            message = (if (one != null) "«${one.title}» se cifrará" else "Se cifrarán") +
                " en la Bóveda y se borrará" + (if (one != null) "" else "n") + " de la lista de documentos (también " +
                "miniaturas y copias temporales). Solo se abrirá" + (if (one != null) "" else "n") + " con tu huella o el PIN del teléfono.",
            confirmLabel = "Mover",
            icon = AppIcons.Lock,
            onConfirm = {
                val vault = container.vault
                if (vault.store.state.value == com.scannerpromax.vault.VaultState.NOT_CREATED) {
                    // Sin Bóveda: se crea y el traslado se completa solo al terminar (un documento).
                    if (one != null && onCreateVaultAndMove != null) onCreateVaultAndMove(one.id)
                    else {
                        scope.launch { snackbar.showSnackbar("Primero crea tu Bóveda") }
                        onVault?.invoke()
                    }
                } else runBusy("Cifrando en la Bóveda…", "No se pudo mover a la Bóveda") { progress ->
                    val act = context.findFragmentActivity() ?: throw IllegalStateException("No se pudo pedir la huella")
                    try {
                        com.scannerpromax.ui.vault.unlockVault(act, vault)
                    } catch (_: com.scannerpromax.ui.vault.VaultAuthCancelled) {
                        return@runBusy
                    } catch (_: com.scannerpromax.vault.VaultKeyInvalidatedException) {
                        throw java.io.IOException("La clave de la Bóveda dejó de ser válida: ábrela para recuperarla")
                    }
                    var moved = 0
                    try {
                        docs.forEachIndexed { i, d ->
                            vault.moveToVault(d.id)
                            moved++
                            progress((i + 1f) / docs.size)
                        }
                    } finally {
                        // Desde Inicio: con «Inmediato» se vuelve a bloquear en el acto.
                        vault.onLeftVault()
                        if (selecting) exitSelection()
                    }
                    snackbar.showSnackbar(if (one != null) "«${one.title}» está ahora en la Bóveda" else "$moved documentos en la Bóveda")
                }
            },
            onDismiss = { vaultTargets = null },
        )
    }
}

/** Guardado de un conjunto de ids (selección) en el estado restaurable. */
private val stringSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

/** Texto del botón Escanear: con un modo distinto de Documento, se dice cuál («Escanear DNI»). */
internal fun homeScanLabel(mode: ScanMode): String = when (mode) {
    ScanMode.DOCUMENT, ScanMode.PHOTO -> "Escanear"
    ScanMode.ID_CARD -> "Escanear DNI"
    ScanMode.BOOK -> "Escanear libro"
    ScanMode.RECEIPT -> "Escanear recibo"
    ScanMode.WHITEBOARD -> "Escanear pizarra"
}

/** Columnas que caben en [width] con celdas de al menos [min] y separación [gap]. */
internal fun adaptiveColumns(width: Dp, min: Dp, gap: Dp): Int = max(1, floor(((width + gap) / (min + gap)).toDouble()).toInt())

/**
 * Contenido visual de Inicio, sin dependencias del contenedor (lo usan [HomeScreen] y las capturas de prueba).
 * [thumbnail] dibuja la miniatura de un documento ocupando el modifier recibido.
 */
@Composable
internal fun HomeContent(
    documents: List<Document>,
    filtered: List<Document>,
    query: String,
    onQueryChange: (String) -> Unit,
    gridMode: Boolean,
    onToggleGrid: () -> Unit,
    actionsFor: (Document) -> DocumentActions,
    thumbnail: @Composable (Document, Modifier) -> Unit,
    onOpenDocument: (String) -> Unit,
    onScan: () -> Unit,
    onPickImages: () -> Unit,
    onCompressPdf: () -> Unit,
    onSettings: () -> Unit,
    snackbar: SnackbarHostState,
    menuInitiallyOpen: Boolean = false,
    /** Carpetas con documentos (clave, nombre con recuento); vacía = sin fila de carpetas. */
    folders: List<Pair<String, String>> = emptyList(),
    folder: String? = null,
    onFolderChange: (String?) -> Unit = {},
    onAlbums: () -> Unit = {},
    onGeoPhoto: (() -> Unit)? = null,
    onTakePhoto: (() -> Unit)? = null,
    /** Carpetas de obra (Foto GPS); vacía o sin [onOpenObra] = sin sección. */
    obras: List<com.scannerpromax.ui.geo.ObraCard> = emptyList(),
    onOpenObra: ((String) -> Unit)? = null,
    onNewObra: () -> Unit = {},
    onVault: (() -> Unit)? = null,
    scanLabel: String = "Escanear",
    sort: HomeSort = HomeSort.MODIFIED,
    onSort: (() -> Unit)? = null,
    /** Selección múltiple: null = modo normal; si no, los ids elegidos. */
    selection: Set<String>? = null,
    onStartSelection: ((String?) -> Unit)? = null,
    onSelectAll: () -> Unit = {},
    onExitSelection: () -> Unit = {},
    onShareSelected: () -> Unit = {},
    onMoveSelected: (() -> Unit)? = null,
    onDeleteSelected: () -> Unit = {},
    now: Long = System.currentTimeMillis(),
) {
    val ui = MaterialTheme.ui
    val perf = LocalPerf.current
    val win = windowSize()
    val compactHeight = win.isCompactHeight
    var menuOpen by rememberSaveable { mutableStateOf(menuInitiallyOpen) }
    val gridState = rememberLazyGridState()
    val scrolled by remember { derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 } }
    val totalPages = remember(documents) { documents.sumOf { it.pages.size } }
    val searching = query.isNotBlank()
    val selecting = selection != null
    // Sin la sección de Obras visible, Foto GPS sigue accesible desde el menú.
    val obrasVisible = onOpenObra != null && obras.isNotEmpty()

    val menuGroups = homeMenuGroups(
        gridMode, onToggleGrid, onPickImages, onCompressPdf, onSettings, onAlbums,
        onGeoPhoto = onGeoPhoto.takeIf { !obrasVisible }, onVault = onVault,
        sort = sort, onSort = onSort,
        onSelect = if (onStartSelection != null && documents.isNotEmpty()) { { onStartSelection(null) } } else null,
    )

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(ui.groupedBackground),
    ) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val (safeL, safeR) = safeHorizontalInsets()
        // Centrada con ancho máximo y márgenes seguros (muesca / barra de navegación lateral en horizontal).
        val side = centeredSidePadding(maxWidth - safeL - safeR, GridMaxWidth, 20.dp)
        val inner = (maxWidth - safeL - safeR - side * 2).coerceAtLeast(1.dp)
        val gap = 14.dp
        val columns = if (gridMode) adaptiveColumns(inner, if (win.isExpandedWidth) com.scannerpromax.ui.components.DocumentCellMinExpanded else DocumentCellMin, gap) else adaptiveColumns(inner, DocumentRowMin, gap)
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(
                start = side + safeL,
                end = side + safeR,
                top = statusTop,
                bottom = FloatingBarContentPadding + navBottom,
            ),
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxSize(),
        ) {
            fullItem("header") {
                if (selecting) {
                    SelectionHeader(
                        count = selection!!.size,
                        allSelected = filtered.isNotEmpty() && selection.containsAll(filtered.map { it.id }),
                        onSelectAll = onSelectAll,
                        onCancel = onExitSelection,
                    )
                } else if (compactHeight) {
                    // Poca altura (móvil en horizontal): título, búsqueda y ••• en una sola fila.
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Documentos",
                            style = MaterialTheme.typography.titleLarge,
                            color = ui.label,
                            maxLines = 1,
                            modifier = Modifier.semantics { heading() },
                        )
                        SearchField(
                            query = query,
                            onQueryChange = onQueryChange,
                            placeholder = "Buscar documentos o texto",
                            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                        )
                        Box {
                            IconCircleButton(AppIcons.More, contentDescription = "Más opciones", onClick = { menuOpen = true })
                            MoreMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, groups = menuGroups)
                        }
                    }
                } else {
                    LargeTitleHeader(
                        title = "Documentos",
                        // El margen lateral ya lo da la lista.
                        horizontalPadding = 0.dp,
                        titleStyle = MaterialTheme.typography.displaySmall,
                        actions = {
                            Box {
                                IconCircleButton(AppIcons.More, contentDescription = "Más opciones", onClick = { menuOpen = true })
                                MoreMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, groups = menuGroups)
                            }
                        },
                    )
                }
            }
            if (!selecting && !compactHeight) fullItem("search") {
                SearchField(
                    query = query,
                    onQueryChange = onQueryChange,
                    placeholder = "Buscar documentos o texto",
                    modifier = Modifier.padding(top = if (compactHeight) 8.dp else 14.dp),
                )
            }
            // Poca altura: carpetas y Bóveda comparten fila (la Bóveda como píldora con candado al final).
            val vaultInline = compactHeight && onVault != null && !searching && !selecting
            if ((folders.isNotEmpty() || vaultInline) && !selecting) fullItem("folders") {
                if (vaultInline) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (folders.isNotEmpty()) FolderChips(folders, folder, onFolderChange, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                        VaultPill(onVault!!, Modifier.padding(start = 8.dp))
                    }
                } else FolderChips(folders, folder, onFolderChange, Modifier.padding(top = 6.dp))
            }
            // Bóveda: carpeta con candado (sus documentos nunca salen en la lista ni en la búsqueda)
            if (onVault != null && !searching && !selecting && !vaultInline) fullItem("vault") {
                VaultEntry(onVault, compact = compactHeight, modifier = Modifier.padding(top = if (folders.isEmpty()) 14.dp else 6.dp))
            }
            // Obras (Foto GPS): carpetas con el nombre grande; al buscar, solo las que coinciden
            val obrasShown = if (searching) obras.filter { it.nombre.contains(query.trim(), ignoreCase = true) } else obras
            if (onOpenObra != null && obrasShown.isNotEmpty() && !selecting) fullItem("obras") {
                com.scannerpromax.ui.geo.ObrasSection(
                    obrasShown, onOpen = onOpenObra, onAll = { onGeoPhoto?.invoke() }, onNew = onNewObra,
                )
            }
            if (documents.isNotEmpty()) {
                fullItem("recentHeader") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = if (compactHeight) 6.dp else 20.dp, bottom = if (compactHeight) 8.dp else 14.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            if (searching) "Resultados" else "Todos",
                            style = MaterialTheme.typography.titleLarge,
                            color = ui.label,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                        Text(
                            if (searching) countLabel(filtered.size, "resultado", "resultados")
                            else countLabel(documents.size, "documento", "documentos") + " · " + countLabel(totalPages, "página", "páginas"),
                            style = MaterialTheme.typography.bodySmall,
                            color = ui.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp, bottom = 2.dp),
                        )
                    }
                }
            }
            when {
                documents.isEmpty() -> fullItem("empty") {
                    QuietMessage(
                        title = "Sin documentos",
                        message = "Pulsa $scanLabel para digitalizar tu primer documento o importa fotos desde la galería.",
                        compact = compactHeight,
                    )
                }
                filtered.isEmpty() -> fullItem("noResults") {
                    QuietMessage(
                        title = "Sin resultados",
                        message = if (searching) "No encontramos «${query.trim()}» en los títulos ni en el texto reconocido."
                        else "No hay documentos en esta carpeta.",
                        compact = compactHeight,
                    )
                }
                else -> itemsIndexed(filtered, key = { _, d -> d.id }, contentType = { _, _ -> if (gridMode) "card" else "row" }) { index, doc ->
                    // Misma instancia mientras el documento no cambie: la tarjeta se salta la recomposición.
                    val actions = remember(doc) { actionsFor(doc) }
                    val itemModifier = if (perf.reduceMotion) Modifier else Modifier.animateItem()
                    val isSelected = selection?.let { doc.id in it }
                    val startSel = onStartSelection?.let { f -> { f(doc.id) } }
                    if (gridMode) {
                        DocumentCard(
                            title = doc.title,
                            pageCount = doc.pages.size,
                            updatedAt = doc.updatedAt,
                            thumbnail = null,
                            mode = doc.mode,
                            onClick = { onOpenDocument(doc.id) },
                            actions = actions,
                            modifier = itemModifier.padding(bottom = 14.dp),
                            thumbnailContent = { thumbnail(doc, Modifier.fillMaxSize()) },
                            selected = isSelected,
                            onStartSelection = startSel,
                            now = now,
                        )
                    } else {
                        val position = when {
                            columns > 1 || filtered.size == 1 -> ListPosition.Single
                            index == 0 -> ListPosition.First
                            index == filtered.lastIndex -> ListPosition.Last
                            else -> ListPosition.Middle
                        }
                        DocumentListItem(
                            title = doc.title,
                            pageCount = doc.pages.size,
                            updatedAt = doc.updatedAt,
                            thumbnail = null,
                            mode = doc.mode,
                            onClick = { onOpenDocument(doc.id) },
                            actions = actions,
                            position = position,
                            modifier = if (columns > 1) itemModifier.padding(bottom = 10.dp) else itemModifier,
                            thumbnailContent = { thumbnail(doc, Modifier.fillMaxSize()) },
                            selected = isSelected,
                            onStartSelection = startSel,
                            now = now,
                        )
                    }
                }
            }
        }

        // Al desplazar, la barra de estado se cubre con el fondo para que el contenido no pase bajo los iconos.
        if (scrolled) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(ui.groupedBackground.copy(alpha = 0.94f)),
            )
        }

        val fade = if (compactHeight) 96.dp else 150.dp
        if (selecting) {
            val n = selection!!.size
            FloatingBar(Modifier.align(Alignment.BottomCenter), fillWidth = true, fadeHeight = fade) {
                FloatingBarItem(AppIcons.Share, "Compartir", onClick = onShareSelected, enabled = n > 0)
                if (onMoveSelected != null) FloatingBarItem(AppIcons.Lock, "A la Bóveda", onClick = onMoveSelected, enabled = n > 0)
                FloatingBarItem(AppIcons.Trash, "Eliminar", onClick = onDeleteSelected, enabled = n > 0, tint = ui.red)
            }
        } else {
            HomeActionBar(
                onPickImages = onPickImages, onScan = onScan, onTakePhoto = onTakePhoto,
                modifier = Modifier.align(Alignment.BottomCenter), scanLabel = scanLabel, fadeHeight = fade,
            )
        }

        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 92.dp),
        )

        MenuScrim(visible = menuOpen)
    }
}

/** Cabecera del modo selección: «Cancelar» · «N seleccionados» · «Todos / Ninguno». */
@Composable
private fun SelectionHeader(count: Int, allSelected: Boolean, onSelectAll: () -> Unit, onCancel: () -> Unit) {
    val ui = MaterialTheme.ui
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderTextButton("Cancelar", onCancel)
        Text(
            HomeSelection.title(count),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = ui.label,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        HeaderTextButton(if (allSelected) "Ninguno" else "Todos", onSelectAll)
    }
}

@Composable
private fun HeaderTextButton(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = MaterialTheme.ui.accent,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .heightIn(min = MinTouchTarget)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
    )
}

/**
 * Cápsula flotante de Inicio: Galería | Escanear y, en el canal libre, «Tomar foto» (Foto GPS) al lado, mismo estilo y
 * altura. Con los dos botones se usan márgenes compactos y pueden encogerse (texto con «…») en pantallas estrechas.
 */
@Composable
internal fun HomeActionBar(
    onPickImages: () -> Unit,
    onScan: () -> Unit,
    onTakePhoto: (() -> Unit)?,
    modifier: Modifier = Modifier,
    scanLabel: String = "Escanear",
    fadeHeight: Dp = 150.dp,
) {
    val ui = MaterialTheme.ui
    val two = onTakePhoto != null
    FloatingBar(modifier, fadeHeight = fadeHeight) {
        IconCircleButton(
            icon = AppIcons.Gallery,
            contentDescription = "Importar de la galería",
            onClick = onPickImages,
            size = if (two) 48.dp else 52.dp,
            iconSize = 24.dp,
            containerColor = if (ui.isDark) ui.fill else ui.groupedBackground,
            elevation = 0.dp,
        )
        PrimaryCapsuleButton(
            text = scanLabel, icon = AppIcons.Scan, onClick = onScan, compact = two,
            modifier = if (two) Modifier.weight(1f, fill = false) else Modifier,
        )
        if (onTakePhoto != null) PrimaryCapsuleButton(
            text = "Tomar foto", icon = AppIcons.Camera, onClick = onTakePhoto, compact = true,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/** Entrada «Tomar foto» de Inicio: solo en el canal libre (Foto GPS necesita la ubicación). */
internal fun homeTakePhotoAction(libre: Boolean, go: () -> Unit): (() -> Unit)? = if (libre) go else null

/**
 * Opciones del menú ••• de Inicio, en grupos separados por la banda gris. Sin duplicados de lo que ya está a la vista:
 * Galería (botón de la barra) y Bóveda (fila con candado) no se repiten; Foto GPS solo si no se ve la sección Obras
 * (la decide quien llama pasando [onGeoPhoto] o null). [onPickImages] y [onVault] se conservan por compatibilidad.
 */
@Suppress("UNUSED_PARAMETER")
internal fun homeMenuGroups(
    gridMode: Boolean,
    onToggleGrid: () -> Unit,
    onPickImages: () -> Unit,
    onCompressPdf: () -> Unit,
    onSettings: () -> Unit,
    onAlbums: () -> Unit = {},
    onGeoPhoto: (() -> Unit)? = null,
    onVault: (() -> Unit)? = null,
    sort: HomeSort = HomeSort.MODIFIED,
    onSort: (() -> Unit)? = null,
    onSelect: (() -> Unit)? = null,
): List<List<MoreMenuItem>> = listOf(
    listOfNotNull(
        onSelect?.let { MoreMenuItem("Seleccionar", AppIcons.Select, onClick = it) },
        if (gridMode) MoreMenuItem("Ver como lista", AppIcons.List, onClick = onToggleGrid)
        else MoreMenuItem("Ver como cuadrícula", AppIcons.Grid, onClick = onToggleGrid),
        onSort?.let { MoreMenuItem("Ordenar: ${sort.label.lowercase()}", AppIcons.Sort, onClick = it) },
    ),
    listOfNotNull(
        MoreMenuItem("Comprimir PDF", AppIcons.Compress, onClick = onCompressPdf),
        MoreMenuItem("Álbum / Diseño libre", AppIcons.Album, onClick = onAlbums),
        onGeoPhoto?.let { MoreMenuItem("Foto GPS (obras)", AppIcons.Camera, onClick = it) },
    ),
    listOf(MoreMenuItem("Ajustes", AppIcons.Settings, onClick = onSettings)),
)

/** Estado vacío sobrio: título y una línea gris centrados, sin ilustraciones. */
@Composable
private fun QuietMessage(title: String, message: String, compact: Boolean = false) {
    val ui = MaterialTheme.ui
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = if (compact) 16.dp else 72.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(AppIcons.Document, contentDescription = null, tint = ui.tertiaryLabel, modifier = Modifier.size(if (compact) 32.dp else 44.dp))
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = ui.label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = ui.secondaryLabel, textAlign = TextAlign.Center)
    }
}

private fun countLabel(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

/** Carpetas de [docs] con documentos, por número de documentos: (clave, «Facturas · 3»). */
internal fun homeFolders(docs: List<Document>): List<Pair<String, String>> =
    docs.mapNotNull { it.category }.groupingBy { it }.eachCount().entries
        .mapNotNull { (k, n) -> com.scannerpromax.ai.jev.JevCapture.folderLabel(k)?.let { Triple(k, it, n) } }
        .sortedWith(compareByDescending<Triple<String, String, Int>> { it.third }.thenBy { it.second })
        .map { (k, l, n) -> k to "$l · $n" }

/** Fila de carpetas (cápsulas): «Todas» y una por carpeta con documentos. */
@Composable
private fun FolderChips(folders: List<Pair<String, String>>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "all") { PillChip("Todas", selected == null, onClick = { onSelect(null) }) }
        items(folders.size, key = { folders[it].first }) { i ->
            val (k, label) = folders[i]
            PillChip(label, selected == k, onClick = { onSelect(if (selected == k) null else k) })
        }
    }
}

private const val SEARCH_DEBOUNCE_MS = 150L

private fun LazyGridScope.fullItem(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { content() }
}

/** Bóveda en Inicio con poca altura: píldora «candado · Bóveda» en la fila de carpetas. */
@Composable
private fun VaultPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ui = MaterialTheme.ui
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClickLabel = "Abrir la Bóveda", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(ui.card).padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.Lock, contentDescription = null, tint = ui.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Bóveda", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = ui.label)
        }
    }
}

/** Entrada de la Bóveda en Inicio: fila tipo carpeta con candado (más baja con poca altura, p. ej. en horizontal). */
@Composable
private fun VaultEntry(onClick: () -> Unit, compact: Boolean = false, modifier: Modifier = Modifier) {
    val ui = MaterialTheme.ui
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ui.card)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = if (compact) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(if (compact) 32.dp else 40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ui.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.Lock, contentDescription = null, tint = ui.accent, modifier = Modifier.size(if (compact) 18.dp else 22.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("Bóveda", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = ui.label)
            if (!compact) Text(
                "DNI y documentos esenciales · cifrados, con tu huella",
                style = MaterialTheme.typography.bodySmall,
                color = ui.secondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(AppIcons.Chevron, contentDescription = null, tint = ui.tertiaryLabel, modifier = Modifier.size(16.dp))
    }
}

/** Búsqueda de Inicio por título, carpeta y texto reconocido (sobre la lista visible: nunca incluye la Bóveda). */
internal fun homeSearch(docs: List<Document>, q: String): List<Document> = docs.filter { d ->
    d.title.contains(q, ignoreCase = true) ||
        com.scannerpromax.ai.jev.JevCapture.folderLabel(d.category)?.contains(q, ignoreCase = true) == true ||
        d.pages.any { p -> (p.ocrEditedText ?: p.ocrText)?.contains(q, ignoreCase = true) == true }
}
