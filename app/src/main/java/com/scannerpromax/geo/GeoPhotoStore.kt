package com.scannerpromax.geo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.location.Geocoder
import android.net.Uri
import com.scannerpromax.BuildConfig
import com.scannerpromax.imaging.BitmapIO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.time.YearMonth
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Datos que acompañan a una toma (los elige el usuario antes de abrir la cámara). */
data class CaptureContext(
    val fix: GeoFix?,
    val headingDeg: Float?,
    val gnssOffsetMs: Long?,
    val captureTimeMs: Long,
    val partida: String? = null,
    val ref: String = "",
    val descripcion: String = "",
    val progresiva: String = "",
    val incidenciaId: String? = null,
    val fase: FaseIncidencia? = null,
    val fuente: FuenteFoto = FuenteFoto.NATIVA,
    /** Lote al que pertenece (flujo «tomar ahora, datos después»). */
    val loteId: String? = null,
    /** Se guarda «Sin datos» hasta que se rellena el formulario del lote. */
    val sinDatos: Boolean = false,
    /** La posición llegará después ([GeoPhotoStore.processInBackground] con `fixPendiente`). */
    val gpsPendiente: Boolean = false,
)

/**
 * «Foto GPS»: proyectos/obras con sus fotos georreferenciadas e incidencias, en
 * `filesDir/geofoto/proyectos/<pid>/` (db.json, logos/, fotos/<fid>/{original.jpg, foto.jpg}). Teselas del mapa en
 * `filesDir/geofoto/tiles/`.
 *
 * Modelo NO destructivo (en el dispositivo todo queda editable, a calidad máxima):
 * - `original.jpg` = el JPEG de la cámara (calidad 100), FUENTE DE VERDAD: nunca se recodifica (solo EXIF/XMP).
 * - El encuadre/recorte, el formato y el sello son PARÁMETROS (db.json + XMP): se cambian cuando se quiera sin perder nada.
 * - `foto.jpg` = vista previa con el sello (resolución completa, JPEG 100): caché regenerable desde el original
 *   ([restamp]). Las fotos antiguas que solo tienen `foto.jpg` con franja siguen funcionando igual.
 * - Ya no se guarda `recorte.jpg` (las versiones anteriores lo escribían; se borra al cargar).
 * - Al SALIR del dispositivo (ZIP, compartir) se hace todo para el panel: original → recorte → reducción (HD/Estándar,
 *   como Telegram) → sello a la resolución de salida → JPEG → EXIF/XMP ([panelPhoto]).
 *
 * Disponible solo en el canal libre ([enabled]): la versión de Google Play no declara el permiso de ubicación.
 */
class GeoPhotoStore(private val context: Context) {
    private val root = File(context.filesDir, "geofoto").apply { mkdirs() }
    private val projectsDir = File(root, "proyectos").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("geofoto", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()

    /**
     * Trabajo pesado sobre los archivos (sello, EXIF/XMP): de una foto en una (memoria: una foto de 12–17 MP
     * decodificada ocupa 50–70 MB) y nunca a la vez que otra escritura de metadatos de la misma foto.
     */
    private val fileMutex = Mutex()

    /** Procesado en segundo plano (sello + metadatos) de las fotos recién tomadas: no bloquea el disparador. */
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val _processing = MutableStateFlow<Set<String>>(emptySet())
    /** Ids de las fotos cuyo sello aún se está preparando. */
    val processing: StateFlow<Set<String>> = _processing.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<GeoSettings> = _settings.asStateFlow()

    private val _dbs = MutableStateFlow(loadAll())
    /** Proyectos por id. */
    val dbs: StateFlow<Map<String, ProyectoDb>> = _dbs.asStateFlow()

    val tiles: OsmTileCache by lazy {
        // User-Agent de la APP (política de OSM): nunca datos del usuario
        OsmTileCache(File(root, "tiles"), "EscanerProMax/${BuildConfig.VERSION_NAME} (Android; Foto GPS)")
    }

    // ------------------------------------------------------------------ ajustes

    private fun loadSettings(): GeoSettings = prefs.getString("settings", null)
        ?.let { runCatching { json.decodeFromString(GeoSettings.serializer(), it) }.getOrNull() } ?: GeoSettings()

    fun updateSettings(f: (GeoSettings) -> GeoSettings) {
        val n = f(_settings.value)
        _settings.value = n
        prefs.edit().putString("settings", json.encodeToString(GeoSettings.serializer(), n)).apply()
    }

    // ------------------------------------------------------------------ proyectos

    fun projectDir(pid: String) = File(projectsDir, pid)
    fun photoDir(pid: String, fid: String) = File(projectDir(pid), "fotos/$fid")
    fun stampedFile(m: GeoPhotoMeta) = File(photoDir(m.proyectoId, m.id), m.stampedFile)
    fun originalFile(m: GeoPhotoMeta) = File(photoDir(m.proyectoId, m.id), m.originalFile)

    /** `recorte.jpg` de versiones anteriores (ya no se usa: el recorte se aplica al vuelo desde el original). */
    private fun legacyCleanFile(m: GeoPhotoMeta) = File(photoDir(m.proyectoId, m.id), m.cleanFile)

    private fun loadAll(): Map<String, ProyectoDb> = projectsDir.listFiles()?.filter { it.isDirectory }
        ?.mapNotNull { d -> File(d, "db.json").takeIf { it.isFile }?.let { runCatching { json.decodeFromString(ProyectoDb.serializer(), it.readText()) }.getOrNull() } }
        ?.map { migrate(it) }
        ?.associateBy { it.proyecto.id }.orEmpty()

    /**
     * Fotos de versiones anteriores: sin formato (= se tomaron sin recorte) quedan como «Original» (nada cambia en
     * ellas; el encuadre se puede ajustar después), y su `recorte.jpg` (copia recortada, ya innecesaria) se borra si
     * el original existe. Si hubo cambios se guarda el db.json.
     */
    private fun migrate(db: ProyectoDb): ProyectoDb {
        for (m in db.fotos) {
            val legacy = legacyCleanFile(m)
            if (legacy.isFile && originalFile(m).isFile) legacy.delete()
        }
        if (db.fotos.none { it.formato == null }) return db
        val out = db.copy(fotos = db.fotos.map { if (it.formato == null) it.copy(formato = FormatoFoto.ORIGINAL, recorte = null) else it })
        runCatching { writeDb(out) }
        return out
    }

    fun db(pid: String): ProyectoDb? = _dbs.value[pid]

    private fun persist(db: ProyectoDb) {
        writeDb(db)
        _dbs.value = _dbs.value + (db.proyecto.id to db)
    }

    private fun writeDb(db: ProyectoDb) {
        val d = projectDir(db.proyecto.id).apply { mkdirs() }
        val f = File(d, "db.json")
        val tmp = File(d, ".db.tmp")
        tmp.writeText(json.encodeToString(ProyectoDb.serializer(), db))
        if (!tmp.renameTo(f)) { tmp.copyTo(f, true); tmp.delete() }
    }

    private suspend fun edit(pid: String, f: (ProyectoDb) -> ProyectoDb): ProyectoDb = mutex.withLock {
        withContext(Dispatchers.IO) {
            val cur = _dbs.value[pid] ?: throw IllegalStateException("Proyecto inexistente")
            f(cur).also { persist(it) }
        }
    }

    suspend fun createProject(nombre: String): Proyecto = mutex.withLock {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val p = Proyecto(id = "P" + UUID.randomUUID().toString().take(8), nombre = nombre.trim().ifEmpty { "Obra" }, creadoMs = now, usadoMs = now)
            persist(ProyectoDb(p))
            p
        }
    }

    /**
     * Cambia los datos del proyecto. Si cambian los logos o el sello: las fotos ya tomadas que aún no guardaban su
     * sello (fotos antiguas) se quedan con el ANTERIOR (así no cambian salvo que se elija «Volver a estampar») y, si
     * cambian los logos, sube [Proyecto.logoVersion].
     */
    suspend fun updateProject(pid: String, f: (Proyecto) -> Proyecto) {
        edit(pid) { db -> withStampChange(db, f(db.proyecto)) }
    }

    private fun withStampChange(db: ProyectoDb, nuevo: Proyecto): ProyectoDb {
        val old = db.proyecto
        val logosChanged = nuevo.logos != old.logos
        if (!logosChanged && nuevo.stamp == old.stamp) return db.copy(proyecto = nuevo)
        val p = if (logosChanged && nuevo.logoVersion == old.logoVersion) nuevo.copy(logoVersion = old.logoVersion + 1) else nuevo
        return db.copy(proyecto = p, fotos = db.fotos.map { it.frozen(old) })
    }

    /** La foto con su sello fijado (si aún no lo tenía, el de [p]). */
    private fun GeoPhotoMeta.frozen(p: Proyecto) = copy(
        stampLogos = stampLogos ?: p.logos,
        stampCfg = stampCfg ?: p.stamp,
        logoVersion = logoVersion ?: p.logoVersion,
    )

    /**
     * Proyecto creado al momento (sin preguntar nada) para «Tomar foto» cuando aún no hay ninguno: «Obra 1», «Obra 2»…
     * con el periodo del mes actual. El nombre se cambia luego tocándolo en la cámara o en la carpeta.
     */
    suspend fun createQuickProject(nowMs: Long = System.currentTimeMillis()): Proyecto {
        val names = _dbs.value.values.map { it.proyecto.nombre }.toSet()
        val nombre = generateSequence(1) { it + 1 }.map { "Obra $it" }.first { it !in names }
        val p = createProject(nombre)
        addMonth(p.id, YearMonth.from(java.time.Instant.ofEpochMilli(nowMs).atZone(java.time.ZoneId.systemDefault())))
        updateSettings { it.copy(proyectoActivo = p.id) }
        return db(p.id)!!.proyecto
    }

