package com.plauto.waveline.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    @Test
    fun recognisesPastedLinks() {
        listOf(
            "https://youtu.be/dQw4w9WgXcQ",
            "Some song https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            "youtube.com/watch?v=dQw4w9WgXcQ",
            "https://soundcloud.com/a/b",
        ).forEach { assertTrue(it, Links.isLink(it)) }
    }

    @Test
    fun songNamesAreNotLinks() {
        assertFalse(Links.isLink("daft punk one more time"))
        assertFalse(Links.isLink("AC/DC thunderstruck"))
    }

    @Test
    fun recognisesImportLinks() {
        listOf(
            "https://open.spotify.com/playlist/0B1234567890abcdef",
            "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
            "https://spotify.link/abc123",
            "https://music.apple.com/us/playlist/test/pl.123",
            "https://www.deezer.com/en/playlist/12345",
            "https://www.youtube.com/playlist?list=PL12345",
        ).forEach { assertTrue(it, Links.isImportLink(it)) }

        assertFalse(Links.isImportLink("https://youtu.be/dQw4w9WgXcQ"))
        assertFalse(Links.isImportLink("https://soundcloud.com/a/b"))
        assertFalse(Links.isImportLink("orhan gencebay"))
    }
}
