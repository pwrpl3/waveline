package com.example.waveline.data

/** Tells a pasted link from a song name, so the add-music sheet knows whether to download or search. */
object Links {
    private val LINK = Regex(
        "https?://\\S+|(?<![\\w.-])(?:(?:www|m|music)\\.)?" +
            "(?:youtube\\.com|youtube-nocookie\\.com|youtu\\.be|soundcloud\\.com)/\\S+",
        RegexOption.IGNORE_CASE,
    )

    fun isLink(text: String): Boolean = LINK.containsMatchIn(text)
}