    /** Marca el proyecto como el último usado (orden de las carpetas de Inicio y destino de «Tomar foto»). */
    suspend fun markUsed(pid: String, nowMs: Long = System.currentTimeMillis()) {
        if (settings.value.proyectoActivo != pid) updateSettings { it.copy(proyectoActivo = pid) }
        if (db(pid) != null) runCatching { edit(pid) { it.copy(proyecto = it.proyecto.copy(usadoMs = nowMs)) } }
    }

    /** Formato de salida de las fotos nuevas del proyecto (no cambia las ya tomadas). */
    suspend fun setFormato(pid: String, f: FormatoFoto) = edit(pid) { it.copy(proyecto = it.proyecto.copy(formato = f)) }

    /** Archiva (o recupera) el proyecto: archivado no sale al elegir proyecto para tomar fotos. */
    suspend fun setArchived(pid: String, archived: Boolean) = updateProject(pid) { it.copy(archivado = archived) }

    suspend fun deleteProject(pid: String) = mutex.withLock {
        withContext(Dispatchers.IO) { projectDir(pid).deleteRecursively(); _dbs.value = _dbs.value - pid }
    }

    // ------------------------------------------------------------------ logos (versionados)

    private fun newLogoName(p: Proyecto) = "logos/logo_v${p.logoVersion + 1}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.png"

