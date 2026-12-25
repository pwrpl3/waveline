package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFoldTest {
    @Test fun foldIgnoresCaseAccentsAndPunctuation() {
        assertEquals("beyonce halo", TextFold.fold("Beyonc\u00e9 - HALO!"))
        assertEquals("r b", TextFold.fold("R&B"))
        assertEquals("", TextFold.fold("  ...  "))
    }

    @Test fun foldMatchesTurkishLettersWithAsciiTyping() {
        assertEquals("isik", TextFold.fold("I\u015f\u0131k"))
        assertEquals(TextFold.fold("\u0130stanbul"), TextFold.fold("istanbul"))
        assertEquals("cagri", TextFold.fold("\u00c7a\u011fr\u0131"))
    }

    @Test fun tokensSplitOnFoldedWords() {
        assertEquals(listOf("one", "more", "time"), TextFold.tokens("One  more-TIME"))
        assertTrue(TextFold.tokens("!!!").isEmpty())
    }
}
