package io.locanion.feature.favorites

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.locanion.core.database.Favorite
import io.locanion.core.database.FavoriteSort
import io.locanion.core.geo.Geo
import io.locanion.core.geo.LatLng
import io.locanion.core.ui.Fmt
import io.locanion.core.ui.MonoStyle
import io.locanion.core.ui.rememberMockStarter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(onShowOnMap: (LatLng) -> Unit, vm: FavoritesViewModel = viewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val group by vm.group.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val start = rememberMockStarter()
    var editing by remember { mutableStateOf<Favorite?>(null) }
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }

    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { u -> vm.export(u, false) } }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let { u -> vm.export(u, true) } }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::import) }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.message.value = null }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    TextField(
                        value = query, onValueChange = { vm.query.value = it },
                        placeholder = { Text("收藏") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Outlined.Close, "清除") } },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                },
                actions = {
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "排序") }
                        DropdownMenu(sortMenu, { sortMenu = false }) {
                            listOf(FavoriteSort.RECENT to "最近使用", FavoriteSort.NAME to "名称", FavoriteSort.CREATED to "创建时间").forEach { (s, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = { vm.sort.value = s; sortMenu = false },
                                    trailingIcon = { if (s == sort) Text("✓") })
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "更多") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("导入") }, onClick = { menu = false; importer.launch(arrayOf("application/json", "text/*", "*/*")) })
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("导出 JSON") }, onClick = { menu = false; exportJson.launch("locanion-favorites-$stamp.json") })
                            DropdownMenuItem(text = { Text("导出 CSV") }, onClick = { menu = false; exportCsv.launch("locanion-favorites-$stamp.csv") })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                val p = engine.target ?: settings.lastPoint ?: LatLng(39.908722, 116.397499)
                editing = Favorite(name = "", lat = p.lat, lng = p.lng, altitude = settings.altitude, accuracy = settings.accuracy)
            }) { Icon(Icons.Outlined.Add, "新建") }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (groups.isNotEmpty()) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(selected = group == null, onClick = { vm.group.value = null }, label = { Text("全部") }) }
                    items(groups) { g -> FilterChip(selected = group == g, onClick = { vm.group.value = if (group == g) null else g }, label = { Text(g) }) }
                }
            }
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.StarOutline, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.outlineVariant)
                }
            } else LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(items, key = { it.id }) { f ->
                    val active = engine.running && engine.target?.let { Geo.distance(it, f.point) < 0.5 } == true
                    FavoriteRow(
                        f = f, active = active,
                        onSimulate = { start { vm.simulate(f) } },
                        onMap = { onShowOnMap(f.point) },
                        onEdit = { editing = f },
                        onPin = { vm.togglePin(f) },
                        onDelete = {
                            vm.delete(f)
                            scope.launch {
                                val r = snackbar.showSnackbar("已删除「${f.name}」", actionLabel = "撤销", duration = SnackbarDuration.Short)
                                if (r == SnackbarResult.ActionPerformed) vm.restore(f)
                            }
                        },
                    )
                }
            }
        }
    }

    editing?.let { f ->
        FavoriteEditor(f, groups, onDismiss = { editing = null }, onSave = { vm.save(it); editing = null })
    }
}

@Composable
private fun FavoriteRow(
    f: Favorite, active: Boolean,
    onSimulate: () -> Unit, onMap: () -> Unit, onEdit: () -> Unit, onPin: () -> Unit, onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.padding(horizontal = 4.dp),
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (f.pinned) { Icon(Icons.Filled.PushPin, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(4.dp)) }
                Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        supportingContent = {
            Column {
                Text(Fmt.coord(f.point), style = MonoStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val meta = listOf(f.groupName, f.note).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(onClick = onSimulate, shape = CircleShape) {
                    Icon(Icons.Filled.PlayArrow, "模拟", tint = if (active) Color(0xFF69F0AE) else MaterialTheme.colorScheme.onPrimary)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "更多") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("在地图中查看") }, onClick = { menu = false; onMap() })
                        DropdownMenuItem(text = { Text("编辑") }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text(if (f.pinned) "取消置顶" else "置顶") }, onClick = { menu = false; onPin() })
                        DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        },
    )
}
