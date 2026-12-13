package com.scannerpromax.ui.vault

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.scannerpromax.ui.components.CenteredScrollPage
import com.scannerpromax.ui.components.CompactMoreButton
import com.scannerpromax.ui.components.DocumentCellMin
import com.scannerpromax.ui.components.GridMaxWidth
import com.scannerpromax.ui.components.PillChip
import com.scannerpromax.ui.components.TextLinkButton
import com.scannerpromax.ui.components.centeredSidePadding
import com.scannerpromax.ui.components.safeHorizontalInsets
import com.scannerpromax.ui.components.windowSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scannerpromax.di.AppContainer
import com.scannerpromax.domain.ScanMode
import com.scannerpromax.ui.components.AlertAction
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.components.ConfirmDialog
import com.scannerpromax.ui.components.FloatingBar
import com.scannerpromax.ui.components.FloatingBarContentPadding
import com.scannerpromax.ui.components.IconCircleButton
import com.scannerpromax.ui.components.InfoRow
import com.scannerpromax.ui.components.InsetGroup
import com.scannerpromax.ui.components.IosAlert
import com.scannerpromax.ui.components.IosTextField
import com.scannerpromax.ui.components.LargeTitleHeader
import com.scannerpromax.ui.components.MenuScrim
import com.scannerpromax.ui.components.MoreMenu
import com.scannerpromax.ui.components.MoreMenuItem
import com.scannerpromax.ui.components.NavigationRow
import com.scannerpromax.ui.components.OptionsSheet
import com.scannerpromax.ui.components.PrimaryCapsuleButton
import com.scannerpromax.ui.components.ProgressHud
import com.scannerpromax.ui.components.RenameDialog
import com.scannerpromax.ui.components.SeparatorInsetPlain
import com.scannerpromax.ui.components.ToggleRow
import com.scannerpromax.ui.components.safeFileName
import com.scannerpromax.ui.theme.SystemBlue
import com.scannerpromax.ui.theme.SystemGreen
import com.scannerpromax.ui.theme.SystemOrange
import com.scannerpromax.ui.theme.ui
import com.scannerpromax.vault.RecoveryKey
import com.scannerpromax.vault.VaultCategory
import com.scannerpromax.vault.VaultItem
import com.scannerpromax.vault.VaultKeyInvalidatedException
import com.scannerpromax.vault.VaultLockTimeout
import com.scannerpromax.vault.VaultManager
import com.scannerpromax.vault.VaultState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Nombre de la función en toda la interfaz. */
const val VAULT_NAME = "Bóveda"

/**
 * Bóveda: documentos esenciales (DNI, pasaporte, títulos…) cifrados con AES-256-GCM, que se abren con la huella, la
 * cara o el PIN del teléfono. Toda la ruta lleva FLAG_SECURE (sin capturas; Recientes en negro) y se bloquea al salir
 * de la app, por inactividad o con «Bloquear».
 *
 * Páginas internas: lista (o creación / desbloqueo según el estado), visor de un documento y Ajustes › Bóveda.
 */
