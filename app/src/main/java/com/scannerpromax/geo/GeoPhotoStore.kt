package com.scannerpromax.geo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Geocoder
import android.net.Uri
import com.scannerpromax.BuildConfig
import com.scannerpromax.imaging.BitmapIO
import kotlinx.coroutines.Dispatchers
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
            val p = Proyecto(id = "P" + UUID.randomUUID().toString().take(8), nombre = nombre.trim().ifEmpty { "Obra" }, creadoMs = System.currentTimeMillis())
            persist(ProyectoDb(p))
            p
        }
    }

    suspend fun updateProject(pid: String, f: (Proyecto) -> Proyecto) { edit(pid) { it.copy(proyecto = f(it.proyecto)) } }

    suspend fun deleteProject(pid: String) = mutex.withLock {
        withContext(Dispatchers.IO) { projectDir(pid).deleteRecursively(); _dbs.value = _dbs.value - pid }
    }

    /** Añade un logo (de la galería) al proyecto: reducido a 1024 px, PNG (conserva la transparencia). */
    suspend fun addLogo(pid: String, uri: Uri): Boolean = runCatching {
        val name = "logos/logo_${System.currentTimeMillis()}.png"
        withContext(Dispatchers.IO) {
            val tmp = File(context.cacheDir, "logo_in")
            context.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            val bmp = BitmapIO.decode(tmp.absolutePath, 1024 * 1024)
            val out = File(projectDir(pid), name).apply { parentFile!!.mkdirs() }
            out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle(); tmp.delete()
        }
        updateProject(pid) { it.copy(logos = it.logos + name) }
        true
    }.getOrDefault(false)

    suspend fun removeLogo(pid: String, rel: String) {
        updateProject(pid) { it.copy(logos = it.logos - rel) }
        withContext(Dispatchers.IO) { File(projectDir(pid), rel).delete() }
    }

    fun loadLogos(p: Proyecto): List<Bitmap> = p.logos.mapNotNull { rel ->
        File(projectDir(p.id), rel).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.absolutePath) }
    }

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
     * crea la copia con el sello. Metadatos EXIF + XMP en las dos.
     */
    suspend fun addPhoto(pid: String, shot: File, ctx: CaptureContext): GeoPhotoMeta {
        val fid = "F" + UUID.randomUUID().toString().take(8)
        var meta: GeoPhotoMeta? = null
        val address = ctx.fix?.let { f -> withContext(Dispatchers.IO) { reverseGeocode(f) } }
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
                address = address, fuente = ctx.fuente,
                institution = db.proyecto.entidad.ifBlank { db.proyecto.contratista }, project = db.proyecto.nombre,
            )
            val d = photoDir(pid, fid).apply { mkdirs() }
            val original = File(d, m.originalFile)
            if (!shot.renameTo(original)) { shot.copyTo(original, true); shot.delete() }
            meta = m
            db.copy(proyecto = db.proyecto.copy(ultimoNumeroFoto = n), fotos = db.fotos + m)
        }
        return restamp(pid, fid) ?: meta!!
    }

    fun photo(pid: String, fid: String): GeoPhotoMeta? = db(pid)?.fotos?.firstOrNull { it.id == fid }

    /** Cambia los datos de la foto (descripción oculta, partida, referencias…) y reescribe los metadatos. */
    suspend fun updatePhoto(pid: String, fid: String, restampToo: Boolean, f: (GeoPhotoMeta) -> GeoPhotoMeta): GeoPhotoMeta? {
        edit(pid) { db -> db.copy(fotos = db.fotos.map { if (it.id == fid) f(it) else it }) }
        return if (restampToo) restamp(pid, fid) else { rewriteMetadata(pid, fid); photo(pid, fid) }
    }

    /** Solo metadatos (sin volver a dibujar el sello): EXIF + XMP de las dos copias. */
    suspend fun rewriteMetadata(pid: String, fid: String) = withContext(Dispatchers.IO) {
        val db = db(pid) ?: return@withContext
        val m = db.fotos.firstOrNull { it.id == fid } ?: return@withContext
        val inc = db.incidencias.firstOrNull { it.id == m.incidenciaId }
        val orig = originalFile(m)
        if (orig.isFile) GeoMetadata.write(orig, m, inc, db.proyecto, normalizeOrientation = false)
        val st = stampedFile(m)
        if (st.isFile) GeoMetadata.write(st, m, inc, db.proyecto, cameraSource = orig.takeIf { it.isFile })
    }

    /** Dibuja el sello desde el original (ajustes y datos actuales; con mapa si ahora hay conexión). */
    suspend fun restamp(pid: String, fid: String): GeoPhotoMeta? = withContext(Dispatchers.IO) {
        val db = db(pid) ?: return@withContext null
        var m = db.fotos.firstOrNull { it.id == fid } ?: return@withContext null
        val inc = db.incidencias.firstOrNull { it.id == m.incidenciaId }
        val orig = originalFile(m).takeIf { it.isFile } ?: return@withContext null
        val p = db.proyecto
        val photo = BitmapIO.decode(orig.absolutePath, 24_000_000)
        val logos = loadLogos(p)
        val (out, mapState) = try {
            StampRenderer.render(photo, m, p, logos, tiles)
        } finally {
            photo.recycle(); logos.forEach { it.recycle() }
        }
        m = m.copy(mapState = if (p.stamp.fields.map && m.fix != null) mapState else MapState.OFF)
        val dst = stampedFile(m)
        val tmp = File(dst.parentFile, ".${dst.name}.tmp")
        try {
            tmp.outputStream().buffered(64 * 1024).use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        } finally { out.recycle() }
        GeoMetadata.write(tmp, m, inc, p, cameraSource = orig)
        if (!tmp.renameTo(dst)) { tmp.copyTo(dst, true); tmp.delete() }
        GeoMetadata.write(orig, m, inc, p, normalizeOrientation = false)
        val fm = m
        edit(pid) { d -> d.copy(fotos = d.fotos.map { if (it.id == fid) fm else it }) }
        fm
    }

    suspend fun deletePhoto(pid: String, fid: String) {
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
                    db, range, variant, o, ::stampedFile, ::originalFile,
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
