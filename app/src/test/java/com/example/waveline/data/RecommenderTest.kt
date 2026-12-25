package com.example.waveline.data

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommenderTest {

    private val rec = Recommender(Random(7))

    private val seed = testTrack("seed", genres = listOf("Hip-Hop"), tags = listOf("chill"), artist = "Seed Artist")
    private val sameGenre = testTrack("rap", genres = listOf("Rap"), artist = "Other A")
    private val sameFamily = testTrack("trap", genres = listOf("Trap"), artist = "Other B")
    private val different = testTrack("metal", genres = listOf("Metal"), artist = "Other C")

    @Test fun ranksBySharedGenreThenFamilyThenNothing() {
        val out = rec.similar(seed, listOf(different, sameFamily, sameGenre, seed))
        assertEquals(listOf("rap", "trap", "metal"), out.map { it.id })
    }

    @Test fun neverReturnsTheSeedOrExcludedSongs() {
        val library = listOf(seed, sameGenre, sameFamily, different)
        val out = rec.similar(seed, library, excludedIds = setOf("rap", "metal"))
        assertEquals(listOf("trap"), out.map { it.id })
    }

    @Test fun excludedSongsStayOutEvenWhenTheyAreTheOnlyMatches() {
        val out = rec.similar(seed, listOf(seed, sameGenre), excludedIds = setOf("rap"))
        assertTrue(out.isEmpty())
    }

    @Test fun searchHistorySongsAreLeftOutOfTheBuiltQueue() {
        val library = listOf(
            seed,
            testTrack("opened", title = "Opened From Search", genres = listOf("Hip-Hop")),
            testTrack("typed", title = "Typed Exactly", genres = listOf("Hip-Hop")),
            testTrack("fresh", title = "Fresh Pick", genres = listOf("Hip-Hop")),
        )
        val data = UserData()
            .recordSearch("opened fr", trackId = "opened", now = 1)
            .recordSearch("typed exactly", trackId = null, now = 2)
        val excluded = data.searchHistoryTrackIds(library)
        val out = rec.similar(seed, library, excludedIds = excluded)
        assertEquals(listOf("fresh"), out.map { it.id })
    }

    @Test fun fallsBackToSameArtistWhenThereIsNoGenreData() {
        val bare = testTrack("bare", artist = "Band")
        val sibling = testTrack("sib", artist = "Band")
        val stranger = testTrack("str", artist = "Nobody")
        val out = rec.similar(bare, listOf(stranger, sibling, bare))
        assertEquals("sib", out.first().id)
    }

    @Test fun recentlyPlayedSongsRankLowerButStayEligible() {
        val a = testTrack("a", genres = listOf("Pop"), artist = "A")
        val b = testTrack("b", genres = listOf("Pop"), artist = "B")
        val s = testTrack("s", genres = listOf("Pop"), artist = "S")
        val out = rec.similar(s, listOf(a, b, s), recentIds = listOf("a"))
        assertEquals(listOf("b", "a"), out.map { it.id })
    }

    @Test fun neverPlacesThreeSongsByOneArtistInARow() {
        val s = testTrack("s", genres = listOf("Pop"), artist = "S")
        val flood = (1..6).map { testTrack("f$it", genres = listOf("Pop"), artist = "Flood") }
        val others = (1..3).map { testTrack("o$it", genres = listOf("Rock"), artist = "Other$it") }
        val out = rec.similar(s, flood + others + s, limit = 9)
        assertEquals(9, out.size)
        for (i in 2 until out.size) {
            val run = LibraryIndex.artistKeyOf(out[i]) == LibraryIndex.artistKeyOf(out[i - 1]) &&
                LibraryIndex.artistKeyOf(out[i]) == LibraryIndex.artistKeyOf(out[i - 2])
            assertFalse("3 in a row at $i: ${out.map { it.id }}", run)
        }
    }

    @Test fun respectsLimitAndHandlesEmptyLibrary() {
        val library = (1..30).map { testTrack("t$it", genres = listOf("Pop"), artist = "A$it") }
        assertEquals(5, rec.similar(library[0], library, limit = 5).size)
        assertTrue(rec.similar(seed, emptyList()).isEmpty())
        assertTrue(rec.similar(seed, listOf(seed), limit = 0).isEmpty())
    }

    @Test fun likedSongsGetASmallNudgeButNotOverGenre() {
        val s = testTrack("s", genres = listOf("Pop"), artist = "S")
        val liked = testTrack("liked", genres = listOf("Rock"), artist = "L")
        val match = testTrack("match", genres = listOf("Pop"), artist = "M")
        val out = rec.similar(s, listOf(liked, match, s), likedIds = setOf("liked"))
        assertEquals("match", out.first().id)
    }

    @Test fun topLabelsListsTheMostCommonGenresAndMoods() {
        val library = listOf(
            testTrack("1", genres = listOf("Rock")),
            testTrack("2", genres = listOf("Rock")),
            testTrack("3", genres = listOf("Jazz"), title = "Sad Song"),
            testTrack("4"),
        )
        assertEquals(listOf("rock", "jazz", "sad"), rec.topLabels(library, 3))
        assertEquals(listOf("rock"), rec.topLabels(library, 1))
        assertTrue(rec.topLabels(emptyList(), 5).isEmpty())
    }

    @Test fun similarityIsHigherForSharedMoodAndStyle() {
        val a = testTrack("a", title = "Sad Acoustic Song", artist = "A")
        val close = testTrack("b", title = "Lonely Acoustic Tune", artist = "B")
        val far = testTrack("c", title = "Party Remix", artist = "C")
        assertTrue(rec.similarity(a, close) > rec.similarity(a, far))
    }
}
