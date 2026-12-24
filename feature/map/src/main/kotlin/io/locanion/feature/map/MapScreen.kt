package io.locanion.feature.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.locanion.core.engine.WifiGuard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.locanion.core.engine.MockMode
import io.locanion.core.geo.CoordSystem
import io.locanion.core.geo.CoordinateParser
import io.locanion.core.geo.Geo
import io.locanion.core.geo.LatLng
import io.locanion.core.ui.Fmt
import io.locanion.core.ui.MapMarker
import io.locanion.core.ui.MapPanel
import io.locanion.core.ui.MarkerKind
import io.locanion.core.ui.MonoStyle
import io.locanion.core.ui.TileSources
import io.locanion.core.ui.copyText
import io.locanion.core.ui.rememberMapCamera
import io.locanion.core.ui.rememberMockStarter
import io.locanion.core.ui.toast
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A point handed to the map from outside (geo: intent, favorites "show on map"). */
data class IncomingPoint(val point: LatLng, val label: String = "", val fromGeoIntent: Boolean = false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    incoming: IncomingPoint?,
    onIncomingConsumed: () -> Unit,
    onSendToRoute: (LatLng) -> Unit,
    joystickVisible: Boolean,
    onToggleJoystick: () -> Unit,
    vm: MapViewModel = viewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val searching by vm.searching.collectAsStateWithLifecycle()
    val searchError by vm.searchError.collectAsStateWithLifecycle()
    val real by vm.real.collectAsStateWithLifecycle()
    val altOverride by vm.altitude.collectAsStateWithLifecycle()
    val accOverride by vm.accuracy.collectAsStateWithLifecycle()
    val start = rememberMockStarter()

    val camera = rememberMapCamera(settings.lastPoint ?: LatLng(39.908722, 116.397499), 17.0)
    val source = remember(settings) { TileSources.resolve(settings) }
    var query by rememberSaveable { mutableStateOf("") }
    var showManual by remember { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var favoriteDraft by remember { mutableStateOf<Pair<LatLng, String>?>(null) }
    var geoPrompt by remember { mutableStateOf<IncomingPoint?>(null) }
    var initialCentered by remember { mutableStateOf(false) }

    LaunchedEffect(settings.lastPoint) {
        if (!initialCentered && settings.lastPoint != null) {
            camera.jumpTo(settings.lastPoint!!); initialCentered = true
        }
    }
    LaunchedEffect(incoming) {
        val inc = incoming ?: return@LaunchedEffect
        camera.animateTo(inc.point, 17.0)
        if (inc.fromGeoIntent) geoPrompt = inc
        onIncomingConsumed()
    }

    val selection = camera.center
    val running = engine.running
    val wifiOn by remember { WifiGuard.state(context) }.collectAsStateWithLifecycle(WifiGuard.isOn(context))
    val target = engine.target.takeIf { running }
    val altitude = altOverride ?: settings.altitude
    val accuracy = accOverride ?: settings.accuracy
    val offset = (target ?: settings.lastPoint)?.let { Geo.distance(it, selection) }

    val markers = buildList {
        target?.let { add(MapMarker("mock", it, MarkerKind.MOCK)) }
        real?.let { add(MapMarker("real", it, MarkerKind.REAL)) }
    }

    Box(Modifier.fillMaxSize()) {
        MapPanel(
            camera = camera,
            source = source,
            modifier = Modifier.fillMaxSize(),
            markers = markers,
            onLongPress = { camera.animateTo(it) },
        )

        // Crosshair: the selection is always the exact map centre.
        Icon(
            Icons.Filled.Add, null,
            modifier = Modifier.align(Alignment.Center).size(36.dp),
            tint = if (MaterialTheme.colorScheme.surface.luminanceIsDark()) Color.White else Color(0xFFD32F2F),
        )

        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp).fillMaxWidth()) {
            SearchBar(
                query = query,
                onQuery = { query = it; if (it.isBlank()) vm.clearResults() },
                searching = searching,
                onSearch = {
                    focus.clearFocus()
                    val parsed = CoordinateParser.parse(query)
                    if (parsed != null && query.none { it.isLetter() && it !in "NSEWnsew°" }) {
                        camera.animateTo(parsed.point, 17.0); vm.clearResults()
                    } else vm.search(query)
                },
                onManual = { showManual = true },
            )
            AnimatedVisibility(results.isNotEmpty() || searchError != null) {
                Surface(Modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(16.dp), tonalElevation = 3.dp, shadowElevation = 4.dp) {
                    if (searchError != null) Text(searchError!!, Modifier.padding(16.dp))
                    else LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(results) { place ->
                            Column(Modifier.fillMaxWidth().clickable {
                                camera.animateTo(place.point, 17.0); vm.clearResults(); query = place.name; focus.clearFocus()
                            }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Text(place.name, style = MaterialTheme.typography.bodyLarge)
                                Text(place.detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (engine.error != null) {
                Surface(Modifier.padding(top = 8.dp).fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Text(engine.error!!, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }

        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SmallFloatingActionButton(onClick = { showLayers = true }) { Icon(Icons.Outlined.Layers, "图层") }
            SmallFloatingActionButton(onClick = {
                scope.launch {
                    val p = vm.locateReal()
                    if (p != null) camera.animateTo(p, 17.0) else context.toast("无法获取真实位置")
                }
            }) { Icon(Icons.Outlined.MyLocation, "真实位置") }
            if (target != null) SmallFloatingActionButton(onClick = { camera.animateTo(target) }) {
                Icon(Icons.Outlined.Navigation, "模拟位置", Modifier.rotate(engine.bearing))
            }
            SmallFloatingActionButton(
                onClick = onToggleJoystick,
                containerColor = if (joystickVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (joystickVisible) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
            ) { Icon(Icons.Outlined.Gamepad, "摇杆") }
        }

        InfoCard(
            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
            selection = selection,
            altitude = altitude,
            accuracy = accuracy,
            offset = offset,
            running = running,
            wifiOn = wifiOn,
            onWifi = { WifiGuard.open(context) },
            mode = engine.mode,
            startedAt = engine.startedAt,
            onCopy = { context.copyText(CoordinateParser.formatDecimal(selection)) },
            onStart = { start { vm.start(selection) } },
            onFavorite = { favoriteDraft = selection to SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date()) },
            onStop = { vm.stop() },
        )
    }

    if (showManual) {
        ManualInputSheet(
            initialAltitude = altitude, initialAccuracy = accuracy,
            onDismiss = { showManual = false },
            onConfirm = { r ->
                showManual = false
                r.altitude?.let { vm.altitude.value = it }
                r.accuracy?.let { vm.accuracy.value = it }
                camera.animateTo(r.wgs, 18.0)
                if (r.startNow) start { vm.start(r.wgs) }
            },
        )
    }

    if (showLayers) {
        ModalBottomSheet(onDismissRequest = { showLayers = false }) {
            Column(Modifier.padding(bottom = 24.dp)) {
                TileSources.all(settings).forEach { spec ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.setTileSource(spec.id); showLayers = false }.padding(horizontal = 20.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = spec.id == source.id, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(spec.name, Modifier.weight(1f))
                        Text(spec.crs.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    favoriteDraft?.let { (point, defaultName) ->
        var name by remember { mutableStateOf(query.ifBlank { defaultName }) }
        var group by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { favoriteDraft = null },
            title = { Text("收藏") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("名称") })
                    OutlinedTextField(group, { group = it }, singleLine = true, label = { Text("分组") })
                    Text(Fmt.coord(point), style = MonoStyle)
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.favorite(point, name.ifBlank { defaultName }, group.trim()); favoriteDraft = null; context.toast("已收藏") }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { favoriteDraft = null }) { Text("取消") } },
        )
    }

    geoPrompt?.let { inc ->
        var crs by remember { mutableStateOf(CoordSystem.WGS84) }
        val wgs = io.locanion.core.geo.CoordConverter.toWgs(inc.point, crs)
        LaunchedEffect(crs) { camera.animateTo(wgs) }
        AlertDialog(
            onDismissRequest = { geoPrompt = null },
            title = { Text(inc.label.ifBlank { "分享的位置" }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    io.locanion.core.ui.CrsSelector(crs, { crs = it })
                    Text(Fmt.coord(wgs), style = MonoStyle)
                    HorizontalDivider()
                    TextButton(onClick = { geoPrompt = null; start { vm.start(wgs) } }, Modifier.fillMaxWidth()) { Text("设为模拟点") }
                    TextButton(onClick = { geoPrompt = null; favoriteDraft = wgs to inc.label.ifBlank { "分享的位置" } }, Modifier.fillMaxWidth()) { Text("收藏") }
                    TextButton(onClick = { geoPrompt = null; onSendToRoute(wgs) }, Modifier.fillMaxWidth()) { Text("设为路线终点") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { geoPrompt = null }) { Text("取消") } },
        )
    }
}

private fun Color.luminanceIsDark() = (0.299 * red + 0.587 * green + 0.114 * blue) < 0.5

@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, searching: Boolean, onSearch: () -> Unit, onManual: () -> Unit) {
    Surface(shape = CircleShape, tonalElevation = 3.dp, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        TextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("搜索地点或坐标") },
            singleLine = true,
            leadingIcon = {
                if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Search, null)
            },
            trailingIcon = {
                Row {
                    if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Outlined.Close, "清除") }
                    IconButton(onClick = onManual) { Icon(Icons.Outlined.Edit, "输入坐标") }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun InfoCard(
    modifier: Modifier,
    selection: LatLng,
    altitude: Double,
    accuracy: Float,
    offset: Double?,
    running: Boolean,
    wifiOn: Boolean,
    onWifi: () -> Unit,
    mode: MockMode,
    startedAt: Long,
    onCopy: () -> Unit,
    onStart: () -> Unit,
    onFavorite: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (running && wifiOn) Surface(
                onClick = onWifi, shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.WifiOff, null, Modifier.size(20.dp))
                    Text("WLAN 可能暴露真实位置", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Text("关闭", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CoordLine("WGS-84", Fmt.coord(selection))
                    CoordLine("GCJ-02", Fmt.coordIn(selection, CoordSystem.GCJ02))
                }
                IconButton(onClick = onCopy) { Icon(Icons.Outlined.ContentCopy, "复制") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Stat("↑", "%.1f m".format(Locale.US, altitude))
                Stat("±", "%.1f m".format(Locale.US, accuracy))
                Stat("Δ", offset?.let { Fmt.meters(it) } ?: "—")
                Spacer(Modifier.weight(1f))
                if (running) RunningBadge(mode, startedAt)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onStart, modifier = Modifier.weight(1f)) { Text(if (running) "更新位置" else "开始模拟") }
                FilledTonalIconButton(onClick = onFavorite) { Icon(Icons.Outlined.StarOutline, "收藏") }
                if (running) FilledTonalIconButton(
                    onClick = onStop,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) { Icon(Icons.Outlined.Stop, "停止") }
            }
        }
    }
}

@Composable
private fun CoordLine(tag: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false, modifier = Modifier.width(64.dp))
        Text(value, style = MonoStyle)
    }
}

@Composable
private fun Stat(symbol: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(symbol, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(3.dp))
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun RunningBadge(mode: MockMode, startedAt: Long) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    Row(
        Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF43A047)))
        Spacer(Modifier.width(6.dp))
        Text(Fmt.duration((now - startedAt) / 1000.0), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}
