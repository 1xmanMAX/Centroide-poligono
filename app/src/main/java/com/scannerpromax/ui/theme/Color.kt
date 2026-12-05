package com.scannerpromax.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------------------------
// Paleta estilo Apple (rediseño 2026-10): fondo agrupado gris claro, tarjetas blancas, UN acento y grises de
// sistema. Sin degradados ni halos.
// Temas (2026-12): el acento lo elige el usuario (Ajustes › Apariencia, ver [AccentPalette]); los NEUTROS son comunes:
//  - claro: #F2F2F7 + tarjetas blancas;
//  - oscuro: gris muy oscuro (#131316) + tarjetas #1F1F23 (menos «halo» del texto blanco que el negro puro);
//  - negro puro (AMOLED, opcional): fondo #000 + tarjetas #121214;
//  - foto (cámara, editor, visor: [ForcedDarkTheme]): negro + tarjetas #1C1C1E, como antes.
// ---------------------------------------------------------------------------------------------

// Claro
val LightGroupedBackground = Color(0xFFF2F2F7)
val LightCard = Color(0xFFFFFFFF)
val LightLabel = Color(0xFF1C1C1E)
val LightSecondaryLabel = Color(0xFF6E6E73)
val LightTertiaryLabel = Color(0xFFAEAEB2)
val LightSeparator = Color(0xFFE5E5EA)
val LightOpaqueSeparator = Color(0xFFC7C7CC)
val LightFill = Color(0xFFE3E3E8)
val LightElevated = Color(0xFFEFEFF4)

// Oscuro (comunes)
val DarkLabel = Color(0xFFFFFFFF)
val DarkSecondaryLabel = Color(0x99EBEBF5) // #EBEBF5 al 60 %
val DarkTertiaryLabel = Color(0x4DEBEBF5) // #EBEBF5 al 30 %

/** Neutros de un modo oscuro (fondo, tarjetas, rellenos y separadores). */
internal data class DarkNeutrals(
    val background: Color,
    val card: Color,
    val elevated: Color,
    val fill: Color,
    val separator: Color,
    val opaqueSeparator: Color,
    val bright: Color,
)

/** Oscuro por defecto: gris muy oscuro, ligeramente frío. */
internal val DarkSoft = DarkNeutrals(
    background = Color(0xFF131316),
    card = Color(0xFF1F1F23),
    elevated = Color(0xFF2A2A2F),
    fill = Color(0xFF2A2A2F),
    separator = Color(0xFF38383D),
    opaqueSeparator = Color(0xFF4A4A50),
    bright = Color(0xFF3A3A40),
)

/** «Negro puro (AMOLED)»: fondo #000 y tarjetas casi negras (píxeles apagados en pantallas OLED). */
internal val DarkAmoled = DarkNeutrals(
    background = Color(0xFF000000),
    card = Color(0xFF121214),
    elevated = Color(0xFF1E1E21),
    fill = Color(0xFF1E1E21),
    separator = Color(0xFF2C2C30),
    opaqueSeparator = Color(0xFF3C3C41),
    bright = Color(0xFF2E2E33),
)

/** Pantallas de foto (cámara, editor, visor): negro + tarjetas #1C1C1E (estilo app Fotos). */
internal val DarkPhoto = DarkNeutrals(
    background = Color(0xFF000000),
    card = Color(0xFF1C1C1E),
    elevated = Color(0xFF2C2C2E),
    fill = Color(0xFF2C2C2E),
    separator = Color(0xFF38383A),
    opaqueSeparator = Color(0xFF48484A),
    bright = Color(0xFF3A3A3C),
)

// Colores de sistema (iconos de Ajustes, estados). Tienen SIGNIFICADO (categorías, ok/aviso/error): no siguen el acento.
val SystemGreen = Color(0xFF34C759)
val SystemRed = Color(0xFFFF3B30)
val SystemRedDark = Color(0xFFFF453A)
val SystemOrange = Color(0xFFFF9500)
val SystemBlue = Color(0xFF007AFF)
val SystemPurple = Color(0xFFAF52DE)
val SystemPink = Color(0xFFFF2D55)
val SystemIndigo = Color(0xFF5856D6)
val SystemTeal = Color(0xFF30B0C7)
val SystemGray = Color(0xFF8E8E93)

