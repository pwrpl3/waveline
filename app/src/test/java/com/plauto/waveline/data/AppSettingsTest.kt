package com.plauto.waveline.data

import org.junit.Assert.assertEquals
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

    @Test fun audioQualityKeyRoundTripsAndFallsBackToOpus() {
        for (quality in AudioQuality.entries) {
            assertEquals(quality, AudioQuality.fromKey(quality.key))
            assertTrue(quality.ytdlpFormat.isNotBlank())
        }
        assertEquals("ba", AudioQuality.OPUS.ytdlpFormat)
        assertEquals(AudioQuality.OPUS, AudioQuality.fromKey("best"))
        assertEquals(AudioQuality.OPUS, AudioQuality.fromKey(null))
        assertEquals(AudioQuality.OPUS, AudioQuality.fromKey("invalid"))
    }

    @Test fun defaultsMatchExpectedInitialBehavior() {
        val defaults = AppSettings()
        assertEquals(AppFont.SF_PRO, defaults.font)
        assertEquals(AudioQuality.OPUS, defaults.audioQuality)
        assertTrue(defaults.autoplaySimilar)
    }
}
