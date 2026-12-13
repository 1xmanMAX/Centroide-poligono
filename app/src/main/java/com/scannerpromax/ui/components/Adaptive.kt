package com.scannerpromax.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Clases de tamaño de ventana (umbrales de Material 3: 600 / 840 dp de ancho, 480 / 900 dp de alto) sin la dependencia
 * material3-window-size-class: con `configChanges` la actividad no se recrea al girar o plegar y [LocalConfiguration]
 * se actualiza igual, así que basta con leer el tamaño actual de la ventana en dp.
 */
enum class WidthClass { COMPACT, MEDIUM, EXPANDED }

/** Alto de la ventana: COMPACT = móvil en horizontal (< 480 dp). */
enum class HeightClass { COMPACT, MEDIUM, EXPANDED }

@Immutable
data class WindowSize(val widthDp: Int, val heightDp: Int) {
    val width: WidthClass get() = widthClassOf(widthDp)
    val height: HeightClass get() = heightClassOf(heightDp)

    /** Móvil en horizontal (o ventana partida baja): cabeceras compactas, menos relleno vertical. */
    val isCompactHeight: Boolean get() = height == HeightClass.COMPACT

    /** Tablet / plegable abierto en horizontal: sitio para lista y detalle lado a lado. */
    val isExpandedWidth: Boolean get() = width == WidthClass.EXPANDED
}

fun widthClassOf(widthDp: Int): WidthClass = when {
    widthDp < 600 -> WidthClass.COMPACT
    widthDp < 840 -> WidthClass.MEDIUM
    else -> WidthClass.EXPANDED
}

fun heightClassOf(heightDp: Int): HeightClass = when {
    heightDp < 480 -> HeightClass.COMPACT
    heightDp < 900 -> HeightClass.MEDIUM
    else -> HeightClass.EXPANDED
}

/** Tamaño actual de la ventana (se recompone al girar, plegar o cambiar a ventana partida). */
@Composable
@ReadOnlyComposable
fun windowSize(): WindowSize {
    val c = LocalConfiguration.current
    return WindowSize(c.screenWidthDp, c.screenHeightDp)
}

/** Ancho máximo de listas de ajustes, formularios y textos (legible en tablet). */
val ContentMaxWidth: Dp = 640.dp

/** Ancho máximo de cuadrículas de documentos (más ancho: caben más columnas). */
val GridMaxWidth: Dp = 1100.dp

/** Celda mínima de las cuadrículas de documentos: 2 columnas en móvil (también de 320 dp), 4-5 en horizontal, 6-7 en tablet. */
val DocumentCellMin: Dp = 132.dp

/** Celda mínima en pantalla expandida (tablet): celdas algo mayores para que el nombre y el ••• quepan (antes 7 columnas estrechas). */
val DocumentCellMinExpanded: Dp = 164.dp

/** Celda mínima de la vista de lista: 1 columna en móvil, 2 en tablet. */
val DocumentRowMin: Dp = 360.dp

/**
 * Centra [content] con un ancho máximo [maxWidth] (en móvil ocupa todo el ancho; en tablet no se estira hasta los
 * bordes).
 */
@Composable
fun CenteredContent(
    modifier: Modifier = Modifier,
    maxWidth: Dp = ContentMaxWidth,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxWidth(), content = content)
    }
}

/** Margen lateral seguro: muesca/cámara y barra de navegación de 3 botones en horizontal (a izquierda o derecha). */
@Composable
fun Modifier.safeHorizontalPadding(): Modifier = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

/** Márgenes izquierdo y derecho seguros (para sumarlos al contentPadding de una lista perezosa). */
@Composable
fun safeHorizontalInsets(): Pair<Dp, Dp> {
    val pv = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val dir = LocalLayoutDirection.current
    return pv.calculateLeftPadding(dir) to pv.calculateRightPadding(dir)
}

/**
 * Relleno lateral de una lista centrada con ancho máximo: lo que sobra a cada lado para que el contenido mida como
 * mucho [maxWidth], y nunca menos que [minPadding] (más los insets seguros).
 */
fun centeredSidePadding(availableWidth: Dp, maxWidth: Dp, minPadding: Dp): Dp {
    val extra = (availableWidth - maxWidth) / 2
    return if (extra > minPadding) extra else minPadding
}

/**
 * Página desplazable de formularios/ajustes: barras del sistema y márgenes laterales seguros, contenido centrado con
 * ancho máximo [maxWidth] (en tablet no se estira hasta los bordes). [scrollState] permite recordar la posición.
 */
@Composable
fun CenteredScrollPage(
    modifier: Modifier = Modifier,
    maxWidth: Dp = ContentMaxWidth,
    scrollState: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(22.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                .navigationBarsPadding()
                .padding(bottom = 32.dp),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}
