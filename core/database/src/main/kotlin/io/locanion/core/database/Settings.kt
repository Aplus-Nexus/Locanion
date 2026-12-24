package io.locanion.core.database

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.locanion.core.geo.CoordSystem
import io.locanion.core.geo.LatLng
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class Settings(
    val intervalMs: Long = Defaults.INTERVAL_MS,
    val accuracy: Float = Defaults.ACCURACY,
    val altitude: Double = Defaults.ALTITUDE,
    val injectNetwork: Boolean = true,
    val injectFused: Boolean = true,
    val jitter: Boolean = false,
    val backgroundProbe: Boolean = true,
    val deviationThreshold: Float = 5f,
    val tileSource: String = "amap",
    val customTileUrl: String = "",
    val customTileCrs: CoordSystem = CoordSystem.WGS84,
    val tiandituKey: String = "",
    val routingUrl: String = "https://routing.openstreetmap.de",
    val joystickSpeed: Double = 1.4,
    val lastPoint: LatLng? = null,
    val lastAltitude: Double = Defaults.ALTITUDE,
    val lastActive: Boolean = false,
    val lastRealPoint: LatLng? = null,
    val autostartConfirmed: Boolean = false,
    val recentsLockConfirmed: Boolean = false,
    /** Wizard steps the system cannot verify, confirmed by the user. */
    val manualChecks: Set<String> = emptySet(),
)

private val Context.store by preferencesDataStore("settings")

class SettingsRepository(context: Context) {
    private val ds = context.applicationContext.store

    private object K {
        val interval = longPreferencesKey("interval")
        val accuracy = floatPreferencesKey("accuracy")
        val altitude = doublePreferencesKey("altitude")
        val injectNetwork = booleanPreferencesKey("inject_network")
        val injectFused = booleanPreferencesKey("inject_fused")
        val jitter = booleanPreferencesKey("jitter")
        val probe = booleanPreferencesKey("bg_probe")
        val threshold = floatPreferencesKey("threshold")
        val tile = stringPreferencesKey("tile")
        val customUrl = stringPreferencesKey("custom_url")
        val customCrs = stringPreferencesKey("custom_crs")
        val tdtKey = stringPreferencesKey("tdt_key")
        val routing = stringPreferencesKey("routing")
        val joySpeed = doublePreferencesKey("joy_speed")
        val lastLat = doublePreferencesKey("last_lat")
        val lastLng = doublePreferencesKey("last_lng")
        val lastAlt = doublePreferencesKey("last_alt")
        val lastActive = booleanPreferencesKey("last_active")
        val realLat = doublePreferencesKey("real_lat")
        val realLng = doublePreferencesKey("real_lng")
        val autostart = booleanPreferencesKey("autostart_ok")
        val recents = booleanPreferencesKey("recents_ok")
        val manual = stringSetPreferencesKey("manual_checks")
    }

    val settings: Flow<Settings> = ds.data.map { it.toSettings() }

    suspend fun current(): Settings = settings.first()

    private fun Preferences.toSettings(): Settings {
        val d = Settings()
        val last = this[K.lastLat]?.let { lat -> this[K.lastLng]?.let { LatLng(lat, it) } }
        val real = this[K.realLat]?.let { lat -> this[K.realLng]?.let { LatLng(lat, it) } }
        return Settings(
            intervalMs = this[K.interval] ?: d.intervalMs,
            accuracy = this[K.accuracy] ?: d.accuracy,
            altitude = this[K.altitude] ?: d.altitude,
            injectNetwork = this[K.injectNetwork] ?: d.injectNetwork,
            injectFused = this[K.injectFused] ?: d.injectFused,
            jitter = this[K.jitter] ?: d.jitter,
            backgroundProbe = this[K.probe] ?: d.backgroundProbe,
            deviationThreshold = this[K.threshold] ?: d.deviationThreshold,
            tileSource = this[K.tile] ?: d.tileSource,
            customTileUrl = this[K.customUrl] ?: d.customTileUrl,
            customTileCrs = this[K.customCrs]?.let { runCatching { CoordSystem.valueOf(it) }.getOrNull() } ?: d.customTileCrs,
            tiandituKey = this[K.tdtKey] ?: d.tiandituKey,
            routingUrl = this[K.routing] ?: d.routingUrl,
            joystickSpeed = this[K.joySpeed] ?: d.joystickSpeed,
            lastPoint = last,
            lastAltitude = this[K.lastAlt] ?: d.lastAltitude,
            lastActive = this[K.lastActive] ?: false,
            lastRealPoint = real,
            autostartConfirmed = this[K.autostart] ?: false,
            recentsLockConfirmed = this[K.recents] ?: false,
            manualChecks = this[K.manual] ?: emptySet(),
        )
    }

    suspend fun update(block: (Settings) -> Settings) {
        ds.edit { p ->
            val s = block(p.toSettings())
            p[K.interval] = s.intervalMs.coerceIn(200, 2000)
            p[K.accuracy] = s.accuracy.coerceIn(0.5f, 50f)
            p[K.altitude] = s.altitude
            p[K.injectNetwork] = s.injectNetwork
            p[K.injectFused] = s.injectFused
            p[K.jitter] = s.jitter
            p[K.probe] = s.backgroundProbe
            p[K.threshold] = s.deviationThreshold
            p[K.tile] = s.tileSource
            p[K.customUrl] = s.customTileUrl
            p[K.customCrs] = s.customTileCrs.name
            p[K.tdtKey] = s.tiandituKey
            p[K.routing] = s.routingUrl
            p[K.joySpeed] = s.joystickSpeed
            s.lastPoint?.let { p[K.lastLat] = it.lat; p[K.lastLng] = it.lng }
            p[K.lastAlt] = s.lastAltitude
            p[K.lastActive] = s.lastActive
            s.lastRealPoint?.let { p[K.realLat] = it.lat; p[K.realLng] = it.lng }
            p[K.autostart] = s.autostartConfirmed
            p[K.recents] = s.recentsLockConfirmed
            p[K.manual] = s.manualChecks
        }
    }
}
