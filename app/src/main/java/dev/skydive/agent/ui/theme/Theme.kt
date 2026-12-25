package dev.skydive.agent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Scheme = darkColorScheme(
    primary = Color(0xFF7CDBFF),
    onPrimary = Color(0xFF06202C),
    secondary = Color(0xFFFFC857),
    background = Color(0xFF0B1220),
    surface = Color(0xFF141C2E),
    onBackground = Color(0xFFE7EEF9),
    onSurface = Color(0xFFE7EEF9),
    error = Color(0xFFFF6B6B),
)

@Composable
fun SkydiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Scheme,
        content = content,
    )
}
