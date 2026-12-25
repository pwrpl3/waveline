package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserDataTest {

    @Test fun createsPlaylistsNewestFirstWithDistinctSongs() {
        val d = UserData().createPlaylist("p1", "  Road trip ", 10, listOf("a", "b", "a"))
            .createPlaylist("p2", "", 20)
        assertEquals(listOf("p2", "p1"), d.playlists.map { it.id })
        assertEquals("Road trip", d.playlist("p1")?.name)
        assertEquals(listOf("a", "b"), d.playlist("p1")?.trackIds)
        assertEquals("My playlist #2", d.playlist("p2")?.name)
    }

    @Test fun aSongCanOnlyBeInAPlaylistOnce() {
        val d = UserData().createPlaylist("p", "P", 1, listOf("a"))
            .addToPlaylist("p", listOf("a", "b", "b", "c"), 2)
        assertEquals(listOf("a", "b", "c"), d.playlist("p")?.trackIds)
        assertEquals(2L, d.playlist("p")?.updatedAt)
    }

    @Test fun addingNothingNewLeavesThePlaylistUntouched() {
        val d = UserData().createPlaylist("p", "P", 1, listOf("a"))
        assertEquals(d, d.addToPlaylist("p", listOf("a"), 99))
    }

    @Test fun removeMoveRenameAndDeletePlaylists() {
        var d = UserData().createPlaylist("p", "P", 1, listOf("a", "b", "c", "d"))
        d = d.removeFromPlaylist("p", "b", 2)
        assertEquals(listOf("a", "c", "d"), d.playlist("p")?.trackIds)
        d = d.movePlaylistTrack("p", 2, 0, 3)
        assertEquals(listOf("d", "a", "c"), d.playlist("p")?.trackIds)
        assertEquals(d, d.movePlaylistTrack("p", 0, 9, 4))      // out of range is ignored
        d = d.renamePlaylist("p", "Renamed", " about ", 5)
        assertEquals("Renamed", d.playlist("p")?.name)
        assertEquals("about", d.playlist("p")?.description)
        assertEquals(d, d.renamePlaylist("p", "   ", "x", 6))   // blank name rejected
        d = d.deletePlaylist("p")
        assertNull(d.playlist("p"))
        assertEquals(d, d.addToPlaylist("missing", listOf("a"), 7)) // unknown playlist is a no-op
    }

    @Test fun likeTogglesAndKeepsNewestFirst() {
        var d = UserData().toggleLike("a", 1).toggleLike("b", 2)
        assertEquals(listOf("b", "a"), d.liked.map { it.trackId })
        assertTrue(d.isLiked("a"))
        d = d.toggleLike("a", 3)
        assertFalse(d.isLiked("a"))
        assertEquals(setOf("b"), d.likedIds)
    }

    @Test fun searchingAgainMovesTheEntryToTheTopInsteadOfDuplicating() {
        val d = UserData().recordSearch("Daft Punk", null, 1)
            .recordSearch("other", null, 2)
            .recordSearch("daft  punk!", null, 3)
        assertEquals(listOf("daft  punk!", "other"), d.searches.map { it.query })
    }

    @Test fun aQueryThatLedToASongIsReplacedByTheSongEntry() {
        val d = UserData().recordSearch("blind", null, 1)
            .recordSearch("blind", "t1", 2)
            .recordSearch("something else", "t1", 3)
        assertEquals(1, d.searches.size)
        assertEquals("t1", d.searches.single().trackId)
    }

    @Test fun blankSearchesAreIgnoredAndHistoryIsCapped() {
        assertEquals(UserData(), UserData().recordSearch("  !! ", null, 1))
        var d = UserData()
        for (i in 1..45) d = d.recordSearch("query $i", null, i.toLong())
        assertEquals(UserData.MAX_SEARCHES, d.searches.size)
        assertEquals("query 45", d.searches.first().query)
    }

    @Test fun searchHistoryTrackIdsCoverOpenedSongsAndExactTitleQueries() {
        val library = listOf(
            testTrack("opened", title = "Opened One", artist = "Zed"),
            testTrack("exact", title = "Blinding Lights", artist = "The Weeknd"),
            testTrack("withArtist", title = "Halo", artist = "Beyonc\u00e9"),
            testTrack("partial", title = "Blinding Darkness", artist = "Zed"),
            testTrack("untouched", title = "Never Searched", artist = "Zed"),
        )
        val d = UserData()
            .recordSearch("op", "opened", 1)
            .recordSearch("blinding lights", null, 2)
            .recordSearch("beyonce halo", null, 3)
            .recordSearch("blinding", null, 4)      // partial word: must NOT exclude "Blinding Darkness"
        assertEquals(setOf("opened", "exact", "withArtist"), d.searchHistoryTrackIds(library))
    }

    @Test fun removingAnEntryOrClearingHistoryLiftsTheExclusion() {
        val library = listOf(testTrack("a", title = "Alpha"), testTrack("b", title = "Beta"))
        val d = UserData().recordSearch("alpha", null, 1).recordSearch("x", "b", 2)
        assertEquals(setOf("a", "b"), d.searchHistoryTrackIds(library))
        val afterRemove = d.removeSearch(d.searches.first { it.trackId == "b" })
        assertEquals(setOf("a"), afterRemove.searchHistoryTrackIds(library))
        assertTrue(d.clearSearches().searchHistoryTrackIds(library).isEmpty())
    }

    @Test fun playHistoryIsCappedAndRecentIdsAreDistinct() {
        var d = UserData()
        for (i in 1..250) d = d.recordPlay("t${i % 3}", i.toLong())
        assertEquals(UserData.MAX_PLAYS, d.plays.size)
        assertEquals(3, d.recentTrackIds(10).size)
        assertEquals("t${250 % 3}", d.recentTrackIds(1).single())
        assertEquals(d.plays.count { it.trackId == "t0" }, d.playCounts["t0"])
    }

    @Test fun forgettingATrackRemovesItEverywhere() {
        val d = UserData().createPlaylist("p", "P", 1, listOf("a", "b"))
            .toggleLike("a", 2).recordSearch("x", "a", 3).recordPlay("a", 4)
            .forgetTrack("a")
        assertEquals(listOf("b"), d.playlist("p")?.trackIds)
        assertTrue(d.liked.isEmpty() && d.searches.isEmpty() && d.plays.isEmpty())
    }

    @Test fun eachSongKeepsItsOwnLyricDelay() {
        var d = UserData().setLyricDelay("a", 150).setLyricDelay("b", -75)
        assertEquals(150, d.lyricDelay("a"))
        assertEquals(-75, d.lyricDelay("b"))
        assertEquals(0, d.lyricDelay("never adjusted"))
        d = d.setLyricDelay("a", 0)                              // reset leaves no entry
        assertEquals(mapOf("b" to -75), d.lyricDelays)
        assertEquals(SyncDelay.LIMIT_MS, d.setLyricDelay("a", 99_999).lyricDelay("a"))
        assertTrue(d.forgetTrack("b").lyricDelays.isEmpty())
    }
}
