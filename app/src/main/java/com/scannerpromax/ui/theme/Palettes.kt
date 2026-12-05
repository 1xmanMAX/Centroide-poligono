package com.scannerpromax.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Roles de acento de un esquema M3 (lo que cambia entre paletas). Los neutros (fondo agrupado, tarjetas, rótulos,
 * separadores) son comunes a todas las paletas: ver [appColorScheme].
 */
@Immutable
data class AccentRoles(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val inversePrimary: Color,
)

/**
 * Color de acento elegible en Ajustes › Apariencia. El nombre del enum es lo que se guarda en las preferencias:
 * no renombrar.
 *
 * Los esquemas se GENERARON con material-color-utilities (port Python `materialyoucolor` 3.1, HCT) desde cada semilla,
 * con las reglas tonales de M3 (2021): paleta primaria con el croma de la semilla, secundaria con croma
 * max(c−32, c/2), terciaria a +60° de matiz. Claro: primary T44 (algo más vivo que T40 y aún ≥ 4,5:1 con blanco y con el
 * fondo #F2F2F7), onPrimary T100, contenedores T90/T10. Oscuro: primary T80, onPrimary T20, contenedores T30/T90.
 * Script: /tmp/claude-0/bench/temas/gen2.py (fuera del repo). Así no hace falta la librería en el APK.
 */
enum class AccentPalette(val label: String, val seed: Color, val light: AccentRoles?, val dark: AccentRoles?) {
    /** Material You (Android 12+): el acento sale del fondo de pantalla. Sin esquema propio. */
    DINAMICO("Dinámico", Color(0xFF1A73E8), null, null),