// Compatibilidad con pantallas aún no rediseñadas.
val SuccessGreen = SystemGreen
val WarningAmber = Color(0xFFFF9F0A)
val DangerRed = SystemRed

/** Esquema claro con los neutros de la app y el acento [a]. */
internal fun lightAppScheme(a: AccentRoles): ColorScheme = lightColorScheme(
    error = Color(0xFFD70015), // rojo de sistema oscurecido: ≥ 4,5:1 con blanco y como texto sobre #F2F2F7
    onError = Color.White,
    errorContainer = Color(0xFFFFE5E3),
    onErrorContainer = Color(0xFF5F0B05),
    background = LightGroupedBackground,
    onBackground = LightLabel,
    surface = LightGroupedBackground,
    onSurface = LightLabel,
    surfaceVariant = LightFill,
    onSurfaceVariant = LightSecondaryLabel,
    inverseSurface = Color(0xFF2C2C2E),
    inverseOnSurface = Color.White,
    outline = LightOpaqueSeparator,
    outlineVariant = LightSeparator,
    scrim = Color.Black,
    surfaceBright = LightCard,
    surfaceDim = LightFill,
    surfaceContainerLowest = LightCard,
    surfaceContainerLow = LightCard,
    surfaceContainer = LightCard,
    surfaceContainerHigh = LightElevated,
    surfaceContainerHighest = LightFill,
).withAccent(a)

/** Esquema oscuro con los neutros [n] y el acento [a]. */
internal fun darkAppScheme(a: AccentRoles, n: DarkNeutrals = DarkSoft): ColorScheme = darkColorScheme(
    error = SystemRedDark,
    onError = Color.Black,
    errorContainer = Color(0xFF5C1210),
    onErrorContainer = Color(0xFFFFDAD6),
    background = n.background,
    onBackground = DarkLabel,
    surface = n.background,
    onSurface = DarkLabel,
    surfaceVariant = n.fill,
    onSurfaceVariant = DarkSecondaryLabel,
    inverseSurface = Color(0xFFF2F2F7),
    inverseOnSurface = LightLabel,
    outline = n.opaqueSeparator,
    outlineVariant = n.separator,
    scrim = Color.Black,
    surfaceBright = n.bright,
    surfaceDim = n.background,
    surfaceContainerLowest = n.card,
    surfaceContainerLow = n.card,
    surfaceContainer = n.elevated,
    surfaceContainerHigh = n.elevated,
    surfaceContainerHighest = n.bright,
).withAccent(a)

/** Sustituye los roles de acento de un esquema. surfaceTint transparente: las superficies no se tiñen (estilo plano). */
internal fun ColorScheme.withAccent(a: AccentRoles): ColorScheme = copy(
    primary = a.primary,
    onPrimary = a.onPrimary,
    primaryContainer = a.primaryContainer,
    onPrimaryContainer = a.onPrimaryContainer,
    secondary = a.secondary,
    onSecondary = a.onSecondary,
    secondaryContainer = a.secondaryContainer,
    onSecondaryContainer = a.onSecondaryContainer,
    tertiary = a.tertiary,
    onTertiary = a.onTertiary,
    tertiaryContainer = a.tertiaryContainer,
    onTertiaryContainer = a.onTertiaryContainer,
    inversePrimary = a.inversePrimary,
    surfaceTint = Color.Transparent,
)

/** Roles de acento de un esquema (p. ej. el dinámico de Material You). */
internal fun ColorScheme.accentRoles(): AccentRoles = AccentRoles(
    primary = primary, onPrimary = onPrimary, primaryContainer = primaryContainer, onPrimaryContainer = onPrimaryContainer,
    secondary = secondary, onSecondary = onSecondary, secondaryContainer = secondaryContainer, onSecondaryContainer = onSecondaryContainer,
    tertiary = tertiary, onTertiary = onTertiary, tertiaryContainer = tertiaryContainer, onTertiaryContainer = onTertiaryContainer,
    inversePrimary = inversePrimary,
)
