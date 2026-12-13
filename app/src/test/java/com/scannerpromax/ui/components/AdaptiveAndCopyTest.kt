package com.scannerpromax.ui.components

import com.scannerpromax.ui.vault.vaultSampleSize
import com.scannerpromax.ui.vault.vaultTargetSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException

/** Clases de tamaño de ventana, tamaño de las imágenes de la Bóveda, mensajes de error en español y textos de TalkBack. */
class AdaptiveAndCopyTest {

    @Test fun clasesDeTamano() {
        assertEquals(WidthClass.COMPACT, widthClassOf(411))
        assertEquals(WidthClass.MEDIUM, widthClassOf(700))
        assertEquals(WidthClass.EXPANDED, widthClassOf(1280))
        val horizontal = WindowSize(widthDp = 891, heightDp = 411)
        assertTrue("móvil en horizontal = alto compacto", horizontal.isCompactHeight)
        assertTrue(horizontal.isExpandedWidth)
        assertFalse(WindowSize(411, 891).isCompactHeight)
        assertEquals(20f, centeredSidePadding(androidx.compose.ui.unit.Dp(400f), GridMaxWidth, androidx.compose.ui.unit.Dp(20f)).value)
        assertEquals("en tablet el sobrante se reparte a los lados", 150f, centeredSidePadding(androidx.compose.ui.unit.Dp(1400f), GridMaxWidth, androidx.compose.ui.unit.Dp(20f)).value)
    }

    @Test fun imagenesDeLaBovedaAcotadas() {
        // Antes: foto de 4000×3000 con lado máximo 2400 → inSampleSize 1 y 48 MB en memoria (más que la caché entera).
        assertEquals(1, vaultSampleSize(4000, 3000, 2400))
        assertEquals("y luego se escala al tamaño exacto", 2400 to 1800, vaultTargetSize(4000, 3000, 2400))
        assertEquals("4000 → 500 px decodificados, luego 480", 8, vaultSampleSize(4000, 3000, 480))
        assertEquals(480 to 360, vaultTargetSize(1000, 750, 480))
        assertEquals("más pequeña: se queda como está", 300 to 200, vaultTargetSize(300, 200, 480))
        val (w, h) = vaultTargetSize(3000, 4000, 2400)
        assertTrue(w * h * 4 < 24 * 1024 * 1024)
    }

    @Test fun mensajesDeErrorEnEspanol() {
        assertEquals(
            "No queda espacio en el teléfono. Libera espacio y vuelve a intentarlo.",
            userMessage(IOException("write failed: ENOSPC (No space left on device)")),
        )
        assertTrue(userMessage(FileNotFoundException("/x: open failed: ENOENT"), "No se pudo duplicar").startsWith("No se pudo duplicar"))
        assertEquals("un mensaje propio en español se respeta", "El documento no tiene páginas", userMessage(IOException("El documento no tiene páginas")))
        assertEquals("No se pudo renombrar.", userMessage(IllegalStateException("Unexpected state 0x3"), "No se pudo renombrar"))
        assertTrue(userMessage(IOException("Permission denied")).contains("permiso"))
    }

    @Test fun descripcionParaTalkBack() {
        val t = 1_700_000_000_000L
        assertEquals("Factura luz, 3 páginas, ahora mismo", documentDescription("Factura luz", 3, t, t + 1_000, null))
        assertEquals("DNI, 1 página, hace 5 min, seleccionado", documentDescription("DNI", 1, t, t + 5 * 60_000, true))
        assertTrue(documentDescription("X", 2, t, t, false).endsWith("sin seleccionar"))
    }
}
