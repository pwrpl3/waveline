package com.plauto.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryIndexTest {

    private val library = listOf(
        testTrack("1", artist = "Beyonc\u00e9", album = "Lemonade", addedAt = 2),
        testTrack("2", artist = "BEYONCE", album = "lemonade", addedAt = 1),
        testTrack("3", artist = "Beyonce, Jay-Z", album = "", addedAt = 3),
        testTrack("4", artist = "Other", album = "Lemonade", addedAt = 4),
        testTrack("5", artist = "", lookupArtist = "", addedAt = 5),
    )
    private val index = LibraryIndex.build(library)

    @Test fun groupsByPrimaryArtistIgnoringCaseAndAccents() {
        val beyonce = index.artist(LibraryIndex.artistKeyOf(library[0]))
        assertNotNull(beyonce)
        assertEquals(listOf("2", "1", "3"), beyonce!!.tracks.map { it.id })
        assertEquals("Beyonc\u00e9", beyonce.name) // display name comes from the first song seen
    }

    @Test fun songsWithoutArtistLandInUnknownArtist() {
        val unknown = index.artist(LibraryIndex.UNKNOWN_ARTIST_KEY)
        assertEquals(listOf("5"), unknown?.tracks?.map { it.id })
    }

    @Test fun albumsAreScopedToTheirArtistAndSortedByDownloadOrder() {
        assertEquals(2, index.albums.size) // same album name, two different artists
        val ours = index.album(LibraryIndex.albumKeyOf(library[0])!!)
        assertEquals(listOf("2", "1"), ours?.tracks?.map { it.id })
        assertEquals(1, index.albumsOf(LibraryIndex.artistKeyOf(library[0])).size)
    }

    @Test fun songsWithoutAlbumMetadataHaveNoAlbum() {
        assertNull(LibraryIndex.albumKeyOf(library[2]))
        assertTrue(index.albums.none { a -> a.tracks.any { it.id == "3" } })
    }

    @Test fun emptyLibraryIsEmptyIndex() {
        assertTrue(LibraryIndex.build(emptyList()).artists.isEmpty())
    }

    @Test fun stripsSingleAndEpSuffixesWhenGroupingAlbums() {
        val tracks = listOf(
            testTrack("1", artist = "Tame Impala", album = "Deadbeat", addedAt = 1),
            testTrack("2", artist = "Tame Impala", album = "Deadbeat - Single", addedAt = 2),
            testTrack("3", artist = "Tame Impala", album = "Deadbeat - EP", addedAt = 3),
        )
        val built = LibraryIndex.build(tracks)
        assertEquals(1, built.albums.size)
        assertEquals("Deadbeat", built.albums[0].name)
        assertEquals(listOf("1", "2", "3"), built.albums[0].tracks.map { it.id })
    }
}
