package com.scannerpromax.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/**
 * Temas: para cada paleta de acento y cada modo (claro, oscuro, oscuro negro puro y el oscuro de las pantallas de foto)
 * los pares de lectura cumplen WCAG AA (≥ 4,5:1). Los colores con alfa se mezclan antes sobre su fondo.
 */
class ThemePalettesTest {

    private fun ratio(fg: Color, bg: Color): Double {
        val b = bg.compositeOver(Color.Black)
        val f = fg.compositeOver(b)
        val x = f.luminance() + 0.05; val y = b.luminance() + 0.05
        return max(x, y).toDouble() / min(x, y)
    }

    private data class Caso(val nombre: String, val dark: Boolean, val pureBlack: Boolean)

    private val modos = listOf(Caso("claro", false, false), Caso("oscuro", true, false), Caso("negro puro", true, true))

    @Test fun contrasteDeCadaPaletaEnCadaModo() {
        val malos = mutableListOf<String>()
        for (p in AccentPalette.fixed) for (m in modos) {
            val a = p.roles(m.dark)
            val cs = appColorScheme(m.dark, a, m.pureBlack)
            val ui = appUiColors(m.dark, a, m.pureBlack)
            val pares = listOf(
                "onPrimary/primary" to ratio(cs.onPrimary, cs.primary),
                "onSurface/surface" to ratio(cs.onSurface, cs.surface),
                "onSurfaceVariant/surface" to ratio(cs.onSurfaceVariant, cs.surface),
                "onPrimaryContainer/primaryContainer" to ratio(cs.onPrimaryContainer, cs.primaryContainer),
                "onSecondary/secondary" to ratio(cs.onSecondary, cs.secondary),
                "onSecondaryContainer/secondaryContainer" to ratio(cs.onSecondaryContainer, cs.secondaryContainer),
                "onTertiary/tertiary" to ratio(cs.onTertiary, cs.tertiary),
                "onTertiaryContainer/tertiaryContainer" to ratio(cs.onTertiaryContainer, cs.tertiaryContainer),
                // el acento también es color de TEXTO (Seleccionar, Listo, enlaces) sobre el fondo y las tarjetas
                "primary/surface" to ratio(cs.primary, cs.surface),
                "accent/card" to ratio(ui.accent, ui.card),
                "onAccent/accent" to ratio(ui.onAccent, ui.accent),
                "label/card" to ratio(ui.label, ui.card),
                "secondaryLabel/card" to ratio(ui.secondaryLabel, ui.card),
                "secondaryLabel/fondo" to ratio(ui.secondaryLabel, ui.groupedBackground),
            )
            pares.filter { it.second < 4.5 }.forEach { malos += "${p.label} ${m.nombre}: ${it.first} %.2f".format(it.second) }
        }
        assertTrue("Contraste < 4,5:1:\n" + malos.joinToString("\n"), malos.isEmpty())
    }

    /** Cámara, editor y visor ([ForcedDarkTheme]): fondo negro, acento oscuro de la paleta elegida. */
    @Test fun contrasteEnPantallasDeFoto() {
        for (p in AccentPalette.fixed) {
            val a = p.roles(true)
            val cs = darkAppScheme(a, DarkPhoto)
            assertTrue("${p.label} foto onPrimary", ratio(cs.onPrimary, cs.primary) >= 4.5)
            assertTrue("${p.label} foto primary/negro", ratio(cs.primary, cs.surface) >= 4.5)
            assertTrue("${p.label} foto primary/tarjeta", ratio(cs.primary, DarkPhoto.card) >= 4.5)
        }
    }

    /** El acento ELEGIDO sobre la tarjeta se distingue como relleno (no texto): ≥ 3:1 (WCAG 1.4.11). */
    @Test fun rellenoDeAcentoVisibleSobreTarjetas() {
        for (p in AccentPalette.fixed) for (m in modos) {
            val ui = appUiColors(m.dark, p.roles(m.dark), m.pureBlack)
            assertTrue("${p.label} ${m.nombre}", ratio(ui.accent, ui.card) >= 3.0)
        }
    }

    @Test fun cadaPaletaTieneEsquemaClaroYOscuroCompleto() {
        for (p in AccentPalette.fixed) {
            assertNotNull(p.light); assertNotNull(p.dark)
            val l = p.light!!; val d = p.dark!!
            // tonos M3: primary claro oscuro (T44) y primary oscuro claro (T80); inversePrimary cruzado
            assertTrue("${p.label}: primary claro más oscuro que el de oscuro", l.primary.luminance() < d.primary.luminance())
            assertEquals(d.primary, l.inversePrimary)
            assertEquals(l.primary, d.inversePrimary)
            assertTrue(l.onPrimary.luminance() > 0.9f) // blanco sobre el acento claro
            assertTrue(d.onPrimary.luminance() < 0.1f) // tono oscuro sobre el acento claro del modo oscuro
        }
        // todas distintas entre sí
        assertEquals(AccentPalette.fixed.size, AccentPalette.fixed.map { it.light!!.primary }.toSet().size)
    }

    @Test fun porDefectoAzulYMoradoDisponible() {
        assertEquals(AccentPalette.AZUL, AccentPalette.DEFAULT)
        assertTrue(AccentPalette.MORADO in AccentPalette.fixed)
        assertTrue(AccentPalette.DINAMICO !in AccentPalette.fixed)
        // Dinámico sin Material You cae en la paleta por defecto
        assertEquals(AccentPalette.DEFAULT.roles(true), AccentPalette.DINAMICO.roles(true))
        // el esquema por defecto ya no es el índigo anterior
        assertNotEquals(Color(0xFF4F46E5), appColorScheme(false, AccentPalette.DEFAULT.roles(false)).primary)
    }

    @Test fun negroPuroSoloCambiaElFondoOscuro() {
        val a = AccentPalette.VERDE.roles(true)
        assertEquals(Color.Black, appColorScheme(true, a, pureBlack = true).surface)
        assertEquals(Color.Black, appUiColors(true, a, pureBlack = true).groupedBackground)
        assertNotEquals(Color.Black, appColorScheme(true, a, pureBlack = false).surface)
        // en claro no influye
        val c1 = appColorScheme(false, AccentPalette.VERDE.roles(false), true)
        val c2 = appColorScheme(false, AccentPalette.VERDE.roles(false), false)
        assertEquals(c1.surface, c2.surface); assertEquals(c1.surfaceContainerLow, c2.surfaceContainerLow) // (ColorScheme no es data class)
        // el acento es el mismo con o sin negro puro
        assertEquals(appColorScheme(true, a, true).primary, appColorScheme(true, a, false).primary)
    }

    @Test fun modoSeGuardaPorNombreYSeTraduce() {
        assertEquals(null, ThemeMode.SYSTEM.darkOrNull)
        assertEquals(false, ThemeMode.LIGHT.darkOrNull)
        assertEquals(true, ThemeMode.DARK.darkOrNull)
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.of(it.darkOrNull)) }
        AccentPalette.entries.forEach { assertEquals(it, AccentPalette.fromName(it.name)) }
        assertEquals(null, AccentPalette.fromName("ÍNDIGO"))
    }
}
