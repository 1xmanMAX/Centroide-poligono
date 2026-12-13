package com.scannerpromax.geo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.WindowManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Estado en vivo de la ubicación para el visor. */
data class GeoLiveState(
    val permission: Boolean = false,
    val providersEnabled: Boolean = true,
    /** Mejor posición reciente (≤ 30 s) o null mientras se busca. */
    val fix: GeoFix? = null,
    /** Última ubicación conocida (de cualquier proveedor), para ofrecerla si no llega una nueva. */
    val lastKnown: GeoFix? = null,
    val satellitesUsed: Int? = null,
    val satellitesVisible: Int? = null,
    /** Rumbo de la cámara respecto al norte geográfico (grados) o null sin brújula. */
    val headingDeg: Float? = null,
    /** La brújula pide calibración (precisión baja del magnetómetro). */
    val compassUnreliable: Boolean = false,
    /** Hora GNSS − hora del dispositivo (ms), de la última posición del GPS. */
    val gnssOffsetMs: Long? = null,
    val searchStartedAt: Long = SystemClock.elapsedRealtime(),
)

/**
 * Ubicación con el LocationManager de Android (GPS + red; SIN Google Play Services, así funciona en Huawei y equipos
 * sin GMS), estado de satélites (GnssStatus, Android 7+) y brújula (sensor de vector de rotación, corregida con la
 * declinación magnética de [GeomagneticField] para dar el norte geográfico).
 */
