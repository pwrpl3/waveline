package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncDelayTest {
    @Test
    fun stepsBy25AndStaysInRange() {
        assertEquals(25, SyncDelay.step(0, 1))
        assertEquals(-25, SyncDelay.step(0, -1))
        assertEquals(SyncDelay.LIMIT_MS, SyncDelay.step(SyncDelay.LIMIT_MS, 1))
    }

    @Test
    fun labelsAreSigned() {
        assertEquals("0 ms", SyncDelay.label(0))
        assertEquals("+50 ms", SyncDelay.label(50))
        assertEquals("-25 ms", SyncDelay.label(-25))
    }

    @Test
    fun positiveDelayMakesLyricsLater() {
        assertEquals(950L, SyncDelay.lyricClock(1_000L, 50))
        assertEquals(1_050L, SyncDelay.seekTarget(1_000L, 50))
        assertEquals(0L, SyncDelay.seekTarget(10L, -100))
    }
}
