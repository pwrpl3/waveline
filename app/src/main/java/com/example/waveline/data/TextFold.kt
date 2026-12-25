package com.example.waveline.data

import java.text.Normalizer

/** Accent-, case- and punctuation-insensitive text helpers shared by search, grouping and the recommender. */
object TextFold {
    private val combiningMarks = Regex("\\p{M}+")
    private val nonAlphanumeric = Regex("[^\\p{L}\\p{N}]+")

    /**
     * "Beyonc\u00e9 - Halo!" -> "beyonce halo". Runs of punctuation become one space, accents are
     * dropped, and the Turkish dotless i is folded so "\u0131s\u0131k" matches a search for "isik".
     */
    fun fold(input: String): String {
        if (input.isBlank()) return ""
        val decomposed = Normalizer.normalize(input.replace('\u0131', 'i'), Normalizer.Form.NFD)
        return decomposed
            .lowercase()
            .replace(combiningMarks, "")
            .replace(nonAlphanumeric, " ")
            .trim()
    }

    /** The folded words of [input]; empty when there is nothing searchable in it. */
    fun tokens(input: String): List<String> {
        val folded = fold(input)
        return if (folded.isEmpty()) emptyList() else folded.split(' ')
    }
}
