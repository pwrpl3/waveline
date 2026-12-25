package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEngineTest {

    private val library = listOf(
        testTrack("1", title = "Blinding Lights", artist = "The Weeknd", album = "After Hours"),
        testTrack("2", title = "Halo", artist = "Beyonc\u00e9", album = "I Am... Sasha Fierce"),
        testTrack("3", title = "Lights Out", artist = "Someone Else"),
        testTrack("4", title = "Night Lights", artist = "Weeknd Cover Band"),
        testTrack("5", title = "Sunrise", artist = "Lights", genres = listOf("Synthpop")),
    )
    private val index = LibraryIndex.build(library)
    private val playlists = listOf(Playlist("p", "Late Night Lights"), Playlist("q", "Gym"))

    private fun search(q: String) = SearchEngine.search(q, library, index, playlists)

    @Test fun everyWordMustMatchSomewhere() {
        assertEquals(listOf("1"), search("weeknd blinding").songs.map { it.id })
        assertTrue(search("blinding zzz").songs.isEmpty())
    }

    @Test fun ignoresCaseAndAccents() {
        assertEquals(listOf("2"), search("BEYONCE").songs.map { it.id })
        assertEquals(listOf("2"), search("beyonc\u00e9 halo").songs.map { it.id })
    }

    @Test fun strongerMatchesRankFirst() {
        val ids = search("lights").songs.map { it.id }
        assertEquals(setOf("1", "3", "4", "5"), ids.toSet())
        assertEquals("3", ids.first())                    // title starts with the word
        assertTrue(ids.indexOf("5") < ids.indexOf("4"))   // artist named exactly "Lights" beats a word inside a title
    }

    @Test fun aTitleMatchOutranksTheSameMatchOnTheArtist() {
        val songs = listOf(
            testTrack("byArtist", title = "Something", artist = "Drake"),
            testTrack("byTitle", title = "Drake", artist = "Someone"),
        )
        val out = SearchEngine.search("drake", songs, LibraryIndex.build(songs), emptyList())
        assertEquals(listOf("byTitle", "byArtist"), out.songs.map { it.id })
    }

    @Test fun artistAndTitleTogetherAreTheStrongestMatch() {
        assertEquals("1", search("the weeknd blinding lights").songs.first().id)
    }

    @Test fun genreLabelsAreSearchable() {
        assertEquals(listOf("5"), search("synthpop").songs.map { it.id })
    }

    @Test fun labelsOfLetsSearchSeeInferredGenresAndMoods() {
        val out = SearchEngine.search("chill", library, index, playlists, labelsOf = { if (it.id == "2") listOf("chill") else emptyList() })
        assertEquals(listOf("2"), out.songs.map { it.id })
    }

    @Test fun findsArtistsAlbumsAndPlaylists() {
        val r = search("lights")
        assertEquals(listOf("Lights"), r.artists.map { it.name })
        assertEquals(listOf("p"), r.playlists.map { it.id })
        assertEquals(listOf("After Hours"), search("after hours").albums.map { it.name })
    }

    @Test fun blankQueryReturnsNothing() {
        assertTrue(search("   ").isEmpty)
        assertTrue(search("!!!").isEmpty)
    }
}
