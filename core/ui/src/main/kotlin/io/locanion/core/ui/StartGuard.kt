package io.locanion.core.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.locanion.core.engine.MockPermission

/** Runs [action] only after location + notification permission are granted and the app is the mock-location app. */
class MockStarter internal constructor(private val run: (() -> Unit) -> Unit) {
    operator fun invoke(action: () -> Unit) = run(action)
}

fun Context.hasLocationPermission() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

fun Context.openDeveloperSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun Context.copyText(text: String, toast: String = "已复制") {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Locanion", text))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(this, toast, Toast.LENGTH_SHORT).show()
}

fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

@Composable
fun rememberMockStarter(): MockStarter {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showMockDialog by remember { mutableStateOf(false) }

    fun proceed() {
        val action = pending ?: return
        if (!MockPermission.isMockApp(context)) { showMockDialog = true; return }
        pending = null
        action()
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (context.hasLocationPermission()) proceed()
        else { pending = null; context.toast("需要定位权限才能启动前台模拟服务") }
    }

    if (showMockDialog) {
        val cmd = MockPermission.adbCommand(context)
        AlertDialog(
            onDismissRequest = { showMockDialog = false; pending = null },
            title = { Text("设为模拟位置应用") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("开发者选项 → 选择模拟位置信息应用 → Locanion")
                    SelectionContainer { Text(cmd, style = MonoStyle, modifier = Modifier.fillMaxWidth()) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMockDialog = false; context.openDeveloperSettings() }) { Text("前往") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showMockDialog = false
                    if (MockPermission.isMockApp(context)) proceed() else { context.copyText(cmd); pending = null }
                }) { Text(if (MockPermission.isMockApp(context)) "继续" else "复制命令") }
            },
        )
    }

    return remember {
        MockStarter { action ->
            pending = action
            val needed = buildList {
                if (!context.hasLocationPermission()) {
                    add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (needed.isEmpty()) proceed() else launcher.launch(needed.toTypedArray())
        }
    }
}