@Composable
fun VaultScreen(
    container: AppContainer,
    initialSettings: Boolean,
    onBack: () -> Unit,
    /** Documento de Inicio que mover aquí en cuanto la Bóveda esté abierta (se pidió antes de crearla). */
    moveDocId: String? = null,
    /** Escanear dentro de la Bóveda: abre la cámara con el documento oculto [docId] en el modo dado. */
    onScan: (ScanMode, String) -> Unit,
) {
    SecureWindow()
    val vault = container.vault
    val store = vault.store
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val state by store.state.collectAsStateWithLifecycle()
    val items by store.items.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(if (initialSettings) PAGE_SETTINGS else PAGE_MAIN) }
    var viewerId by rememberSaveable { mutableStateOf<String?>(null) }
    val images = remember { VaultImages() }
    val actions = remember { VaultItemActionState() }

    // Busy (cifrar, descifrar, PDF…)
    var busyMessage by remember { mutableStateOf<String?>(null) }
    var busyProgress by remember { mutableFloatStateOf(-1f) }
    var busyJob by remember { mutableStateOf<Job?>(null) }
    var problem by remember { mutableStateOf<VaultManager.AuthProblem?>(null) }
    var invalidated by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun runBusy(message: String, block: suspend (progress: (Float) -> Unit) -> Unit) {
        if (busyJob != null) return
        busyJob = scope.launch {
            busyMessage = message
            busyProgress = -1f
            try {
                // Operación en curso: la Bóveda no se bloquea a mitad (inactividad, salir de la app); cada avance cuenta
                // como actividad.
                vault.busy { block { p -> busyProgress = p; vault.touch() } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: VaultAuthCancelled) {
            } catch (e: VaultSetupProblem) {
                problem = e.problem
            } catch (_: VaultKeyInvalidatedException) {
                invalidated = true
            } catch (t: Throwable) {
                errorText = t.message ?: "Ocurrió un error"
            } finally {
                busyMessage = null
                busyJob = null
            }
        }
    }

    // Al salir de las pantallas de la Bóveda: bloqueo «Inmediato» y miniaturas descifradas fuera de la memoria.
    DisposableEffect(Unit) {
        // De vuelta de un escaneo hecho dentro: vuelven las reglas normales de bloqueo.
        vault.scanInProgress = false
        onDispose {
            images.clear()
            vault.onLeftVault()
        }
    }
    // Bloqueada (por inactividad, al salir…): fuera miniaturas y visor.
    LaunchedEffect(state) {
        if (state != VaultState.UNLOCKED) {
            images.clear()
            viewerId = null
        } else {
            // Escaneos hechos dentro de la Bóveda que aún no se cifraron (o de una sesión interrumpida).
            if (container.documents.vaultPendingIds().isNotEmpty()) {
                runBusy("Guardando en la $VAULT_NAME…") {
                    val n = vault.importPending()
                    if (n > 0) snackbar.showSnackbar(if (n == 1) "Documento guardado cifrado" else "$n documentos guardados cifrados")
                }
            }
        }
    }

    // «Mover a la Bóveda» pedido desde Inicio sin Bóveda: al crearla (o abrirla), se completa el traslado.
    var pendingMove by rememberSaveable { mutableStateOf(moveDocId) }
    LaunchedEffect(state, pendingMove, busyJob == null) {
        val id = pendingMove ?: return@LaunchedEffect
        if (state != VaultState.UNLOCKED || busyJob != null) return@LaunchedEffect
        pendingMove = null
        val title = container.documents.get(id)?.title ?: return@LaunchedEffect
        runBusy("Cifrando en la $VAULT_NAME…") {
            vault.moveToVault(id)
            snackbar.showSnackbar("«$title» está ahora en la $VAULT_NAME")
        }
    }

    // La huella se pide sola UNA vez al entrar (no tras un bloqueo por inactividad con la pantalla abierta).
    var autoPrompted by rememberSaveable { mutableStateOf(false) }
    val unlock: () -> Unit = {
        autoPrompted = true
        runBusy("Abriendo…") {
            val act = context.findFragmentActivity() ?: throw IllegalStateException("Sin actividad")
            unlockVault(act, vault)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.ui.groupedBackground)
            // Cualquier toque cuenta como actividad (bloqueo por inactividad).
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        vault.touch()
                    }
                }
            },
    ) {
        val viewing = viewerId?.let { id -> items.firstOrNull { it.id == id } }
        when {
            page == PAGE_SETTINGS -> VaultSettingsPage(
                container = container,
                onBack = { if (initialSettings) onBack() else page = PAGE_MAIN },
                backLabel = if (initialSettings) "Ajustes" else VAULT_NAME,
                runBusy = ::runBusy,
                snackbar = snackbar,
            )
            state == VaultState.NOT_CREATED -> VaultSetupPage(
                onBack = onBack,
                onCreate = { allowPin, code ->
                    runBusy("Creando la $VAULT_NAME…") {
                        val act = context.findFragmentActivity() ?: throw IllegalStateException("Sin actividad")
                        createVault(act, vault, allowPin, code)
                        snackbar.showSnackbar("$VAULT_NAME creada")
                    }
                },
            )
            state == VaultState.LOCKED -> VaultLockedPage(
                onBack = onBack,
                onUnlock = unlock,
                onSettings = { page = PAGE_SETTINGS },
                hasRecovery = store.hasRecovery,
                onRecovery = { code ->
                    runBusy("Comprobando la clave…") {
                        withContext(Dispatchers.IO) { vault.unlockWithRecovery(code) }
                        // Clave nueva del Keystore para las próximas veces (si se puede ahora; si no, queda pendiente).
                        val act = context.findFragmentActivity()
                        if (act != null) {
                            try {
                                rewrapVault(act, vault, vault.store.config().allowDeviceCredential)
                                snackbar.showSnackbar("$VAULT_NAME recuperada y protegida de nuevo")
                            } catch (e: VaultSetupProblem) {
                                problem = e.problem
                            } catch (_: VaultAuthCancelled) {
                                snackbar.showSnackbar("Abierta con la clave de recuperación. Vuelve a protegerla en Ajustes › $VAULT_NAME.")
                            }
                        }
                    }
                },
                autoPrompt = !autoPrompted && busyJob == null && problem == null && !invalidated,
            )
            viewing != null -> VaultViewer(
                container = container,
                item = viewing,
                images = images,
                onBack = { viewerId = null },
                onShare = { actions.share = viewing },
                menu = actions.menuFor(viewing, onOpen = null),
            )
            else -> VaultListPage(
                container = container,
                items = items,
                images = images,
                actions = actions,
                needsRewrap = store.needsRewrap,
                onRewrap = { page = PAGE_SETTINGS },
                onBack = onBack,
                onLock = { vault.lock() },
                onSettings = { page = PAGE_SETTINGS },
                onOpen = { viewerId = it.id },
                onScan = { mode ->
                    runBusy("Preparando el escáner…") {
                        val id = vault.newScanDocument(mode)
                        // No bloquear al ir a la cámara ni por inactividad mientras se escanea: al volver no se pide la
                        // huella otra vez (salir de la app sí bloquea).
                        vault.scanInProgress = true
                        onScan(mode, id)
                    }
                },
            )
        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp))
        VaultItemDialogs(
            container = container,
            state = actions,
            snackbar = snackbar,
            runBusy = ::runBusy,
            onRemoved = { id -> if (viewerId == id) viewerId = null },
        )
        ProgressHud(
            visible = busyMessage != null,
            message = busyMessage.orEmpty(),
            progress = busyProgress.takeIf { it >= 0f },
            onCancel = null,
        )
    }

    BackHandler(enabled = page == PAGE_SETTINGS && !initialSettings) { page = PAGE_MAIN }
    BackHandler(enabled = viewerId != null && page == PAGE_MAIN) { viewerId = null }

    problem?.let { p ->
        IosAlert(
            title = "Falta proteger el teléfono",
            message = p.message,
            icon = AppIcons.Lock,
            onDismiss = { problem = null },
            actions = listOf(
                AlertAction("Ahora no") {},
                AlertAction("Abrir ajustes de seguridad", bold = true) { openSecuritySettings(context) },
            ),
        )
    }
    if (invalidated) {
        IosAlert(
            title = "La clave del teléfono cambió",
            message = "Android invalidó la clave que protegía la $VAULT_NAME (se añadió una huella nueva o se cambió el " +
                "bloqueo de pantalla). Tus documentos siguen cifrados. " +
                if (store.hasRecovery) "Ábrela con tu clave de recuperación: después quedará protegida otra vez."
                else "Sin clave de recuperación no se pueden abrir: solo queda restablecer la $VAULT_NAME (se borra todo).",
            icon = AppIcons.Warning,
            onDismiss = { invalidated = false },
            actions = listOf(AlertAction("Entendido", bold = true) {}),
        )
    }
    errorText?.let { msg ->
        IosAlert(
            title = VAULT_NAME,
            message = msg,
            onDismiss = { errorText = null },
            actions = listOf(AlertAction("Aceptar", bold = true) {}),
        )
    }
}

