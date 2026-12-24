package io.locanion.feature.routes

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.locanion.core.database.LocanionData
import io.locanion.core.database.PointCodec
import io.locanion.core.database.RouteInbox
import io.locanion.core.database.SavedRoute
import io.locanion.core.database.Settings
import io.locanion.core.engine.EndBehavior
import io.locanion.core.engine.MockController
import io.locanion.core.engine.MockMode
import io.locanion.core.geo.Geo
import io.locanion.core.geo.LatLng
import io.locanion.core.geo.Track
import io.locanion.core.geo.TrackFiles
import io.locanion.core.geo.TrackPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RouteEditor(
    val waypoints: List<LatLng> = emptyList(),
    val road: Boolean = false,
    val profile: RoadProfile = RoadProfile.FOOT,
    /** Road-snapped geometry for the current waypoints; empty when straight or not yet routed. */
    val geometry: List<LatLng> = emptyList(),
    val routing: Boolean = false,
    val speedMps: Double = 1.4,
    val end: EndBehavior = EndBehavior.HOLD,
    val jitter: Boolean = false,
    val name: String = "",
    val savedId: Long = 0,
) {
    val path: List<LatLng> get() = if (road && geometry.size >= 2) geometry else waypoints
    val length: Double get() = Track(path).length
}

class RoutesViewModel(app: Application) : AndroidViewModel(app) {
    private val data = LocanionData.get(app)
    private val _editor = MutableStateFlow(RouteEditor())
    val editor: StateFlow<RouteEditor> = _editor.asStateFlow()
    private val undo = ArrayDeque<List<LatLng>>()
    val canUndo = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val engine = MockController.state
    val settings = data.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val saved = data.routes.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val favorites = data.favorites.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private var routeJob: Job? = null

    init {
        viewModelScope.launch {
            val s = data.settings.current()
            _editor.value = _editor.value.copy(jitter = s.jitter)
        }
        viewModelScope.launch {
            RouteInbox.pending.collect { if (it.isNotEmpty()) RouteInbox.drain().forEach(::append) }
        }
    }

    private fun edit(points: List<LatLng>) {
        undo.addLast(_editor.value.waypoints)
        if (undo.size > 100) undo.removeFirst()
        canUndo.value = true
        _editor.value = _editor.value.copy(waypoints = points, geometry = emptyList())
        if (_editor.value.road) scheduleRoute()
    }

    fun undo() {
        val prev = undo.removeLastOrNull() ?: return
        canUndo.value = undo.isNotEmpty()
        _editor.value = _editor.value.copy(waypoints = prev, geometry = emptyList())
        if (_editor.value.road) scheduleRoute()
    }

    fun append(p: LatLng) = edit(_editor.value.waypoints + p)

    /** Inserts into the segment closest to [p] (or appends past the ends). */
    fun insertNearest(p: LatLng) {
        val w = _editor.value.waypoints
        if (w.size < 2) return append(p)
        var best = w.size; var bestCost = Double.MAX_VALUE
        for (i in 0 until w.lastIndex) {
            val cost = Geo.distance(w[i], p) + Geo.distance(p, w[i + 1]) - Geo.distance(w[i], w[i + 1])
            if (cost < bestCost) { bestCost = cost; best = i + 1 }
        }
        val appendCost = Geo.distance(w.last(), p)
        val prependCost = Geo.distance(p, w.first())
        best = when {
            appendCost < bestCost && appendCost <= prependCost -> w.size
            prependCost < bestCost -> 0
            else -> best
        }
        edit(w.toMutableList().apply { add(best, p) })
    }

    fun move(index: Int, p: LatLng) = edit(_editor.value.waypoints.toMutableList().apply { if (index in indices) set(index, p) })
    fun remove(index: Int) = edit(_editor.value.waypoints.toMutableList().apply { if (index in indices) removeAt(index) })
    fun reorder(from: Int, to: Int) = edit(_editor.value.waypoints.toMutableList().apply {
        if (from in indices && to in indices) add(to, removeAt(from))
    })
    fun reverse() = edit(_editor.value.waypoints.reversed())
    fun clear() { edit(emptyList()); _editor.value = _editor.value.copy(name = "", savedId = 0) }

    fun setRoad(on: Boolean) {
        _editor.value = _editor.value.copy(road = on)
        if (on && _editor.value.geometry.isEmpty()) scheduleRoute(0)
        restartIfRunning()
    }

    fun setProfile(p: RoadProfile) {
        _editor.value = _editor.value.copy(profile = p, geometry = emptyList())
        if (_editor.value.road) scheduleRoute(0)
    }

