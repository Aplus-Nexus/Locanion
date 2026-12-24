package io.locanion.feature.routes

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsBike
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.locanion.core.engine.EndBehavior
import io.locanion.core.engine.MockMode
import io.locanion.core.geo.LatLng
import io.locanion.core.ui.Fmt
import io.locanion.core.ui.MapMarker
import io.locanion.core.ui.MapPanel
import io.locanion.core.ui.MarkerKind
import io.locanion.core.ui.MonoStyle
import io.locanion.core.ui.TileSources
import io.locanion.core.ui.rememberMapCamera
import io.locanion.core.ui.rememberMockStarter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private data class Preset(val mps: Double, val icon: ImageVector, val desc: String)

private val presets = listOf(
    Preset(1.4, Icons.AutoMirrored.Outlined.DirectionsWalk, "步行"),
    Preset(2.8, Icons.AutoMirrored.Outlined.DirectionsRun, "跑步"),
    Preset(4.5, Icons.AutoMirrored.Outlined.DirectionsBike, "骑行"),
    Preset(16.7, Icons.Outlined.DirectionsCar, "驾车"),
)

private const val MAX_EDITABLE_MARKERS = 80

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutesScreen(vm: RoutesViewModel = viewModel()) {
    val e by vm.editor.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val source = remember(settings) { TileSources.resolve(settings) }
    val camera = rememberMapCamera(engine.target ?: settings.lastPoint ?: LatLng(39.908722, 116.397499), 16.0)
    val snackbar = remember { SnackbarHostState() }
    val start = rememberMockStarter()

    var selected by remember { mutableIntStateOf(-1) }
    var listSheet by remember { mutableStateOf(false) }
    var favSheet by remember { mutableStateOf(false) }
    var savedSheet by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var seekDrag by remember { mutableStateOf<Float?>(null) }

    val routeRunning = engine.running && engine.mode == MockMode.ROUTE
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::import) }
    val exportGpx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { it?.let { u -> vm.export(u, false) } }
    val exportKml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.google-earth.kml+xml")) { it?.let { u -> vm.export(u, true) } }

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.message.value = null } }
    LaunchedEffect(e.savedId, e.name) { e.waypoints.firstOrNull()?.let { camera.animateTo(it) } }
    if (selected >= e.waypoints.size) selected = -1

    val editable = e.waypoints.size <= MAX_EDITABLE_MARKERS
    val markers = buildList {
        e.waypoints.forEachIndexed { i, p ->
            if (editable || i == 0 || i == e.waypoints.lastIndex)
                add(MapMarker("w$i", p, if (i == selected) MarkerKind.PICK else MarkerKind.WAYPOINT, "${i + 1}", draggable = editable))
        }
        engine.target?.let { add(MapMarker("mock", it, MarkerKind.MOCK)) }
    }

    Box(Modifier.fillMaxSize()) {
        MapPanel(
            camera = camera, source = source, modifier = Modifier.fillMaxSize(),
            markers = markers, path = e.path,
            traveledFraction = if (routeRunning) engine.routeProgress else 0.0,
            onTap = { p -> if (selected >= 0) selected = -1 else vm.append(p) },
            onLongPress = { p -> vm.insertNearest(p) },
            onMarkerDragged = { id, p -> id.removePrefix("w").toIntOrNull()?.let { vm.move(it, p) } },
            onMarkerTap = { id -> id.removePrefix("w").toIntOrNull()?.let { selected = if (selected == it) -1 else it } },
        )

        Column(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End,
        ) {
            SmallFloatingActionButton(onClick = { if (canUndo) vm.undo() }) { Icon(Icons.AutoMirrored.Outlined.Undo, "撤销") }
            SmallFloatingActionButton(onClick = { listSheet = true }) { Icon(Icons.Outlined.FormatListNumbered, "航点") }
            SmallFloatingActionButton(onClick = { favSheet = true }) { Icon(Icons.Outlined.StarOutline, "从收藏插入") }
            SmallFloatingActionButton(onClick = { savedSheet = true }) { Icon(Icons.Outlined.FolderOpen, "已保存路线") }
            Box {
                SmallFloatingActionButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "更多") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("保存") }, leadingIcon = { Icon(Icons.Outlined.Save, null) },
                        enabled = e.waypoints.size >= 2, onClick = { menu = false; saveDialog = true })
                    DropdownMenuItem(text = { Text("导入 GPX / KML") }, onClick = { menu = false; importer.launch(arrayOf("*/*")) })
                    DropdownMenuItem(text = { Text("导出 GPX") }, enabled = e.path.size >= 2,
                        onClick = { menu = false; exportGpx.launch("${e.name.ifBlank { "route" }}-$stamp.gpx") })
                    DropdownMenuItem(text = { Text("导出 KML") }, enabled = e.path.size >= 2,
                        onClick = { menu = false; exportKml.launch("${e.name.ifBlank { "route" }}-$stamp.kml") })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("反转") }, enabled = e.waypoints.size >= 2, onClick = { menu = false; vm.reverse() })
                    DropdownMenuItem(text = { Text("清空", color = MaterialTheme.colorScheme.error) }, enabled = e.waypoints.isNotEmpty(),
                        onClick = { menu = false; vm.clear() })
                }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            SnackbarHost(snackbar)
            AnimatedVisibility(selected >= 0) {
                Surface(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), shape = RoundedCornerShape(24.dp), tonalElevation = 6.dp) {
                    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("#${selected + 1}", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall)
                        IconButton(onClick = { vm.reorder(selected, selected - 1); selected -= 1 }, enabled = selected > 0) { Icon(Icons.Outlined.ArrowUpward, "前移") }
                        IconButton(onClick = { vm.reorder(selected, selected + 1); selected += 1 }, enabled = selected < e.waypoints.lastIndex) { Icon(Icons.Outlined.ArrowDownward, "后移") }
                        IconButton(onClick = { vm.remove(selected); selected = -1 }) { Icon(Icons.Outlined.Delete, "删除") }
                    }
                }
            }
            ControlPanel(
                e = e, routeRunning = routeRunning, engine = engine, seekDrag = seekDrag,
                onSeekDrag = { seekDrag = it }, onSeekDone = { seekDrag?.let { vm.seek(it.toDouble()) }; seekDrag = null },
                onPlay = { start { vm.play() } }, onPause = vm::pause, onStop = vm::stop,
                onRoad = vm::setRoad, onProfile = vm::setProfile, onSpeed = vm::setSpeed, onEnd = vm::setEnd, onJitter = vm::setJitter,
            )
        }
    }

    if (listSheet) ModalBottomSheet(onDismissRequest = { listSheet = false }) {
        LazyColumn(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            itemsIndexed(e.waypoints) { i, p ->
                ListItem(
                    leadingContent = { Text("${i + 1}", style = MaterialTheme.typography.titleMedium) },
                    headlineContent = { Text(Fmt.coord(p), style = MonoStyle) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { vm.reorder(i, i - 1) }, enabled = i > 0) { Icon(Icons.Outlined.ArrowUpward, "前移") }
                            IconButton(onClick = { vm.reorder(i, i + 1) }, enabled = i < e.waypoints.lastIndex) { Icon(Icons.Outlined.ArrowDownward, "后移") }
                            IconButton(onClick = { vm.remove(i) }) { Icon(Icons.Outlined.Delete, "删除") }
                        }
                    },
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    if (favSheet) ModalBottomSheet(onDismissRequest = { favSheet = false }) {
        LazyColumn(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            items(favorites, key = { it.id }) { f ->
                ListItem(
                    headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(Fmt.coord(f.point), style = MonoStyle) },
                    trailingContent = {
                        Row {
                            TextButton(onClick = { vm.insertNearest(f.point) }) { Text("插入") }
                            TextButton(onClick = { vm.append(f.point) }) { Text("追加") }
                        }
                    },
                )
            }
        }
    }

    if (savedSheet) ModalBottomSheet(onDismissRequest = { savedSheet = false }) {
        LazyColumn(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            items(saved, key = { it.id }) { r ->
                val n = io.locanion.core.database.PointCodec.decode(r.waypoints).size
                ListItem(
                    headlineContent = { Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("$n 点 · ${Fmt.speedKmh(r.speedMps)}") },
                    trailingContent = { IconButton(onClick = { vm.deleteSaved(r) }) { Icon(Icons.Outlined.Delete, "删除") } },
                    modifier = Modifier.clickable { vm.load(r); savedSheet = false }.padding(horizontal = 4.dp),
                )
            }
        }
    }

    if (saveDialog) {
        var name by remember { mutableStateOf(e.name.ifBlank { "路线 $stamp" }) }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("保存路线") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.save(name); saveDialog = false }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ControlPanel(
    e: RouteEditor, routeRunning: Boolean, engine: io.locanion.core.engine.EngineState, seekDrag: Float?,
    onSeekDrag: (Float) -> Unit, onSeekDone: () -> Unit,
    onPlay: () -> Unit, onPause: () -> Unit, onStop: () -> Unit,
    onRoad: (Boolean) -> Unit, onProfile: (RoadProfile) -> Unit, onSpeed: (Double) -> Unit,
    onEnd: (EndBehavior) -> Unit, onJitter: (Boolean) -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), tonalElevation = 3.dp, shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Progress / summary
            val remaining = if (routeRunning) engine.routeRemaining else e.length
            val speed = if (routeRunning && engine.routeSpeed > 0) engine.routeSpeed else e.speedMps
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (routeRunning && engine.arrived) "已到达" else "${Fmt.meters(remaining)}  ·  ${Fmt.duration(if (speed > 0) remaining / speed else 0.0)}",
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                if (e.routing) LinearProgressIndicator(Modifier.width(48.dp))
                else if (routeRunning) Text(Fmt.meters(engine.routeLength), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Text("${e.waypoints.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (routeRunning) {
                Slider(
                    value = seekDrag ?: engine.routeProgress.toFloat(),
                    onValueChange = onSeekDrag, onValueChangeFinished = onSeekDone,
                    modifier = Modifier.height(24.dp),
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    SegmentedButton(!e.road, { onRoad(false) }, SegmentedButtonDefaults.itemShape(0, 2), icon = {}) { Icon(Icons.Outlined.Timeline, "直线") }
                    SegmentedButton(e.road, { onRoad(true) }, SegmentedButtonDefaults.itemShape(1, 2), icon = {}) { Icon(Icons.Outlined.Route, "道路") }
                }
                if (e.road) {
                    SingleChoiceSegmentedButtonRow(Modifier.weight(1.4f)) {
                        val icons = listOf(Icons.AutoMirrored.Outlined.DirectionsWalk, Icons.AutoMirrored.Outlined.DirectionsBike, Icons.Outlined.DirectionsCar)
                        RoadProfile.entries.forEachIndexed { i, p ->
                            SegmentedButton(e.profile == p, { onProfile(p) }, SegmentedButtonDefaults.itemShape(i, 3), icon = {}) { Icon(icons[i], p.name) }
                        }
                    }
                }
            }

            SpeedRow(e.speedMps, onSpeed)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    listOf(EndBehavior.HOLD to "停留", EndBehavior.PING_PONG to "往返", EndBehavior.LOOP to "循环").forEachIndexed { i, (b, label) ->
                        SegmentedButton(e.end == b, { onEnd(b) }, SegmentedButtonDefaults.itemShape(i, 3), icon = {}) { Text(label) }
                    }
                }
                Text("抖动", style = MaterialTheme.typography.labelLarge)
                Switch(e.jitter, onJitter)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                val playing = routeRunning && !engine.paused && !engine.arrived
                FilledIconButton(onClick = if (playing) onPause else onPlay, modifier = Modifier.size(56.dp), enabled = e.path.size >= 2 || routeRunning) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "暂停" else "播放", Modifier.size(30.dp))
                }
                if (engine.running) FilledTonalIconButton(onClick = onStop, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Stop, "停止") }
            }
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun SpeedRow(speed: Double, onSpeed: (Double) -> Unit) {
    var kmh by remember { mutableStateOf(fmt(speed * 3.6)) }
    var mps by remember { mutableStateOf(fmt(speed)) }
    LaunchedEffect(speed) {
        if (abs((mps.toDoubleOrNull() ?: -1.0) - speed) > 0.01) mps = fmt(speed)
        if (abs((kmh.toDoubleOrNull() ?: -1.0) / 3.6 - speed) > 0.01) kmh = fmt(speed * 3.6)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { p ->
                FilterChip(
                    selected = abs(speed - p.mps) < 0.01, onClick = { onSpeed(p.mps) }, modifier = Modifier.weight(1f),
                    label = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Icon(p.icon, p.desc, Modifier.size(20.dp)) } },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                kmh, { v -> kmh = v; v.toDoubleOrNull()?.takeIf { it > 0 }?.let { onSpeed(it / 3.6) } },
                Modifier.weight(1f), singleLine = true, suffix = { Text("km/h") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            OutlinedTextField(
                mps, { v -> mps = v; v.toDoubleOrNull()?.takeIf { it > 0 }?.let { onSpeed(it) } },
                Modifier.weight(1f), singleLine = true, suffix = { Text("m/s") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }
    }
}

private fun fmt(v: Double) = "%.2f".format(Locale.US, v).trimEnd('0').trimEnd('.')