class GeoLocationTracker(private val context: Context) {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val main = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(GeoLiveState())
    val state: StateFlow<GeoLiveState> = _state.asStateFlow()
    private var running = false
    private var declination = 0f
    private var lastGps: Location? = null
    private var lastNet: Location? = null
    /** Ventana, saltos, promedio quieto y ubicación simulada (ver [FiltroGps]). */
    private val filtro = FiltroGps()
    private var lastHeadingEmit = 0L

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun providersOn(): Boolean = runCatching {
        lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }.getOrDefault(false)

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onLocation(location)
        override fun onProviderEnabled(provider: String) { _state.update { it.copy(providersEnabled = true) } }
        override fun onProviderDisabled(provider: String) { _state.update { it.copy(providersEnabled = providersOn()) } }
        @Deprecated("API < 29") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private val gnssCallback: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
            _state.update { it.copy(satellitesUsed = used, satellitesVisible = status.satelliteCount) }
        }
    } else null

    private val sensorListener = object : SensorEventListener {
        private val r = FloatArray(9)
        private val remapped = FloatArray(9)
        private val o = FloatArray(3)
        private var smooth: Float? = null
        override fun onSensorChanged(e: SensorEvent) {
            SensorManager.getRotationMatrixFromVector(r, e.values)
            // dirección hacia la que apunta la cámara trasera (eje −Z del teléfono), según el giro de la pantalla
            val rot = runCatching {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
            }.getOrDefault(Surface.ROTATION_0)
            val (ax, ay) = when (rot) {
                Surface.ROTATION_90 -> SensorManager.AXIS_Z to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Z to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Z
            }
            SensorManager.remapCoordinateSystem(r, ax, ay, remapped)
            SensorManager.getOrientation(remapped, o)
            val az = ((Math.toDegrees(o[0].toDouble()).toFloat() + declination) % 360 + 360) % 360
            // suavizado circular
            val prev = smooth
            val next = if (prev == null) az else {
                var d = az - prev
                if (d > 180) d -= 360
                if (d < -180) d += 360
                ((prev + d * 0.2f) % 360 + 360) % 360
            }
            smooth = next
            // se publica solo con cambios de ≥ 2° o cada segundo: no recomponer la interfaz 16 veces por segundo
            val now = SystemClock.elapsedRealtime()
            val shown = _state.value.headingDeg
            var d = if (shown == null) 360f else kotlin.math.abs(next - shown)
            if (d > 180f) d = 360f - d
            if (d >= 2f || now - lastHeadingEmit >= 1_000L) {
                lastHeadingEmit = now
                _state.update { it.copy(headingDeg = next) }
            }
        }
        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
            _state.update { it.copy(compassUnreliable = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) }
        }
    }

    private fun isMock(l: Location): Boolean = runCatching {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 31) l.isMock else l.isFromMockProvider
    }.getOrDefault(false)

    private fun muestra(l: Location) = MuestraGps(
        l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else null, l.elapsedRealtimeNanos / 1_000_000,
        l.provider ?: "?", isMock(l), l,
    )

    /** Foto con la posición filtrada (promedio o la mejor de la ventana). */
    private fun toFix(p: PosicionFiltrada): GeoFix {
        val l = p.base.ref as Location
        return toFix(l, false).copy(lat = p.lat, lon = p.lon, accuracyM = p.accuracyM, mock = p.mock, promediadas = p.promediadas.takeIf { it > 1 })
    }

    private fun toFix(l: Location, lastKnown: Boolean): GeoFix {
        val ageMs = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000
        val st = _state.value
        val isGps = l.provider == LocationManager.GPS_PROVIDER
        return GeoFix(
            lat = l.latitude,
            lon = l.longitude,
            altitude = if (l.hasAltitude()) l.altitude else null,
            accuracyM = if (l.hasAccuracy()) l.accuracy else null,
            altitudeAccuracyM = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && l.hasVerticalAccuracy()) l.verticalAccuracyMeters else null,
            provider = l.provider ?: "?",
            fixTimeUtcMs = l.time,
            satellitesUsed = if (isGps) st.satellitesUsed else null,
            satellitesVisible = if (isGps) st.satellitesVisible else null,
            lastKnown = lastKnown,
            ageMs = ageMs.coerceAtLeast(0),
            mock = isMock(l),
        )
    }

    private fun onLocation(l: Location) {
        if (l.provider == LocationManager.GPS_PROVIDER) lastGps = l else lastNet = l
        runCatching {
            declination = GeomagneticField(l.latitude.toFloat(), l.longitude.toFloat(), (if (l.hasAltitude()) l.altitude else 0.0).toFloat(), System.currentTimeMillis()).declination
        }
        filtro.add(muestra(l))
        val best = pickBest() ?: return
        val gnssOffset = lastGps?.let { g ->
            // hora GNSS del instante de la posición frente a la hora del reloj en ese mismo instante
            val deviceAtFix = System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - g.elapsedRealtimeNanos) / 1_000_000
            g.time - deviceAtFix
        }
        _state.update { it.copy(fix = toFix(best), gnssOffsetMs = gnssOffset ?: it.gnssOffsetMs, providersEnabled = true) }
    }

    /** La mejor posición de la ventana del filtro (GPS reciente si lo hay; si no, la red). */
    private fun pickBest(): PosicionFiltrada? = filtro.mejor(SystemClock.elapsedRealtime())

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        val perm = hasPermission()
        _state.update { GeoLiveState(permission = perm, providersEnabled = providersOn(), headingDeg = it.headingDeg) }
        sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let { sm.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        if (!perm) { running = true; return }
        runCatching {
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                // GPS a 1 Hz; la red cada 5 s (gasta y apenas mejora)
                val every = if (p == LocationManager.GPS_PROVIDER) 1000L else 5000L
                if (lm.allProviders.contains(p)) lm.requestLocationUpdates(p, every, 0f, listener, Looper.getMainLooper())
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) runCatching { lm.registerGnssStatusCallback(gnssCallback as GnssStatus.Callback, main) }
        val known = runCatching {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.elapsedRealtimeNanos }
        }.getOrNull()
        _state.update { it.copy(lastKnown = known?.let { k -> toFix(k, true) }) }
        running = true
    }

    fun stop() {
        if (!running) return
        running = false
        filtro.clear()
        runCatching { lm.removeUpdates(listener) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) runCatching { lm.unregisterGnssStatusCallback(gnssCallback as GnssStatus.Callback) }
        sm.unregisterListener(sensorListener)
    }

    /** Reinicia (tras conceder el permiso o activar la ubicación). */
    fun restart() { stop(); start() }

    /**
     * Posición para la foto: la mejor de la ventana; si no, la última recibida en esta sesión si tiene ≤ 30 s; y solo
     * con [allowLastKnown], la última recibida o la última conocida del sistema, MARCADAS como «última conocida» con
     * su antigüedad real (antes, una de hasta 2 min pasaba por actual).
     */
    fun fixForCapture(allowLastKnown: Boolean): GeoFix? {
        val st = _state.value
        pickBest()?.let { return toFix(it) }
        val recent = listOfNotNull(lastGps, lastNet).maxByOrNull { it.elapsedRealtimeNanos }
        if (recent != null && (SystemClock.elapsedRealtimeNanos() - recent.elapsedRealtimeNanos) / 1_000_000 <= RECENT_MS) return toFix(recent, false)
        if (!allowLastKnown) return null
        return recent?.let { toFix(it, true) } ?: st.lastKnown
    }

    companion object {
        /** Una posición de la sesión más antigua que esto ya no es «actual» para una foto. */
        const val RECENT_MS = 30_000L
        /** Por encima de esta precisión (m) la posición se marca «precisión baja». */
        const val BAJA_PRECISION_M = 50f
    }
}
