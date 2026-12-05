package com.scannerpromax.ui.vault

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.PersistableBundle
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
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
import com.scannerpromax.ui.components.CheckRow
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
                block { p -> busyProgress = p }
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
            )
            else -> VaultListPage(
                container = container,
                items = items,
                images = images,
                snackbar = snackbar,
                onBack = onBack,
                onLock = { vault.lock() },
                onSettings = { page = PAGE_SETTINGS },
                onOpen = { viewerId = it.id },
                onScan = { mode ->
                    runBusy("Preparando el escáner…") {
                        val id = vault.newScanDocument(mode)
                        onScan(mode, id)
                    }
                },
                runBusy = ::runBusy,
            )
        }

        if (store.needsRewrap && state == VaultState.UNLOCKED && page == PAGE_MAIN && viewing == null) {
            Text(
                "Abierta con la clave de recuperación: vuelve a protegerla en Ajustes › $VAULT_NAME.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 4.dp, start = 20.dp, end = 20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SystemOrange)
                    .clickable { page = PAGE_SETTINGS }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp))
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
private fun VaultSetupPage(onBack: () -> Unit, onCreate: (allowPin: Boolean, recoveryCode: String?) -> Unit) {
    val ui = MaterialTheme.ui
    val context = LocalContext.current
    var allowPin by rememberSaveable { mutableStateOf(true) }
    val code = rememberSaveable { RecoveryKey.generate() }
    var saved by rememberSaveable { mutableStateOf(false) }
    var skipConfirm by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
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
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Copiar",
                        color = ui.accent,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { copySensitive(context, code) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            item { CheckRow(title = "La he guardado en un lugar seguro", selected = saved, onClick = { saved = !saved }) }
        }
        Column(Modifier.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PrimaryCapsuleButton(
                text = "Crear $VAULT_NAME",
                icon = AppIcons.Lock,
                enabled = saved,
                onClick = { onCreate(allowPin, code) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Crear sin clave de recuperación",
                color = ui.secondaryLabel,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { skipConfirm = true }
                    .padding(8.dp),
            )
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
private fun VaultLockedPage(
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
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LargeTitleHeader(
            title = VAULT_NAME,
            backLabel = "Documentos",
            onBack = onBack,
            actions = { IconCircleButton(AppIcons.Settings, contentDescription = "Ajustes de la $VAULT_NAME", onClick = onSettings) },
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(AppIcons.Lock, contentDescription = null, tint = ui.accent, modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(16.dp))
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
                Spacer(Modifier.height(14.dp))
                Text(
                    "Usar la clave de recuperación",
                    color = ui.accent,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { askRecovery = true }
                        .padding(8.dp),
                )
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
private fun VaultListPage(
    container: AppContainer,
    items: List<VaultItem>,
    images: VaultImages,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onLock: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (VaultItem) -> Unit,
    onScan: (ScanMode) -> Unit,
    runBusy: (String, suspend ((Float) -> Unit) -> Unit) -> Unit,
) {
    val ui = MaterialTheme.ui
    val context = LocalContext.current
    val vault = container.vault
    var menuOpen by remember { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<VaultItem?>(null) }
    var categoryTarget by remember { mutableStateOf<VaultItem?>(null) }
    var shareTarget by remember { mutableStateOf<VaultItem?>(null) }
    var exportTarget by remember { mutableStateOf<VaultItem?>(null) }
    var restoreTarget by remember { mutableStateOf<VaultItem?>(null) }
    var deleteTarget by remember { mutableStateOf<VaultItem?>(null) }
    var pendingExport by remember { mutableStateOf<File?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        vault.externalPickerOpen = false
        val pdf = pendingExport
        pendingExport = null
        if (pdf == null) return@rememberLauncherForActivityResult
        if (uri == null) {
            com.scannerpromax.vault.SecureDelete.wipe(pdf)
            return@rememberLauncherForActivityResult
        }
        runBusy("Guardando PDF…") {
            withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out -> pdf.inputStream().use { it.copyTo(out) } }
                        ?: throw java.io.IOException("No se pudo escribir el archivo")
                } finally {
                    com.scannerpromax.vault.SecureDelete.wipe(pdf)
                }
            }
            snackbar.showSnackbar("PDF exportado (sin cifrar)")
        }
    }

    val counts = remember(items) { items.groupingBy { it.category }.eachCount() }
    val shown = remember(items, category) {
        items.filter { category == null || it.category == category }.sortedByDescending { it.updatedAt }
    }

    Box(Modifier.fillMaxSize()) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = statusTop, bottom = FloatingBarContentPadding + navBottom),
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
                    subtitle = "Cifrada · " + if (items.size == 1) "1 documento" else "${items.size} documentos",
                    actions = {
                        IconCircleButton(AppIcons.Lock, contentDescription = "Bloquear", onClick = onLock)
                        Spacer(Modifier.size(10.dp))
                        Box {
                            IconCircleButton(AppIcons.More, contentDescription = "Más opciones", onClick = { menuOpen = true })
                            MoreMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                                groups = listOf(
                                    listOf(
                                        MoreMenuItem("Escanear DNI", AppIcons.Scan) { onScan(ScanMode.ID_CARD) },
                                        MoreMenuItem("Escanear documento", AppIcons.Scan) { onScan(ScanMode.DOCUMENT) },
                                    ),
                                    listOf(
                                        MoreMenuItem("Bloquear", AppIcons.Lock, onClick = onLock),
                                        MoreMenuItem("Ajustes de la $VAULT_NAME", AppIcons.Settings, onClick = onSettings),
                                    ),
                                ),
                            )
                        }
                    },
                )
            }
            item(key = "chips", span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Chip("Todas", category == null) { category = null } }
                    VaultCategory.entries.forEach { c ->
                        item(key = c.key) {
                            val n = counts[c.key] ?: 0
                            Chip(if (n > 0) "${c.label} · $n" else c.label, category == c.key) {
                                category = if (category == c.key) null else c.key
                            }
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
                            "Pulsa «Escanear DNI» o «Escanear», o usa «Mover a la $VAULT_NAME» en el menú de un documento.",
                            style = MaterialTheme.typography.bodyMedium, color = ui.secondaryLabel, textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                items(shown, key = { it.id }) { item ->
                    VaultCard(
                        item = item,
                        thumb = { mod -> VaultThumb(container, item, images, mod) },
                        onClick = { onOpen(item) },
                        menu = listOf(
                            listOf(
                                MoreMenuItem("Ver", AppIcons.Document) { onOpen(item) },
                                MoreMenuItem("Renombrar", AppIcons.Rename) { renameTarget = item },
                                MoreMenuItem("Categoría", AppIcons.Folder) { categoryTarget = item },
                            ),
                            listOf(
                                MoreMenuItem("Compartir PDF", AppIcons.Share) { shareTarget = item },
                                MoreMenuItem("Exportar PDF", AppIcons.Export) { exportTarget = item },
                                MoreMenuItem("Sacar de la $VAULT_NAME", AppIcons.Folder) { restoreTarget = item },
                            ),
                            listOf(MoreMenuItem("Eliminar", AppIcons.Trash, destructive = true) { deleteTarget = item }),
                        ),
                    )
                }
            }
        }

        FloatingBar(Modifier.align(Alignment.BottomCenter)) {
            PrimaryCapsuleButton(
                text = "Escanear DNI", icon = AppIcons.Scan, onClick = { onScan(ScanMode.ID_CARD) }, compact = true, tonal = true,
                modifier = Modifier.weight(1f, fill = false),
            )
            PrimaryCapsuleButton(
                text = "Escanear", icon = AppIcons.Scan, onClick = { onScan(ScanMode.DOCUMENT) }, compact = true,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        MenuScrim(visible = menuOpen)
    }

    renameTarget?.let { item ->
        RenameDialog(
            initial = item.title,
            onConfirm = { name -> runBusy("Guardando…") { withContext(Dispatchers.IO) { vault.store.rename(item.id, name) } } },
            onDismiss = { renameTarget = null },
        )
    }
    categoryTarget?.let { item ->
        OptionsSheet(
            title = "Categoría",
            options = VaultCategory.entries.toList(),
            selected = VaultCategory.of(item.category),
            label = { it.label },
            onSelect = { c -> runBusy("Guardando…") { withContext(Dispatchers.IO) { vault.store.setCategory(item.id, c) } } },
            onDismiss = { categoryTarget = null },
        )
    }
    shareTarget?.let { item ->
        ConfirmDialog(
            title = "¿Compartir sin cifrar?",
            message = "Se creará una copia en PDF SIN cifrar de «${item.title}» para la app que elijas. Esa app (y quien " +
                "reciba el archivo) podrá guardarla y verla sin tu huella.",
            confirmLabel = "Compartir",
            icon = AppIcons.Share,
            onConfirm = {
                runBusy("Generando PDF…") { progress ->
                    val pdf = buildVaultPdf(container, item, progress)
                    vault.markSharing()
                    val intent = container.imageExporter.shareChooser(listOf(pdf), "application/pdf", "Compartir PDF")
                    try {
                        context.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        snackbar.showSnackbar("No hay apps para compartir")
                    }
                }
            },
            onDismiss = { shareTarget = null },
        )
    }
    exportTarget?.let { item ->
        ConfirmDialog(
            title = "¿Exportar sin cifrar?",
            message = "El PDF de «${item.title}» se guardará SIN cifrar donde elijas (Descargas, Drive…). Cualquiera con " +
                "acceso a esa carpeta podrá abrirlo.",
            confirmLabel = "Exportar",
            icon = AppIcons.Export,
            onConfirm = {
                runBusy("Generando PDF…") { progress ->
                    val pdf = buildVaultPdf(container, item, progress)
                    pendingExport = pdf
                    vault.externalPickerOpen = true
                    try {
                        saveLauncher.launch(safeFileName(item.title) + ".pdf")
                    } catch (_: ActivityNotFoundException) {
                        vault.externalPickerOpen = false
                        pendingExport = null
                        com.scannerpromax.vault.SecureDelete.wipe(pdf)
                        snackbar.showSnackbar("No hay un selector de archivos disponible")
                    }
                }
            },
            onDismiss = { exportTarget = null },
        )
    }
    restoreTarget?.let { item ->
        ConfirmDialog(
            title = "¿Sacar de la $VAULT_NAME?",
            message = "«${item.title}» volverá a la lista de documentos SIN cifrar: saldrá en la búsqueda y se podrá abrir sin tu huella.",
            confirmLabel = "Sacar",
            icon = AppIcons.Folder,
            onConfirm = {
                runBusy("Descifrando…") {
                    vault.restore(item.id)
                    snackbar.showSnackbar("Documento devuelto a la lista")
                }
            },
            onDismiss = { restoreTarget = null },
        )
    }
    deleteTarget?.let { item ->
        ConfirmDialog(
            title = "¿Eliminar de la $VAULT_NAME?",
            message = "Se borrará «${item.title}» con sus ${item.pages.size} página(s). Esta acción no se puede deshacer.",
            confirmLabel = "Eliminar",
            destructive = true,
            icon = AppIcons.Trash,
            onConfirm = {
                runBusy("Eliminando…") {
                    withContext(Dispatchers.IO) { vault.store.delete(item.id) }
                    snackbar.showSnackbar("Documento eliminado")
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val ui = MaterialTheme.ui
    Text(
        label,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) ui.onAccent else ui.label,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) ui.accent else ui.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@Composable
private fun VaultCard(
    item: VaultItem,
    thumb: @Composable (Modifier) -> Unit,
    onClick: () -> Unit,
    menu: List<List<MoreMenuItem>>,
) {
    val ui = MaterialTheme.ui
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .clip(RoundedCornerShape(12.dp))
                .background(ui.card)
                .clickable(onClick = onClick),
        ) {
            thumb(Modifier.fillMaxSize())
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = ui.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    VaultCategory.of(item.category).label + " · " + if (item.pages.size == 1) "1 página" else "${item.pages.size} páginas",
                    style = MaterialTheme.typography.bodySmall, color = ui.secondaryLabel, maxLines = 1,
                )
            }
            Box {
                IconCircleButton(AppIcons.More, contentDescription = "Opciones de ${item.title}", onClick = { open = true }, size = 32.dp, iconSize = 18.dp, elevation = 0.dp)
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
    val bmp by produceState(images.get(item.id, rel, THUMB_PX), item.id, rel) {
        if (rel != null && value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { images.load(item.id, rel, THUMB_PX) { container.vault.store.readBytes(item.id, rel) } }.getOrNull()
            }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(AppIcons.Lock, contentDescription = null, tint = MaterialTheme.ui.tertiaryLabel, modifier = Modifier.size(28.dp))
    }
}

private const val THUMB_PX = 480
private const val PAGE_PX = 2400

/** Imágenes descifradas en memoria (miniaturas y páginas del visor). */
class VaultImages {
    private val cache = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    fun get(itemId: String, rel: String?, maxSide: Int): ImageBitmap? = rel?.let { cache.get("$itemId/$it@$maxSide") }

    fun load(itemId: String, rel: String, maxSide: Int, bytes: () -> ByteArray): ImageBitmap? {
        cache.get("$itemId/$rel@$maxSide")?.let { return it }
        val data = bytes()
        try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, o)
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val bmp = BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
            return bmp.asImageBitmap().also { cache.put("$itemId/$rel@$maxSide", it) }
        } finally {
            data.fill(0)
        }
    }

    fun clear() = cache.evictAll()
}

// ---------------------------------------------------------------------------------------------- visor

@Composable
private fun VaultViewer(container: AppContainer, item: VaultItem, images: VaultImages, onBack: () -> Unit) {
    val ui = MaterialTheme.ui
    val pager = rememberPagerState { item.pages.size }
    Column(
        Modifier
            .fillMaxSize()
            .background(if (ui.isDark) Color.Black else ui.groupedBackground)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LargeTitleHeader(
            title = item.title,
            backLabel = VAULT_NAME,
            onBack = onBack,
            subtitle = if (item.pages.isEmpty()) null else "Página ${pager.currentPage + 1} de ${item.pages.size}",
            titleStyle = MaterialTheme.typography.titleLarge,
        )
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), key = { it }) { index ->
            val rel = item.pages[index].image
            val bmp by produceState(images.get(item.id, rel, PAGE_PX), item.id, rel) {
                if (value == null) value = withContext(Dispatchers.IO) {
                    runCatching { images.load(item.id, rel, PAGE_PX) { container.vault.store.readBytes(item.id, rel) } }.getOrNull()
                }
            }
            ZoomableImage(bmp)
        }
    }
}

@Composable
private fun ZoomableImage(bmp: ImageBitmap?) {
    var scale by remember { mutableFloatStateOf(1f) }
    var ox by remember { mutableFloatStateOf(0f) }
    var oy by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .fillMaxSize()
            .padding(12.dp)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    if (scale == 1f) { ox = 0f; oy = 0f } else { ox += pan.x; oy += pan.y }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (bmp == null) {
            Text("Descifrando…", color = MaterialTheme.ui.secondaryLabel)
        } else {
            Image(
                bmp,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = ox; translationY = oy },
            )
        }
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

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable { copySensitive(context, code) },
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
        onConfirm = { reset2 = true },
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
