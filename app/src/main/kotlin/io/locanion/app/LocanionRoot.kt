package io.locanion.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.locanion.core.database.RouteInbox
import io.locanion.core.engine.MockController
import io.locanion.core.engine.MockMode
import io.locanion.feature.diagnostics.DiagnosticsScreen
import io.locanion.feature.diagnostics.SettingsScreen
import io.locanion.feature.diagnostics.SetupScreen
import io.locanion.feature.diagnostics.setupLooksIncomplete
import io.locanion.feature.favorites.FavoritesScreen
import io.locanion.feature.joystick.JoystickOverlay
import io.locanion.feature.map.IncomingPoint
import io.locanion.feature.map.MapScreen
import io.locanion.feature.routes.RoutesScreen

private enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    MAP("地图", Icons.Outlined.Map, Icons.Filled.Map),
    ROUTES("路线", Icons.Outlined.Route, Icons.Filled.Route),
    FAVORITES("收藏", Icons.Outlined.StarOutline, Icons.Filled.Star),
    DIAGNOSTICS("诊断", Icons.Outlined.MonitorHeart, Icons.Filled.MonitorHeart),
    SETTINGS("设置", Icons.Outlined.Settings, Icons.Filled.Settings),
}

@Composable
fun LocanionRoot(incoming: IncomingPoint?, onIncomingConsumed: () -> Unit) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.MAP) }
    var setup by rememberSaveable { mutableStateOf(setupLooksIncomplete(context)) }
    var localIncoming by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.autoSaver()) { mutableStateOf<IncomingPoint?>(null) }
    val joystick by JoystickOverlay.visible.collectAsStateWithLifecycle()
    val engine by MockController.state.collectAsStateWithLifecycle()

    LaunchedEffect(incoming) { if (incoming != null) { tab = Tab.MAP; setup = false } }

    if (setup) {
        BackHandler { setup = false }
        SetupScreen(onBack = { setup = false })
        return
    }
    BackHandler(enabled = tab != Tab.MAP) { tab = Tab.MAP }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            val badge = (t == Tab.ROUTES && engine.running && engine.mode == MockMode.ROUTE) ||
                                (t == Tab.DIAGNOSTICS && engine.error != null)
                            BadgedBox(badge = { if (badge) Badge() }) { Icon(if (tab == t) t.selectedIcon else t.icon, t.label) }
                        },
                        label = { Text(t.label) },
                        alwaysShowLabel = false,
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()).consumeWindowInsets(padding)) {
            when (tab) {
                Tab.MAP -> MapScreen(
                    incoming = incoming ?: localIncoming,
                    onIncomingConsumed = { onIncomingConsumed(); localIncoming = null },
                    onSendToRoute = { p -> RouteInbox.push(p); tab = Tab.ROUTES },
                    joystickVisible = joystick,
                    onToggleJoystick = { JoystickOverlay.toggle(context) },
                )
                Tab.ROUTES -> RoutesScreen()
                Tab.FAVORITES -> FavoritesScreen(onShowOnMap = { p -> localIncoming = IncomingPoint(p); tab = Tab.MAP })
                Tab.DIAGNOSTICS -> DiagnosticsScreen()
                Tab.SETTINGS -> SettingsScreen(onOpenSetup = { setup = true })
            }
        }
    }
}
