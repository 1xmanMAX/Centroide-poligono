package com.scannerpromax.ui.home

import com.scannerpromax.domain.Document
import com.scannerpromax.domain.ScanMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

/** Lógica de Inicio: borrar con «Deshacer», selección múltiple, orden, último modo y nombres al compartir varios. */
class HomeLogicTest {

    private fun doc(id: String, title: String = id, created: Long = 0, updated: Long = 0) =
        Document(id = id, title = title, createdAt = created, updatedAt = updated)

    private fun deletes(window: Long, sink: MutableList<String>) =
        PendingDeletes(CoroutineScope(SupervisorJob() + Dispatchers.Default), window) { ids -> sink.addAll(ids) }

    @Test fun eliminarSeOcultaYSeBorraAlVencerElPlazo() = runBlocking {
        val borrados = Collections.synchronizedList(mutableListOf<String>())
        val d = deletes(80, borrados)
        d.schedule(listOf("a", "b"))
        assertEquals(setOf("a", "b"), d.pending.value)
        assertTrue("no se borra antes de tiempo", borrados.isEmpty())
        waitFor { borrados.size == 2 }
        assertEquals(listOf("a", "b"), borrados.toList())
        assertTrue(d.pending.value.isEmpty())
    }

    @Test fun deshacerDevuelveLosDocumentosYNoBorra() = runBlocking {
        val borrados = Collections.synchronizedList(mutableListOf<String>())
        val d = deletes(80, borrados)
        val lote = d.schedule(listOf("a"))
        d.undo(lote)
        assertTrue(d.pending.value.isEmpty())
        delay(200)
        assertTrue("deshecho: nunca se borra", borrados.isEmpty())
    }

    @Test fun salirDeInicioBorraYaLoPendiente() = runBlocking {
        val borrados = Collections.synchronizedList(mutableListOf<String>())
        val d = deletes(60_000, borrados)
        d.schedule(listOf("a"))
        d.schedule(listOf("b", "a")) // «a» ya estaba: no se duplica
        d.commitAll()
        waitFor { borrados.size == 2 }
        assertEquals(setOf("a", "b"), borrados.toSet())
    }

    @Test fun seleccion() {
        var sel = emptySet<String>()
        sel = HomeSelection.toggle(sel, "a")
        sel = HomeSelection.toggle(sel, "b")
        assertEquals(setOf("a", "b"), sel)
        sel = HomeSelection.toggle(sel, "a")
        assertEquals(setOf("b"), sel)
        val visibles = listOf("a", "b", "c")
        sel = HomeSelection.toggleAll(sel, visibles)
        assertEquals(setOf("a", "b", "c"), sel)
        assertEquals("todo elegido + «Todos» = ninguno", emptySet<String>(), HomeSelection.toggleAll(sel, visibles))
        assertEquals("se quitan los que ya no existen", setOf("a", "c"), HomeSelection.prune(sel, listOf("a", "c", "z")))
        assertEquals(listOf("c", "a"), HomeSelection.ordered(setOf("a", "c"), listOf("c", "b", "a")))
        assertEquals("3 seleccionados", HomeSelection.title(3))
        assertEquals("1 seleccionado", HomeSelection.title(1))
    }

    @Test fun orden() {
        val docs = listOf(
            doc("1", "Zapatos", created = 3, updated = 10),
            doc("2", "árbol", created = 1, updated = 30),
            doc("3", "Banco", created = 2, updated = 20),
        )
        assertEquals(listOf("2", "3", "1"), homeSorted(docs, HomeSort.MODIFIED).map { it.id })
        assertEquals(listOf("1", "3", "2"), homeSorted(docs, HomeSort.CREATED).map { it.id })
        assertEquals("orden alfabético español (sin distinguir tildes ni mayúsculas)", listOf("2", "3", "1"), homeSorted(docs, HomeSort.NAME).map { it.id })
        assertEquals(HomeSort.MODIFIED, HomeSort.of("DESCONOCIDO"))
    }

    @Test fun ultimoModoDeEscaneo() {
        assertEquals(ScanMode.ID_CARD, homeScanMode("ID_CARD"))
        assertEquals(ScanMode.BOOK, homeScanMode("BOOK"))
        assertEquals("Foto la cubre «Tomar foto»", ScanMode.DOCUMENT, homeScanMode("PHOTO"))
        assertEquals(ScanMode.DOCUMENT, homeScanMode(null))
        assertEquals(ScanMode.DOCUMENT, homeScanMode("FUTURO"))
        assertEquals("Escanear DNI", homeScanLabel(ScanMode.ID_CARD))
        assertEquals("Escanear", homeScanLabel(ScanMode.DOCUMENT))
    }

    @Test fun nombresUnicosAlCompartirVarios() {
        assertEquals(listOf("Factura", "Contrato", "Factura (2)", "factura (3)"), uniqueShareNames(listOf("Factura", "Contrato", "Factura", "factura")))
        assertEquals(listOf("a_b"), uniqueShareNames(listOf("a/b")))
    }

    @Test fun columnasAdaptativas() {
        val gap = 14.0
        fun cols(w: Int, min: Int) = adaptiveColumns(androidx.compose.ui.unit.Dp(w.toFloat()), androidx.compose.ui.unit.Dp(min.toFloat()), androidx.compose.ui.unit.Dp(gap.toFloat()))
        assertEquals("móvil vertical (360 dp − márgenes): 2 columnas", 2, cols(320, 132))
        assertEquals("móvil pequeño (320 dp): 2", 2, cols(280, 132))
        assertEquals("móvil horizontal: 4", 4, cols(700, 132))
        assertEquals("tablet: 7", 7, cols(1060, 132))
        assertEquals("lista en móvil: 1", 1, cols(320, 360))
        assertEquals("lista en tablet: 2", 2, cols(800, 360))
        assertEquals("nunca 0", 1, cols(10, 132))
    }

    private suspend fun waitFor(timeoutMs: Long = 3_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > end) throw AssertionError("tiempo agotado")
            delay(10)
        }
    }
}
