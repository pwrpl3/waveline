package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FontChoiceTest {
    @Test
    fun noFontFilesMeansTheSystemFont() {
        assertNull(FontChoice.choose(emptyList()))
        assertNull(FontChoice.choose(listOf(".gitkeep", "notes.txt")))
    }

    @Test
    fun findsSfProDisplayBoldWhateverTheSpelling() {
        assertEquals("SF-Pro-Display-Bold.otf", FontChoice.choose(listOf("SF-Pro-Display-Bold.otf")))
        assertEquals("SF Pro Display Bold.otf", FontChoice.choose(listOf("SF Pro Display Bold.otf")))
        assertEquals("SFProDisplay-Bold.ttf", FontChoice.choose(listOf("SFProDisplay-Bold.ttf")))
        assertEquals("sf-pro-display-bold.OTF".lowercase(), FontChoice.choose(listOf("sf-pro-display-bold.otf")))
    }

    @Test
    fun otherWeightsAndFamiliesAreNotMistakenForIt() {
        assertNull(FontChoice.choose(listOf("SF-Pro-Display-Regular.otf", "SF-Pro-Display-BoldItalic.otf", "SF-Pro-Text-Bold.otf")))
        assertNull(FontChoice.choose(listOf("Inter-Regular.ttf")))
    }

    @Test
    fun sfProBeatsInterAndOtfBeatsTtf() {
        assertEquals("SF-Pro-Display-Bold.otf", FontChoice.choose(listOf("Inter-Bold.ttf", "SF-Pro-Display-Bold.otf")))
        assertEquals("SF-Pro-Display-Bold.otf", FontChoice.choose(listOf("SF-Pro-Display-Bold.ttf", "SF-Pro-Display-Bold.otf")))
        assertEquals("Inter-Bold.ttf", FontChoice.choose(listOf("Inter-Bold.ttf", "readme.txt")))
    }
}
