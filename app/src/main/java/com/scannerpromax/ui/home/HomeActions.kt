package com.scannerpromax.ui.home

import com.scannerpromax.di.AppContainer
import com.scannerpromax.domain.Document
import com.scannerpromax.domain.PdfOptions
import com.scannerpromax.domain.PdfTextMode
import com.scannerpromax.pdf.PdfPageInput
import com.scannerpromax.pdf.binaryHintFor
import com.scannerpromax.ui.components.safeFileName
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.IOException

/**
 * Genera un PDF temporal (en caché) del documento para compartirlo, usando las páginas procesadas
 * y el OCR guardado (capa de texto buscable) con las preferencias de exportación del usuario.
 */
internal suspend fun buildSharePdf(
    container: AppContainer,
    doc: Document,
    progress: (Float) -> Unit,
    /** Nombre del archivo sin extensión (varios documentos con el mismo título: «Factura», «Factura (2)»…). */
    fileName: String = safeFileName(doc.title),
): File {
    if (doc.pages.isEmpty()) throw IOException("El documento no tiene páginas")
    val settings = container.settings.settings.first()
    val repo = container.documents
    val inputs = doc.pages.mapIndexed { i, page ->
        val image = repo.processedFile(doc.id, page)
        val ocr = if (settings.pdfTextMode.needsOcr) repo.ensureOcr(doc.id, page.id) else null
        progress(0.3f * (i + 1) / doc.pages.size)
        val layout = if (settings.pdfTextMode == PdfTextMode.RECONSTRUIDO) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.scannerpromax.pdf.DocLayoutFiles.read(image) }
        } else {
            null
        }
        PdfPageInput(image, ocr, binaryHint = binaryHintFor(page.edits.filter), layout = layout)
    }
    if (settings.pdfTextMode == PdfTextMode.SOLO_TEXTO && inputs.all { it.ocr == null || it.ocr.displayText.isBlank() }) {
        throw IOException("No hay texto reconocido para un PDF de solo texto")
    }
    val dir = File(container.appContext.cacheDir, "share").apply { mkdirs() }
    val out = File(dir, "$fileName.pdf")
    val options = PdfOptions(
        pageSize = settings.pdfPageSize,
        quality = settings.exportQuality,
        searchable = settings.pdfTextMode.needsOcr,
        textMode = settings.pdfTextMode,
    )
    return container.pdfExporter.export(inputs, options, out) { p -> progress(0.3f + 0.7f * p) }
}

/** Nombres de archivo únicos para compartir varios documentos a la vez: «Factura», «Factura (2)», «Factura (3)». */
internal fun uniqueShareNames(titles: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return titles.map { t ->
        val base = safeFileName(t)
        val n = (seen[base.lowercase()] ?: 0) + 1
        seen[base.lowercase()] = n
        if (n == 1) base else "$base ($n)"
    }
}
