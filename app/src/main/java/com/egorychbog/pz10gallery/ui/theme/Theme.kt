package com.egorychbog.pz10gallery

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun GalleryTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Color(0xFFB9A5FF),
        secondary = Color(0xFF9CD9CE),
        background = Color(0xFF10131A),
        surface = Color(0xFF191D27),
        surfaceVariant = Color(0xFF2A3040)
    )
    MaterialTheme(colorScheme = colors, content = content)
}
