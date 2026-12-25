package com.example.waveline.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.waveline.data.AppFont

object WaveColors {
    val Background = Color(0xFF0B0B0D)
    val BackgroundTop = Color(0xFF1A1A20)
    val Surface = Color(0xFF17171B)
    val SurfaceHigh = Color(0xFF222228)
    val Accent = Color(0xFFFA586A)
    val TextSecondary = Color(0x99FFFFFF)
    val Divider = Color(0x14FFFFFF)

    /** Gradient behind the Liked Songs heart. */
    val LikedStart = Color(0xFF5B3DF5)
    val LikedEnd = Color(0xFFB8A9FF)

    /** Browse tiles on the Search tab cycle through these. */
    val Tiles = listOf(
        Color(0xFFB0305C), Color(0xFF1E6F8E), Color(0xFF5B8C2A), Color(0xFF8E4B1E),
        Color(0xFF6A3DB8), Color(0xFF1E8E6A), Color(0xFFB8841E), Color(0xFF3D5BB8),
    )
}

@Composable
fun WavelineTheme(font: AppFont = AppFont.SF_PRO, content: @Composable () -> Unit) {
    // SF Pro Display Bold (or Inter Bold) if a copy was added to assets/fonts and selected, else the system font.
    val context = LocalContext.current
    val customFamily = remember(context) { loadMainFont(context) }
    val typography = remember(font, customFamily) {
        if (font == AppFont.SF_PRO && customFamily != null) {
            Typography().withFontFamily(customFamily)
        } else {
            Typography()
        }
    }
    MaterialTheme(
        typography = typography,
        colorScheme = darkColorScheme(
            primary = WaveColors.Accent,
            onPrimary = Color.White,
            background = WaveColors.Background,
            onBackground = Color.White,
            surface = WaveColors.Surface,
            onSurface = Color.White,
            surfaceVariant = WaveColors.SurfaceHigh,
            onSurfaceVariant = WaveColors.TextSecondary,
            error = Color(0xFFFF6B6B),
        ),
        content = content,
    )
}
