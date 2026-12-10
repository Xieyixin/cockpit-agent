package com.leo.cockpitagent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 座舱深色配色,深蓝底 + 青色高亮。 */
private val CockpitColors = darkColorScheme(
    primary = Color(0xFF56E0C8),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF0E4B44),
    onPrimaryContainer = Color(0xFFB8F5EA),
    secondary = Color(0xFF7CC4FA),
    onSecondary = Color(0xFF00344F),
    tertiary = Color(0xFFFFC46B),
    onTertiary = Color(0xFF3D2B00),
    background = Color(0xFF0A101C),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF0F1726),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF1A2436),
    onSurfaceVariant = Color(0xFFA9B7CC),
    outline = Color(0xFF3A4A63),
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF3A0000),
)

/** 全局主题入口。 */
@Composable
fun CockpitAgentTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CockpitColors,
        content = content,
    )
}
