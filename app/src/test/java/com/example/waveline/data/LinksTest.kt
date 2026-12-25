package com.example.waveline.data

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
}
