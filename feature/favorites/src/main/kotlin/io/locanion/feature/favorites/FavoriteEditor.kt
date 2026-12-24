package io.locanion.feature.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.locanion.core.database.Favorite
import io.locanion.core.geo.CoordConverter
import io.locanion.core.geo.CoordSystem
import io.locanion.core.geo.CoordinateParser
import io.locanion.core.geo.LatLng
import io.locanion.core.ui.CrsSelector
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoriteEditor(initial: Favorite, groups: List<String>, onDismiss: () -> Unit, onSave: (Favorite) -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var crs by remember { mutableStateOf(CoordSystem.WGS84) }
    fun fmt(v: Double) = "%.7f".format(Locale.US, v).trimEnd('0').trimEnd('.')
    var lat by remember { mutableStateOf(fmt(initial.lat)) }
    var lng by remember { mutableStateOf(fmt(initial.lng)) }
    var alt by remember { mutableStateOf("%.1f".format(Locale.US, initial.altitude)) }
    var acc by remember { mutableStateOf("%.1f".format(Locale.US, initial.accuracy)) }
    var group by remember { mutableStateOf(initial.groupName) }
    var note by remember { mutableStateOf(initial.note) }
    var groupMenu by remember { mutableStateOf(false) }

    val current = LatLng(lat.toDoubleOrNull() ?: Double.NaN, lng.toDoubleOrNull() ?: Double.NaN)
    val valid = current.isValid

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("名称") }, singleLine = true)
            CrsSelector(crs, { new ->
                // Re-express the same physical point in the newly selected datum.
                if (valid) {
                    val p = CoordConverter.convert(current, crs, new)
                    lat = fmt(p.lat); lng = fmt(p.lng)
                }
                crs = new
            })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(lat, { v ->
                    // Allow pasting a full "lat, lng" pair into either field.
                    val parsed = if (v.contains(',') || v.contains(' ')) CoordinateParser.parse(v) else null
                    if (parsed != null) { lat = fmt(parsed.point.lat); lng = fmt(parsed.point.lng) } else lat = v
                }, Modifier.weight(1f), label = { Text("纬度") }, singleLine = true, isError = lat.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text))
                OutlinedTextField(lng, { lng = it }, Modifier.weight(1f), label = { Text("经度") }, singleLine = true, isError = lng.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(alt, { alt = it }, Modifier.weight(1f), label = { Text("海拔 m") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(acc, { acc = it }, Modifier.weight(1f), label = { Text("精度 m") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Box {
                OutlinedTextField(
                    group, { group = it }, Modifier.fillMaxWidth(),
                    label = { Text("分组") }, singleLine = true,
                    trailingIcon = {
                        if (groups.isNotEmpty()) IconButton(onClick = { groupMenu = !groupMenu }) { Icon(Icons.Outlined.ArrowDropDown, null) }
                    },
                )
                DropdownMenu(expanded = groupMenu, onDismissRequest = { groupMenu = false }) {
                    groups.forEach { g -> DropdownMenuItem(text = { Text(g) }, onClick = { group = g; groupMenu = false }) }
                }
            }
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("备注") }, minLines = 2)
            Button(
                enabled = valid && name.isNotBlank(),
                onClick = {
                    val wgs = CoordConverter.toWgs(current, crs)
                    onSave(initial.copy(
                        name = name.trim(), lat = wgs.lat, lng = wgs.lng,
                        altitude = alt.toDoubleOrNull() ?: initial.altitude,
                        accuracy = acc.toFloatOrNull()?.coerceIn(0.5f, 50f) ?: initial.accuracy,
                        groupName = group.trim(), note = note.trim(),
                    ))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存") }
        }
    }
}