private const val PAGE_MAIN = "main"
private const val PAGE_SETTINGS = "settings"

// ---------------------------------------------------------------------------------------------- crear

@Composable
internal fun VaultSetupPage(onBack: () -> Unit, onCreate: (allowPin: Boolean, recoveryCode: String?) -> Unit) {
    val ui = MaterialTheme.ui
    val context = LocalContext.current
    var allowPin by rememberSaveable { mutableStateOf(true) }
    // remember (no rememberSaveable): la clave no debe ir al estado que Android guarda para restaurar la actividad. Si
    // el proceso muere antes de crear la Bóveda, se genera otra (y hay que anotarla otra vez).
    val code = remember { RecoveryKey.generate() }
    var saved by rememberSaveable { mutableStateOf(false) }
    var skipConfirm by remember { mutableStateOf(false) }
    CenteredScrollPage {
        LargeTitleHeader(title = VAULT_NAME, backLabel = "Documentos", onBack = onBack)
        Column(Modifier.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(AppIcons.Lock, contentDescription = null, tint = ui.accent, modifier = Modifier.size(52.dp))
            Spacer(Modifier.height(10.dp))
            Text(
                "Guarda aquí tu DNI, pasaporte, licencia, títulos y otros documentos esenciales. Se cifran en el teléfono " +
                    "(AES-256) y solo se abren con tu huella, tu cara o el PIN del teléfono. No salen en la lista de " +
                    "documentos, en la búsqueda ni en las copias de seguridad.",
                style = MaterialTheme.typography.bodyMedium,
                color = ui.secondaryLabel,
                textAlign = TextAlign.Center,
            )
        }
        InsetGroup(
            footer = "Sin el PIN, solo la huella o la cara abren la $VAULT_NAME (y si se registra una huella nueva hará falta " +
                "la clave de recuperación).",
        ) {
            item {
                ToggleRow(
                    "Permitir el PIN del teléfono",
                    checked = allowPin,
                    onCheckedChange = { allowPin = it },
                    icon = AppIcons.Phone,
                    iconTint = SystemBlue,
                )
            }
        }
        InsetGroup(
            header = "Clave de recuperación",
            footer = "Si Android invalida la clave de la $VAULT_NAME (huella nueva, cambio del bloqueo de pantalla) esta clave " +
                "es la ÚNICA forma de recuperar tus documentos. Anótala en papel y guárdala lejos del teléfono.",
            separatorInset = SeparatorInsetPlain,
        ) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        code,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = ui.label,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    TextLinkButton("Copiar", icon = AppIcons.Copy, onClick = { copySensitive(context, code) })
                }
            }
            // Interruptor (no CheckRow): sin marcar, la fila no parecía tocable y «Crear Bóveda» seguía bloqueado sin explicación.
            item { ToggleRow("La he guardado en un lugar seguro", checked = saved, onCheckedChange = { saved = it }) }
        }
        Column(Modifier.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PrimaryCapsuleButton(
                text = "Crear $VAULT_NAME",
                icon = AppIcons.Lock,
                enabled = saved,
                onClick = { onCreate(allowPin, code) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            TextLinkButton("Crear sin clave de recuperación", color = ui.secondaryLabel, onClick = { skipConfirm = true })
        }
    }
    if (skipConfirm) ConfirmDialog(
        title = "¿Sin clave de recuperación?",
        message = "Si Android invalida la clave de la $VAULT_NAME (por ejemplo, al registrar una huella nueva con la opción " +
            "«solo huella», o al quitar el bloqueo de pantalla) tus documentos se PERDERÁN sin remedio. Puedes crear la " +
            "clave más tarde en Ajustes › $VAULT_NAME.",
        confirmLabel = "Crear sin clave",
        destructive = true,
        icon = AppIcons.Warning,
        onConfirm = { onCreate(allowPin, null) },
        onDismiss = { skipConfirm = false },
    )
}

