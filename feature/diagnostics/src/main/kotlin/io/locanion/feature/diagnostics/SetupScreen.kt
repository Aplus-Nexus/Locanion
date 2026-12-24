package io.locanion.feature.diagnostics

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.locanion.core.database.LocanionData
import io.locanion.core.database.Settings as AppSettings
import io.locanion.core.engine.MockPermission
import io.locanion.core.engine.WifiGuard
import io.locanion.core.ui.copyText
import io.locanion.core.ui.openDeveloperSettings
import kotlinx.coroutines.launch

/** null = cannot be read by the app; the user confirms it manually. */
private data class Step(
    val id: String,
    val title: String,
    val hint: String?,
    val ok: Boolean?,
    val action: () -> Unit,
    val copy: String? = null,
)

private fun Context.globalInt(key: String): Int? =
    runCatching { Settings.Global.getInt(contentResolver, key) }.getOrNull()

private fun Context.launch(vararg intents: Intent) {
    for (i in intents) {
        if (runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}

private fun Context.appDetails() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

@SuppressLint("BatteryLife")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val data = remember { LocanionData.get(context) }
    val settings by data.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }

    val steps = remember(tick, settings.manualChecks) {
        val pm = context.getSystemService(PowerManager::class.java)
        fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        val manual = settings.manualChecks
        buildList {
            add(Step("location", "定位权限", null, granted(Manifest.permission.ACCESS_FINE_LOCATION), {
                permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }))
            if (Build.VERSION.SDK_INT >= 33) add(Step("notify", "通知权限", null, granted(Manifest.permission.POST_NOTIFICATIONS), {
                permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }))
            add(Step("mock", "模拟位置应用", "开发者选项 → 选择模拟位置信息应用 → Locanion", MockPermission.isMockApp(context),
                { context.openDeveloperSettings() }, copy = MockPermission.adbCommand(context)))
            val scanIntent = arrayOf(Intent("android.settings.LOCATION_SCANNING_SETTINGS"), Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            val wifi = context.globalInt("wifi_scan_always_enabled")
            add(Step("wifi_scan", "关闭 WLAN 扫描", "位置信息 → WLAN 扫描", wifi?.let { it == 0 } ?: ("wifi_scan" in manual), { context.launch(*scanIntent) }))
            add(Step("wifi_off", "模拟时关闭 WLAN", "微信等应用会用附近 WLAN 定位，改用移动数据", !WifiGuard.isOn(context), { WifiGuard.open(context) }))
            val ble = context.globalInt("ble_scan_always_enabled")
            add(Step("ble_scan", "关闭蓝牙扫描", "位置信息 → 蓝牙扫描", ble?.let { it == 0 } ?: ("ble_scan" in manual), { context.launch(*scanIntent) }))
            val hasGms = runCatching { context.packageManager.getPackageInfo("com.google.android.gms", 0) }.isSuccess
            if (hasGms) add(Step("gla", "关闭 Google 位置精确度", "位置信息 → 位置服务 → Google 位置信息精确度", "gla" in manual, {
                context.launch(
                    Intent().setComponent(ComponentName("com.google.android.gms", "com.google.android.gms.location.settings.LocationAccuracyActivity")),
                    Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                )
            }))
            add(Step("battery", "忽略电池优化", null, pm.isIgnoringBatteryOptimizations(context.packageName), {
                context.launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")), context.appDetails())
            }))
            add(Step("power", "省电策略：无限制", "应用信息 → 省电策略 → 无限制", "power" in manual, {
                context.launch(
                    Intent().setComponent(ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"))
                        .putExtra("package_name", context.packageName).putExtra("package_label", "Locanion"),
                    context.appDetails(),
                )
            }))
            add(Step("autostart", "允许自启动", "应用信息 → 自启动", settings.autostartConfirmed, {
                context.launch(
                    Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
                    context.appDetails(),
                )
            }))
            add(Step("recents", "最近任务中锁定", "多任务界面 → 长按 Locanion 卡片 → 锁定", settings.recentsLockConfirmed, {}))
            add(Step("overlay", "悬浮窗权限", null, Settings.canDrawOverlays(context), {
                context.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }))
        }
    }

    fun toggleManual(id: String) = scope.launch {
        data.settings.update { s ->
            when (id) {
                "autostart" -> s.copy(autostartConfirmed = !s.autostartConfirmed)
                "recents" -> s.copy(recentsLockConfirmed = !s.recentsLockConfirmed)
                else -> s.copy(manualChecks = if (id in s.manualChecks) s.manualChecks - id else s.manualChecks + id)
            }
        }
    }
    val manualIds = setOf("wifi_scan", "ble_scan", "gla", "power", "autostart", "recents")
    val autoReadable = setOfNotNull(
        "wifi_scan".takeIf { context.globalInt("wifi_scan_always_enabled") != null },
        "ble_scan".takeIf { context.globalInt("ble_scan_always_enabled") != null },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("防漂移设置") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") } },
            )
        },
    ) { padding ->
        val done = steps.count { it.ok == true }
        Column(Modifier.padding(padding).fillMaxSize()) {
            LinearProgressIndicator(progress = { done / steps.size.toFloat() }, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth())
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                items(steps, key = { it.id }) { s ->
                    val canToggle = s.id in manualIds && s.id !in autoReadable
                    ListItem(
                        modifier = Modifier.clickable { s.action() },
                        leadingContent = {
                            val (icon, tint) = when (s.ok) {
                                true -> Icons.Filled.CheckCircle to Color(0xFF43A047)
                                false -> if (canToggle) Icons.Outlined.Circle to MaterialTheme.colorScheme.outline
                                else Icons.Outlined.ErrorOutline to MaterialTheme.colorScheme.error
                                null -> Icons.Outlined.Circle to MaterialTheme.colorScheme.outline
                            }
                            IconButton(onClick = { if (canToggle) toggleManual(s.id) else s.action() }) { Icon(icon, null, tint = tint) }
                        },
                        headlineContent = { Text(s.title) },
                        supportingContent = s.hint?.takeIf { s.ok != true }?.let { { Text(it) } },
                        trailingContent = s.copy?.takeIf { s.ok != true }?.let { cmd ->
                            { IconButton(onClick = { context.copyText(cmd) }) { Icon(Icons.Outlined.ContentCopy, "复制 ADB 命令") } }
                        },
                    )
                }
            }
        }
    }
}

/** True when every step the app can verify by itself passes (used to nudge first-run users). */
fun setupLooksIncomplete(context: Context): Boolean =
    !MockPermission.isMockApp(context) ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ||
        !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
