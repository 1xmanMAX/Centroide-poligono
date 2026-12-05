package com.scannerpromax.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Tokens del diseño estilo Apple (rediseño 2026-10). Acceso: `MaterialTheme.ui`.
 * Los componentes nuevos (ui/components/Ios*.kt) usan SOLO estos tokens.
 */
@Immutable
data class UiColors(
    /** Fondo de las pantallas con listas agrupadas (#F2F2F7 / negro). */
    val groupedBackground: Color,
    /** Tarjetas y celdas de las listas agrupadas (blanco / #1C1C1E). */
    val card: Color,
    /** Superficie elevada sobre tarjetas (menús, segmento seleccionado en oscuro). */
    val elevated: Color,
    val label: Color,
    val secondaryLabel: Color,
    /** Chevrons, marcadores de posición. */
    val tertiaryLabel: Color,
    val separator: Color,
    /** Separador opaco (asa de las hojas, bordes de menú). */
    val opaqueSeparator: Color,
    /** Relleno de campos y botones grises (#E3E3E8 / #2C2C2E). */
    val fill: Color,
    /** Acento único: el de la paleta elegida en Apariencia (o el del sistema con Dinámico). */
    val accent: Color,
    val onAccent: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
    /** Fondo de las barras flotantes (cápsula translúcida). */
    val bar: Color,
    /** Banda gris entre grupos del menú •••. */
    val menuGroupGap: Color,
    /** Fondo del menú ••• (casi opaco). */
    val menu: Color,
    val shadow: Color,
    val isDark: Boolean,
)

private val LightUi = UiColors(
    groupedBackground = LightGroupedBackground,
    card = LightCard,
    elevated = LightCard,
    label = LightLabel,
    secondaryLabel = LightSecondaryLabel,
    tertiaryLabel = LightTertiaryLabel,
    separator = LightSeparator,
    opaqueSeparator = LightOpaqueSeparator,
    fill = LightFill,
    accent = AccentPalette.DEFAULT.roles(false).primary,
    onAccent = AccentPalette.DEFAULT.roles(false).onPrimary,
    green = SystemGreen,
    red = SystemRed,
    orange = SystemOrange,
    bar = Color.White.copy(alpha = 0.86f),
    menuGroupGap = Color(0x24787880),
    menu = Color(0xFAFAFAFC),
    shadow = Color.Black,
    isDark = false,
)

private fun darkUi(n: DarkNeutrals, a: AccentRoles) = UiColors(
    groupedBackground = n.background,
    card = n.card,
    elevated = n.elevated,
    label = DarkLabel,
    secondaryLabel = DarkSecondaryLabel,
    tertiaryLabel = DarkTertiaryLabel,
    separator = n.separator,
    opaqueSeparator = n.opaqueSeparator,
    fill = n.fill,
    accent = a.primary,
    onAccent = a.onPrimary,
    green = Color(0xFF30D158),
    red = SystemRedDark,
    orange = Color(0xFFFF9F0A),
    bar = n.card.copy(alpha = 0.90f),
    menuGroupGap = Color(0x5C000000),
    menu = n.elevated,
    shadow = Color.Black,
    isDark = true,
)

val LocalUiColors = staticCompositionLocalOf { LightUi }

/** Tokens del diseño estilo Apple del tema actual. */
val MaterialTheme.ui: UiColors
    @Composable @ReadOnlyComposable get() = LocalUiColors.current

/** Acento en oscuro del tema actual: lo usan las pantallas que fuerzan el modo oscuro ([ForcedDarkTheme]). */
internal val LocalDarkAccent = staticCompositionLocalOf { AccentPalette.DEFAULT.roles(true) }

/** Roles de acento de [palette] en el modo [dark] (Dinámico: Material You en Android 12+, si no la paleta por defecto). */
fun accentRolesFor(palette: AccentPalette, dark: Boolean, context: Context): AccentRoles =
    if (palette == AccentPalette.DINAMICO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).accentRoles()
    } else {
        palette.roles(dark)
    }

