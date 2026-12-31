package com.plauto.waveline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.BuildConfig
import com.plauto.waveline.R
import com.plauto.waveline.data.AccentColor
import com.plauto.waveline.data.AppFont
import com.plauto.waveline.data.AppLanguage
import com.plauto.waveline.data.AudioQuality
import com.plauto.waveline.data.BackgroundTheme
import com.plauto.waveline.data.LyricsAlign
import java.util.Locale

@Composable
fun SettingsScreen(ui: PlayerUi, actions: AppActions) {
    val vm = actions.vm
    val context = LocalContext.current
    val bundledFont = remember(context) { hasCustomFont(context) }
    val settings = ui.settings
    val storage = ui.storage
    val searchCount = ui.userData.searches.size

    LaunchedEffect(Unit) {
        vm.refreshStorageStats()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = actions.back) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = str(R.string.back),
                    tint = Color.White,
                )
            }
            Text(
                str(R.string.settings_title),
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "appearance") {
                SettingsSection(str(R.string.settings_appearance)) {
                    SettingsSubheader(str(R.string.settings_language))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppLanguage.entries.forEach { option ->
                            val selected = settings.language == option
                            val label = if (option == AppLanguage.SYSTEM) {
                                str(R.string.settings_language_system)
                            } else {
                                option.nativeLabel
                            }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) WaveColors.Accent else WaveColors.SurfaceHigh)
                                    .clickable { vm.setLanguage(option) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    color = if (selected && settings.accent.darkOnAccent) Color.Black else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    SettingsDivider()
                    SettingsSubheader(str(R.string.settings_accent_color))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        AccentColor.entries.forEach { preset ->
                            val selected = settings.accent == preset
                            val swatch = Color(preset.argb)
                            val accentLabel = str(accentLabelRes(preset))
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { vm.setAccent(preset) }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .then(
                                            if (selected) Modifier.border(2.dp, Color.White, CircleShape)
                                            else Modifier,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = accentLabel,
                                            tint = if (preset.darkOnAccent) Color.Black else Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    accentLabel,
                                    color = if (selected) Color.White else WaveColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }

                    SettingsDivider()
                    SettingsSubheader(str(R.string.settings_bg_theme))
                    BackgroundTheme.entries.forEachIndexed { index, option ->
                        if (index > 0) SettingsDivider()
                        val title = when (option) {
                            BackgroundTheme.MATTE_DARK -> str(R.string.theme_matte)
                            BackgroundTheme.AMOLED -> str(R.string.theme_amoled)
                        }
                        val subtitle = when (option) {
                            BackgroundTheme.MATTE_DARK -> str(R.string.theme_matte_sub)
                            BackgroundTheme.AMOLED -> str(R.string.theme_amoled_sub)
                        }
                        SettingsOptionRow(
                            title = title,
                            subtitle = subtitle,
                            selected = settings.theme == option,
                            onClick = { vm.setTheme(option) },
                        )
                    }

                    SettingsDivider()
                    SettingsSubheader(str(R.string.settings_font))
                    AppFont.entries.forEachIndexed { index, option ->
                        if (index > 0) SettingsDivider()
                        val title = when (option) {
                            AppFont.SF_PRO -> str(R.string.font_sf_pro)
                            AppFont.SYSTEM -> str(R.string.font_system)
                        }
                        val subtitle = when (option) {
                            AppFont.SF_PRO -> if (bundledFont) {
                                str(R.string.font_sf_pro_bundled)
                            } else {
                                str(R.string.font_sf_pro_missing)
                            }
                            AppFont.SYSTEM -> str(R.string.font_system_sub)
                        }
                        SettingsOptionRow(
                            title = title,
                            subtitle = subtitle,
                            selected = settings.font == option,
                            onClick = { vm.setFont(option) },
                        )
                    }

                    SettingsDivider()
                    SettingsSubheader(str(R.string.settings_lyrics_align))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LyricsAlign.entries.forEach { option ->
                            val selected = settings.lyricsAlign == option
                            val label = when (option) {
                                LyricsAlign.LEFT -> str(R.string.align_left)
                                LyricsAlign.CENTER -> str(R.string.align_center)
                            }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) WaveColors.Accent else WaveColors.SurfaceHigh)
                                    .clickable { vm.setLyricsAlign(option) }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    color = if (selected && settings.accent.darkOnAccent) Color.Black else Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    SettingsDivider()
                    SettingsToggleRow(
                        title = str(R.string.settings_show_lyrics),
                        subtitle = str(R.string.settings_show_lyrics_sub),
                        checked = settings.showLyrics,
                        onCheckedChange = vm::setShowLyrics,
                    )

                    SettingsDivider()
                    SettingsToggleRow(
                        title = str(R.string.settings_ambient_bg),
                        subtitle = str(R.string.settings_ambient_bg_sub),
                        checked = settings.ambientPlayerBg,
                        onCheckedChange = vm::setAmbientPlayerBg,
                    )

                    SettingsDivider()
                    SettingsSubheader(str(R.string.settings_progress_style))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        com.plauto.waveline.data.ProgressBarStyle.entries.forEach { option ->
                            val selected = settings.progressStyle == option
                            val label = when (option) {
                                com.plauto.waveline.data.ProgressBarStyle.WAVEFORM -> str(R.string.progress_style_waveform)
                                com.plauto.waveline.data.ProgressBarStyle.LINE -> str(R.string.progress_style_line)
                            }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) WaveColors.Accent else WaveColors.SurfaceHigh)
                                    .clickable { vm.setProgressStyle(option) }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    color = if (selected && settings.accent.darkOnAccent) Color.Black else Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    if (settings.progressStyle == com.plauto.waveline.data.ProgressBarStyle.WAVEFORM) {
                        SettingsDivider()
                        SettingsToggleRow(
                            title = str(R.string.settings_waveform_anim),
                            subtitle = str(R.string.settings_waveform_anim_sub),
                            checked = settings.waveformAnimation,
                            onCheckedChange = vm::setWaveformAnimation,
                        )
                    }
                }
            }

            item(key = "ytdlp") {
                SettingsSection(str(R.string.settings_ytdlp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                str(R.string.settings_ytdlp_version),
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            val versionText = ui.ytdlp.version ?: str(R.string.settings_loading)
                            Text(versionText, color = WaveColors.TextSecondary, fontSize = 13.sp)
                            ui.ytdlp.message?.let { msg ->
                                Spacer(Modifier.height(4.dp))
                                Text(msg, color = WaveColors.Accent, fontSize = 12.sp)
                            }
                        }
                        if (ui.ytdlp.updating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = WaveColors.Accent,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            val busy = ui.downloads.any { it.pending }
                            TextButton(onClick = vm::updateYtDlp, enabled = !busy) {
                                Text(
                                    str(R.string.settings_update),
                                    color = if (!busy) WaveColors.Accent else WaveColors.TextSecondary.copy(alpha = 0.5f),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    SettingsDivider()
                    SettingsSubheader(str(R.string.settings_audio_quality))
                    AudioQuality.entries.forEachIndexed { index, quality ->
                        if (index > 0) SettingsDivider()
                        val title = when (quality) {
                            AudioQuality.OPUS -> str(R.string.quality_opus)
                            AudioQuality.M4A -> str(R.string.quality_m4a)
                            AudioQuality.DATA_SAVER -> str(R.string.quality_data_saver)
                        }
                        val subtitle = when (quality) {
                            AudioQuality.OPUS -> str(R.string.quality_opus_sub)
                            AudioQuality.M4A -> str(R.string.quality_m4a_sub)
                            AudioQuality.DATA_SAVER -> str(R.string.quality_data_saver_sub)
                        }
                        SettingsOptionRow(
                            title = title,
                            subtitle = subtitle,
                            selected = settings.audioQuality == quality,
                            onClick = { vm.setAudioQuality(quality) },
                        )
                    }
                }
            }

            item(key = "playback") {
                SettingsSection(str(R.string.settings_playback)) {
                    SettingsActionRow(
                        title = str(R.string.eq_title),
                        subtitle = if (settings.equalizer.enabled) {
                            eqPresetLabel(settings.equalizer.preset)
                        } else {
                            str(R.string.eq_off)
                        },
                        actionLabel = str(R.string.settings_open),
                        enabled = true,
                        onAction = actions.openEqualizer,
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        title = str(R.string.settings_autoplay),
                        subtitle = str(R.string.settings_autoplay_sub),
                        checked = settings.autoplaySimilar,
                        onCheckedChange = vm::setAutoplaySimilar,
                    )
                }
            }

            item(key = "storage") {
                SettingsSection(str(R.string.settings_storage)) {
                    SettingsActionRow(
                        title = str(R.string.settings_listen_cache),
                        subtitle = str(R.string.settings_listen_cache_sub, formatBytes(storage.listenCacheBytes)),
                        actionLabel = str(R.string.clear),
                        enabled = storage.listenCacheBytes > 0L,
                        onAction = vm::clearListenCache,
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        title = str(R.string.settings_lyrics_cache),
                        subtitle = str(R.string.settings_lyrics_cache_sub, formatBytes(storage.lyricsCacheBytes)),
                        actionLabel = str(R.string.clear),
                        enabled = storage.lyricsCacheBytes > 0L,
                        onAction = vm::clearLyricsCache,
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        title = str(R.string.settings_waveform_cache),
                        subtitle = str(R.string.settings_waveform_cache_sub, formatBytes(storage.waveformCacheBytes)),
                        actionLabel = str(R.string.clear),
                        enabled = storage.waveformCacheBytes > 0L,
                        onAction = vm::clearWaveformCache,
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        title = str(R.string.settings_search_history),
                        subtitle = if (searchCount == 1) {
                            str(R.string.settings_search_history_one)
                        } else {
                            str(R.string.settings_search_history_many, searchCount)
                        },
                        actionLabel = str(R.string.clear),
                        enabled = searchCount > 0,
                        onAction = {
                            vm.clearSearchHistory()
                            vm.postMessage("Cleared search history")
                        },
                    )
                }
            }

            item(key = "backup") {
                SettingsSection(str(R.string.settings_backup)) {
                    SettingsActionRow(
                        title = str(R.string.export_backup),
                        subtitle = str(R.string.settings_export_sub),
                        actionLabel = str(R.string.settings_export_btn),
                        enabled = ui.backup == null,
                        onAction = actions.exportBackup,
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        title = str(R.string.import_backup),
                        subtitle = str(R.string.settings_import_sub),
                        actionLabel = str(R.string.settings_import_btn),
                        enabled = ui.backup == null,
                        onAction = actions.importBackup,
                    )
                }
            }

            item(key = "about") {
                val upToDateMsg = str(R.string.update_up_to_date)
                val checkFailedMsg = str(R.string.update_check_failed)
                SettingsSection(str(R.string.settings_about)) {
                    SettingsActionRow(
                        title = str(R.string.settings_check_updates),
                        subtitle = if (ui.appUpdate.checking) {
                            str(R.string.update_checking)
                        } else {
                            "${str(R.string.app_name)} ${BuildConfig.VERSION_NAME}"
                        },
                        actionLabel = str(R.string.settings_check),
                        enabled = !ui.appUpdate.checking && !ui.appUpdate.downloading,
                        onAction = {
                            vm.checkForAppUpdate(
                                manual = true,
                                upToDateMessage = upToDateMsg,
                                failedMessage = checkFailedMsg,
                            )
                        },
                    )
                    SettingsDivider()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "${str(R.string.app_name)} ${BuildConfig.VERSION_NAME}",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            str(R.string.settings_build, BuildConfig.VERSION_CODE),
                            color = WaveColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            str(R.string.settings_font_attribution),
                            color = WaveColors.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }
        }
    }
}

private fun accentLabelRes(accent: AccentColor): Int = when (accent) {
    AccentColor.ROSE -> R.string.accent_rose
    AccentColor.VIOLET -> R.string.accent_violet
    AccentColor.OCEAN -> R.string.accent_ocean
    AccentColor.EMERALD -> R.string.accent_emerald
    AccentColor.AMBER -> R.string.accent_amber
    AccentColor.MONOCHROME -> R.string.accent_mono
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            title.uppercase(Locale.getDefault()),
            color = WaveColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(WaveColors.Surface),
            content = content,
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = WaveColors.Divider,
    )
}

