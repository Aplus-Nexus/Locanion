package io.locanion.feature.diagnostics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.locanion.core.database.LocanionData
import io.locanion.core.database.Settings
import io.locanion.core.ui.CrsSelector
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onOpenSetup: () -> Unit) {
    val context = LocalContext.current
    val data = remember { LocanionData.get(context) }
    val s by data.settings.settings.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    fun update(block: (Settings) -> Settings) = scope.launch { data.settings.update(block) }

    Scaffold(topBar = { TopAppBar(title = { Text("设置") }) }) { padding ->
        val st = s ?: return@Scaffold
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenSetup),
                leadingContent = { Icon(Icons.Outlined.Shield, null) },
                headlineContent = { Text("防漂移设置") },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null) },
            )
            HorizontalDivider()

            Section("注入")
            SliderRow("间隔", "${st.intervalMs} ms", st.intervalMs.toFloat(), 200f..2000f, 17) { v ->
                update { it.copy(intervalMs = (v / 100).roundToInt() * 100L) }
            }
            SliderRow("精度", "%.1f m".format(Locale.US, st.accuracy), st.accuracy, 0.5f..5f, 8) { v ->
                update { it.copy(accuracy = (v * 2).roundToInt() / 2f) }
            }
            NumberRow("海拔 m", st.altitude) { v -> update { it.copy(altitude = v) } }
            SwitchRow("NETWORK", st.injectNetwork) { v -> update { it.copy(injectNetwork = v) } }
            SwitchRow("FUSED", st.injectFused) { v -> update { it.copy(injectFused = v) } }
            SwitchRow("路线抖动", st.jitter) { v -> update { it.copy(jitter = v) } }

            Section("监测")
            SwitchRow("后台回读", st.backgroundProbe) { v -> update { it.copy(backgroundProbe = v) } }
            SliderRow("异常阈值", "%.0f m".format(Locale.US, st.deviationThreshold), st.deviationThreshold, 1f..50f, 48) { v ->
                update { it.copy(deviationThreshold = v.roundToInt().toFloat()) }
            }

            Section("地图")
            TextRow("天地图 Key", st.tiandituKey) { v -> update { it.copy(tiandituKey = v.trim()) } }
            TextRow("自定义瓦片 {z}/{x}/{y}", st.customTileUrl) { v -> update { it.copy(customTileUrl = v.trim()) } }
            if (st.customTileUrl.isNotBlank()) {
                CrsSelector(st.customTileCrs, { c -> update { it.copy(customTileCrs = c) } }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            TextRow("OSRM 服务", st.routingUrl) { v -> update { it.copy(routingUrl = v.trim().ifBlank { Settings().routingUrl }) } }

            val version = remember {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
            }
            Text(
                "Locanion $version", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.fillMaxWidth().padding(24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Section(title: String) = Text(
    title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
)

@Composable
private fun SwitchRow(title: String, value: Boolean, onChange: (Boolean) -> Unit) = ListItem(
    modifier = Modifier.clickable { onChange(!value) },
    headlineContent = { Text(title) },
    trailingContent = { Switch(value, onChange) },
)

@Composable
private fun SliderRow(title: String, display: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onDone: (Float) -> Unit) {
    var local by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(if (local == value) display else formatPreview(display, local), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(local, { local = it }, valueRange = range, steps = steps, onValueChangeFinished = { onDone(local) })
    }
}

private fun formatPreview(display: String, v: Float): String {
    val unit = display.substringAfter(' ', "")
    return if (v >= 100) "${v.roundToInt()} $unit" else "%.1f %s".format(Locale.US, v, unit)
}

@Composable
private fun NumberRow(title: String, value: Double, onDone: (Double) -> Unit) {
    var text by remember { mutableStateOf("%.1f".format(Locale.US, value)) }
    OutlinedTextField(
        text, { v -> text = v; v.toDoubleOrNull()?.let(onDone) },
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        label = { Text(title) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
private fun TextRow(title: String, value: String, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(value) }
    OutlinedTextField(
        text, { v -> text = v; onDone(v) },
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        label = { Text(title) }, singleLine = true,
    )
}