/** Copia al portapapeles marcándolo como sensible (Android 13+ no lo muestra en la vista previa). */
private fun copySensitive(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText("Clave de recuperación", text)
    clip.description.extras = PersistableBundle().apply {
        if (Build.VERSION.SDK_INT >= 33) putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        else putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    cm.setPrimaryClip(clip)
    Toast.makeText(context, "Copiada. Pégala en un lugar seguro y bórrala del portapapeles.", Toast.LENGTH_LONG).show()
}

// ---------------------------------------------------------------------------------------------- bloqueada

@Composable
internal fun VaultLockedPage(
    onBack: () -> Unit,
    onUnlock: () -> Unit,
    onSettings: () -> Unit,
    hasRecovery: Boolean,
    onRecovery: (String) -> Unit,
    autoPrompt: Boolean,
) {
    val ui = MaterialTheme.ui
    var askRecovery by remember { mutableStateOf(false) }
    // Pide la huella nada más entrar (una vez por visita).
    LaunchedEffect(Unit) { if (autoPrompt) onUnlock() }
    val compact = windowSize().isCompactHeight
    CenteredScrollPage(verticalArrangement = Arrangement.Top) {
        LargeTitleHeader(
            title = VAULT_NAME,
            backLabel = "Documentos",
            onBack = onBack,
            actions = { IconCircleButton(AppIcons.Settings, contentDescription = "Ajustes de la $VAULT_NAME", onClick = onSettings) },
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 32.dp, end = 32.dp, top = if (compact) 8.dp else 72.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(AppIcons.Lock, contentDescription = null, tint = ui.accent, modifier = Modifier.size(if (compact) 40.dp else 64.dp))
            Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
            Text("$VAULT_NAME bloqueada", style = MaterialTheme.typography.titleLarge, color = ui.label)
            Spacer(Modifier.height(6.dp))
            Text(
                "Tus documentos esenciales están cifrados. Ábrela con tu huella, tu cara o el PIN del teléfono.",
                style = MaterialTheme.typography.bodyMedium,
                color = ui.secondaryLabel,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            PrimaryCapsuleButton(text = "Desbloquear", icon = AppIcons.Lock, onClick = onUnlock)
            if (hasRecovery) {
                Spacer(Modifier.height(8.dp))
                TextLinkButton("Usar la clave de recuperación", onClick = { askRecovery = true })
            }
        }
    }
    if (askRecovery) RecoveryInputDialog(onDismiss = { askRecovery = false }, onConfirm = onRecovery)
}

@Composable
private fun RecoveryInputDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue("")) }
    val valid = RecoveryKey.normalize(value.text) != null
    IosAlert(
        title = "Clave de recuperación",
        message = "Escribe la clave de 24 caracteres que guardaste al crear la $VAULT_NAME.",
        onDismiss = onDismiss,
        actions = listOf(
            AlertAction("Cancelar") {},
            AlertAction("Abrir", bold = true, enabled = valid) { onConfirm(value.text) },
        ),
    ) {
        IosTextField(
            value = value,
            onValueChange = { value = it },
            placeholder = "XXXX-XXXX-XXXX-XXXX-XXXX-XXXX",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------- lista

@Composable
internal fun VaultListPage(
    container: AppContainer,
    items: List<VaultItem>,
    images: VaultImages,
    actions: VaultItemActionState,
    needsRewrap: Boolean,
    onRewrap: () -> Unit,
    onBack: () -> Unit,
    onLock: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (VaultItem) -> Unit,
    onScan: (ScanMode) -> Unit,
) {
    val ui = MaterialTheme.ui
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val counts = remember(items) { items.groupingBy { it.category }.eachCount() }
    val shown = remember(items, category) {
        items.filter { category == null || it.category == category }.sortedByDescending { it.updatedAt }
    }
    val win = windowSize()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val (safeL, safeR) = safeHorizontalInsets()
        // Cuadrícula adaptativa centrada (2 columnas en móvil, más en horizontal / tablet) con márgenes seguros.
        val side = centeredSidePadding(maxWidth - safeL - safeR, GridMaxWidth, 20.dp)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (win.isExpandedWidth) com.scannerpromax.ui.components.DocumentCellMinExpanded else DocumentCellMin - 8.dp),
            contentPadding = PaddingValues(
                start = side + safeL,
                end = side + safeR,
                top = statusTop,
                bottom = FloatingBarContentPadding + navBottom,
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                LargeTitleHeader(
                    title = VAULT_NAME,
                    backLabel = "Documentos",
                    onBack = onBack,
                    horizontalPadding = 0.dp,
                    titleStyle = if (win.isCompactHeight) MaterialTheme.typography.titleLarge else MaterialTheme.typography.displaySmall,
                    subtitle = "Cifrada · " + if (items.size == 1) "1 documento" else "${items.size} documentos",
                    actions = {
                        IconCircleButton(AppIcons.Lock, contentDescription = "Bloquear", onClick = onLock)
                        Spacer(Modifier.size(10.dp))
                        IconCircleButton(AppIcons.Settings, contentDescription = "Ajustes de la $VAULT_NAME", onClick = onSettings)
                    },
                )
            }
            // Abierta con la clave de recuperación: aviso dentro de la lista (antes tapaba la cabecera), pulsable.
            if (needsRewrap) item(key = "rewrap", span = { GridItemSpan(maxLineSpan) }) {
                RewrapBanner(onClick = onRewrap)
            }
            item(key = "chips", span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "all") { PillChip("Todas", category == null, onClick = { category = null }) }
                    VaultCategory.entries.forEach { c ->
                        item(key = c.key) {
                            val n = counts[c.key] ?: 0
                            PillChip(if (n > 0) "${c.label} · $n" else c.label, category == c.key, onClick = {
                                category = if (category == c.key) null else c.key
                            })
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(top = 48.dp, start = 12.dp, end = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(AppIcons.Shield, contentDescription = null, tint = ui.tertiaryLabel, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (items.isEmpty()) "$VAULT_NAME vacía" else "Nada en esta categoría",
                            style = MaterialTheme.typography.titleLarge, color = ui.label,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (items.isEmpty()) "Pulsa «Escanear DNI» o «Escanear», o usa «Mover a la $VAULT_NAME» en el menú de un documento."
                            else "Elige «Todas» o cambia la categoría de un documento desde su menú •••.",
                            style = MaterialTheme.typography.bodyMedium, color = ui.secondaryLabel, textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                items(shown, key = { it.id }, contentType = { "vaultCard" }) { item ->
                    VaultCard(
                        item = item,
                        thumb = { mod -> VaultThumb(container, item, images, mod) },
                        onClick = { onOpen(item) },
                        menu = actions.menuFor(item) { onOpen(item) },
                    )
                }
            }
        }

        FloatingBar(Modifier.align(Alignment.BottomCenter), fadeHeight = if (win.isCompactHeight) 96.dp else 150.dp) {
            PrimaryCapsuleButton(
                text = "Escanear DNI", icon = AppIcons.Scan, onClick = { onScan(ScanMode.ID_CARD) }, compact = true, tonal = true,
                modifier = Modifier.weight(1f, fill = false),
            )
            PrimaryCapsuleButton(
                text = "Escanear", icon = AppIcons.Scan, onClick = { onScan(ScanMode.DOCUMENT) }, compact = true,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** Aviso «abierta con la clave de recuperación»: naranja claro con texto oscuro (contraste ≥ 4,5:1), lleva a Ajustes. */
@Composable
private fun RewrapBanner(onClick: () -> Unit) {
    val ui = MaterialTheme.ui
    val fg = if (ui.isDark) Color(0xFFFFD60A) else Color(0xFF8A4B00)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SystemOrange.copy(alpha = if (ui.isDark) 0.22f else 0.16f))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Warning, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.size(10.dp))
        Text(
            "Abierta con la clave de recuperación: toca para volver a protegerla con tu huella o PIN.",
            style = MaterialTheme.typography.bodySmall,
            color = if (ui.isDark) Color.White else Color(0xFF3D2200),
            modifier = Modifier.weight(1f),
        )
        Icon(AppIcons.Chevron, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun VaultCard(
    item: VaultItem,
    thumb: @Composable (Modifier) -> Unit,
    onClick: () -> Unit,
    menu: List<List<MoreMenuItem>>,
) {
    val ui = MaterialTheme.ui
    var open by remember { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val meta = VaultCategory.of(item.category).label + " · " + if (item.pages.size == 1) "1 página" else "${item.pages.size} páginas"
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .clip(RoundedCornerShape(12.dp))
                .background(ui.card)
                .combinedClickable(
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClickLabel = "Ver",
                    onLongClickLabel = "Más opciones",
                    onLongClick = {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        open = true
                    },
                    onClick = onClick,
                )
                // TalkBack: «DNI de Ana, DNI · 2 páginas, botón»
                .semantics { contentDescription = "${item.title}, $meta" },
        ) {
            thumb(Modifier.fillMaxSize())
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clearAndSetSemantics { }) {
                Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = ui.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta, style = MaterialTheme.typography.bodySmall, color = ui.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box {
                CompactMoreButton(contentDescription = "Opciones de ${item.title}", onClick = { open = true })
                MoreMenu(expanded = open, onDismissRequest = { open = false }, groups = menu)
            }
        }
    }
}

/** Miniatura descifrada EN MEMORIA (nunca se escribe en disco) con caché acotada que se vacía al bloquear. */
@Composable
private fun VaultThumb(container: AppContainer, item: VaultItem, images: VaultImages, modifier: Modifier) {
    val first = item.pages.firstOrNull()
    val rel = first?.thumb ?: first?.image
    val bmp by produceState(images.get(item.id, rel, VAULT_THUMB_PX), item.id, rel) {
        if (rel != null && value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { images.load(item.id, rel, VAULT_THUMB_PX) { container.vault.store.readBytes(item.id, rel) } }.getOrNull()
            }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(AppIcons.Lock, contentDescription = null, tint = MaterialTheme.ui.tertiaryLabel, modifier = Modifier.size(28.dp))
    }
}

// ---------------------------------------------------------------------------------------------- ajustes

@Composable
private fun VaultSettingsPage(
    container: AppContainer,
    onBack: () -> Unit,
    backLabel: String,
    runBusy: (String, suspend ((Float) -> Unit) -> Unit) -> Unit,
    snackbar: SnackbarHostState,
) {
    val vault = container.vault
    val store = vault.store
    val context = LocalContext.current
    val state by store.state.collectAsStateWithLifecycle()
    var config by remember { mutableStateOf(store.config()) }
    var pickTimeout by remember { mutableStateOf(false) }
    var recoveryMenu by remember { mutableStateOf(false) }
    var newCode by remember { mutableStateOf<String?>(null) }
    var removeRecovery by remember { mutableStateOf(false) }
    var reset1 by remember { mutableStateOf(false) }
    var reset2 by remember { mutableStateOf(false) }
    var needUnlock by remember { mutableStateOf(false) }
    var hasRecovery by remember(state) { mutableStateOf(store.hasRecovery) }
    val created = state != VaultState.NOT_CREATED
    val unlocked = state == VaultState.UNLOCKED

    CenteredScrollPage {
        LargeTitleHeader(title = VAULT_NAME, backLabel = backLabel, onBack = onBack)
        InsetGroup(
            header = "Bloqueo",
            footer = "La $VAULT_NAME se bloquea siempre al salir de la app. «Inmediato» la bloquea también al volver a " +
                "Documentos y tras 30 s sin tocar la pantalla.",
        ) {
            item {
                NavigationRow(
                    "Bloqueo automático",
                    icon = AppIcons.Lock,
                    iconTint = SystemOrange,
                    value = config.timeout.label,
                    onClick = { pickTimeout = true },
                )
            }
        }
        InsetGroup(
            header = "Desbloqueo",
            footer = if (config.allowDeviceCredential) {
                "Se abre con la huella, la cara o el PIN/patrón del teléfono."
            } else {
                "Solo la huella o la cara (clase fuerte) la abren. Si registras una huella nueva, Android invalida la clave: " +
                    "hará falta la clave de recuperación."
            },
        ) {
            item {
                ToggleRow(
                    "Permitir el PIN del teléfono",
                    checked = config.allowDeviceCredential,
                    onCheckedChange = { v ->
                        if (!created) {
                            config = config.copy(allowDeviceCredential = v)
                            store.saveConfig(config)
                        } else if (!unlocked) {
                            needUnlock = true
                        } else {
                            runBusy("Protegiendo la $VAULT_NAME…") {
                                val act = context.findFragmentActivity() ?: throw IllegalStateException("Sin actividad")
                                rewrapVault(act, vault, v)
                                config = store.config()
                                snackbar.showSnackbar(if (v) "PIN del teléfono permitido" else "Solo huella o cara")
                            }
                        }
                    },
                    icon = AppIcons.Phone,
                    iconTint = SystemBlue,
                )
            }
            if (created && store.needsRewrap && unlocked) item {
                NavigationRow(
                    "Volver a proteger con este teléfono",
                    icon = AppIcons.Shield,
                    iconTint = SystemOrange,
                    onClick = {
                        runBusy("Protegiendo la $VAULT_NAME…") {
                            val act = context.findFragmentActivity() ?: throw IllegalStateException("Sin actividad")
                            rewrapVault(act, vault, config.allowDeviceCredential)
                            snackbar.showSnackbar("$VAULT_NAME protegida")
                        }
                    },
                )
            }
        }
        if (created) InsetGroup(
            header = "Recuperación",
            footer = "La clave de recuperación abre la $VAULT_NAME si Android invalida su clave (huella nueva, cambio del " +
                "bloqueo de pantalla). Sin ella, en ese caso los documentos se pierden.",
        ) {
            item {
                NavigationRow(
                    "Clave de recuperación",
                    icon = AppIcons.Shield,
                    iconTint = SystemGreen,
                    value = if (hasRecovery) "Activada" else "Sin clave",
                    onClick = { if (unlocked) recoveryMenu = true else needUnlock = true },
                )
            }
        }
        InsetGroup(header = "Protección", separatorInset = SeparatorInsetPlain) {
            item { InfoRow("Cifrado", "AES-256-GCM") }
            item { InfoRow("Clave", "Android Keystore (hardware)") }
            item { InfoRow("Copias de seguridad", "Excluida") }
        }
        if (created) InsetGroup(footer = "Borra la $VAULT_NAME y TODOS sus documentos de forma permanente.") {
            item {
                NavigationRow(
                    "Restablecer $VAULT_NAME (borra todo)",
                    icon = AppIcons.Trash,
                    iconTint = MaterialTheme.ui.red,
                    onClick = { reset1 = true },
                )
            }
        }
    }

    if (pickTimeout) OptionsSheet(
        title = "Bloqueo automático",
        options = VaultLockTimeout.entries.toList(),
        selected = config.timeout,
        label = { it.label },
        description = {
            when (it) {
                VaultLockTimeout.INMEDIATO -> "Al salir de la $VAULT_NAME o tras 30 s sin usarla"
                VaultLockTimeout.UN_MINUTO -> "Tras 1 minuto sin usarla"
                VaultLockTimeout.CINCO_MINUTOS -> "Tras 5 minutos sin usarla"
            }
        },
        onSelect = { t ->
            config = config.copy(lockTimeout = t.name)
            store.saveConfig(config)
        },
        onDismiss = { pickTimeout = false },
    )
    if (needUnlock) IosAlert(
        title = "$VAULT_NAME bloqueada",
        message = "Desbloquéala primero para cambiar este ajuste.",
        onDismiss = { needUnlock = false },
        actions = listOf(
            AlertAction("Cancelar") {},
            AlertAction("Desbloquear", bold = true) {
                runBusy("Abriendo…") {
                    val act = context.findFragmentActivity() ?: throw IllegalStateException("Sin actividad")
                    unlockVault(act, vault)
                }
            },
        ),
    )
    if (recoveryMenu) IosAlert(
        title = "Clave de recuperación",
        message = if (hasRecovery) "Puedes crear una clave nueva (la anterior dejará de servir) o quitarla." else "Crea una clave para no perder tus documentos.",
        onDismiss = { recoveryMenu = false },
        actions = listOfNotNull(
            AlertAction(if (hasRecovery) "Crear una clave nueva" else "Crear clave", bold = true) { newCode = RecoveryKey.generate() },
            if (hasRecovery) AlertAction("Quitar la clave", destructive = true) { removeRecovery = true } else null,
            AlertAction("Cancelar") {},
        ),
    )
    newCode?.let { code ->
        IosAlert(
            title = "Tu clave de recuperación",
            message = "Anótala en papel y guárdala lejos del teléfono. No se volverá a mostrar.",
            onDismiss = { newCode = null },
            dismissOnClickOutside = false,
            actions = listOf(
                AlertAction("Cancelar") {},
                AlertAction("La he guardado", bold = true) {
                    runBusy("Guardando la clave…") {
                        withContext(Dispatchers.IO) { store.setRecovery(code) }
                        hasRecovery = true
                        snackbar.showSnackbar("Clave de recuperación guardada")
                    }
                },
            ),
        ) {
            Text(
                code,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = MaterialTheme.ui.label,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            TextLinkButton(
                "Copiar",
                icon = AppIcons.Copy,
                onClick = { copySensitive(context, code) },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
    if (removeRecovery) ConfirmDialog(
        title = "¿Quitar la clave de recuperación?",
        message = "Si Android invalida la clave de la $VAULT_NAME, tus documentos se perderán.",
        confirmLabel = "Quitar",
        destructive = true,
        icon = AppIcons.Warning,
        onConfirm = {
            runBusy("Guardando…") {
                withContext(Dispatchers.IO) { store.setRecovery(null) }
                hasRecovery = false
            }
        },
        onDismiss = { removeRecovery = false },
    )
    if (reset1) ConfirmDialog(
        title = "¿Restablecer la $VAULT_NAME?",
        message = "Se borrarán TODOS los documentos de la $VAULT_NAME y sus claves. No se puede deshacer.",
        confirmLabel = "Continuar",
        destructive = true,
        icon = AppIcons.Warning,
        onConfirm = {
            // Con la clave aún válida, borrar exige la huella/PIN (quien coge el móvil desbloqueado no puede vaciarla).
            // Si la clave se invalidó o el teléfono ya no tiene bloqueo seguro, no hay forma de autenticar: se permite.
            runBusy("Comprobando tu identidad…") {
                val act = context.findFragmentActivity() ?: throw IllegalStateException("Sin actividad")
                try {
                    unlockVault(act, vault)
                } catch (_: VaultKeyInvalidatedException) {
                } catch (_: VaultSetupProblem) {
                }
                reset2 = true
            }
        },
        onDismiss = { reset1 = false },
    )
    if (reset2) {
        var typed by remember { mutableStateOf(TextFieldValue("")) }
        IosAlert(
            title = "Confirmación final",
            message = "Escribe BORRAR para eliminar la $VAULT_NAME entera.",
            icon = AppIcons.Trash,
            iconTint = MaterialTheme.ui.red,
            onDismiss = { reset2 = false },
            actions = listOf(
                AlertAction("Cancelar") {},
                AlertAction("Borrar todo", destructive = true, enabled = typed.text.trim().equals("BORRAR", ignoreCase = true)) {
                    runBusy("Borrando la $VAULT_NAME…") {
                        withContext(Dispatchers.IO) { vault.reset() }
                        config = store.config()
                        snackbar.showSnackbar("$VAULT_NAME borrada")
                    }
                },
            ),
        ) {
            IosTextField(
                value = typed,
                onValueChange = { typed = it },
                placeholder = "BORRAR",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}
