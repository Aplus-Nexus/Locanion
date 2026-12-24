package io.locanion.core.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.locanion.core.geo.CoordConverter
import io.locanion.core.geo.CoordSystem
import io.locanion.core.geo.LatLng
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File

object MapInit {
    fun init(context: Context) {
        Configuration.getInstance().apply {
            userAgentValue = "Locanion/1.0 (Android)"
            val base = File(context.cacheDir, "osmdroid")
            osmdroidBasePath = base
            osmdroidTileCache = File(base, "tiles")
            tileFileSystemCacheMaxBytes = 120L * 1024 * 1024
            tileFileSystemCacheTrimBytes = 90L * 1024 * 1024
            isMapViewHardwareAccelerated = true
        }
    }
}

enum class MarkerKind { MOCK, REAL, WAYPOINT, PICK }

data class MapMarker(
    val id: String,
    val point: LatLng,
    val kind: MarkerKind,
    val label: String = "",
    val draggable: Boolean = false,
)

/** Camera state in WGS-84; the panel converts to the tile datum internally. */
@Stable
class MapCamera(initial: LatLng, initialZoom: Double) {
    var center by mutableStateOf(initial)
        internal set
    var zoom by mutableDoubleStateOf(initialZoom)
        internal set
    internal var view: MapView? = null
    internal var crs: CoordSystem = CoordSystem.WGS84
    /** True while the user is actively dragging/zooming. */
    var gesturing by mutableStateOf(false)
        internal set

    fun animateTo(p: LatLng, zoom: Double? = null) {
        val v = view
        center = p
        if (v == null) return
        val d = CoordConverter.fromWgs(p, crs)
        if (zoom != null) v.controller.animateTo(GeoPoint(d.lat, d.lng), zoom, 350L)
        else v.controller.animateTo(GeoPoint(d.lat, d.lng))
    }

    fun jumpTo(p: LatLng, zoom: Double? = null) {
        center = p
        val v = view ?: return
        val d = CoordConverter.fromWgs(p, crs)
        zoom?.let { v.controller.setZoom(it) }
        v.controller.setCenter(GeoPoint(d.lat, d.lng))
    }
}

@Composable
fun rememberMapCamera(initial: LatLng = LatLng(39.908722, 116.397499), zoom: Double = 16.0) =
    remember { MapCamera(initial, zoom) }

private class XyzSource(spec: TileSpec, private val urls: List<String>, suffix: String) :
    OnlineTileSourceBase(spec.id + suffix, 1, spec.maxZoom, 256, "", arrayOf()) {
    override fun getTileURLString(index: Long): String {
        val x = MapTileIndex.getX(index)
        val y = MapTileIndex.getY(index)
        val z = MapTileIndex.getZoom(index)
        val url = urls[((x + y) and Int.MAX_VALUE) % urls.size]
        return url.replace("{x}", x.toString()).replace("{y}", y.toString()).replace("{z}", z.toString())
    }
}