    @OptIn(FlowPreview::class)
    private fun scheduleRoute(debounceMs: Long = 700) {
        routeJob?.cancel()
        val e = _editor.value
        if (e.waypoints.size < 2) { _editor.value = e.copy(routing = false); return }
        routeJob = viewModelScope.launch {
            delay(debounceMs)
            _editor.value = _editor.value.copy(routing = true)
            runCatching { Routing.route(settings.value.routingUrl, e.profile, e.waypoints) }
                .onSuccess { g ->
                    if (_editor.value.waypoints == e.waypoints) {
                        _editor.value = _editor.value.copy(geometry = g, routing = false)
                        restartIfRunning()
                    }
                }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    _editor.value = _editor.value.copy(routing = false)
                    message.value = "道路规划失败：${it.message}"
                }
        }
    }

    fun setSpeed(mps: Double) {
        val v = mps.coerceIn(0.1, 120.0)
        _editor.value = _editor.value.copy(speedMps = v)
        if (isRouteRunning()) MockController.setRouteSpeed(v)
    }

    fun setEnd(end: EndBehavior) {
        _editor.value = _editor.value.copy(end = end)
        restartIfRunning()
    }

    fun setJitter(on: Boolean) {
        _editor.value = _editor.value.copy(jitter = on)
        if (isRouteRunning()) MockController.setJitter(on)
    }

    private fun isRouteRunning() = engine.value.running && engine.value.mode == MockMode.ROUTE

    private fun restartIfRunning() {
        if (!isRouteRunning()) return
        val e = _editor.value
        if (e.path.size < 2) return
        val paused = engine.value.paused
        MockController.startRoute(getApplication(), e.path, e.speedMps, e.end, engine.value.routeProgress, e.jitter)
        if (paused) MockController.setPaused(true)
    }

    fun play() {
        val e = _editor.value
        if (e.path.size < 2) { message.value = "至少需要两个点"; return }
        if (isRouteRunning() && e.path.isNotEmpty()) {
            if (engine.value.arrived) MockController.startRoute(getApplication(), e.path, e.speedMps, e.end, 0.0, e.jitter)
            else MockController.setPaused(false)
            return
        }
        MockController.startRoute(getApplication(), e.path, e.speedMps, e.end, 0.0, e.jitter)
        viewModelScope.launch { data.settings.update { it.copy(lastPoint = e.path.first(), lastActive = true) } }
    }

    fun pause() = MockController.setPaused(true)
    fun stop() = MockController.stop(getApplication())
    fun seek(f: Double) = MockController.seek(f)

    fun save(name: String) = viewModelScope.launch {
        val e = _editor.value
        val id = data.routes.save(
            SavedRoute(
                id = e.savedId, name = name.trim(),
                waypoints = PointCodec.encode(e.waypoints),
                geometry = if (e.road) PointCodec.encode(e.geometry) else "",
                speedMps = e.speedMps, endBehavior = e.end.name,
            )
        )
        _editor.value = _editor.value.copy(name = name.trim(), savedId = if (e.savedId != 0L) e.savedId else id)
        message.value = "已保存"
    }

    fun load(r: SavedRoute) {
        val geometry = PointCodec.decode(r.geometry)
        undo.clear(); canUndo.value = false
        _editor.value = _editor.value.copy(
            waypoints = PointCodec.decode(r.waypoints), geometry = geometry, road = geometry.size >= 2,
            speedMps = r.speedMps, end = runCatching { EndBehavior.valueOf(r.endBehavior) }.getOrDefault(EndBehavior.HOLD),
            name = r.name, savedId = r.id,
        )
    }

    fun deleteSaved(r: SavedRoute) = viewModelScope.launch {
        data.routes.delete(r)
        if (_editor.value.savedId == r.id) _editor.value = _editor.value.copy(savedId = 0)
    }

    fun import(uri: Uri) = viewModelScope.launch {
        runCatching {
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openInputStream(uri)!!.use { TrackFiles.parse(it) }
            }
        }.onSuccess { t ->
            val pts = t.points.map { it.latLng() }
            if (pts.size < 2) { message.value = "文件中没有可用轨迹"; return@onSuccess }
            // Dense recorded tracks become a manageable set of editable waypoints.
            var tol = 1.0
            var simplified = Simplify.run(pts, tol)
            while (simplified.size > 400) { tol *= 2; simplified = Simplify.run(pts, tol) }
            edit(simplified)
            _editor.value = _editor.value.copy(road = false, name = t.name.orEmpty(), savedId = 0)
            message.value = "已导入 ${pts.size} 点"
        }.onFailure { message.value = "导入失败：${it.message}" }
    }

    fun export(uri: Uri, kml: Boolean) = viewModelScope.launch {
        val e = _editor.value
        val name = e.name.ifBlank { "Locanion" }
        val pts = e.path.map { TrackPoint(it.lat, it.lng) }
        runCatching {
            val text = if (kml) TrackFiles.toKml(name, pts) else TrackFiles.toGpx(name, pts)
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
            }
        }.onSuccess { message.value = "已导出" }.onFailure { message.value = "导出失败：${it.message}" }
    }
}
