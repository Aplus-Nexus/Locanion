package io.locanion.core.engine

import android.annotation.SuppressLint
import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log

/**
 * Owns the platform test providers (gps, network and on API 31+ fused) and pushes complete
 * Location objects into all of them on every tick.
 */
class TestProviderInjector(context: Context) {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    var providers: List<String> = emptyList(); private set

    class NotMockAppException(cause: Throwable) : Exception("未被选为模拟位置应用", cause)

    fun desiredProviders(injectNetwork: Boolean, injectFused: Boolean): List<String> = buildList {
        add(LocationManager.GPS_PROVIDER)
        if (injectNetwork) add(LocationManager.NETWORK_PROVIDER)
        if (injectFused && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
    }

    /** (Re)registers all providers. Throws [NotMockAppException] if the app lacks the mock-location app-op. */
    fun setUp(names: List<String>) {
        names.forEach { setUpOne(it) }
        providers = names
    }

    @SuppressLint("WrongConstant")
    private fun setUpOne(name: String) {
        try {
            runCatching { lm.removeTestProvider(name) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val props = ProviderProperties.Builder()
                    .setHasNetworkRequirement(false)
                    .setHasSatelliteRequirement(false)
                    .setHasCellRequirement(false)
                    .setHasMonetaryCost(false)
                    .setHasAltitudeSupport(true)
                    .setHasSpeedSupport(true)
                    .setHasBearingSupport(true)
                    .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                    .setAccuracy(ProviderProperties.ACCURACY_FINE)
                    .build()
                lm.addTestProvider(name, props)
            } else {
                @Suppress("DEPRECATION")
                lm.addTestProvider(
                    name, false, false, false, false, true, true, true,
                    Criteria.POWER_LOW, Criteria.ACCURACY_FINE,
                )
            }
            lm.setTestProviderEnabled(name, true)
        } catch (e: SecurityException) {
            throw NotMockAppException(e)
        }
    }

    /**
     * Pushes [fix] to every provider. Returns the providers that needed recovery.
     * Throws [NotMockAppException] if the permission was revoked in the meantime.
     */
    fun push(fix: Fix): List<String> {
        val recovered = mutableListOf<String>()
        val nowWall = System.currentTimeMillis()
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        for (name in providers) {
            val loc = build(name, fix, nowWall, nowNanos)
            try {
                lm.setTestProviderLocation(name, loc)
            } catch (e: SecurityException) {
                throw NotMockAppException(e)
            } catch (e: IllegalArgumentException) {
                // Provider was removed underneath us (another mock app, system reset): re-register.
                Log.w(TAG, "provider $name lost, re-registering", e)
                setUpOne(name)
                lm.setTestProviderLocation(name, loc)
                recovered += name
            }
        }
        return recovered
    }

    /** Re-enables providers that something else disabled. Returns names that were fixed. */
    fun ensureEnabled(): List<String> {
        val fixed = mutableListOf<String>()
        for (name in providers) {
            val ok = runCatching { lm.isProviderEnabled(name) }.getOrDefault(false)
            if (!ok) {
                runCatching { setUpOne(name) }.onSuccess { fixed += name }
            }
        }
        return fixed
    }

    fun tearDown() {
        for (name in providers) {
            runCatching { lm.setTestProviderEnabled(name, false) }
            runCatching { lm.removeTestProvider(name) }
        }
        providers = emptyList()
    }

    private fun build(provider: String, f: Fix, wall: Long, nanos: Long) = Location(provider).apply {
        latitude = f.point.lat
        longitude = f.point.lng
        altitude = f.altitude
        accuracy = f.accuracy
        speed = f.speed
        bearing = f.bearing
        time = wall
        elapsedRealtimeNanos = nanos
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) elapsedRealtimeUncertaintyNanos = 1_000_000.0
        verticalAccuracyMeters = maxOf(1f, f.accuracy * 1.5f)
        speedAccuracyMetersPerSecond = 0.1f
        bearingAccuracyDegrees = if (f.speed > 0f) 1f else 0.5f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            mslAltitudeMeters = f.altitude
            mslAltitudeAccuracyMeters = maxOf(1f, f.accuracy * 1.5f)
        }
        extras = Bundle().apply { putInt("satellites", 16) }
    }

    companion object {
        const val TAG = "LocanionEngine"
    }
}
