package com.plauto.waveline

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plauto.waveline.ui.MainScreen
import com.plauto.waveline.ui.PlayerViewModel
import com.plauto.waveline.ui.WavelineTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Only on a fresh start: after a recreation the same launch intent would reopen the sheet with the old link.
        if (savedInstanceState == null) handleShareIntent(intent)

        setContent {
            val initial = viewModel.ui.value.settings
            val themeFlow = remember(viewModel) {
                viewModel.ui
                    .map { s -> ThemePrefs(s.settings.font, s.settings.accent, s.settings.theme, s.settings.language) }
                    .distinctUntilChanged()
            }
            val prefs by themeFlow.collectAsStateWithLifecycle(
                initialValue = ThemePrefs(initial.font, initial.accent, initial.theme, initial.language),
            )
            WavelineTheme(
                font = prefs.font,
                accent = prefs.accent,
                theme = prefs.theme,
                language = prefs.language,
            ) {
                // Android 13+: the media notification needs the runtime notification permission.
                val notificationPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    if (!granted) {
                        viewModel.postMessage(
                            "Notifications are off, so lock-screen and notification controls won\u2019t appear.",
                        )
                    }
                }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                MainScreen(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    /** "Share -> Waveline" from a browser or the YouTube app prefills the download sheet. */
    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            viewModel.onSharedText(intent.getStringExtra(Intent.EXTRA_TEXT))
        }
    }
}

private data class ThemePrefs(
    val font: com.plauto.waveline.data.AppFont,
    val accent: com.plauto.waveline.data.AccentColor,
    val theme: com.plauto.waveline.data.BackgroundTheme,
    val language: com.plauto.waveline.data.AppLanguage,
)
