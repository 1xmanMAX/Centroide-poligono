package com.scannerpromax.ui.vault

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.scannerpromax.di.AppContainer
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.components.ConfirmDialog
import com.scannerpromax.ui.components.MoreMenuItem
import com.scannerpromax.ui.components.OptionsSheet
import com.scannerpromax.ui.components.RenameDialog
import com.scannerpromax.ui.components.safeFileName
import com.scannerpromax.vault.VaultCategory
import com.scannerpromax.vault.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Acciones sobre un documento de la Bóveda (las mismas desde el menú de la tarjeta y desde el visor): qué diálogo está
 * abierto. Los diálogos los dibuja [VaultItemDialogs] una sola vez en la raíz de la Bóveda.
 */
@Stable
internal class VaultItemActionState {
    var rename by mutableStateOf<VaultItem?>(null)
    var category by mutableStateOf<VaultItem?>(null)
    var share by mutableStateOf<VaultItem?>(null)
    var export by mutableStateOf<VaultItem?>(null)
    var restore by mutableStateOf<VaultItem?>(null)
    var delete by mutableStateOf<VaultItem?>(null)

    /** Menú ••• de un documento. [onOpen] = «Ver» (null en el propio visor). */
    fun menuFor(item: VaultItem, onOpen: (() -> Unit)?): List<List<MoreMenuItem>> = listOf(
        listOfNotNull(
            onOpen?.let { MoreMenuItem("Ver", AppIcons.Document, onClick = it) },
            MoreMenuItem("Renombrar", AppIcons.Rename) { rename = item },
            MoreMenuItem("Categoría", AppIcons.Folder) { category = item },
        ),
        listOf(
            MoreMenuItem("Compartir PDF", AppIcons.Share, enabled = item.pages.isNotEmpty()) { share = item },
            MoreMenuItem("Exportar PDF", AppIcons.Export, enabled = item.pages.isNotEmpty()) { export = item },
            MoreMenuItem("Sacar de la $VAULT_NAME", AppIcons.Unlock) { restore = item },
        ),
        listOf(MoreMenuItem("Eliminar", AppIcons.Trash, destructive = true) { delete = item }),
    )
}

/**
 * Diálogos de las acciones de un documento de la Bóveda. [onRemoved] = el documento dejó de estar en la Bóveda
 * (eliminado o sacado): el visor se cierra.
 */
@Composable
internal fun VaultItemDialogs(
    container: AppContainer,
    state: VaultItemActionState,
    snackbar: SnackbarHostState,
    runBusy: (String, suspend ((Float) -> Unit) -> Unit) -> Unit,
    onRemoved: (String) -> Unit,
) {
    val context = LocalContext.current
    val vault = container.vault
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

    state.rename?.let { item ->
        RenameDialog(
            initial = item.title,
            onConfirm = { name -> runBusy("Guardando…") { withContext(Dispatchers.IO) { vault.store.rename(item.id, name) } } },
            onDismiss = { state.rename = null },
        )
    }
    state.category?.let { item ->
        OptionsSheet(
            title = "Categoría",
            options = VaultCategory.entries.toList(),
            selected = VaultCategory.of(item.category),
            label = { it.label },
            onSelect = { c -> runBusy("Guardando…") { withContext(Dispatchers.IO) { vault.store.setCategory(item.id, c) } } },
            onDismiss = { state.category = null },
        )
    }
    state.share?.let { item ->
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
            onDismiss = { state.share = null },
        )
    }
    state.export?.let { item ->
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
            onDismiss = { state.export = null },
        )
    }
    state.restore?.let { item ->
        ConfirmDialog(
            title = "¿Sacar de la $VAULT_NAME?",
            message = "«${item.title}» volverá a la lista de documentos SIN cifrar: saldrá en la búsqueda y se podrá abrir sin tu huella.",
            confirmLabel = "Sacar",
            icon = AppIcons.Unlock,
            onConfirm = {
                runBusy("Descifrando…") {
                    vault.restore(item.id)
                    onRemoved(item.id)
                    snackbar.showSnackbar("Documento devuelto a la lista")
                }
            },
            onDismiss = { state.restore = null },
        )
    }
    state.delete?.let { item ->
        ConfirmDialog(
            title = "¿Eliminar de la $VAULT_NAME?",
            message = "Se borrará «${item.title}» con sus ${item.pages.size} página(s). Esta acción no se puede deshacer.",
            confirmLabel = "Eliminar",
            destructive = true,
            icon = AppIcons.Trash,
            onConfirm = {
                runBusy("Eliminando…") {
                    withContext(Dispatchers.IO) { vault.store.delete(item.id) }
                    onRemoved(item.id)
                    snackbar.showSnackbar("Documento eliminado")
                }
            },
            onDismiss = { state.delete = null },
        )
    }
}
