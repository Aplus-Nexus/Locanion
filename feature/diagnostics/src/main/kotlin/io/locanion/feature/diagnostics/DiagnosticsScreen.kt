package io.locanion.feature.diagnostics

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.locanion.core.engine.LocationProbe
import io.locanion.core.engine.MockController
import io.locanion.core.engine.MockMode
import io.locanion.core.engine.ProbeReading
import io.locanion.core.ui.Fmt
import io.locanion.core.ui.KeyValueRow
import io.locanion.core.ui.MonoStyle
import io.locanion.core.ui.hasLocationPermission
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Good = Color(0xFF43A047)
private val Warn = Color(0xFFFFA000)
private val Bad = Color(0xFFE53935)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen() {
    val context = LocalContext.current
    val engine by MockController.state.collectAsStateWithLifecycle()
    val probe by LocationProbe.state.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(Unit) {
        if (context.hasLocationPermission()) LocationProbe.acquire(context)
        onDispose { LocationProbe.release() }
    }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("诊断") },
                actions = { IconButton(onClick = { LocationProbe.resetStats() }) { Icon(Icons.Outlined.RestartAlt, "重置统计") } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Dot(if (engine.error != null) Bad else if (engine.running) Good else MaterialTheme.colorScheme.outline)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    engine.error != null -> engine.error!!
                                    !engine.running -> "未运行"
                                    else -> when (engine.mode) {
                                        MockMode.STATIC -> "定点"; MockMode.ROUTE -> "路线"; MockMode.JOYSTICK -> "摇杆"; MockMode.IDLE -> "空闲"
                                    } + if (engine.paused) " · 已暂停" else ""
                                },
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (engine.running) {
                            val upMs = (now - engine.startedAt).coerceAtLeast(1)
                            KeyValueRow("目标", Fmt.coord(engine.target))
                            KeyValueRow("运行", Fmt.duration(upMs / 1000.0))
                            KeyValueRow("注入", "%d · %.2f Hz".format(Locale.US, engine.ticks, engine.ticks * 1000.0 / upMs))
                            KeyValueRow("Provider", engine.providers.joinToString(" "))
                            KeyValueRow("自动恢复", "${engine.recoveries}")
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat("最大偏差", if (probe.samples == 0L) "—" else Fmt.meters(probe.maxDeviation), Modifier.weight(1f),
                        color = if (probe.maxDeviation < 1) Good else if (probe.maxDeviation < 5) Warn else Bad)
                    Stat("样本", "${probe.samples}", Modifier.weight(1f))
                    Stat("异常", "${probe.anomalies.size}", Modifier.weight(1f), color = if (probe.anomalies.isEmpty()) Good else Bad)
                }
            }
            val order = listOf("gps", "network", "fused")
            items(order) { name -> ProviderCard(name, probe.readings[name], now) }
            if (probe.anomalies.isNotEmpty()) {
                item { Text("异常记录", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                items(probe.anomalies.reversed()) { a ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(fmt.format(Date(a.time)), style = MonoStyle)
                        Text(a.provider, style = MonoStyle, modifier = Modifier.width(64.dp))
                        Text(if (!a.isMock) "真实定位" else Fmt.meters(a.deviation), style = MonoStyle, color = Bad)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderCard(name: String, r: ProbeReading?, now: Long) {
    val ageS = r?.let { (now - it.receivedAt) / 1000.0 }
    val color = when {
        r == null || ageS!! > 10 -> MaterialTheme.colorScheme.outline
        !r.isMock -> Bad
        (r.deviation ?: 0.0) > 5 -> Warn
        else -> Good
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(color)
                Spacer(Modifier.width(8.dp))
                Text(name.uppercase(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (r != null) Text(if (r.isMock) "MOCK" else "REAL", style = MaterialTheme.typography.labelMedium, color = color)
            }
            if (r == null) {
                Text("—", style = MonoStyle)
            } else {
                Text(Fmt.coord(r.point, 7), style = MonoStyle)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Δ ${r.deviation?.let { Fmt.meters(it) } ?: "—"}", style = MonoStyle)
                    Text("± %.1f m".format(Locale.US, r.accuracy), style = MonoStyle)
                    Text("%.1f Hz".format(Locale.US, r.hz), style = MonoStyle)
                    Text("%.0fs".format(Locale.US, ageS), style = MonoStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Dot(color: Color) = Surface(Modifier.size(10.dp), shape = CircleShape, color = color) {}
