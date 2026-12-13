package com.scannerpromax.ui.settings

import com.scannerpromax.ai.ModelState
import com.scannerpromax.integration.AnyFormatDefault
import org.junit.Assert.assertEquals
import org.junit.Test

/** Filas de Ajustes con su estado real (antes textos fijos: «Indra», «Opcional»…). */
class SettingsValuesTest {
    @Test fun reconocimiento() {
        assertEquals("Sin descargar", recognitionSummary(null))
        assertEquals("Sin descargar", recognitionSummary(ModelState.NotDownloaded))
        assertEquals("Indra · listo", recognitionSummary(ModelState.Ready(1)))
        assertEquals("Indra · revisar", recognitionSummary(ModelState.Ready(1, warning = "ONNX")))
        assertEquals("Descargando 50 %", recognitionSummary(ModelState.Downloading(50, 100, 0, "x")))
        assertEquals("Esperando Wi-Fi", recognitionSummary(ModelState.Queued(0, 100, waitingForNetwork = true)))
    }

    @Test fun integracion() {
        assertEquals("PDF", AnyFormatDefault.PDF.shortLabel())
        assertEquals("JPG", AnyFormatDefault.JPEG.shortLabel())
    }
}
