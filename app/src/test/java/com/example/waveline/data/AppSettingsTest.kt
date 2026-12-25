package com.example.waveline.data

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

    @Test fun audioQualityKeyRoundTripsAndFallsBackToM4a() {
        for (quality in AudioQuality.entries) {
            assertEquals(quality, AudioQuality.fromKey(quality.key))
            assertTrue(quality.ytdlpFormat.isNotBlank())
        }
        assertEquals(AudioQuality.M4A, AudioQuality.fromKey(null))
        assertEquals(AudioQuality.M4A, AudioQuality.fromKey("invalid"))
    }

    @Test fun defaultsMatchExpectedInitialBehavior() {
        val defaults = AppSettings()
        assertEquals(AppFont.SF_PRO, defaults.font)
        assertEquals(AudioQuality.M4A, defaults.audioQuality)
        assertTrue(defaults.autoplaySimilar)
    }
}
