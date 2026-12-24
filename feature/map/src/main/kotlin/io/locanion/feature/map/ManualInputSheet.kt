package io.locanion.feature.map

import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.locanion.core.geo.CoordConverter
import io.locanion.core.geo.CoordSystem
import io.locanion.core.geo.CoordinateParser
import io.locanion.core.geo.LatLng
import io.locanion.core.ui.CrsSelector
import io.locanion.core.ui.Fmt
import io.locanion.core.ui.MonoStyle

data class ManualResult(val wgs: LatLng, val altitude: Double?, val accuracy: Float?, val startNow: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualInputSheet(
    initialAltitude: Double,
    initialAccuracy: Float,
    onDismiss: () -> Unit,
    onConfirm: (ManualResult) -> Unit,
) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var crs by rememberSaveable { mutableStateOf(CoordSystem.WGS84) }
    var swap by rememberSaveable { mutableStateOf(false) }
    var alt by rememberSaveable { mutableStateOf("%.1f".format(java.util.Locale.US, initialAltitude)) }
    var acc by rememberSaveable { mutableStateOf("%.1f".format(java.util.Locale.US, initialAccuracy)) }

    val parsed = remember(text) { CoordinateParser.parse(text) }
    val input = parsed?.let { if (swap) it.swappedAlternative else it.point }?.takeIf { it.isValid }
    val wgs = input?.let { CoordConverter.toWgs(it, crs) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it; swap = false },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("31.230416, 121.473701") },
                minLines = 2,
                isError = text.isNotBlank() && input == null,
                trailingIcon = {
                    IconButton(onClick = {
                        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                        val s = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                        if (!s.isNullOrBlank()) { text = s; swap = false }
                    }) { Icon(Icons.Outlined.ContentPaste, "粘贴") }
                },
            )
            CrsSelector(crs, { crs = it })
            if (parsed != null && (parsed.suspectSwapped || parsed.autoSwapped)) {
                AssistChip(
                    onClick = { swap = !swap },
                    label = { Text(if (parsed.autoSwapped) "已按「经度, 纬度」识别" else if (swap) "已互换经纬度" else "经纬度可能写反，点按互换") },
                    leadingIcon = { Icon(Icons.Outlined.SwapHoriz, null) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(alt, { alt = it }, Modifier.weight(1f), label = { Text("海拔 m") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(acc, { acc = it }, Modifier.weight(1f), label = { Text("精度 m") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            if (wgs != null) {
                Column {
                    Row { Text("WGS-84  ", style = MaterialTheme.typography.labelMedium); Text(Fmt.coord(wgs), style = MonoStyle) }
                    Row { Text("GCJ-02  ", style = MaterialTheme.typography.labelMedium); Text(Fmt.coordIn(wgs, CoordSystem.GCJ02), style = MonoStyle) }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    enabled = wgs != null,
                    onClick = { onConfirm(ManualResult(wgs!!, alt.toDoubleOrNull(), acc.toFloatOrNull(), false)) },
                    modifier = Modifier.weight(1f),
                ) { Text("定位") }
                Spacer(Modifier.width(12.dp))
                Button(
                    enabled = wgs != null,
                    onClick = { onConfirm(ManualResult(wgs!!, alt.toDoubleOrNull(), acc.toFloatOrNull(), true)) },
                    modifier = Modifier.weight(1f),
                ) { Text("开始模拟") }
            }
        }
    }
}
