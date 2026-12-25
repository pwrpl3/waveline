package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TraitExtractorTest {

    @Test fun structuredGenresAreCanonicalisedWithTheirFamily() {
        val t = TraitExtractor.extract(testTrack("a", genres = listOf("Hip-Hop", "Deep House")))
        assertEquals(setOf("hip-hop", "house"), t.genres)
        assertEquals(setOf("hip-hop", "electronic"), t.families)
    }

    @Test fun unknownStructuredGenreIsKeptAsItsOwnGenre() {
        val t = TraitExtractor.extract(testTrack("a", genres = listOf("Zydeco")))
        assertEquals(setOf("zydeco"), t.genres)
        assertTrue(t.families.isEmpty())
    }

    @Test fun tagsOnlyContributeRecognisedGenreWords() {
        val t = TraitExtractor.extract(testTrack("a", tags = listOf("official video", "Some Artist", "lofi", "warehouse")))
        assertEquals(setOf("lo-fi"), t.genres) // "warehouse" must not match "house"
        assertTrue("chill" in t.moods)         // lo-fi implies chill
    }

    @Test fun tagsDoNotMatchAcrossTwoSeparateTags() {
        val t = TraitExtractor.extract(testTrack("a", tags = listOf("indie", "pop")))
        assertEquals(setOf("indie", "pop"), t.genres)
        assertFalse("indie pop" in t.genres)
    }

    @Test fun titleWordsGiveMoodAndStyleButNeverGenre() {
        val t = TraitExtractor.extract(testTrack("a", title = "Rock The House (Acoustic Piano Version)"))
        assertTrue(t.genres.isEmpty())
        assertEquals(setOf("acoustic", "piano"), t.styles)
        val sad = TraitExtractor.extract(testTrack("b", title = "Lonely Tears"))
        assertEquals(setOf("sad"), sad.moods)
    }

    @Test fun traitsOfAPlainTrackAreEmpty() {
        assertEquals(TrackTraits.EMPTY, TraitExtractor.extract(testTrack("a")))
    }
}
