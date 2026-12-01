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

/** Pantallas de «Foto GPS»: proyectos, galería del proyecto, captura, foto, incidencias y datos del proyecto. */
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
        GeoCaptureScreen(
            container = container,
            pid = a?.getString("pid").orEmpty(),
            initialIncident = a?.getString("inc")?.takeIf { it.isNotBlank() },
            initialPhase = a?.getString("fase")?.let { f -> FaseIncidencia.entries.firstOrNull { it.name == f } },
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
        )
    }
    composable(Routes.GEO_PHOTO, arguments = listOf(pidArg, navArgument("fid") { type = NavType.StringType })) { entry ->
        GeoPhotoScreen(
            container = container,
            pid = entry.arguments?.getString("pid").orEmpty(),
            fid = entry.arguments?.getString("fid").orEmpty(),
            onBack = { entry.ifActive(nav) { nav.popBackStack() } },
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
            onDeleted = { entry.ifActive(nav) { nav.popBackStack(Routes.GEO, inclusive = false) } },
        )
    }
}

private inline fun NavBackStackEntry.ifActive(nav: NavHostController, action: () -> Unit) {
    if (nav.currentBackStackEntry?.id == id && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) action()
}
