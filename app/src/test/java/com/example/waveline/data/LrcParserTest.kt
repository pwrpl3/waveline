package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    private val sample = """
        [ti:Song]
        [ar:Someone]
        [00:12.34] First line
        [00:15.5]Second <00:15.80>line
        [01:02]Third
        [00:20.00][01:20.000]Chorus
        [00:30.00]
        [00:31.00]
        [00:40.00]After break
        [bad line
        [02:00.00]
    """.trimIndent()

    @Test fun parsesFractionsAndStripsWordTags() {
        val lines = LrcParser.parse(sample)
        assertEquals(LyricLine(12_340, "First line"), lines[0])
        assertEquals(LyricLine(15_500, "Second line"), lines[1])
    }

    @Test fun expandsMultipleTimestampsAndSorts() {
        val lines = LrcParser.parse(sample)
        assertTrue(lines.any { it.timeMs == 80_000L && it.text == "Chorus" })
        assertEquals(lines.map { it.timeMs }.sorted(), lines.map { it.timeMs })
    }

    @Test fun collapsesBlankRunsAndDropsTrailingBlank() {
        val lines = LrcParser.parse(sample)
        assertEquals(1, lines.count { it.text.isEmpty() })
        assertTrue(lines.last().text.isNotEmpty())
    }

    @Test fun activeIndexTracksPlayback() {
        val lines = LrcParser.parse(sample)
        assertEquals(-1, LrcParser.activeIndex(lines, 0))
        assertEquals(0, LrcParser.activeIndex(lines, 12_340))
        assertEquals(1, LrcParser.activeIndex(lines, 16_000))
        assertEquals(lines.lastIndex, LrcParser.activeIndex(lines, 9_999_999))
    }

    @Test fun plainTextAndEmptyInputYieldNoSyncedLines() {
        assertTrue(LrcParser.parse("").isEmpty())
        assertTrue(LrcParser.parse("just words\nno stamps").isEmpty())
    }

    @Test fun positiveOffsetShiftsLyricsEarlier() {
        assertEquals(9_500L, LrcParser.parse("[offset:+500]\n[00:10.00]x").single().timeMs)
    }
}
