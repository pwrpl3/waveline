package com.plauto.waveline.ui

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.plauto.waveline.data.AccentColor
import com.plauto.waveline.data.AppFont
import com.plauto.waveline.data.AppLanguage
import com.plauto.waveline.data.BackgroundTheme
import java.util.Locale

object WaveColors {
    var Background by mutableStateOf(Color(0xFF0B0B0D))
        internal set
    var BackgroundTop by mutableStateOf(Color(0xFF1A1A20))
        internal set
    var Surface by mutableStateOf(Color(0xFF17171B))
        internal set
    var SurfaceHigh by mutableStateOf(Color(0xFF222228))
        internal set
    var Accent by mutableStateOf(Color(AccentColor.ROSE.argb))
        internal set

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
fun WavelineTheme(
    font: AppFont = AppFont.SF_PRO,
    accent: AccentColor = AccentColor.ROSE,
    theme: BackgroundTheme = BackgroundTheme.MATTE_DARK,
    language: AppLanguage = AppLanguage.SYSTEM,
    content: @Composable () -> Unit,
) {
    WaveColors.Accent = Color(accent.argb)
    if (theme == BackgroundTheme.AMOLED) {
        WaveColors.Background = Color(0xFF000000)
        WaveColors.BackgroundTop = Color(0xFF000000)
        WaveColors.Surface = Color(0xFF0D0D10)
        WaveColors.SurfaceHigh = Color(0xFF18181D)
    } else {
        WaveColors.Background = Color(0xFF0B0B0D)
        WaveColors.BackgroundTop = Color(0xFF1A1A20)
        WaveColors.Surface = Color(0xFF17171B)
        WaveColors.SurfaceHigh = Color(0xFF222228)
    }

    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val localizedConfig = remember(baseConfig, language) {
        if (language.tag == null) {
            baseConfig
        } else {
            Configuration(baseConfig).apply { setLocale(Locale(language.tag)) }
        }
    }
    val localizedContext = remember(baseContext, localizedConfig, language) {
        if (language.tag == null) baseContext else baseContext.createConfigurationContext(localizedConfig)
    }

    // SF Pro Display Bold (or Inter Bold) if a copy was added to assets/fonts and selected, else the system font.
    val customFamily = remember(baseContext) { loadMainFont(baseContext) }
    val typography = remember(font, customFamily) {
        if (font == AppFont.SF_PRO && customFamily != null) {
            Typography().withFontFamily(customFamily)
        } else {
            Typography()
        }
    }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedConfig,
    ) {
        MaterialTheme(
            typography = typography,
            colorScheme = darkColorScheme(
                primary = WaveColors.Accent,
                onPrimary = if (accent.darkOnAccent) Color.Black else Color.White,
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
}
