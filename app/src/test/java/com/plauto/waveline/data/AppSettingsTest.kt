package com.plauto.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {

    @Test fun fontKeyRoundTripsAndFallsBackToSfPro() {
        for (font in AppFont.entries) {
            assertEquals(font, AppFont.fromKey(font.key))
        }
        assertEquals(AppFont.SF_PRO, AppFont.fromKey(null))
        assertEquals(AppFont.SF_PRO, AppFont.fromKey("unknown"))
    }

    @Test fun appearanceEnumsRoundTripAndFallback() {
        for (lang in AppLanguage.entries) {
            assertEquals(lang, AppLanguage.fromKey(lang.key))
        }
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromKey(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromKey("invalid"))

        for (accent in AccentColor.entries) {
            assertEquals(accent, AccentColor.fromKey(accent.key))
        }
        assertEquals(AccentColor.ROSE, AccentColor.fromKey(null))
        assertEquals(AccentColor.ROSE, AccentColor.fromKey("invalid"))

        for (theme in BackgroundTheme.entries) {
            assertEquals(theme, BackgroundTheme.fromKey(theme.key))
        }
        assertEquals(BackgroundTheme.MATTE_DARK, BackgroundTheme.fromKey(null))
        assertEquals(BackgroundTheme.MATTE_DARK, BackgroundTheme.fromKey("invalid"))

        for (align in LyricsAlign.entries) {
            assertEquals(align, LyricsAlign.fromKey(align.key))
        }
        assertEquals(LyricsAlign.LEFT, LyricsAlign.fromKey(null))
        assertEquals(LyricsAlign.LEFT, LyricsAlign.fromKey("invalid"))
        for (style in ProgressBarStyle.entries) {
            assertEquals(style, ProgressBarStyle.fromKey(style.key))
        }
        assertEquals(ProgressBarStyle.WAVEFORM, ProgressBarStyle.fromKey(null))
        assertEquals(ProgressBarStyle.WAVEFORM, ProgressBarStyle.fromKey("invalid"))
    }

    @Test fun audioQualityKeyRoundTripsAndFallsBackToOpus() {
        for (quality in AudioQuality.entries) {
            assertEquals(quality, AudioQuality.fromKey(quality.key))
            assertTrue(quality.ytdlpFormat.isNotBlank())
        }
        assertEquals("ba/b", AudioQuality.OPUS.ytdlpFormat)
        assertEquals(AudioQuality.OPUS, AudioQuality.fromKey("best"))
        assertEquals(AudioQuality.OPUS, AudioQuality.fromKey(null))
        assertEquals(AudioQuality.OPUS, AudioQuality.fromKey("invalid"))
    }

    @Test fun defaultsMatchExpectedInitialBehavior() {
        val defaults = AppSettings()
        assertEquals(AppLanguage.SYSTEM, defaults.language)
        assertEquals(AppFont.SF_PRO, defaults.font)
        assertEquals(AccentColor.ROSE, defaults.accent)
        assertEquals(BackgroundTheme.MATTE_DARK, defaults.theme)
        assertEquals(LyricsAlign.LEFT, defaults.lyricsAlign)
        assertFalse(defaults.ambientPlayerBg)
        assertEquals(ProgressBarStyle.WAVEFORM, defaults.progressStyle)
        assertTrue(defaults.waveformAnimation)
        assertEquals(AudioQuality.OPUS, defaults.audioQuality)
        assertTrue(defaults.autoplaySimilar)
    }
}
