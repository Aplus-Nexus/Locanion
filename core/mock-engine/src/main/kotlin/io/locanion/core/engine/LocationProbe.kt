package io.locanion.core.engine

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.locanion.core.geo.Geo
import io.locanion.core.geo.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque

data class ProbeReading(
    val provider: String,
    val point: LatLng,
    val accuracy: Float,
    val isMock: Boolean,
    val deviation: Double?,
    val hz: Double,
    val receivedAt: Long,
)

data class Anomaly(val time: Long, val provider: String, val deviation: Double, val point: LatLng, val isMock: Boolean)

data class ProbeState(
    val active: Boolean = false,
    val readings: Map<String, ProbeReading> = emptyMap(),
    val maxDeviation: Double = 0.0,
    val anomalies: List<Anomaly> = emptyList(),
    val samples: Long = 0,
)

/**
 * Reads back what the platform actually delivers on gps / network / fused, compares it with the
 * engine target and records anomalies (deviation over threshold or a non-mock fix = real location leak).
 */
object LocationProbe {
    private val _state = MutableStateFlow(ProbeState())
    val state = _state.asStateFlow()

    private var lm: LocationManager? = null
    private val listeners = mutableMapOf<String, LocationListener>()
    private val stamps = mutableMapOf<String, ArrayDeque<Long>>()
    private var users = 0
    var threshold = 5.0

    @SuppressLint("MissingPermission")
    @Synchronized
    fun acquire(context: Context) {
        users++
        if (listeners.isNotEmpty()) return
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm = manager
        val names = buildList {
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        }
        for (name in names) {
            val l = LocationListener { onFix(name, it) }
            try {
                manager.requestLocationUpdates(name, 0L, 0f, l, Looper.getMainLooper())
                listeners[name] = l
            } catch (e: Exception) {
                Log.w(TestProviderInjector.TAG, "probe: cannot listen to $name: ${e.message}")
            }
        }
        _state.value = _state.value.copy(active = listeners.isNotEmpty())
    }

    @Synchronized
    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        listeners.values.forEach { runCatching { lm?.removeUpdates(it) } }
        listeners.clear()
        _state.value = _state.value.copy(active = false)
    }

    fun resetStats() {
        _state.value = _state.value.copy(maxDeviation = 0.0, anomalies = emptyList(), samples = 0)
    }

    private fun onFix(provider: String, loc: Location) {
        val now = SystemClock.elapsedRealtime()
        val q = stamps.getOrPut(provider) { ArrayDeque() }
        q.addLast(now)
        while (q.isNotEmpty() && now - q.first() > 5_000) q.removeFirst()
        val hz = if (q.size >= 2) (q.size - 1) * 1000.0 / (q.last() - q.first()).coerceAtLeast(1) else 0.0
        val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) loc.isMock else @Suppress("DEPRECATION") loc.isFromMockProvider
        val p = LatLng(loc.latitude, loc.longitude)
        val engine = MockController.state.value
        val target = engine.target.takeIf { engine.running }
        val dev = target?.let { Geo.distance(it, p) }
        val s = _state.value
        var anomalies = s.anomalies
        // A non-mock fix sitting on the target (cached replay of our own injection) is not a leak.
        val leak = !isMock && (dev == null || dev > 1.0)
        if (engine.running && (leak || (dev != null && dev > threshold))) {
            val a = Anomaly(System.currentTimeMillis(), provider, dev ?: -1.0, p, isMock)
            anomalies = (listOf(a) + anomalies).take(100)
            Log.w(TestProviderInjector.TAG, "ANOMALY provider=$provider dev=${"%.2f".format(dev ?: -1.0)}m mock=$isMock at=$p")
        }
        _state.value = s.copy(
            readings = s.readings + (provider to ProbeReading(provider, p, loc.accuracy, isMock, dev, hz, System.currentTimeMillis())),
            maxDeviation = if (engine.running && dev != null && isMock) maxOf(s.maxDeviation, dev) else s.maxDeviation,
            anomalies = anomalies,
            samples = s.samples + 1,
        )
    }
}
