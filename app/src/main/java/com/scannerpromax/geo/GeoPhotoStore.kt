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
)

/**
 * «Foto GPS»: proyectos/obras con sus fotos georreferenciadas e incidencias, en
 * `filesDir/geofoto/proyectos/<pid>/` (db.json, logos/, fotos/<fid>/{original.jpg, foto.jpg}). Teselas del mapa en
 * `filesDir/geofoto/tiles/`. El original NUNCA se recodifica (píxeles intactos; solo se le añaden EXIF/XMP).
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

    /**
     * Foto final SIN sello: la recortada (formato horizontal) si la foto tiene recorte; si no, el original. Es la que
     * va al ZIP «Sin etiqueta» y a para_ia/. Mientras se prepara (segundo plano) puede no existir aún.
     */
    fun cleanFile(m: GeoPhotoMeta): File = if (m.recorte != null) File(photoDir(m.proyectoId, m.id), m.cleanFile) else originalFile(m)

    private fun loadAll(): Map<String, ProyectoDb> = projectsDir.listFiles()?.filter { it.isDirectory }
        ?.mapNotNull { d -> File(d, "db.json").takeIf { it.isFile }?.let { runCatching { json.decodeFromString(ProyectoDb.serializer(), it.readText()) }.getOrNull() } }
        ?.associateBy { it.proyecto.id }.orEmpty()

    fun db(pid: String): ProyectoDb? = _dbs.value[pid]

    private fun persist(db: ProyectoDb) {
        val d = projectDir(db.proyecto.id).apply { mkdirs() }
        val f = File(d, "db.json")
        val tmp = File(d, ".db.tmp")
        tmp.writeText(json.encodeToString(ProyectoDb.serializer(), db))
        if (!tmp.renameTo(f)) { tmp.copyTo(f, true); tmp.delete() }
        _dbs.value = _dbs.value + (db.proyecto.id to db)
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

    fun newShotFile(): File = File(context.cacheDir, "geo_shots/geo_${System.currentTimeMillis()}.jpg").apply { parentFile!!.mkdirs() }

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
                loteId = ctx.loteId, sinDatos = ctx.sinDatos,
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

    /** Lanza [finishPhoto] en segundo plano (sigue aunque se cierre la pantalla); ver [processing]. */
    fun processInBackground(pid: String, fid: String, onDone: suspend (GeoPhotoMeta?) -> Unit = {}): Job {
        val job = background.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            try {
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
                proyecto = db.proyecto.copy(ultimaPartida = data.partida?.takeIf { it.isNotBlank() } ?: db.proyecto.ultimaPartida),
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

    /** Solo metadatos (sin volver a dibujar el sello): EXIF + XMP de las dos copias. */
    suspend fun rewriteMetadata(pid: String, fid: String) = fileMutex.withLock { withContext(Dispatchers.IO) {
        val db = db(pid) ?: return@withContext
        val m = db.fotos.firstOrNull { it.id == fid } ?: return@withContext
        val inc = db.incidencias.firstOrNull { it.id == m.incidenciaId }
        val orig = originalFile(m)
        if (orig.isFile) GeoMetadata.write(orig, m, inc, db.proyecto, normalizeOrientation = false)
        val st = stampedFile(m)
        if (st.isFile) GeoMetadata.write(st, m, inc, db.proyecto, cameraSource = orig.takeIf { it.isFile })
        val clean = cleanFile(m)
        if (m.recorte != null && clean.isFile) GeoMetadata.write(clean, m, inc, db.proyecto, cameraSource = orig.takeIf { it.isFile })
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
        // foto final = original derecho, recortado si el formato lo pide; el sello va DESPUÉS, sobre ella
        val photo = cropped(BitmapIO.decode(orig.absolutePath, 24_000_000), m.recorte)
        val crop = m.recorte
        val cleanDst = File(photoDir(pid, fid), m.cleanFile)
        if (crop != null) {
            val tmpC = File(cleanDst.parentFile, ".${cleanDst.name}.tmp")
            tmpC.outputStream().buffered(64 * 1024).use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            GeoMetadata.write(tmpC, m, inc, p, cameraSource = orig)
            if (!tmpC.renameTo(cleanDst)) { tmpC.copyTo(cleanDst, true); tmpC.delete() }
        } else if (cleanDst.isFile) cleanDst.delete()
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
            tmp.outputStream().buffered(64 * 1024).use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        } finally { out.recycle() }
        GeoMetadata.write(tmp, m, inc, p, cameraSource = orig)
        if (!tmp.renameTo(dst)) { tmp.copyTo(dst, true); tmp.delete() }
        if (touchOriginal) GeoMetadata.write(orig, m, inc, p, normalizeOrientation = false)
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
     * Copia reducida para la IA: lado largo ≤ [maxSide], JPEG 85, con el EXIF (GPS, fechas, descripciones) y el XMP
     * del archivo de origen.
     */
    fun reduceForAi(src: File, dst: File, maxSide: Int = 1600): Boolean {
        val bmp = BitmapIO.decodeThumbnail(src.absolutePath, maxSide)
        try {
            dst.outputStream().buffered().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        } finally { bmp.recycle() }
        GeoMetadata.copyMetadata(src, dst)
        return true
    }

    /** ZIP de exportación del proyecto [pid] en [out] (ver [GeoExport]). */
    suspend fun export(pid: String, range: ExportRange, variant: ExportVariant, paraIa: Boolean, out: File): List<IndexRow> = withContext(Dispatchers.IO) {
        val db = db(pid) ?: throw IllegalStateException("Proyecto inexistente")
        val tmp = File(context.cacheDir, "geo_export_tmp").apply { deleteRecursively(); mkdirs() }
        try {
            out.outputStream().use { o ->
                GeoExport.writeZip(
                    db, range, variant, o, ::stampedFile, ::cleanFile,
                    reduceForAi = if (paraIa) { a, b -> reduceForAi(a, b) } else null, tmpDir = tmp,
                )
            }
        } finally { tmp.deleteRecursively() }
    }

    companion object {
        /** Solo en el canal libre (la de Google Play no declara ACCESS_FINE_LOCATION). */
        val enabled: Boolean get() = BuildConfig.LIBRE

        private val MESES = listOf("Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre")
        fun monthName(ym: YearMonth) = "${MESES[ym.monthValue - 1]} ${ym.year}"
    }
}
