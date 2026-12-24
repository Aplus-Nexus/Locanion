package io.locanion.feature.map

import android.annotation.SuppressLint
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.locanion.core.database.Favorite
import io.locanion.core.database.LocanionData
import io.locanion.core.database.Settings
import io.locanion.core.engine.MockController
import io.locanion.core.geo.LatLng
import io.locanion.core.ui.hasLocationPermission
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class MapViewModel(app: Application) : AndroidViewModel(app) {
    private val data = LocanionData.get(app)

    val settings: StateFlow<Settings> = data.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val engine = MockController.state

    /** Altitude / accuracy applied to the next start (pre-filled from settings, overridable in manual input). */
    val altitude = MutableStateFlow<Double?>(null)
    val accuracy = MutableStateFlow<Float?>(null)

    private val _results = MutableStateFlow<List<Place>>(emptyList())
    val results = _results.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching = _searching.asStateFlow()
    val searchError = MutableStateFlow<String?>(null)

    private val _real = MutableStateFlow<LatLng?>(null)
    val real = _real.asStateFlow()

    fun search(q: String) {
        if (q.isBlank()) { _results.value = emptyList(); return }
        viewModelScope.launch {
            _searching.value = true
            searchError.value = null
            runCatching { PlaceSearch.search(q) }
                .onSuccess { _results.value = it; if (it.isEmpty()) searchError.value = "无结果" }
                .onFailure { searchError.value = "搜索失败：${it.message ?: "网络不可用"}" }
            _searching.value = false
        }
    }

    fun clearResults() { _results.value = emptyList(); searchError.value = null }

    fun start(point: LatLng) {
        val s = settings.value
        val alt = altitude.value ?: s.altitude
        val acc = accuracy.value ?: s.accuracy
        MockController.startStatic(getApplication(), point, alt, acc)
        viewModelScope.launch {
            data.settings.update { it.copy(lastPoint = point, lastAltitude = alt, lastActive = true) }
            data.history.add(point)
        }
    }

    fun stop() = MockController.stop(getApplication())

    fun favorite(point: LatLng, name: String, group: String) = viewModelScope.launch {
        val s = settings.value
        data.favorites.save(
            Favorite(name = name, lat = point.lat, lng = point.lng, altitude = altitude.value ?: s.altitude,
                accuracy = accuracy.value ?: s.accuracy, groupName = group)
        )
    }

    fun setTileSource(id: String) = viewModelScope.launch { data.settings.update { it.copy(tileSource = id) } }

    /** Real fix is only obtainable while not mocking; otherwise the last remembered real point is returned. */
    @SuppressLint("MissingPermission")
    suspend fun locateReal(): LatLng? {
        val ctx = getApplication<Application>()
        if (engine.value.running || !ctx.hasLocationPermission()) return settings.value.lastRealPoint.also { _real.value = it }
        val lm = ctx.getSystemService(LocationManager::class.java)
        val fresh = withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val provider = when {
                    lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                    else -> LocationManager.NETWORK_PROVIDER
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val signal = android.os.CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    lm.getCurrentLocation(provider, signal, ctx.mainExecutor) { cont.resume(it) }
                } else {
                    cont.resume(lm.getLastKnownLocation(provider))
                }
            }
        }
        val loc = fresh?.takeUnless { isMock(it) } ?: listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .filterNot(::isMock).maxByOrNull { it.time }
        val p = loc?.let { LatLng(it.latitude, it.longitude) } ?: settings.value.lastRealPoint
        if (loc != null) data.settings.update { it.copy(lastRealPoint = p) }
        _real.value = p
        return p
    }

    private fun isMock(l: Location) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) l.isMock else @Suppress("DEPRECATION") l.isFromMockProvider
}
