package io.locanion.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.MaterialTheme
import io.locanion.core.geo.CoordSystem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrsSelector(value: CoordSystem, onChange: (CoordSystem) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        CoordSystem.entries.forEachIndexed { i, sys ->
            SegmentedButton(
                selected = value == sys,
                onClick = { onChange(sys) },
                shape = SegmentedButtonDefaults.itemShape(i, CoordSystem.entries.size),
                icon = {},
                label = { Text(sys.label, maxLines = 1, softWrap = false) },
            )
        }
    }
}

val MonoStyle: TextStyle @Composable get() = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)

@Composable
fun KeyValueRow(key: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(key, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MonoStyle)
    }
}