    /** Guarda [bmp] (PNG con transparencia) como archivo de logo [name]. */
    private fun writeLogo(pid: String, name: String, bmp: Bitmap) {
        val out = File(projectDir(pid), name).apply { parentFile!!.mkdirs() }
        val tmp = File(out.parentFile, ".${out.name}.tmp")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!tmp.renameTo(out)) { tmp.copyTo(out, true); tmp.delete() }
    }

    /**
     * Añade un logo desde un archivo (≤ 1024 px), o REEMPLAZA [replace] (misma posición). [crop] = recorte en
     * fracciones de la imagen (0..1); [autoTrim] = quitar márgenes vacíos (transparentes o del color del borde). Siempre
     * se crea un archivo nuevo (versión nueva): el anterior se conserva mientras lo usen fotos ya tomadas.
     */
    suspend fun addLogoFile(pid: String, src: File, replace: String? = null, crop: RectF? = null, autoTrim: Boolean = false): String? = runCatching {
        val p = db(pid)?.proyecto ?: return null
        val name = newLogoName(p)
        withContext(Dispatchers.IO) {
            val bmp = LogoTools.process(BitmapIO.decode(src.absolutePath, 1024 * 1024), crop, autoTrim)
            try { writeLogo(pid, name, bmp) } finally { bmp.recycle() }
        }
        updateProject(pid) { pr ->
            val i = replace?.let { pr.logos.indexOf(it) } ?: -1
            pr.copy(logos = if (i >= 0) pr.logos.toMutableList().also { it[i] = name } else pr.logos + name)
        }
        if (replace != null) deleteLogoFileIfUnused(pid, replace)
        name
    }.getOrNull()

    /** Añade (o reemplaza) un logo elegido de la galería. */
    suspend fun addLogo(pid: String, uri: Uri, replace: String? = null, crop: RectF? = null, autoTrim: Boolean = false): Boolean {
        val tmp = File(context.cacheDir, "logo_in_${System.nanoTime()}")
        return try {
            withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } } }
            addLogoFile(pid, tmp, replace, crop, autoTrim) != null
        } catch (e: Exception) {
            false
        } finally {
            tmp.delete()
        }
    }

    /** Recorta un logo actual (crea una versión nueva en su lugar). */
    suspend fun cropLogo(pid: String, rel: String, crop: RectF?, autoTrim: Boolean): Boolean {
        val f = File(projectDir(pid), rel).takeIf { it.isFile } ?: return false
        return addLogoFile(pid, f, replace = rel, crop = crop, autoTrim = autoTrim) != null
    }

    suspend fun removeLogo(pid: String, rel: String) {
        updateProject(pid) { it.copy(logos = it.logos - rel) }
        deleteLogoFileIfUnused(pid, rel)
    }

    /** Cambia el orden de los logos (se dibujan de izquierda a derecha). */
    suspend fun moveLogo(pid: String, rel: String, delta: Int) = updateProject(pid) { p ->
        val i = p.logos.indexOf(rel); val j = i + delta
        if (i < 0 || j !in p.logos.indices) p else p.copy(logos = p.logos.toMutableList().also { it.add(j, it.removeAt(i)) })
    }

    /** Borra el archivo de un logo que ya no es del proyecto ni lo usa ninguna foto. */
    private suspend fun deleteLogoFileIfUnused(pid: String, rel: String) {
        val db = db(pid) ?: return
        if (rel in db.proyecto.logos || db.fotos.any { rel in (it.stampLogos ?: db.proyecto.logos) }) return
        withContext(Dispatchers.IO) { File(projectDir(pid), rel).delete() }
    }

    fun loadLogos(p: Proyecto): List<Bitmap> = loadLogos(p.id, p.logos)

    fun loadLogos(pid: String, rels: List<String>): List<Bitmap> = rels.mapNotNull { rel ->
        File(projectDir(pid), rel).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.absolutePath) }
    }

    // ------------------------------------------------------------------ partidas

    suspend fun addPartida(pid: String, partida: Partida): Boolean {
        if (partida.codigo.isBlank() || db(pid)?.proyecto?.partidas?.any { it.codigo == partida.codigo } == true) return false
        updateProject(pid) { it.copy(partidas = it.partidas + partida) }
        return true
    }

    /** Añade varias (pegadas del presupuesto: «código nombre» por línea); devuelve cuántas eran nuevas. */
    suspend fun addPartidas(pid: String, text: String): Int {
        val cur = db(pid)?.proyecto?.partidas.orEmpty().map { it.codigo }.toSet()
        val nuevas = parsePartidas(text).filter { it.codigo !in cur }
        if (nuevas.isNotEmpty()) updateProject(pid) { it.copy(partidas = (it.partidas + nuevas).distinctBy { p -> p.codigo }) }
        return nuevas.size
    }

    suspend fun movePartida(pid: String, codigo: String, delta: Int) = updateProject(pid) { p ->
        val i = p.partidas.indexOfFirst { it.codigo == codigo }; val j = i + delta
        if (i < 0 || j !in p.partidas.indices) p else p.copy(partidas = p.partidas.toMutableList().also { it.add(j, it.removeAt(i)) })
    }

    /** N° de fotos e incidencias que usan la partida. */
    fun partidaUsage(pid: String, codigo: String): Pair<Int, Int> {
        val db = db(pid) ?: return 0 to 0
        return db.fotos.count { it.partida == codigo } to db.incidencias.count { codigo in it.partidas }
    }

    /**
     * Cambia el código y/o el nombre de una partida: se actualizan las fotos, las incidencias y la última usada, y se
     * reescriben los metadatos de sus fotos (solo EXIF/XMP: el sello no muestra la partida). Falso si el código nuevo
     * ya es de otra partida.
     */
    suspend fun renamePartida(pid: String, oldCode: String, nueva: Partida): Boolean {
        val n = Partida(nueva.codigo.trim(), nueva.nombre.trim())
        val cur = db(pid) ?: return false
        if (n.codigo.isBlank() || (n.codigo != oldCode && cur.proyecto.partidas.any { it.codigo == n.codigo })) return false
        var affected: List<String> = emptyList()
        edit(pid) { db ->
            affected = db.fotos.filter { it.partida == oldCode }.map { it.id }
            db.copy(
                proyecto = db.proyecto.copy(
                    partidas = db.proyecto.partidas.map { if (it.codigo == oldCode) n else it },
                    ultimaPartida = if (db.proyecto.ultimaPartida == oldCode) n.codigo else db.proyecto.ultimaPartida,
                ),
                fotos = db.fotos.map { if (it.partida == oldCode) it.copy(partida = n.codigo) else it },
                incidencias = db.incidencias.map { i -> if (oldCode in i.partidas) i.copy(partidas = i.partidas.map { if (it == oldCode) n.codigo else it }) else i },
            )
        }
        for (fid in affected) runCatching { rewriteMetadata(pid, fid) }
        return true
    }

    /** Quita la partida del proyecto, de sus fotos (quedan «sin partida») y de las incidencias. */
    suspend fun deletePartida(pid: String, codigo: String) {
        var affected: List<String> = emptyList()
        edit(pid) { db ->
            affected = db.fotos.filter { it.partida == codigo }.map { it.id }
            db.copy(
                proyecto = db.proyecto.copy(
                    partidas = db.proyecto.partidas.filterNot { it.codigo == codigo },
                    ultimaPartida = db.proyecto.ultimaPartida.takeIf { it != codigo },
                ),
                fotos = db.fotos.map { if (it.partida == codigo) it.copy(partida = null) else it },
                incidencias = db.incidencias.map { i -> if (codigo in i.partidas) i.copy(partidas = i.partidas - codigo) else i },
            )
        }
        for (fid in affected) runCatching { rewriteMetadata(pid, fid) }
    }

    // ------------------------------------------------------------------ etiquetas

    /** N° de fotos con la etiqueta. */
    fun etiquetaUsage(pid: String, nombre: String): Int = db(pid)?.fotos?.count { Etiquetas.tiene(it.etiquetas, nombre) } ?: 0

    /** Crea una etiqueta de una palabra (normalizada); si ya existe archivada, error que lo explica. */
    suspend fun createEtiqueta(pid: String, raw: String): Etiquetas.Validacion {
        val cur = db(pid) ?: return Etiquetas.Validacion.Error("Proyecto inexistente")
        val v = Etiquetas.validar(raw, cur.proyecto.etiquetas)
        if (v is Etiquetas.Validacion.Ok) updateProject(pid) { it.copy(etiquetas = Etiquetas.crear(it.etiquetas, v.nombre)) }
        return v
    }

    /** Renombra la etiqueta en el proyecto y en TODAS sus fotos (con sus metadatos EXIF/XMP). */
    suspend fun renameEtiqueta(pid: String, viejo: String, raw: String): Etiquetas.Validacion {
        val cur = db(pid) ?: return Etiquetas.Validacion.Error("Proyecto inexistente")
        val v = Etiquetas.validar(raw, cur.proyecto.etiquetas, excepto = viejo)
        if (v !is Etiquetas.Validacion.Ok) return v
        var affected: List<String> = emptyList()
        edit(pid) { db ->
            affected = db.fotos.filter { Etiquetas.tiene(it.etiquetas, viejo) }.map { it.id }
            db.copy(
                proyecto = db.proyecto.copy(
                    etiquetas = Etiquetas.renombrar(db.proyecto.etiquetas, viejo, v.nombre),
                    ultimaEtiqueta = db.proyecto.ultimaEtiqueta?.let { if (Etiquetas.clave(it) == Etiquetas.clave(viejo)) v.nombre else it },
                ),
                fotos = db.fotos.map { if (it.id in affected) it.copy(etiquetas = Etiquetas.renombrarEnFoto(it.etiquetas, viejo, v.nombre)) else it },
            )
        }
        for (fid in affected) runCatching { rewriteMetadata(pid, fid) }
        return v
    }

    /** Archivar: sale de las pestañas y de los chips para elegir; sus fotos la conservan (y siguen en «Todo»). */
    suspend fun archiveEtiqueta(pid: String, nombre: String, archivada: Boolean) =
        updateProject(pid) { it.copy(etiquetas = Etiquetas.archivar(it.etiquetas, nombre, archivada)) }

    suspend fun moveEtiqueta(pid: String, nombre: String, delta: Int) =
        updateProject(pid) { it.copy(etiquetas = Etiquetas.mover(it.etiquetas, nombre, delta)) }

    /** Elimina la etiqueta del proyecto y la quita de sus fotos (con sus metadatos). */
    suspend fun deleteEtiqueta(pid: String, nombre: String) {
        var affected: List<String> = emptyList()
        edit(pid) { db ->
            affected = db.fotos.filter { Etiquetas.tiene(it.etiquetas, nombre) }.map { it.id }
            db.copy(
                proyecto = db.proyecto.copy(
                    etiquetas = Etiquetas.eliminar(db.proyecto.etiquetas, nombre),
                    ultimaEtiqueta = db.proyecto.ultimaEtiqueta?.takeIf { Etiquetas.clave(it) != Etiquetas.clave(nombre) },
                ),
                fotos = db.fotos.map { if (it.id in affected) it.copy(etiquetas = Etiquetas.quitarDeFoto(it.etiquetas, nombre)) else it },
            )
        }
        for (fid in affected) runCatching { rewriteMetadata(pid, fid) }
    }

    /**
     * Pone [poner] y quita [quitar] en las fotos [fids] («Etiquetar (n)» de la galería, ficha de la foto). Las que se
     * ponen quedan en la lista del proyecto. Devuelve cuántas fotos cambiaron.
     */
    suspend fun tagPhotos(pid: String, fids: Collection<String>, poner: List<String>, quitar: List<String> = emptyList()): Int {
        val ponerN = poner.mapNotNull { Etiquetas.normalizar(it) }
        var changed: List<String> = emptyList()
        edit(pid) { db ->
            val nuevas = db.fotos.associate { f ->
                f.id to if (f.id in fids) Etiquetas.cambiarEnFoto(f.etiquetas, ponerN, quitar) else f.etiquetas
            }
            changed = db.fotos.filter { it.id in fids && nuevas[it.id] != it.etiquetas }.map { it.id }
            db.copy(
                proyecto = db.proyecto.copy(etiquetas = ponerN.fold(db.proyecto.etiquetas) { l, e -> Etiquetas.crear(l, e) }),
                fotos = db.fotos.map { if (it.id in changed) it.copy(etiquetas = nuevas.getValue(it.id)) else it },
            )
        }
        for (fid in changed) runCatching { rewriteMetadata(pid, fid) }
        return changed.size
    }

    /** «Crear etiquetas desde partidas»: una por partida (su nombre en una palabra). Devuelve cuántas se crearon. */
    suspend fun createEtiquetasDesdePartidas(pid: String): Int {
        val cur = db(pid) ?: return 0
        val nuevas = Etiquetas.desdePartidas(cur.proyecto.partidas, cur.proyecto.etiquetas)
        if (nuevas.isNotEmpty()) updateProject(pid) { p -> p.copy(etiquetas = nuevas.fold(p.etiquetas) { l, e -> Etiquetas.crear(l, e) }) }
        return nuevas.size
    }

    // ------------------------------------------------------------------ periodos

    /** Crea o cambia un periodo (por id). Falso si falta el nombre o las fechas están al revés. */
    suspend fun upsertPeriodo(pid: String, periodo: Periodo): Boolean {
        if (periodo.hastaDia < periodo.desdeDia || periodo.nombre.isBlank()) return false
        updateProject(pid) { p -> p.copy(periodos = (p.periodos.filterNot { it.id == periodo.id } + periodo.copy(nombre = periodo.nombre.trim())).sortedBy { it.desdeDia }) }
        return true
    }

    suspend fun deletePeriodo(pid: String, id: String) = updateProject(pid) { p -> p.copy(periodos = p.periodos.filterNot { it.id == id }) }

    fun newPeriodoId(): String = "R" + UUID.randomUUID().toString().take(8)

    /** Añade el periodo mensual de [ym] («Noviembre 2026») si no existe. */
    suspend fun addMonth(pid: String, ym: YearMonth, nombre: String? = null) = updateProject(pid) { p ->
        val id = "M$ym"
        if (p.periodos.any { it.id == id }) p
        else p.copy(periodos = (p.periodos + Periodo(id, nombre ?: monthName(ym), ym.atDay(1).toEpochDay(), ym.atEndOfMonth().toEpochDay())).sortedBy { it.desdeDia })
    }

    // ------------------------------------------------------------------ incidencias

    suspend fun createIncident(pid: String, tipo: TipoIncidencia, partidas: List<String>, descripcion: String, inicioMs: Long): Incidencia {
        var inc: Incidencia? = null
        edit(pid) { db ->
            val n = db.proyecto.ultimoNumeroIncidencia + 1
            val i = Incidencia("I" + UUID.randomUUID().toString().take(8), n, tipo, partidas, descripcion.trim(), inicioMs)
            inc = i
            db.copy(proyecto = db.proyecto.copy(ultimoNumeroIncidencia = n), incidencias = db.incidencias + i)
        }
        return inc!!
    }

    suspend fun updateIncident(pid: String, iid: String, f: (Incidencia) -> Incidencia) {
        edit(pid) { db -> db.copy(incidencias = db.incidencias.map { if (it.id == iid) f(it) else it }) }
        // los metadatos de sus fotos citan el tipo de la incidencia
        db(pid)?.fotos?.filter { it.incidenciaId == iid }?.forEach { runCatching { rewriteMetadata(pid, it.id) } }
    }

    suspend fun deleteIncident(pid: String, iid: String) {
        edit(pid) { db ->
            db.copy(
                incidencias = db.incidencias.filterNot { it.id == iid },
                fotos = db.fotos.map { if (it.incidenciaId == iid) it.copy(incidenciaId = null, fase = null) else it },
            )
        }
    }

    // ------------------------------------------------------------------ fotos

    /** Dirección aproximada (Geocoder del sistema, si existe; necesita red en casi todos los equipos). */
    @Suppress("DEPRECATION")
    fun reverseGeocode(fix: GeoFix): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        val a = Geocoder(context, Locale("es", "PE")).getFromLocation(fix.lat, fix.lon, 1)?.firstOrNull() ?: return null
        listOfNotNull(a.thoroughfare?.let { t -> listOfNotNull(t, a.subThoroughfare).joinToString(" ") }, a.locality ?: a.subAdminArea, a.adminArea)
            .distinct().joinToString(", ").ifBlank { a.getAddressLine(0) }
    }.getOrNull()

    /**
     * Archivo temporal para un disparo de la cámara de la app. Con [pid] el nombre lleva el proyecto
     * (`geo_<pid>__<ms>.jpg`): si el proceso muere antes de registrarlo, [recoverPending] lo recupera en su obra.
     */
    fun newShotFile(pid: String? = null): File {
        val name = if (pid.isNullOrBlank()) "geo_${System.currentTimeMillis()}.jpg" else "geo_${pid}__${System.currentTimeMillis()}.jpg"
        return File(shotsDir(), name).apply { parentFile!!.mkdirs() }
    }

    /** Archivo para la cámara del TELÉFONO (otra carpeta: su resultado puede llegar tras recrearse el proceso). */
    fun newNativeShotFile(pid: String? = null): File =
        File(context.cacheDir, "geo_native/geo_${pid.orEmpty()}__${System.currentTimeMillis()}.jpg").apply { parentFile!!.mkdirs() }

    private fun shotsDir() = File(context.cacheDir, "geo_shots")

    /**
     * Guarda la foto [shot] (JPEG de la cámara; se mueve dentro del proyecto, sin recodificar = original intacto) y
     * crea la copia con el sello. Metadatos EXIF + XMP en las dos. (Todo seguido: ver [registerPhoto] +
     * [processInBackground] para no hacer esperar al usuario.)
     */
    suspend fun addPhoto(pid: String, shot: File, ctx: CaptureContext): GeoPhotoMeta {
        val m = registerPhoto(pid, shot, ctx)
        return finishPhoto(pid, m.id) ?: photo(pid, m.id) ?: m
    }

    /**
     * Paso RÁPIDO al disparar: número correlativo, original movido al proyecto y registro en la base de datos (ya
     * aparece en la galería y en el lote). Sin dirección, sin sello ni metadatos: eso lo hace [finishPhoto].
     */
    suspend fun registerPhoto(pid: String, shot: File, ctx: CaptureContext): GeoPhotoMeta {
        val fid = "F" + UUID.randomUUID().toString().take(8)
        var meta: GeoPhotoMeta? = null
        edit(pid) { db ->
            val n = db.proyecto.ultimoNumeroFoto + 1
            val tz = TimeZone.getDefault()
            val m = GeoPhotoMeta(
                id = fid, proyectoId = pid, numero = n,
                captureTimeMs = ctx.captureTimeMs,
                timeZoneId = tz.id,
                tzOffsetMinutes = tz.getOffset(ctx.captureTimeMs) / 60_000,
                gnssTimeMs = if (ctx.fix?.provider == "gps" && ctx.gnssOffsetMs != null) ctx.captureTimeMs + ctx.gnssOffsetMs else null,
                fix = ctx.fix, headingDeg = ctx.headingDeg,
                partida = ctx.partida?.takeIf { it.isNotBlank() }, ref = ctx.ref.trim(), descripcion = ctx.descripcion.trim(),
                progresiva = ctx.progresiva.trim(), incidenciaId = ctx.incidenciaId, fase = ctx.fase?.takeIf { ctx.incidenciaId != null },
                fuente = ctx.fuente,
                institution = db.proyecto.entidad.ifBlank { db.proyecto.contratista }, project = db.proyecto.nombre,
                loteId = ctx.loteId, sinDatos = ctx.sinDatos, gpsPendiente = ctx.gpsPendiente && ctx.fix == null,
                // el sello de ESTE momento (cambiar luego el logo o el sello del proyecto no la altera)
                stampLogos = db.proyecto.logos, stampCfg = db.proyecto.stamp, logoVersion = db.proyecto.logoVersion,
            )
            val d = photoDir(pid, fid).apply { mkdirs() }
            val original = File(d, m.originalFile)
            if (!shot.renameTo(original)) { shot.copyTo(original, true); shot.delete() }
            // formato del proyecto: una foto en vertical se recorta centrada a horizontal (solo los bytes de cabecera)
            val formato = db.proyecto.formato
            val (w, h) = runCatching { BitmapIO.decodeBounds(original.absolutePath) }.getOrDefault(0 to 0)
            val withCrop = m.copy(formato = formato, recorte = CropMath.autoCrop(w, h, formato))
            meta = withCrop
            db.copy(proyecto = db.proyecto.copy(ultimoNumeroFoto = n, usadoMs = maxOf(db.proyecto.usadoMs, ctx.captureTimeMs)), fotos = db.fotos + withCrop)
        }
        return meta!!
    }

    /** Paso LENTO: dirección (Geocoder), sello y metadatos de la foto ya registrada. */
    suspend fun finishPhoto(pid: String, fid: String): GeoPhotoMeta? {
        val m = photo(pid, fid) ?: return null
        if (m.address == null) {
            val address = m.fix?.let { f -> withContext(Dispatchers.IO) { reverseGeocode(f) } }
            if (address != null) edit(pid) { db -> db.copy(fotos = db.fotos.map { if (it.id == fid) it.copy(address = address) else it }) }
        }
        return restamp(pid, fid)
    }

    /**
     * Lanza [finishPhoto] en segundo plano (sigue aunque se cierre la pantalla); ver [processing]. Con [fixPendiente]
     * (foto registrada sin posición), primero se espera la posición y se guarda en la foto (con la hora GNSS si llega
     * [gnssOffsetMs]); así el disparo nunca espera al GPS y [awaitProcessing] cubre también esa espera.
     */
    fun processInBackground(
        pid: String, fid: String,
        fixPendiente: (suspend () -> GeoFix?)? = null,
        gnssOffsetMs: Long? = null,
        onDone: suspend (GeoPhotoMeta?) -> Unit = {},
    ): Job {
        val job = background.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            try {
                if (fixPendiente != null) {
                    val fix = runCatching { fixPendiente() }.getOrNull()
                    runCatching { setPendingFix(pid, fid, fix, gnssOffsetMs) }
                }
                val m = runCatching { finishPhoto(pid, fid) }.getOrNull()
                runCatching { onDone(m) }
            } finally {
                // (si mientras tanto se pidió otro trabajo de la misma foto, p. ej. «Ajustar encuadre», sigue marcada)
                if (jobs[fid] === self || jobs[fid] == null) { _processing.update { it - fid }; jobs.remove(fid) }
            }
        }
        _processing.update { it + fid }
        jobs[fid] = job
        job.start()
        return job
    }

    /** Pone la posición que llegó después del disparo (o ninguna) y quita la marca de «GPS pendiente». */
    suspend fun setPendingFix(pid: String, fid: String, fix: GeoFix?, gnssOffsetMs: Long? = null) {
        edit(pid) { db ->
            db.copy(fotos = db.fotos.map { m ->
                if (m.id != fid) m else m.copy(
                    fix = m.fix ?: fix, gpsPendiente = false,
                    gnssTimeMs = m.gnssTimeMs ?: if (fix?.provider == "gps" && gnssOffsetMs != null) m.capturaRealMs + gnssOffsetMs else null,
                )
            })
        }
    }

    private val recovered = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Recuperación tras la muerte del proceso (una vez por proceso; se llama al abrir Foto GPS):
     *  1. disparos de la cámara que quedaron en `cache/geo_shots` sin registrar (anteriores al arranque del proceso:
     *     ninguno puede estar aún en curso) → se registran en su obra (el nombre lleva el proyecto; si no, la última
     *     usada) en un lote «Sin datos» propio, con la hora del archivo;
     *  2. fotos de la cámara del teléfono abandonadas (`cache/geo_native`, de hace más de 1 h);
     *  3. fotos registradas sin `foto.jpg` (su sello en segundo plano se cortó) → se vuelven a poner en cola;
     *  4. fotos con «GPS pendiente» → sin posición (ya no se puede saber).
     * Devuelve el trabajo (null si ya se hizo en este proceso).
     */
    fun recoverPending(processStartWallMs: Long = processStartWallMs(), force: Boolean = false): Job? {
        if (!recovered.compareAndSet(false, true) && !force) return null
        return background.launch {
            runCatching { recoverOrphanShots(shotsDir(), processStartWallMs) }
            runCatching { recoverOrphanShots(File(context.cacheDir, "geo_native"), minOf(processStartWallMs, System.currentTimeMillis() - 3_600_000L)) }
            for (db in _dbs.value.values) for (m in db.fotos) {
                if (m.gpsPendiente && jobs[m.id] == null) runCatching { setPendingFix(db.proyecto.id, m.id, null) }
                if (jobs[m.id] == null && !stampedFile(m).isFile && originalFile(m).isFile) processInBackground(db.proyecto.id, m.id)
            }
        }
    }

    private suspend fun recoverOrphanShots(dir: File, before: Long) {
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".jpg") && it.lastModified() < before }.orEmpty()
        if (files.isEmpty()) return
        val lotes = HashMap<String, String>()
        for (f in files.sortedBy { it.lastModified() }) {
            if (f.length() == 0L) { f.delete(); continue }
            val named = f.name.removePrefix("geo_").substringBefore("__", "").takeIf { f.name.contains("__") && it.isNotEmpty() }
            val pid = named?.takeIf { _dbs.value.containsKey(it) }
                ?: settings.value.proyectoActivo?.takeIf { _dbs.value.containsKey(it) }
                ?: _dbs.value.values.maxByOrNull { it.proyecto.usadoMs }?.proyecto?.id
                ?: continue
            val lote = lotes.getOrPut(pid) { newLoteId() }
            val m = registerPhoto(pid, f, CaptureContext(null, null, null, f.lastModified(), fuente = FuenteFoto.INTERNA, loteId = lote, sinDatos = true))
            processInBackground(pid, m.id)
        }
    }

    /** Hora de reloj (ms) a la que arrancó este proceso. */
    private fun processStartWallMs(): Long = runCatching {
        System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime())
    }.getOrDefault(0L)

    /**
     * Re-estampa con mapa, SIN bloquear las fotos nuevas, las que se estamparon sin conexión: en segundo plano, una a
     * una y solo cuando no hay ninguna foto nueva en proceso; antes comprueba que sus teselas se pueden obtener (sin
     * decodificar la foto). Una sola tanda a la vez.
     */
    fun restampOfflineInBackground(): Job? {
        if (offlineJob?.isActive == true) return null
        return background.launch {
            for (db in _dbs.value.values) for (m in db.fotos) if (m.mapState == MapState.OFFLINE) {
                while (_processing.value.isNotEmpty()) kotlinx.coroutines.delay(1_000)
                val fix = m.fix ?: continue
                val zoom = (m.stampCfg ?: db.proyecto.stamp).mapZoom
                val tilesOk = runCatching { MapRenderer.tilesAvailable(fix, tiles, zoom) }.getOrDefault(false)
                if (!tilesOk) return@launch // sin red de verdad: se intentará en otra ocasión
                runCatching { restamp(db.proyecto.id, m.id) }
            }
        }.also { offlineJob = it }
    }
    @Volatile private var offlineJob: Job? = null

    /**
     * Tarea en el ámbito del almacén (no se cancela al salir de la pantalla): registrar una foto recién tomada no
     * debe quedarse a medias si el usuario cierra la cámara justo después de disparar.
     */
    fun launchBackground(block: suspend CoroutineScope.() -> Unit): Job = background.launch(block = block)

    /** Espera a que terminen los procesados en segundo plano de [fids] (los que no están en curso, al momento). */
    suspend fun awaitProcessing(fids: Collection<String>) {
        fids.mapNotNull { jobs[it] }.joinAll()
    }

    // ------------------------------------------------------------------ lotes («tomar ahora, datos después»)

    fun newLoteId(): String = "L" + UUID.randomUUID().toString().take(8)

    /** Crea o actualiza el estado del lote (Normal/Problema e incidencia elegidos en la cámara). */
    suspend fun upsertLote(pid: String, lote: Lote) {
        edit(pid) { db -> db.copy(lotes = db.lotes.filterNot { it.id == lote.id } + lote) }
    }

    suspend fun removeLote(pid: String, loteId: String) {
        if (db(pid)?.lotes?.any { it.id == loteId } != true) return
        edit(pid) { db -> db.copy(lotes = db.lotes.filterNot { it.id == loteId }) }
    }

    /**
     * Aplica los MISMOS datos a todas las fotos [fids] (un lote): partida, descripciones, progresiva, etiquetas e
     * incidencia. Con problema: incidencia NUEVA (empieza con la primera foto del lote) o continuación de una
     * abierta; fase FIN la cierra con la hora de la última foto. Solo metadatos (EXIF/XMP + BD): el sello no cambia.
     * Las fotos dejan de estar «Sin datos» y el lote se borra. Devuelve la incidencia usada (o null si todo normal).
     */
    suspend fun applyBatch(pid: String, fids: List<String>, data: DatosLote, nowMs: Long = System.currentTimeMillis()): Incidencia? {
        awaitProcessing(fids)
        val cur = db(pid) ?: throw IllegalStateException("Proyecto inexistente")
        val fotos = cur.fotos.filter { it.id in fids }
        val t0 = fotos.minOfOrNull { it.captureTimeMs } ?: nowMs
        val t1 = fotos.maxOfOrNull { it.captureTimeMs } ?: nowMs
        val pr = data.problema
        var inc: Incidencia? = null
        if (pr != null) {
            val existing = pr.incidenciaId?.let { id -> cur.incidencias.firstOrNull { it.id == id } }
            if (existing == null) {
                val created = createIncident(pid, pr.tipo, pr.partidas, pr.descripcion, t0)
                if (pr.fase == FaseIncidencia.FIN) updateIncident(pid, created.id) { it.copy(finMs = t1) }
                inc = db(pid)?.incidencias?.firstOrNull { it.id == created.id } ?: created
            } else {
                val desc = pr.descripcion.trim()
                updateIncident(pid, existing.id) { i ->
                    i.copy(
                        partidas = (i.partidas + pr.partidas).distinct(),
                        descripcion = when {
                            desc.isEmpty() || i.descripcion.contains(desc) -> i.descripcion
                            i.descripcion.isBlank() -> desc
                            else -> i.descripcion + "\n" + desc
                        },
                        finMs = if (pr.fase == FaseIncidencia.FIN) maxOf(t1, i.inicioMs) else i.finMs,
                    )
                }
                inc = db(pid)?.incidencias?.firstOrNull { it.id == existing.id }
            }
        }
        val lotes = fotos.mapNotNull { it.loteId }.toSet()
        edit(pid) { db ->
            db.copy(
                proyecto = db.proyecto.copy(
                    ultimaPartida = data.partida?.takeIf { it.isNotBlank() } ?: db.proyecto.ultimaPartida,
                    // las etiquetas elegidas quedan en la lista del proyecto; la primera se preselecciona en el siguiente lote
                    etiquetas = data.etiquetas.fold(db.proyecto.etiquetas) { l, e -> Etiquetas.crear(l, e) },
                    ultimaEtiqueta = data.etiquetas.map { it.trim() }.firstOrNull { it.isNotEmpty() },
                ),
                fotos = db.fotos.map { f ->
                    if (f.id !in fids) f else f.copy(
                        partida = data.partida?.takeIf { it.isNotBlank() }, ref = data.ref.trim(), descripcion = data.descripcion.trim(),
                        progresiva = data.progresiva.trim(), etiquetas = data.etiquetas.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                        incidenciaId = inc?.id, fase = if (inc != null) pr?.fase else null, sinDatos = false,
                    )
                },
                lotes = db.lotes.filterNot { it.id in lotes },
            )
        }
        for (fid in fids) runCatching { rewriteMetadata(pid, fid) }
        return inc
    }

    fun photo(pid: String, fid: String): GeoPhotoMeta? = db(pid)?.fotos?.firstOrNull { it.id == fid }

    /** Cambia los datos de la foto (descripción oculta, partida, referencias…) y reescribe los metadatos. */
    suspend fun updatePhoto(pid: String, fid: String, restampToo: Boolean, f: (GeoPhotoMeta) -> GeoPhotoMeta): GeoPhotoMeta? {
        edit(pid) { db -> db.copy(fotos = db.fotos.map { if (it.id == fid) f(it) else it }) }
        return if (restampToo) restamp(pid, fid) else { rewriteMetadata(pid, fid); photo(pid, fid) }
    }

    /**
     * Edición desde el panel de detalles del visor: se guarda al momento en la BD y en el EXIF/XMP de la copia con
     * sello (el sello no cambia). original.jpg NO se toca (byte a byte): el ZIP y «Compartir» llevan los datos en la
     * copia exportada. Las etiquetas puestas quedan en la lista del proyecto.
     */
    suspend fun editPhoto(pid: String, fid: String, cambio: CambioFoto): GeoPhotoMeta? {
        edit(pid) { db ->
            val poner = (cambio as? CambioFoto.EtiquetasFoto)?.poner?.mapNotNull { Etiquetas.normalizar(it) }.orEmpty()
            db.copy(
                proyecto = if (poner.isEmpty()) db.proyecto else db.proyecto.copy(etiquetas = poner.fold(db.proyecto.etiquetas) { l, e -> Etiquetas.crear(l, e) }),
                fotos = db.fotos.map { if (it.id == fid) cambio.aplicar(it) else it },
            )
        }
        runCatching { rewriteStampedMetadata(pid, fid) }
        return photo(pid, fid)
    }

    /** Solo metadatos (sin volver a dibujar el sello): EXIF + XMP de las dos copias. */
    suspend fun rewriteMetadata(pid: String, fid: String) = fileMutex.withLock { withContext(Dispatchers.IO) {
        val db = db(pid) ?: return@withContext
        val m = db.fotos.firstOrNull { it.id == fid } ?: return@withContext
        val inc = db.incidencias.firstOrNull { it.id == m.incidenciaId }
        val orig = originalFile(m)
        // el original conserva SIEMPRE la fecha con la que se tomó (aunque se haya editado la de la foto)
        if (orig.isFile) GeoMetadata.write(orig, m.comoCapturada(), inc, db.proyecto, normalizeOrientation = false)
        val st = stampedFile(m)
        if (st.isFile) GeoMetadata.write(st, m, inc, db.proyecto, cameraSource = orig.takeIf { it.isFile })
    } }

    /**
     * Dibuja el sello desde el original (datos actuales; con mapa si ahora hay conexión). Usa el sello guardado en la
     * foto (logos y ajustes del momento de la toma); [applyCurrent] = con el logo y el sello ACTUALES del proyecto
     * («Volver a estampar»), que pasan a ser los de la foto. [touchOriginal] = reescribir también los metadatos del
     * original (al re-estampar en bloque NO: el original queda intacto, byte a byte).
     */
    suspend fun restamp(pid: String, fid: String, applyCurrent: Boolean = false, touchOriginal: Boolean = true): GeoPhotoMeta? = fileMutex.withLock { withContext(Dispatchers.IO) {
        val db = db(pid) ?: return@withContext null
        var m = db.fotos.firstOrNull { it.id == fid } ?: return@withContext null
        val inc = db.incidencias.firstOrNull { it.id == m.incidenciaId }
        val orig = originalFile(m).takeIf { it.isFile } ?: return@withContext null
        val p = db.proyecto
        if (applyCurrent) m = m.copy(stampLogos = p.logos, stampCfg = p.stamp, logoVersion = p.logoVersion)
        val cfg = m.stampCfg ?: p.stamp
        // vista previa = original derecho, recortado si el formato lo pide (al vuelo: no se guarda copia recortada);
        // el sello va DESPUÉS, sobre ella
        val photo = decodeFinal(m, 0)
        legacyCleanFile(m).takeIf { it.isFile }?.delete()
        val logos = loadLogos(pid, m.stampLogos ?: p.logos)
        val (out, mapState) = try {
            StampRenderer.render(photo, m, p, logos, tiles, cfgOverride = cfg)
        } finally {
            photo.recycle(); logos.forEach { it.recycle() }
        }
        m = m.copy(mapState = if (cfg.fields.map && m.fix != null) mapState else MapState.OFF)
        val dst = stampedFile(m)
        val tmp = File(dst.parentFile, ".${dst.name}.tmp")
        try {
            tmp.outputStream().buffered(64 * 1024).use { out.compress(Bitmap.CompressFormat.JPEG, CALIDAD_ALMACEN, it) }
        } finally { out.recycle() }
        GeoMetadata.write(tmp, m, inc, p, cameraSource = orig)
        if (!tmp.renameTo(dst)) { tmp.copyTo(dst, true); tmp.delete() }
        if (touchOriginal) GeoMetadata.write(orig, m.comoCapturada(), inc, p, normalizeOrientation = false)
        // Solo el estado del mapa y el sello usado: el resto pudo cambiar mientras se dibujaba (formulario del lote)
        val done = m
        edit(pid) { d ->
            d.copy(fotos = d.fotos.map {
                if (it.id == fid) it.copy(mapState = done.mapState, stampLogos = done.stampLogos, stampCfg = done.stampCfg, logoVersion = done.logoVersion) else it
            })
        }
        photo(pid, fid)
    } }

    /** [src] recortado a [r] (recicla [src] si se recorta). */
    private fun cropped(src: Bitmap, r: Recorte?): Bitmap {
        if (r == null || r.isFull) return src
        val (l, t, rr, b) = r.toPixels(src.width, src.height).let { listOf(it[0], it[1], it[2], it[3]) }
        val out = Bitmap.createBitmap(src, l, t, rr - l, b - t)
        if (out !== src) src.recycle()
        return out
    }

    /**
     * Cambia el encuadre de una foto («Ajustar encuadre»): [recorte] en fracciones de la foto derecha (null = foto
     * entera) y su [formato]. Vuelve a dibujar la foto final y el sello desde el original (que no se toca).
     */
    suspend fun setCrop(pid: String, fid: String, recorte: Recorte?, formato: FormatoFoto?, await: Boolean = true): GeoPhotoMeta? {
        if (await) awaitProcessing(listOf(fid))
        edit(pid) { db ->
            db.copy(fotos = db.fotos.map {
                if (it.id == fid) it.copy(recorte = recorte?.takeUnless { r -> r.isFull }, formato = formato, recorteManual = true) else it
            })
        }
        return restamp(pid, fid, touchOriginal = false)
    }

    /** Lo mismo que [setCrop] en segundo plano (la pantalla no espera; [processing] marca la foto). */
    fun setCropInBackground(pid: String, fid: String, recorte: Recorte?, formato: FormatoFoto?): Job {
        val prev = jobs[fid]
        val job = background.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            try {
                prev?.join()
                runCatching { setCrop(pid, fid, recorte, formato, await = false) }
            } finally {
                if (jobs[fid] === self) { jobs.remove(fid); _processing.update { it - fid } }
            }
        }
        _processing.update { it + fid }
        jobs[fid] = job
        job.start()
        return job
    }

    // ------------------------------------------------------------------ fecha y hora (edición no destructiva)

    /**
     * «Editar fecha y hora» (una foto) o «Ajustar fecha y hora» (lote / selección) de [fids] con [ajuste], en la zona
     * del dispositivo. La fecha elegida pasa a ser la de la foto: sello (foto.jpg se regenera desde original.jpg),
     * EXIF DateTimeOriginal, periodo, orden, ZIP e índices; el inicio/fin de las incidencias que dependían de esas
     * fotos se recalcula. La fecha de captura real queda guardada (XMP `fecha_captura_real`, manifiesto, ficha).
     * original.jpg NO se toca (ni sus bytes ni su EXIF) y la hora GNSS tampoco cambia. Devuelve las fotos cambiadas.
     */
    suspend fun editDates(
        pid: String, fids: List<String>, ajuste: AjusteFecha,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(), nowMs: Long = System.currentTimeMillis(),
    ): List<GeoPhotoMeta> = changeDates(pid, fids, zone) { FechaEdit.ajustar(it, ajuste, zone, nowMs) }

    /** «Restaurar fecha original» de [fids]: vuelven a la fecha de captura real (deja de constar como editada). */
    suspend fun restoreDates(pid: String, fids: List<String>): List<GeoPhotoMeta> =
        changeDates(pid, fids, java.time.ZoneId.systemDefault()) { FechaEdit.restaurar(it) }

    private suspend fun changeDates(pid: String, fids: List<String>, zone: java.time.ZoneId, f: (GeoPhotoMeta) -> GeoPhotoMeta): List<GeoPhotoMeta> {
        awaitProcessing(fids)
        val ids = fids.toSet()
        var changed: List<String> = emptyList()
        var incTouched: Set<String> = emptySet()
        edit(pid) { db ->
            val fotos = db.fotos.map { if (it.id in ids) f(it) else it }
            changed = fotos.filterIndexed { i, m -> m != db.fotos[i] }.map { it.id }
            if (changed.isEmpty()) return@edit db
            val incs = FechaEdit.recalcularIncidencias(db.incidencias, db.fotos, fotos)
            incTouched = incs.filterIndexed { i, x -> x != db.incidencias[i] }.map { it.id }.toSet()
            val nuevas = fotos.filter { it.id in changed }.map { it.captureTimeMs }
            db.copy(
                proyecto = db.proyecto.copy(periodos = FechaEdit.periodosCon(db.proyecto, nuevas, zone) { monthName(it) }),
                fotos = fotos,
                incidencias = incs,
            )
        }
        if (changed.isEmpty()) return emptyList()
        _processing.update { it + changed }
        try {
            for (fid in changed) {
                // sello con la fecha nueva, desde el original (que no se toca); sin original, solo los metadatos
                val ok = runCatching { restamp(pid, fid, touchOriginal = false) }.getOrNull() != null
                if (!ok) runCatching { rewriteStampedMetadata(pid, fid) }
                if (jobs[fid] == null) _processing.update { it - fid }
            }
        } finally {
            _processing.update { s -> s - changed.filter { jobs[it] == null }.toSet() }
        }
        // las demás fotos de las incidencias cuyo inicio/fin cambió citan esas fechas en sus metadatos
        db(pid)?.fotos?.filter { it.incidenciaId in incTouched && it.id !in changed }?.forEach { runCatching { rewriteMetadata(pid, it.id) } }
        return changed.mapNotNull { photo(pid, it) }
    }

    /** Solo EXIF + XMP de la copia con sello (el original no se toca). */
    private suspend fun rewriteStampedMetadata(pid: String, fid: String) = fileMutex.withLock { withContext(Dispatchers.IO) {
        val db = db(pid) ?: return@withContext
        val m = db.fotos.firstOrNull { it.id == fid } ?: return@withContext
        val st = stampedFile(m)
        if (st.isFile) GeoMetadata.write(st, m, db.incidencias.firstOrNull { it.id == m.incidenciaId }, db.proyecto, cameraSource = originalFile(m).takeIf { it.isFile })
    } }

    /** Progreso de «Volver a estampar» (null = nada en curso ni por mostrar). */
    data class RestampProgress(val pid: String, val done: Int, val total: Int, val failed: Int = 0) {
        val finished: Boolean get() = done >= total
    }

    private val _restampProgress = MutableStateFlow<RestampProgress?>(null)
    val restampProgress: StateFlow<RestampProgress?> = _restampProgress.asStateFlow()
    @Volatile private var restampJob: Job? = null

    /**
     * Vuelve a estampar [fids] con el logo y el sello ACTUALES del proyecto, en segundo plano y de una en una, desde
     * los originales (que no se tocan). Los metadatos de la copia con sello se reescriben iguales salvo la versión del
     * logo. Si ya había otro en curso, va detrás.
     */
    fun restampInBackground(pid: String, fids: List<String>): Job {
        val prev = restampJob
        val job = background.launch {
            prev?.join()
            restampAll(pid, fids)
        }
        restampJob = job
        return job
    }

    /** Lo mismo que [restampInBackground], esperando a que termine. Devuelve cuántas se estamparon. */
    suspend fun restampAll(pid: String, fids: List<String>): Int {
        var ok = 0; var failed = 0
        _restampProgress.value = RestampProgress(pid, 0, fids.size)
        for ((i, fid) in fids.withIndex()) {
            awaitProcessing(listOf(fid))
            if (runCatching { restamp(pid, fid, applyCurrent = true, touchOriginal = false) }.getOrNull() != null) ok++ else failed++
            _restampProgress.value = RestampProgress(pid, i + 1, fids.size, failed)
        }
        return ok
    }

    /** Oculta el aviso de «Volver a estampar» ya terminado. */
    fun clearRestampProgress() { if (_restampProgress.value?.finished == true) _restampProgress.value = null }

    private val _ocultas = MutableStateFlow<Set<String>>(emptySet())
    /** Fotos «eliminadas» que aún se pueden recuperar con Deshacer: las pantallas no las muestran. */
    val ocultas: StateFlow<Set<String>> = _ocultas.asStateFlow()
    private val borrados = ConcurrentHashMap<String, Job>()

    /**
     * Elimina [ids] con DESHACER: se ocultan al momento y se borran de verdad pasados [esperaMs] (en el ámbito del
     * almacén: aunque se salga de la pantalla). Si el proceso muere antes, las fotos siguen ahí (nunca se pierde una
     * foto por un borrado que se quería deshacer).
     */
    fun borrarConDeshacer(pid: String, ids: Collection<String>, esperaMs: Long = 6_000L) {
        if (ids.isEmpty()) return
        val set = ids.toSet()
        _ocultas.update { it + set }
        val job = background.launch {
            kotlinx.coroutines.delay(esperaMs)
            for (id in set) runCatching { deletePhoto(pid, id) }
            _ocultas.update { it - set }
        }
        for (id in set) borrados[id] = job
        job.invokeOnCompletion { set.forEach { id -> borrados.remove(id, job) } }
    }

    /** Deshacer: las fotos vuelven (si aún no se borraron). */
    fun deshacerBorrado(ids: Collection<String>) {
        val jobsToCancel = ids.mapNotNull { borrados.remove(it) }.toSet()
        jobsToCancel.forEach { it.cancel() }
        _ocultas.update { it - ids.toSet() }
    }

    suspend fun deletePhoto(pid: String, fid: String) {
        jobs[fid]?.cancelAndJoin()
        edit(pid) { db -> db.copy(fotos = db.fotos.filterNot { it.id == fid }) }
        withContext(Dispatchers.IO) { photoDir(pid, fid).deleteRecursively() }
    }

    /** Fotos que se estamparon sin conexión: se re-estampan con mapa cuando vuelve la red. */
    suspend fun restampOffline(): Int {
        var n = 0
        for (db in _dbs.value.values) for (m in db.fotos) if (m.mapState == MapState.OFFLINE) {
            if (runCatching { restamp(db.proyecto.id, m.id) }.getOrNull()?.mapState == MapState.OK) n++
        }
        return n
    }

    /**
     * Foto final DERECHA (orientación EXIF aplicada), recortada según [m] (`recorte`), con lado largo ≤ [maxSide]
     * (0 = resolución completa, hasta [MAX_DECODE_PX] en memoria), desde `original.jpg`. Decodifica ya reducida
     * (ImageDecoder / inSampleSize, sin cargar la foto entera si no hace falta) y termina con una reducción por mitades
     * (sin aliasing).
     */
    fun decodeFinal(m: GeoPhotoMeta, maxSide: Int = 0): Bitmap {
        val path = originalFile(m).absolutePath
        val (w, h) = BitmapIO.decodeBounds(path)
        if (w <= 0 || h <= 0) throw java.io.IOException("No se pudo leer la foto ${m.codigo}")
        val r = m.recorte?.takeUnless { it.isFull }
        val long = maxOf(w * (r?.width ?: 1f), h * (r?.height ?: 1f)).toDouble()
        // un poco más grande que la salida: el último paso (≤ 2×) es una reducción suave y exacta
        val s = if (maxSide > 0 && long > maxSide) minOf(1.0, maxSide / long * 1.15) else 1.0
        val budget = minOf(MAX_DECODE_PX.toDouble(), w.toDouble() * h * s * s).toLong().coerceAtLeast(64L * 64L).toInt()
        val bmp = cropped(BitmapIO.decode(path, budget), r)
        if (maxSide <= 0 || long <= maxSide) return bmp
        // tamaño exacto de salida, calculado sobre el recorte a resolución completa (sin errores de redondeo)
        val k = maxSide / long
        val tw = maxOf(1, Math.round((w * (r?.width ?: 1f)).toDouble() * k).toInt()).coerceAtMost(maxSide)
        val th = maxOf(1, Math.round((h * (r?.height ?: 1f)).toDouble() * k).toInt()).coerceAtMost(maxSide)
        return scaleExact(bmp, tw, th)
    }

    /** [src] reducido a [tw]×[th] por mitades exactas (promedio 2×2) y un último paso bilineal ≤ 2× (recicla [src]). */
    private fun scaleExact(src: Bitmap, tw: Int, th: Int): Bitmap {
        var cur = src
        try {
            while (cur.width / 2 >= tw && cur.height / 2 >= th) {
                val half = Bitmap.createScaledBitmap(cur, cur.width / 2, cur.height / 2, true)
                if (half !== cur) cur.recycle()
                cur = half
            }
            if (cur.width == tw && cur.height == th) return cur
            val out = Bitmap.createScaledBitmap(cur, tw, th, true)
            if (out !== cur) cur.recycle()
            return out
        } catch (oom: OutOfMemoryError) {
            cur.recycle(); throw oom
        }
    }

    /**
     * Copia reducida para la IA (para_ia/): foto final sin sello (ya recortada), lado largo ≤ [maxSide], JPEG 85, con
     * los metadatos (GPS, fechas, descripciones) de la foto.
     */
    fun reduceForAi(m: GeoPhotoMeta, dst: File, maxSide: Int = 1600): Boolean {
        val bmp = decodeFinal(m, maxSide)
        val w = bmp.width; val h = bmp.height
        try {
            dst.outputStream().buffered().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        } finally { bmp.recycle() }
        writeExportMetadata(m, dst, w, h)
        return true
    }

    /** EXIF + XMP actuales de [m] en una copia que sale del dispositivo (derecha), con su ancho y alto. */
    private fun writeExportMetadata(m: GeoPhotoMeta, dst: File, w: Int, h: Int) {
        val db = db(m.proyectoId)
        val cur = db?.fotos?.firstOrNull { it.id == m.id } ?: m
        val inc = db?.incidencias?.firstOrNull { it.id == cur.incidenciaId }
        GeoMetadata.write(
            dst, cur, inc, db?.proyecto, cameraSource = originalFile(cur).takeIf { it.isFile },
            normalizeOrientation = true, width = w, height = h,
        )
    }

    /**
     * Foto LISTA PARA EL PANEL (lo que sale del dispositivo: ZIP, compartir) en [dst]: original → recorte (encuadre
     * guardado) → reducción de alta calidad al tamaño de [modo] (HD 2560 px / Estándar 1280 px, como Telegram; Original
     * = resolución completa) → sello dibujado A ESA RESOLUCIÓN si [stamped] (texto nítido, sin escalar letras) → JPEG
     * con la calidad de [modo] (Original = 100) → EXIF/XMP de la foto (GPS, fecha, descripción oculta, recorte…), con
     * el ancho y alto nuevos y sin miniatura. Nada de la app se modifica.
     *
     * Fotos cuyo `foto.jpg` no se puede reproducir igual (franja de versiones anteriores, falta un logo, el mapa no
     * saldría como en la app): se reduce su `foto.jpg`.
     */
    fun panelPhoto(m: GeoPhotoMeta, stamped: Boolean, modo: CompresionExport, dst: File): FotoComprimida {
        val db = db(m.proyectoId)
        val cur = db?.fotos?.firstOrNull { it.id == m.id } ?: m
        val maxSide = if (modo.comprime) modo.ladoLargo else 0
        val quality = if (modo.comprime) modo.calidad else CALIDAD_ALMACEN
        var restamped = false
        val out: Bitmap = if (!stamped) decodeFinal(cur, maxSide) else {
            val st = stampedFile(cur)
            val fresh = restampForExport(cur, maxSide, st.takeIf { it.isFile }?.let { BitmapIO.decodeBounds(it.absolutePath) })
            when {
                fresh != null -> { restamped = true; fresh }
                st.isFile -> if (maxSide > 0) BitmapIO.decodeThumbnail(st.absolutePath, maxSide) else BitmapIO.decode(st.absolutePath, MAX_DECODE_PX)
                else -> throw java.io.IOException("La foto ${cur.codigo} aún no tiene sello")
            }
        }
        val w = out.width; val h = out.height
        try {
            dst.outputStream().buffered(64 * 1024).use {
                if (!out.compress(Bitmap.CompressFormat.JPEG, quality, it)) throw java.io.IOException("No se pudo codificar la foto")
            }
        } finally { out.recycle() }
        writeExportMetadata(cur, dst, w, h)
        return FotoComprimida(0, dst.length(), w, h, procesada = true, reestampada = restamped, recortada = cur.recorte?.isFull == false)
    }

    /**
     * Copia de una foto para el ZIP ([src] = el archivo de la app de esa variante: `foto.jpg` u `original.jpg`).
     * procesada = false → va [src] tal cual: en «Original» cuando no hay nada que hacer (con sello = `foto.jpg`; sin
     * sello y sin recorte = `original.jpg`, byte a byte), y en HD/Estándar si la copia no sale más pequeña y [src] ya es
     * la foto final (con sello, o sin recorte).
     */
    fun compressForExport(m: GeoPhotoMeta, stamped: Boolean, src: File, dst: File, modo: CompresionExport): FotoComprimida {
        val cropped = m.recorte?.isFull == false
        val srcIsFinal = stamped || !cropped
        if (!modo.comprime && srcIsFinal) return copiaParaExportar(m, stamped, src, dst)
        val r = panelPhoto(m, stamped, modo, dst)
        if (srcIsFinal && dst.length() >= src.length()) return copiaParaExportar(m, stamped, src, dst)
        return r.copy(bytesOriginal = src.length(), bytesExportado = dst.length())
    }

    /**
     * El archivo de la app tal cual. Excepción: el original de una foto con la FECHA EDITADA (sin sello) sale con los
     * mismos píxeles (bytes de imagen sin recodificar) pero con los metadatos de la foto (fecha elegida en el EXIF,
     * fecha real en el XMP), en [dst]; el original de la app no se toca.
     */
    private fun copiaParaExportar(m: GeoPhotoMeta, stamped: Boolean, src: File, dst: File): FotoComprimida {
        val db = db(m.proyectoId)
        val cur = db?.fotos?.firstOrNull { it.id == m.id } ?: m
        if (stamped || !cur.fechaEditada) return FotoComprimida.copia(src)
        src.copyTo(dst, overwrite = true)
        GeoMetadata.write(dst, cur, db?.incidencias?.firstOrNull { it.id == cur.incidenciaId }, db?.proyecto, normalizeOrientation = false)
        return FotoComprimida(src.length(), dst.length(), procesada = true)
    }

    /**
     * Sello dibujado sobre la foto final a la resolución de salida (lado largo ≤ [maxSide]), con el sello y los logos
     * de la propia foto; null si no se reproduciría como su `foto.jpg` ([stampedSize]; null = no existe).
     */
    private fun restampForExport(m: GeoPhotoMeta, maxSide: Int, stampedSize: Pair<Int, Int>?): Bitmap? = runCatching {
        val db = db(m.proyectoId) ?: return null
        val p = db.proyecto
        val cfg = m.stampCfg ?: p.stamp
        val rels = m.stampLogos ?: p.logos
        val logos = loadLogos(m.proyectoId, rels)
        var photo: Bitmap? = null
        try {
            if (cfg.fields.logos && logos.size != rels.size) return null
            val ph = decodeFinal(m, maxSide).also { photo = it }
            // misma proporción que la vista previa con sello (las antiguas con franja debajo no la tienen)
            if (stampedSize != null && stampedSize.second > 0 &&
                kotlin.math.abs(ph.width.toDouble() / ph.height - stampedSize.first.toDouble() / stampedSize.second) > 0.01
            ) return null
            val res = StampRenderer.render(ph, m, p, logos, tiles, cfgOverride = cfg)
            // el mapa debe salir igual que en la app (con mapa, o el panel «sin conexión»)
            val expected = if (cfg.fields.map && m.fix != null) m.mapState else MapState.OFF
            if (stampedSize != null && res.mapState != expected) { res.bitmap.recycle(); return null }
            res.bitmap
        } finally { photo?.recycle(); logos.forEach { it.recycle() } }
    }.getOrNull()

    /**
     * Foto suelta para compartir (sale del dispositivo): lista para el panel con la compresión elegida en Ajustes,
     * con o sin sello, en [dst].
     */
    suspend fun sharePhoto(pid: String, fid: String, stamped: Boolean, dst: File): File = fileMutex.withLock {
        withContext(Dispatchers.IO) {
            val m = photo(pid, fid) ?: throw IllegalStateException("Foto inexistente")
            dst.parentFile?.mkdirs()
            panelPhoto(m, stamped, settings.value.compresionExport, dst)
            dst
        }
    }

    /**
     * ZIP de exportación del proyecto [pid] en [out] (ver [GeoExport]): fotos listas para el panel ([panelPhoto]) con
     * la [compresion] elegida (HD/Estándar como Telegram, u Original). Las fotos de la app nunca se modifican.
     */
    suspend fun export(
        pid: String, range: ExportRange, variant: ExportVariant, paraIa: Boolean, out: File,
        compresion: CompresionExport = CompresionExport.ORIGINAL, onProgress: ((Int, Int) -> Unit)? = null,
    ): List<IndexRow> = export(pid, AlcanceExport.Periodo(range), variant, paraIa, out, compresion, onProgress)

    /**
     * Igual, con un [alcance] cualquiera: todo, periodo, fotos con unas etiquetas o una LISTA EXPLÍCITA de fotos
     * ([AlcanceExport.Seleccion], con las incidencias que tengan alguna de esas fotos).
     */
    suspend fun export(
        pid: String, alcance: AlcanceExport, variant: ExportVariant, paraIa: Boolean, out: File,
        compresion: CompresionExport = CompresionExport.ORIGINAL, onProgress: ((Int, Int) -> Unit)? = null,
    ): List<IndexRow> = withContext(Dispatchers.IO) {
        limpiarExportacionesViejas()
        prepareForExport(pid, alcance)
        val db = db(pid) ?: throw IllegalStateException("Proyecto inexistente")
        val tmp = File(context.cacheDir, "geo_export_tmp").apply { deleteRecursively(); mkdirs() }
        var ok = false
        try {
            val r = out.outputStream().use { o ->
                GeoExport.writeZip(
                    db, alcance, variant, o, ::stampedFile, ::originalFile,
                    reduceForAi = if (paraIa) { m, _, b -> reduceForAi(m, b) } else null, tmpDir = tmp,
                    compresion = compresion,
                    compress = { m, st, a, b -> compressForExport(m, st, a, b, compresion) },
                    // punto de cancelación entre foto y foto («Cancelar exportación»)
                    onProgress = { d, t -> ensureActive(); onProgress?.invoke(d, t) },
                )
            }
            ok = true
            r
        } finally {
            tmp.deleteRecursively()
            if (!ok) out.delete() // cancelado o error: no queda un ZIP a medias
        }
    }

    /**
     * Borra los archivos temporales de compartir/exportar (`cache/share`, `geo_export_tmp`, `geo_clean`) de más de
     * [edadMs]: ZIP de exportaciones anteriores que ya se compartieron. Lo del último día se conserva (puede estar
     * subiéndose aún a otra app).
     */
    fun limpiarExportacionesViejas(edadMs: Long = 24 * 3600_000L, ahora: Long = System.currentTimeMillis()): Int {
        var n = 0
        for (nombre in listOf("share", "geo_export_tmp", "geo_clean")) {
            File(context.cacheDir, nombre).walkBottomUp().forEach { f ->
                if (f.name != nombre && ahora - f.lastModified() > edadMs && (f.isFile || f.list()?.isEmpty() == true) && f.delete()) n++
            }
        }
        return n
    }

    /**
     * Antes de exportar: espera a las fotos del [alcance] que aún se están procesando (sello, posición) y genera el
     * sello de las que no lo tengan (proceso cortado); así ninguna foto falta en el ZIP. Devuelve cuántas siguen sin
     * sello (original ilegible).
     */
    suspend fun prepareForExport(pid: String, alcance: AlcanceExport): Int {
        val db0 = db(pid) ?: return 0
        val ids = GeoExport.photosOf(db0, alcance).map { it.id }
        awaitProcessing(ids)
        var faltan = 0
        for (id in ids) {
            val m = photo(pid, id) ?: continue
            if (!stampedFile(m).isFile && originalFile(m).isFile) runCatching { finishPhoto(pid, id) }
            if (photo(pid, id)?.let { stampedFile(it).isFile } != true) faltan++
        }
        return faltan
    }

    /** Dimensiones (derechas) por archivo, para la estimación de tamaño (clave: ruta + fecha + bytes). */
    private val dimsCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>()

    private fun dims(f: File): Pair<Int, Int> =
        dimsCache.getOrPut(f.path + "@" + f.lastModified() + "@" + f.length()) { runCatching { BitmapIO.decodeBounds(f.absolutePath) }.getOrDefault(0 to 0) }

    /**
     * Archivos de la app de los que saldrían las copias de cada foto (con sello, sin sello) para [EstimacionTamano]:
     * solo tamaños y cabeceras (rápido, sin decodificar ni comprimir). La copia sin sello de una foto recortada se
     * estima con la fracción del recorte.
     */
    suspend fun fuentesEstimacion(fotos: List<GeoPhotoMeta>): List<Pair<FuenteCopia?, FuenteCopia?>> = withContext(Dispatchers.IO) {
        fotos.map { m ->
            val st = stampedFile(m).takeIf { it.isFile }?.let { f -> dims(f).let { (w, h) -> FuenteCopia(f.length(), w, h) } }
            val or = originalFile(m).takeIf { it.isFile }?.let { f ->
                val (w, h) = dims(f)
                val r = m.recorte?.takeIf { !it.isFull }
                if (r == null) FuenteCopia(f.length(), w, h)
                else FuenteCopia(Math.round(f.length() * (r.width * r.height).toDouble()), Math.round(w * r.width), Math.round(h * r.height))
            }
            st to or
        }
    }

    companion object {
        /** Calidad JPEG de todo lo que la app GUARDA en el dispositivo (vista previa con sello): máxima. */
        const val CALIDAD_ALMACEN = 100

        /** Tope de píxeles al decodificar una foto (memoria: 24 MP ≈ 96 MB). */
        const val MAX_DECODE_PX = 24_000_000

        /** Solo en el canal libre (la de Google Play no declara ACCESS_FINE_LOCATION). */
        val enabled: Boolean get() = BuildConfig.LIBRE

        private val MESES = listOf("Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre")
        fun monthName(ym: YearMonth) = "${MESES[ym.monthValue - 1]} ${ym.year}"
    }
}
