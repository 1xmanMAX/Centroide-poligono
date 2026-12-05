package com.scannerpromax.ui.geo

import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.scannerpromax.di.AppContainer
import com.scannerpromax.geo.FaseIncidencia
import com.scannerpromax.ui.navigation.Routes

/**
 * Pantallas de «Foto GPS»: elegir proyecto → cámara (lote de fotos, Normal/Problema) → formulario del lote; proyectos,
 * galería del proyecto, foto, incidencias y datos del proyecto.
 */
fun NavGraphBuilder.geoGraph(container: AppContainer, nav: NavHostController) {
    val pidArg = navArgument("pid") { type = NavType.StringType }
    composable(Routes.GEO) { entry ->
        GeoProjectsScreen(
            container = container,
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
            onOpen = { pid -> entry.ifActive(nav) { nav.navigate(Routes.geoProject(pid)) } },
            onEdit = { pid -> entry.ifActive(nav) { nav.navigate(Routes.geoEdit(pid)) } },
        )
    }
    composable(Routes.GEO_PICK, arguments = listOf(navArgument("auto") { type = NavType.StringType; defaultValue = "0" })) { entry ->
        GeoPickScreen(
            container = container,
            auto = entry.arguments?.getString("auto") == "1",
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
            onPick = { pid ->
                // (también en automático, al empezar: basta con que siga siendo la pantalla actual)
                if (nav.currentBackStackEntry?.id == entry.id) {
                    nav.navigate(Routes.geoCapture(pid)) { popUpTo(Routes.GEO_PICK) { inclusive = true } }
                }
            },
            onManage = { entry.ifActive(nav) { nav.navigate(Routes.GEO) { launchSingleTop = true } } },
            onEdit = { pid -> entry.ifActive(nav) { nav.navigate(Routes.geoEdit(pid)) } },
        )
    }
    composable(Routes.GEO_PROJECT, arguments = listOf(pidArg)) { entry ->
        val pid = entry.arguments?.getString("pid").orEmpty()
        GeoProjectScreen(
            container = container,
            pid = pid,
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
            onCapture = { entry.ifActive(nav) { nav.navigate(Routes.geoCapture(pid)) } },
            onPhoto = { fid -> entry.ifActive(nav) { nav.navigate(Routes.geoPhoto(pid, fid)) } },
            onIncidents = { entry.ifActive(nav) { nav.navigate(Routes.geoIncidents(pid)) } },
            onEdit = { entry.ifActive(nav) { nav.navigate(Routes.geoEdit(pid)) } },
            onCompleteBatch = { lote -> entry.ifActive(nav) { nav.navigate(Routes.geoBatch(pid, lote, "galeria")) } },
            onEtiquetas = { entry.ifActive(nav) { nav.navigate(Routes.geoTags(pid)) } },
        )
    }
    composable(Routes.GEO_TAGS, arguments = listOf(pidArg)) { entry ->
        GeoEtiquetasScreen(
            container = container,
            pid = entry.arguments?.getString("pid").orEmpty(),
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
        )
    }
    composable(
        Routes.GEO_CAPTURE,
        arguments = listOf(
            pidArg,
            navArgument("inc") { type = NavType.StringType; defaultValue = "" },
            navArgument("fase") { type = NavType.StringType; defaultValue = "" },
        ),
    ) { entry ->
        val a = entry.arguments
        val pid = a?.getString("pid").orEmpty()
        GeoShootScreen(
            container = container,
            pid = pid,
            initialIncident = a?.getString("inc")?.takeIf { it.isNotBlank() },
            initialPhase = a?.getString("fase")?.let { f -> FaseIncidencia.entries.firstOrNull { it.name == f } },
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
            onNext = { lote -> entry.ifActive(nav) { nav.navigate(Routes.geoBatch(pid, lote)) } },
            onChangeProject = {
                entry.ifActive(nav) { nav.navigate(Routes.geoPick()) { popUpTo(Routes.GEO_CAPTURE) { inclusive = true } } }
            },
            // «Configurar proyecto» desde la cámara: al volver sigue la cámara con el mismo lote
            onEditProject = { entry.ifActive(nav) { nav.navigate(Routes.geoEdit(pid)) } },
        )
    }
    composable(
        Routes.GEO_BATCH,
        arguments = listOf(
            pidArg,
            navArgument("lote") { type = NavType.StringType },
            navArgument("origen") { type = NavType.StringType; defaultValue = "camara" },
        ),
    ) { entry ->
        val a = entry.arguments
        val pid = a?.getString("pid").orEmpty()
        val fromCamera = a?.getString("origen") != "galeria"
        GeoBatchScreen(
            container = container,
            pid = pid,
            loteId = a?.getString("lote").orEmpty(),
            fromCamera = fromCamera,
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
            // «Guardar y seguir tomando»: vuelve a la cámara (empieza un lote nuevo con el mismo proyecto)
            onContinue = { entry.ifActive(nav) { nav.popBackStack() } },
            // «Terminar»: galería del proyecto (sin dejar la cámara ni el formulario detrás)
            onFinish = {
                entry.ifActive(nav) {
                    val gallery = nav.previousGalleryOf(pid)
                    if (gallery) nav.popBackStack(Routes.GEO_PROJECT, inclusive = false)
                    else nav.navigate(Routes.geoProject(pid)) { popUpTo(Routes.GEO_CAPTURE) { inclusive = true } }
                }
            },
        )
    }
    composable(Routes.GEO_PHOTO, arguments = listOf(pidArg, navArgument("fid") { type = NavType.StringType })) { entry ->
        val pid = entry.arguments?.getString("pid").orEmpty()
        // visor a pantalla completa (deslizar entre fotos; panel de detalles hacia arriba)
        GeoVisorScreen(
            container = container,
            pid = pid,
            fid = entry.arguments?.getString("fid").orEmpty(),
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
            onBatch = { lote -> entry.ifActive(nav) { nav.navigate(Routes.geoBatch(pid, lote, "galeria")) } },
        )
    }
    composable(Routes.GEO_INCIDENTS, arguments = listOf(pidArg)) { entry ->
        val pid = entry.arguments?.getString("pid").orEmpty()
        GeoIncidentsScreen(
            container = container,
            pid = pid,
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
            onCapture = { inc, fase -> entry.ifActive(nav) { nav.navigate(Routes.geoCapture(pid, inc, fase.name)) } },
            onPhoto = { fid -> entry.ifActive(nav) { nav.navigate(Routes.geoPhoto(pid, fid)) } },
        )
    }
    composable(Routes.GEO_EDIT, arguments = listOf(pidArg)) { entry ->
        GeoProjectEditScreen(
            container = container,
            pid = entry.arguments?.getString("pid").orEmpty(),
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
            onDeleted = { entry.ifActive(nav) { if (!nav.popBackStack(Routes.GEO, inclusive = false)) nav.popBackStack(Routes.HOME, inclusive = false) } },
        )
    }
}

/** ¿Hay más atrás una galería de ESTE proyecto (se llegó a la cámara desde ella)? */
private fun NavHostController.previousGalleryOf(pid: String): Boolean = runCatching {
    getBackStackEntry(Routes.GEO_PROJECT).arguments?.getString("pid") == pid
}.getOrDefault(false)

private inline fun NavBackStackEntry.ifActive(nav: NavHostController, action: () -> Unit) {
    if (nav.currentBackStackEntry?.id == id && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) action()
}
