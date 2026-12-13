package com.scannerpromax.ui.navigation

import com.scannerpromax.domain.ScanMode

/** Rutas de navegación (contrato compartido por todas las pantallas). */
object Routes {
    const val HOME = "home"
    const val CAMERA = "camera?docId={docId}&mode={mode}&replace={replace}"
    const val REVIEW = "review/{docId}"
    const val EDITOR = "editor/{docId}/{pageId}"
    const val ID_CROP = "idcrop/{docId}/{pageId}?side={side}"
    const val EXPORT = "export/{docId}?pages={pages}"
    const val COMPRESS = "compress"
    const val SETTINGS = "settings"
    const val AI_MODELS = "settings/ai-models"
    const val CLOUD_AI = "settings/cloud-ai"
    const val ALBUMS = "albums"
    /** Bóveda (documentos esenciales cifrados). [settings] = abrir directamente Ajustes › Bóveda. */
    const val VAULT = "vault?settings={settings}&move={move}"
    /** [moveDocId] = documento que mover a la Bóveda en cuanto esté abierta (desde Inicio, si aún no existía). */
    fun vault(settings: Boolean = false, moveDocId: String? = null) =
        "vault?settings=${if (settings) 1 else 0}&move=${moveDocId.orEmpty()}"
    const val ALBUM = "album/{albumId}"
    const val ALBUM_CAMERA = "album/{albumId}/camera/{pageId}/{slotId}"
    const val ALBUM_CROP = "album/{albumId}/crop/{pageId}/{slotId}?src={src}"

    // Foto GPS (fotos georreferenciadas de obra; solo canal libre)
    const val GEO = "geo"
    const val GEO_PROJECT = "geo/p/{pid}"
    const val GEO_CAPTURE = "geo/p/{pid}/captura?inc={inc}&fase={fase}"
    const val GEO_PHOTO = "geo/p/{pid}/f/{fid}"
    const val GEO_INCIDENTS = "geo/p/{pid}/incidencias"
    const val GEO_EDIT = "geo/p/{pid}/editar"
    const val GEO_TAGS = "geo/p/{pid}/etiquetas"
    /**
     * Elegir proyecto y abrir la cámara. [auto] = botón «Tomar foto» de Inicio: va DIRECTO a la cámara del último
     * proyecto usado (o del único, o de uno nuevo rápido) y solo muestra la lista si hay varios y ninguno usado.
     */
    const val GEO_PICK = "geo/elegir?auto={auto}"
    fun geoPick(auto: Boolean = false) = "geo/elegir?auto=${if (auto) 1 else 0}"
    /** Formulario de un lote de fotos; [origen] "camara" (Guardar y seguir / Terminar) o "galeria". */
    const val GEO_BATCH = "geo/p/{pid}/lote/{lote}?origen={origen}"
    fun geoBatch(pid: String, lote: String, origen: String = "camara") = "geo/p/$pid/lote/$lote?origen=$origen"
    fun geoProject(pid: String) = "geo/p/$pid"
    fun geoCapture(pid: String, incId: String? = null, fase: String? = null) = "geo/p/$pid/captura?inc=${incId.orEmpty()}&fase=${fase.orEmpty()}"
    fun geoPhoto(pid: String, fid: String) = "geo/p/$pid/f/$fid"
    fun geoIncidents(pid: String) = "geo/p/$pid/incidencias"
    fun geoEdit(pid: String) = "geo/p/$pid/editar"
    fun geoTags(pid: String) = "geo/p/$pid/etiquetas"

    /** [docId] null = documento nuevo. */
    /** [replacePageId] = volver a escanear esa página: una sola captura que ocupa su lugar. */
    fun camera(mode: ScanMode = ScanMode.DOCUMENT, docId: String? = null, replacePageId: String? = null) =
        "camera?docId=${docId ?: ""}&mode=${mode.name}&replace=${replacePageId ?: ""}"
    fun review(docId: String) = "review/$docId"
    fun editor(docId: String, pageId: String) = "editor/$docId/$pageId"
    /** [side]: 0 anverso, 1 reverso, -1 la hoja con las dos caras. */
    fun idCrop(docId: String, pageId: String, side: Int = 0) = "idcrop/$docId/$pageId?side=$side"
    /**
     * [pageIds] = solo esas páginas (modo selección del Documento); null = todas. El valor se codifica otra vez
     * porque Navigation decodifica los argumentos una vez antes de entregarlos.
     */
    fun export(docId: String, pageIds: Collection<String>? = null) =
        com.scannerpromax.export.ExportSelection.encode(pageIds)
            ?.let { "export/$docId?pages=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: "export/$docId"

    fun album(albumId: String) = "album/$albumId"
    fun albumCamera(albumId: String, pageId: String, slotId: String) = "album/$albumId/camera/$pageId/$slotId"
    /** [src] = imagen nueva (relativa al álbum) que recortar; null = recortar otra vez el cromo pegado. */
    fun albumCrop(albumId: String, pageId: String, slotId: String, src: String? = null) =
        "album/$albumId/crop/$pageId/$slotId" + (src?.let { "?src=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: "")
}