@Composable
private fun SettingsSubheader(text: String) {
    Text(
        text,
        color = WaveColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
    )
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = WaveColors.TextSecondary, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = WaveColors.Accent,
                uncheckedThumbColor = WaveColors.TextSecondary,
                uncheckedTrackColor = WaveColors.SurfaceHigh,
            ),
        )
    }
}

@Composable
private fun SettingsOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.88f),
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(subtitle, color = WaveColors.TextSecondary, fontSize = 13.sp)
        }
        if (selected) {
            Spacer(Modifier.width(12.dp))
            Icon(
                Icons.Rounded.Check,
                contentDescription = str(R.string.selected),
                tint = WaveColors.Accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    enabled: Boolean,
    onAction: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = WaveColors.TextSecondary, fontSize = 13.sp)
        }
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onAction, enabled = enabled) {
            Text(
                actionLabel,
                color = if (enabled) WaveColors.Accent else WaveColors.TextSecondary.copy(alpha = 0.5f),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1.0) return "$bytes B"
    val mb = kb / 1024.0
    if (mb < 1.0) return String.format(Locale.US, "%.1f KB", kb)
    val gb = mb / 1024.0
    return if (gb < 1.0) String.format(Locale.US, "%.1f MB", mb)
    else String.format(Locale.US, "%.2f GB", gb)
}