    AZUL(
        "Azul", Color(0xFF1A73E8),
        light = AccentRoles(primary = Color(0xFF0064D2), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFD8E2FF), onPrimaryContainer = Color(0xFF001A41), secondary = Color(0xFF475E8C), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFD8E2FF), onSecondaryContainer = Color(0xFF001A41), tertiary = Color(0xFF77517D), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFFDD6FF), onTertiaryContainer = Color(0xFF2E0D35), inversePrimary = Color(0xFFADC7FF)),
        dark = AccentRoles(primary = Color(0xFFADC7FF), onPrimary = Color(0xFF002E68), primaryContainer = Color(0xFF004493), onPrimaryContainer = Color(0xFFD8E2FF), secondary = Color(0xFFAFC7FB), onSecondary = Color(0xFF15305B), secondaryContainer = Color(0xFF2E4673), onSecondaryContainer = Color(0xFFD8E2FF), tertiary = Color(0xFFE6B7EA), onTertiary = Color(0xFF45234C), tertiaryContainer = Color(0xFF5E3964), onTertiaryContainer = Color(0xFFFDD6FF), inversePrimary = Color(0xFF0064D2)),
    ),
    VERDE(
        "Verde obra", Color(0xFF2E7D32),
        light = AccentRoles(primary = Color(0xFF28772D), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFA3F69C), onPrimaryContainer = Color(0xFF002204), secondary = Color(0xFF476644), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFC9ECC1), onSecondaryContainer = Color(0xFF052106), tertiary = Color(0xFF31666C), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFB6ECF2), onTertiaryContainer = Color(0xFF002023), inversePrimary = Color(0xFF88D982)),
        dark = AccentRoles(primary = Color(0xFF88D982), onPrimary = Color(0xFF003909), primaryContainer = Color(0xFF005312), onPrimaryContainer = Color(0xFFA3F69C), secondary = Color(0xFFADD0A6), onSecondary = Color(0xFF1A3719), secondaryContainer = Color(0xFF304E2E), onSecondaryContainer = Color(0xFFC9ECC1), tertiary = Color(0xFF9BD0D6), onTertiary = Color(0xFF00363B), tertiaryContainer = Color(0xFF144E53), onTertiaryContainer = Color(0xFFB6ECF2), inversePrimary = Color(0xFF28772D)),
    ),
    NARANJA(
        "Naranja seguridad", Color(0xFFFF6D00),
        light = AccentRoles(primary = Color(0xFFAF4900), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFFFDBCB), onPrimaryContainer = Color(0xFF341100), secondary = Color(0xFF95491E), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFFFDBCB), onSecondaryContainer = Color(0xFF341100), tertiary = Color(0xFF68600A), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFF1E585), onTertiaryContainer = Color(0xFF1F1C00), inversePrimary = Color(0xFFFFB692)),
        dark = AccentRoles(primary = Color(0xFFFFB692), onPrimary = Color(0xFF562000), primaryContainer = Color(0xFF7A3000), onPrimaryContainer = Color(0xFFFFDBCB), secondary = Color(0xFFFFB692), onSecondary = Color(0xFF562000), secondaryContainer = Color(0xFF773207), onSecondaryContainer = Color(0xFFFFDBCB), tertiary = Color(0xFFD4C96C), onTertiary = Color(0xFF363100), tertiaryContainer = Color(0xFF4E4800), onTertiaryContainer = Color(0xFFF1E585), inversePrimary = Color(0xFFAF4900)),
    ),
    ROJO(
        "Rojo", Color(0xFFD32F2F),
        light = AccentRoles(primary = Color(0xFFC82628), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFFFDAD6), onPrimaryContainer = Color(0xFF410003), secondary = Color(0xFF9F3F39), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFFFDAD6), onSecondaryContainer = Color(0xFF410003), tertiary = Color(0xFF7B5900), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFFFDEA4), onTertiaryContainer = Color(0xFF261900), inversePrimary = Color(0xFFFFB3AC)),
        dark = AccentRoles(primary = Color(0xFFFFB3AC), onPrimary = Color(0xFF680008), primaryContainer = Color(0xFF930010), onPrimaryContainer = Color(0xFFFFDAD6), secondary = Color(0xFFFFB3AC), onSecondary = Color(0xFF611110), secondaryContainer = Color(0xFF802824), onSecondaryContainer = Color(0xFFFFDAD6), tertiary = Color(0xFFF0BF5C), onTertiary = Color(0xFF412D00), tertiaryContainer = Color(0xFF5D4200), onTertiaryContainer = Color(0xFFFFDEA4), inversePrimary = Color(0xFFC82628)),
    ),
    TURQUESA(
        "Turquesa", Color(0xFF00A0A0),
        light = AccentRoles(primary = Color(0xFF007474), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFF7FF5F4), onPrimaryContainer = Color(0xFF002020), secondary = Color(0xFF3D6565), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFBFEBEA), onSecondaryContainer = Color(0xFF002020), tertiary = Color(0xFF4D6079), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFD3E4FF), onTertiaryContainer = Color(0xFF071C33), inversePrimary = Color(0xFF60D8D8)),
        dark = AccentRoles(primary = Color(0xFF60D8D8), onPrimary = Color(0xFF003737), primaryContainer = Color(0xFF004F4F), onPrimaryContainer = Color(0xFF7FF5F4), secondary = Color(0xFFA4CECE), onSecondary = Color(0xFF083636), secondaryContainer = Color(0xFF244D4D), onSecondaryContainer = Color(0xFFBFEBEA), tertiary = Color(0xFFB5C8E5), onTertiary = Color(0xFF1F3149), tertiaryContainer = Color(0xFF364860), onTertiaryContainer = Color(0xFFD3E4FF), inversePrimary = Color(0xFF007474)),
    ),
    GRAFITO(
        "Grafito", Color(0xFF5F6B73),
        light = AccentRoles(primary = Color(0xFF5E6A72), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFD8E4ED), onPrimaryContainer = Color(0xFF111D24), secondary = Color(0xFF5B5F62), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFDFE3E7), onSecondaryContainer = Color(0xFF181C1F), tertiary = Color(0xFF605C6B), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFE6E0F1), onTertiaryContainer = Color(0xFF1C1A26), inversePrimary = Color(0xFFBCC8D1)),
        dark = AccentRoles(primary = Color(0xFFBCC8D1), onPrimary = Color(0xFF263239), primaryContainer = Color(0xFF3D4850), onPrimaryContainer = Color(0xFFD8E4ED), secondary = Color(0xFFC3C7CB), onSecondary = Color(0xFF2D3134), secondaryContainer = Color(0xFF43474B), onSecondaryContainer = Color(0xFFDFE3E7), tertiary = Color(0xFFC9C4D5), onTertiary = Color(0xFF312F3C), tertiaryContainer = Color(0xFF484553), onTertiaryContainer = Color(0xFFE6E0F1), inversePrimary = Color(0xFF5E6A72)),
    ),
    MORADO(
        "Morado", Color(0xFF4F46E5),
        light = AccentRoles(primary = Color(0xFF574FED), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFE2DFFF), onPrimaryContainer = Color(0xFF0F0069), secondary = Color(0xFF58579B), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFE2DFFF), onSecondaryContainer = Color(0xFF140F54), tertiary = Color(0xFF874A6E), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFFFD8EA), onTertiaryContainer = Color(0xFF380628), inversePrimary = Color(0xFFC3C0FF)),
        dark = AccentRoles(primary = Color(0xFFC3C0FF), onPrimary = Color(0xFF1D00A5), primaryContainer = Color(0xFF3323CC), onPrimaryContainer = Color(0xFFE2DFFF), secondary = Color(0xFFC3C0FF), onSecondary = Color(0xFF2A276A), secondaryContainer = Color(0xFF413F82), onSecondaryContainer = Color(0xFFE2DFFF), tertiary = Color(0xFFFBB0D9), onTertiary = Color(0xFF511D3E), tertiaryContainer = Color(0xFF6C3356), onTertiaryContainer = Color(0xFFFFD8EA), inversePrimary = Color(0xFF574FED)),
    ),
    ;

    /** Roles fijos de la paleta (para [DINAMICO], los de la paleta por defecto: se usan si no hay Material You). */
    fun roles(isDark: Boolean): AccentRoles =
        if (isDark) dark ?: DEFAULT.dark!! else light ?: DEFAULT.light!!

    companion object {
        /** Por defecto: azul (escáner profesional, neutro y legible; el morado queda como opción). */
        val DEFAULT = AZUL

        /** Paletas con esquema propio (todas menos Dinámico). */
        val fixed: List<AccentPalette> get() = entries.filter { it != DINAMICO }

        fun fromName(name: String?): AccentPalette? = name?.let { n -> entries.firstOrNull { it.name == n } }
    }
}

/** Modo claro/oscuro elegido en Apariencia. Se guarda por nombre. */
enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"), LIGHT("Claro"), DARK("Oscuro");

    /** null = seguir el sistema. */
    val darkOrNull: Boolean? get() = when (this) { SYSTEM -> null; LIGHT -> false; DARK -> true }

    companion object {
        fun of(dark: Boolean?): ThemeMode = when (dark) { null -> SYSTEM; false -> LIGHT; true -> DARK }
    }
}