@Composable
fun MapPanel(
    camera: MapCamera,
    source: TileSpec,
    modifier: Modifier = Modifier,
    markers: List<MapMarker> = emptyList(),
    path: List<LatLng> = emptyList(),
    traveledFraction: Double = 0.0,
    onLongPress: ((LatLng) -> Unit)? = null,
    onTap: ((LatLng) -> Unit)? = null,
    onMarkerDragged: ((String, LatLng) -> Unit)? = null,
    onMarkerTap: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val longPress by rememberUpdatedState(onLongPress)
    val tap by rememberUpdatedState(onTap)
    val dragged by rememberUpdatedState(onMarkerDragged)
    val markerTap by rememberUpdatedState(onMarkerTap)
    val holder = remember { OverlayHolder() }

    val mapView = remember {
        MapView(context).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            isHorizontalMapRepetitionEnabled = false
            isVerticalMapRepetitionEnabled = false
            setScrollableAreaLimitLatitude(MapView.getTileSystem().maxLatitude, MapView.getTileSystem().minLatitude, 0)
            minZoomLevel = 3.0
            maxZoomLevel = 20.0
            controller.setZoom(camera.zoom)
            overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                    val cb = tap ?: return false
                    cb(CoordConverter.toWgs(LatLng(p.latitude, p.longitude), camera.crs)); return true
                }
                override fun longPressHelper(p: GeoPoint): Boolean {
                    val cb = longPress ?: return false
                    cb(CoordConverter.toWgs(LatLng(p.latitude, p.longitude), camera.crs)); return true
                }
            }))
            addMapListener(object : MapListener {
                override fun onScroll(event: ScrollEvent?): Boolean { sync(); return false }
                override fun onZoom(event: ZoomEvent?): Boolean { sync(); return false }
                private fun sync() {
                    val c = mapCenter
                    camera.center = CoordConverter.toWgs(LatLng(c.latitude, c.longitude), camera.crs)
                    camera.zoom = zoomLevelDouble
                }
            })
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> camera.gesturing = true
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> camera.gesturing = false
                }
                false
            }
        }
    }

    DisposableEffect(lifecycle) {
        camera.view = mapView
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            if (camera.view === mapView) camera.view = null
            mapView.onDetach()
        }
    }

    // Tile source + datum switch: keep the same real-world centre.
    LaunchedEffect(source, dark) {
        val wgsCenter = camera.center
        camera.crs = source.crs
        mapView.maxZoomLevel = (source.maxZoom + 2).toDouble()
        mapView.setTileSource(XyzSource(source, source.urls, ""))
        mapView.overlayManager.tilesOverlay.setColorFilter(if (dark && !source.satellite) TilesOverlay.INVERT_COLORS else null)
        holder.labels?.let { mapView.overlays.remove(it); it.onDetach(mapView) }
        holder.labels = null
        if (source.overlayUrls.isNotEmpty()) {
            val provider = MapTileProviderBasic(context, XyzSource(source, source.overlayUrls, "_labels"))
            holder.labels = TilesOverlay(provider, context).apply {
                loadingBackgroundColor = android.graphics.Color.TRANSPARENT
                loadingLineColor = android.graphics.Color.TRANSPARENT
            }
            mapView.overlays.add(1, holder.labels)
        }
        camera.jumpTo(wgsCenter)
        mapView.invalidate()
    }

    AndroidView(factory = { mapView }, modifier = modifier, update = { v ->
        val crs = source.crs
        // Path
        holder.path?.let { v.overlays.remove(it) }
        holder.traveled?.let { v.overlays.remove(it) }
        holder.path = null; holder.traveled = null
        if (path.size >= 2) {
            val disp = path.map { CoordConverter.fromWgs(it, crs).let { d -> GeoPoint(d.lat, d.lng) } }
            holder.path = Polyline(v).apply {
                setPoints(disp)
                outlinePaint.color = MapColors.path.toArgb()
                outlinePaint.strokeWidth = 10f
                outlinePaint.strokeCap = Paint.Cap.ROUND
                outlinePaint.strokeJoin = Paint.Join.ROUND
                setOnClickListener { _, _, _ -> false }
            }
            v.overlays.add(holder.path)
        }
        // Markers: rebuild only when the list changed
        if (holder.lastMarkers != markers || holder.lastCrs != crs) {
            holder.markers.forEach { v.overlays.remove(it) }
            holder.markers.clear()
            markers.forEach { m ->
                val d = CoordConverter.fromWgs(m.point, crs)
                val mk = Marker(v).apply {
                    position = GeoPoint(d.lat, d.lng)
                    icon = markerIcon(v.context, m)
                    setAnchor(Marker.ANCHOR_CENTER, if (m.kind == MarkerKind.WAYPOINT) Marker.ANCHOR_CENTER else Marker.ANCHOR_CENTER)
                    isDraggable = m.draggable
                    setInfoWindow(null)
                    setOnMarkerClickListener { _, _ -> markerTap?.invoke(m.id); true }
                    setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                        override fun onMarkerDrag(marker: Marker) {}
                        override fun onMarkerDragStart(marker: Marker) {}
                        override fun onMarkerDragEnd(marker: Marker) {
                            dragged?.invoke(m.id, CoordConverter.toWgs(LatLng(marker.position.latitude, marker.position.longitude), crs))
                        }
                    })
                }
                holder.markers += mk
            }
            v.overlays.addAll(holder.markers)
            holder.lastMarkers = markers
            holder.lastCrs = crs
        } else {
            // keep markers above the path
            holder.markers.forEach { v.overlays.remove(it) }
            v.overlays.addAll(holder.markers)
        }
        v.invalidate()
    })
}

private class OverlayHolder {
    var labels: TilesOverlay? = null
    var path: Polyline? = null
    var traveled: Polyline? = null
    val markers = mutableListOf<Overlay>()
    var lastMarkers: List<MapMarker>? = null
    var lastCrs: CoordSystem? = null
}

private val iconCache = HashMap<String, Drawable>()

private fun markerIcon(ctx: Context, m: MapMarker): Drawable {
    val key = "${m.kind}:${m.label}"
    return iconCache.getOrPut(key) {
        val density = ctx.resources.displayMetrics.density
        val color = when (m.kind) {
            MarkerKind.MOCK -> MapColors.mock
            MarkerKind.REAL -> MapColors.real
            MarkerKind.WAYPOINT -> MapColors.waypoint
            MarkerKind.PICK -> Color(0xFFE53935)
        }.toArgb()
        val sizeDp = if (m.kind == MarkerKind.WAYPOINT) 26 else 20
        val size = (sizeDp * density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = size / 2f
        p.color = android.graphics.Color.argb(60, 0, 0, 0)
        c.drawCircle(r, r + density, r - density, p)
        p.color = android.graphics.Color.WHITE
        c.drawCircle(r, r, r - density, p)
        p.color = color
        c.drawCircle(r, r, r - 3.5f * density, p)
        if (m.label.isNotEmpty()) {
            p.color = android.graphics.Color.WHITE
            p.textSize = 11f * density
            p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = Paint.Align.CENTER
            c.drawText(m.label, r, r - (p.descent() + p.ascent()) / 2, p)
        }
        BitmapDrawable(ctx.resources, bmp)
    }
}
