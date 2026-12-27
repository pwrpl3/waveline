package com.plauto.waveline.data

/** Tells a pasted link from a song name, so the add-music sheet knows whether to download or search. */
object Links {
    private val LINK = Regex(
        "https?://\\S+|(?<![\\w.-])(?:(?:www|m|music)\\.)?" +
            "(?:youtube\\.com|youtube-nocookie\\.com|youtu\\.be|soundcloud\\.com)/\\S+",
        RegexOption.IGNORE_CASE,
    )

    private val IMPORT_LINK = Regex(
        "(?:open\\.spotify\\.com|spotify\\.link|music\\.apple\\.com|(?:www\\.)?deezer\\.com|deezer\\.page\\.link)/\\S+|" +
            "(?:(?:www|m|music)\\.)?youtube\\.com/playlist\\?\\S*list=",
        RegexOption.IGNORE_CASE,
    )

    fun isLink(text: String): Boolean = LINK.containsMatchIn(text)

    /** True for playlist/catalog links that should be read via playlist_import instead of direct yt-dlp. */
    fun isImportLink(text: String): Boolean = IMPORT_LINK.containsMatchIn(text)
}