/** Esquema M3 completo de la app (neutros comunes + acento [a]). */
fun appColorScheme(dark: Boolean, a: AccentRoles, pureBlack: Boolean = false): ColorScheme =
    if (dark) darkAppScheme(a, if (pureBlack) DarkAmoled else DarkSoft) else lightAppScheme(a)

/** Tokens [UiColors] de la app (neutros comunes + acento [a]). */
fun appUiColors(dark: Boolean, a: AccentRoles, pureBlack: Boolean = false): UiColors =
    if (dark) darkUi(if (pureBlack) DarkAmoled else DarkSoft, a) else LightUi.copy(accent = a.primary, onAccent = a.onPrimary)

/**
 * Tema de la app.
 * @param darkTheme null = seguir el sistema.
 * @param accent color de acento (Ajustes › Apariencia). [AccentPalette.DINAMICO] = Material You (Android 12+).
 * @param pureBlack «Negro puro (AMOLED)» en oscuro: fondo #000.
 * @param dynamicColor compatibilidad: true equivale a `accent = DINAMICO`.
 */
@Composable
fun EscanerTheme(
    darkTheme: Boolean? = null,
    dynamicColor: Boolean = false,
    accent: AccentPalette = AccentPalette.DEFAULT,
    pureBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = darkTheme ?: isSystemInDarkTheme()
    val context = LocalContext.current
    val palette = if (dynamicColor) AccentPalette.DINAMICO else accent
    val roles = remember(palette, dark, context) { accentRolesFor(palette, dark, context) }
    val darkRoles = remember(palette, context) { accentRolesFor(palette, true, context) }
    val scheme: ColorScheme = remember(roles, dark, pureBlack) { appColorScheme(dark, roles, pureBlack) }
    val ui = remember(roles, dark, pureBlack) { appUiColors(dark, roles, pureBlack) }

    // Iconos de barras de sistema acordes al tema elegido en la app (no solo al del sistema).
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = context.findActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(LocalUiColors provides ui, LocalDarkAccent provides darkRoles) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = { ThemedContent(scheme, content) },
        )
    }
}

/**
 * Color de texto/iconos por defecto = `onBackground` del tema. Sin esto, todo `Text`/`Icon` sin color explícito fuera
 * de un `Surface` (casi toda la app dibuja sus fondos con `Modifier.background`) usa el valor de fábrica de
 * [androidx.compose.material3.LocalContentColor], NEGRO, y en el tema oscuro quedaba negro sobre negro/gris (Foto GPS,
 * tarjetas y diálogos propios…).
 */
@Composable
internal fun ThemedContent(scheme: ColorScheme, content: @Composable () -> Unit) {
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides scheme.onBackground, content = content)
}

/**
 * Fuerza la apariencia oscura (tokens [UiColors] oscuros y esquema M3 oscuro) en una parte de la app, con el acento
 * elegido en su variante oscura: cámara, editor y visor (estilo app Fotos, fondo negro). Pone los iconos de la barra de estado en claro mientras está visible y
 * restaura el valor anterior al salir.
 */
@Composable
fun ForcedDarkTheme(content: @Composable () -> Unit) {
    val roles = LocalDarkAccent.current
    val ui = remember(roles) { darkUi(DarkPhoto, roles) }
    val scheme = remember(roles) { darkAppScheme(roles, DarkPhoto) }
    val view = LocalView.current
    val context = LocalContext.current
    if (!view.isInEditMode) {
        DisposableEffect(Unit) {
            val window = context.findActivity()?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            val prevStatus = controller?.isAppearanceLightStatusBars
            val prevNav = controller?.isAppearanceLightNavigationBars
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
            onDispose {
                if (prevStatus != null) controller.isAppearanceLightStatusBars = prevStatus
                if (prevNav != null) controller.isAppearanceLightNavigationBars = prevNav
            }
        }
    }
    CompositionLocalProvider(LocalUiColors provides ui) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = { ThemedContent(scheme, content) })
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
