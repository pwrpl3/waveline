package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PlayerFeaturesTest {

    @Test fun holdingALineSetsTheDelayInSteps() {
        assertEquals(500, SyncDelay.forLine(positionMs = 10_490, lineTimeMs = 10_000))
        assertEquals(-250, SyncDelay.forLine(positionMs = 9_750, lineTimeMs = 10_000))
        assertEquals(SyncDelay.LIMIT_MS, SyncDelay.forLine(positionMs = 90_000, lineTimeMs = 10_000))
        assertFalse(SyncDelay.reaches(positionMs = 90_000, lineTimeMs = 10_000))
    }

    @Test fun aDroppedSongTakesTheGroupItLandsIn() {
        // heading "queue", a song, heading "next up", two songs
        val rows = listOf(QueueSource.User, null, QueueSource.Context, null, null)
        assertEquals(QueueSource.User to 0, QueuePlanner.dropPlace(rows, 0))
        assertEquals(QueueSource.User to 1, QueuePlanner.dropPlace(rows, 2))
        assertEquals(QueueSource.Context to 2, QueuePlanner.dropPlace(rows, 4))
    }

    @Test fun theHeaderNamesWhereASongCameFrom() {
        val playlist = PlaySource(PlaySource.Kind.Playlist, "p", "Old name")
        assertEquals("PLAYLIST" to "New name", PlaySource.headline(QueueSource.Context, playlist) { "New name" })
        assertEquals("PLAYLIST" to "Old name", PlaySource.headline(QueueSource.Context, playlist) { null })
        assertEquals("" to "Autoplay", PlaySource.headline(QueueSource.Auto, playlist) { null })
        assertEquals("" to "Queue", PlaySource.headline(QueueSource.User, playlist) { null })
    }

    @Test fun reorderingKeepsSongsThatAreNotShownInPlace() {
        val data = UserData().createPlaylist("p", "Mix", 1, listOf("a", "gone", "b", "c"))
        val reordered = data.reorderPlaylist("p", listOf("c", "a", "b"), 2)
        assertEquals(listOf("c", "gone", "a", "b"), reordered.playlist("p")?.trackIds)
    }

    @Test fun aLyricsChoiceFromABackupOnlyFillsAGap() {
        val phone = UserData().setLyricChoice("a", 1)
        val backup = UserData().setLyricChoice("a", 2).setLyricChoice("b", 3)
        val merged = phone.mergedWith(backup, setOf("a", "b"))
        assertEquals(1L, merged.lyricChoice("a"))
        assertEquals(3L, merged.lyricChoice("b"))
    }

    @Test fun theFirstArtistIsUsedForLookups() {
        assertEquals("A", primaryArtist("A, B & C"))
        assertEquals("A", primaryArtist("A feat. B"))
        assertEquals("Daft Punk", primaryArtist("Daft Punk"))
    }
}
