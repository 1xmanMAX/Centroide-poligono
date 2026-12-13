package com.scannerpromax.ui.home

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.scannerpromax.domain.Document
import com.scannerpromax.domain.ScanMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.text.Collator

/** Orden de los documentos en Inicio. */
enum class HomeSort(val label: String, val description: String) {
    MODIFIED("Última modificación", "Lo último que tocaste, primero"),
    CREATED("Fecha de creación", "Lo último que escaneaste, primero"),
    NAME("Nombre", "De la A a la Z");

    companion object {
        fun of(name: String?): HomeSort = entries.firstOrNull { it.name == name } ?: MODIFIED
    }
}

/**
 * Preferencias de la pantalla de Inicio (vista, orden, último modo de escaneo). DataStore propio («home_prefs») para no
 * mezclarlas con los ajustes de procesado ni cambiar su formato.
 */
data class HomePrefs(
    val gridMode: Boolean = true,
    val sort: HomeSort = HomeSort.MODIFIED,
    /** Modo con el que se escaneó la última vez desde Inicio: «Escanear» abre la cámara en él. */
    val lastScanMode: ScanMode = ScanMode.DOCUMENT,
)

private val Context.homePrefsStore: DataStore<Preferences> by preferencesDataStore(name = "home_prefs")

class HomePrefsRepository(private val context: Context) {
    private val store get() = context.homePrefsStore

    val prefs: Flow<HomePrefs>
        get() = store.data
            .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
            .map { it.toHomePrefs().also { p -> lastKnown = p } }
            .distinctUntilChanged()

    suspend fun update(transform: (HomePrefs) -> HomePrefs) {
        store.edit { p ->
            val n = transform(p.toHomePrefs())
            p[GRID] = n.gridMode
            p[SORT] = n.sort.name
            p[LAST_MODE] = n.lastScanMode.name
        }
    }

    internal companion object {
        /** Último valor leído (valor inicial al volver a Inicio: sin un frame con la vista por defecto). */
        @Volatile var lastKnown: HomePrefs = HomePrefs()

        val GRID = booleanPreferencesKey("grid_mode")
        val SORT = stringPreferencesKey("sort")
        val LAST_MODE = stringPreferencesKey("last_scan_mode")

        fun Preferences.toHomePrefs(): HomePrefs {
            val d = HomePrefs()
            return HomePrefs(
                gridMode = this[GRID] ?: d.gridMode,
                sort = HomeSort.of(this[SORT]),
                lastScanMode = homeScanMode(this[LAST_MODE]),
            )
        }
    }
}

/**
 * Modo de la cámara para «Escanear» desde Inicio: el último usado, salvo «Foto» (lo cubre «Tomar foto»/Foto GPS) o un
 * nombre desconocido (versión futura) → Documento.
 */
internal fun homeScanMode(name: String?): ScanMode =
    ScanMode.entries.firstOrNull { it.name == name }?.takeIf { it != ScanMode.PHOTO } ?: ScanMode.DOCUMENT

private val spanishCollator: Collator = Collator.getInstance(java.util.Locale.forLanguageTag("es-ES")).apply { strength = Collator.PRIMARY }

/** Documentos de Inicio en el orden elegido (estable: a igualdad, el más reciente primero). */
internal fun homeSorted(docs: List<Document>, sort: HomeSort): List<Document> = when (sort) {
    HomeSort.MODIFIED -> docs.sortedByDescending { it.updatedAt }
    HomeSort.CREATED -> docs.sortedWith(compareByDescending<Document> { it.createdAt }.thenByDescending { it.updatedAt })
    HomeSort.NAME -> docs.sortedWith { a, b ->
        val c = spanishCollator.compare(a.title.trim(), b.title.trim())
        if (c != 0) c else b.updatedAt.compareTo(a.updatedAt)
    }
}
