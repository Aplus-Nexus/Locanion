package io.locanion.core.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Light = lightColorScheme(primary = Color(0xFF0B6BCB), secondary = Color(0xFF00897B), tertiary = Color(0xFFE65100))
private val Dark = darkColorScheme(primary = Color(0xFF9CCAFF), secondary = Color(0xFF6FDACB), tertiary = Color(0xFFFFB68A))

@Composable
fun LocanionTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

object MapColors {
    val mock = Color(0xFF1E88E5)
    val real = Color(0xFF43A047)
    val waypoint = Color(0xFFFB8C00)
    val path = Color(0xFF1E88E5)
    val traveled = Color(0xFF90A4AE)
}
