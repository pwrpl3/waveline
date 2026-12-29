package com.plauto.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateFinderTest {

    @Test fun findsDuplicatesIgnoringCaseAccentsAndOfficialTags() {
        val tracks = listOf(
            testTrack("1", title = "Loser", artist = "Tame Impala", album = "Deadbeat", addedAt = 2),
            testTrack("2", title = "Loser (Official Audio)", artist = "tame impala", album = "", addedAt = 1),
            testTrack("3", title = "Let It Happen", artist = "Tame Impala", album = "Currents", addedAt = 3),
        )
        val groups = DuplicateFinder.find(tracks)
        assertEquals(1, groups.size)
        // Keeps the track with album metadata first, recommends removing the untagged duplicate.
        assertEquals(listOf("1", "2"), groups[0].tracks.map { it.id })
        assertEquals(listOf("2"), groups[0].recommendedRemovals)
    }

    @Test fun returnsEmptyWhenNoDuplicates() {
        val tracks = listOf(
            testTrack("1", title = "Song A", artist = "Artist 1"),
            testTrack("2", title = "Song B", artist = "Artist 1"),
        )
        assertTrue(DuplicateFinder.find(tracks).isEmpty())
    }
}
