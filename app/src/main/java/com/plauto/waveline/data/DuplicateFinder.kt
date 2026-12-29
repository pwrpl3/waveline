package com.plauto.waveline.data

/** A set of 2+ library tracks that appear to be duplicates of the same song. */
data class DuplicateGroup(
    val key: String,
    val tracks: List<Track>,
) {
    /** Recommends keeping the first track (oldest / best-tagged) and removing the rest. */
    val recommendedRemovals: List<String> get() = tracks.drop(1).map { it.id }
}

/**
 * Finds likely duplicate downloads in the library by matching either identical source URLs
 * or the same normalized (primary artist, core title).
 */
object DuplicateFinder {
    private val PAREN_NOISE = Regex(
        """\s*[\(\[](?:official\s*(?:music\s*)?(?:video|audio|lyric\s*video)|audio|lyrics?|hd|hq|4k|visualizer|topic)[\)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val NON_ALNUM = Regex("""[^\p{L}\p{N}]+""")

    fun find(library: List<Track>): List<DuplicateGroup> {
        if (library.size < 2) return emptyList()
        val byKey = LinkedHashMap<String, MutableList<Track>>()
        for (track in library) {
            val key = signatureOf(track)
            if (key.isNotEmpty()) {
                byKey.getOrPut(key) { ArrayList() }.add(track)
            }
        }
        return byKey.entries
            .filter { it.value.size >= 2 }
            .map { (key, list) ->
                // Prefer keeping tracks with album + cover metadata, then earliest added.
                val sorted = list.sortedWith(
                    compareByDescending<Track> { it.album.isNotBlank() }
                        .thenByDescending { !it.coverPath.isNullOrBlank() }
                        .thenBy { it.addedAt },
                )
                DuplicateGroup(key, sorted)
            }
    }

    internal fun signatureOf(track: Track): String {
        val artist = TextFold.fold(primaryArtist(track.artist))
            .replace(NON_ALNUM, " ")
            .trim()
        val title = TextFold.fold(track.title.replace(PAREN_NOISE, ""))
            .replace(NON_ALNUM, " ")
            .trim()
        if (title.isEmpty()) return ""
        return "$artist|$title"
    }
}
