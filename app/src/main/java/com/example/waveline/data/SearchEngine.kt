package com.example.waveline.data

data class SearchResults(
    val songs: List<Track> = emptyList(),
    val artists: List<ArtistEntry> = emptyList(),
    val albums: List<AlbumEntry> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
) {
    val isEmpty: Boolean get() = songs.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty()
}

/**
 * Searches the downloaded library. Every word of the query must match somewhere (title, artist,
 * album, or a genre/mood label); exact and prefix matches rank above substring matches, and a
 * title match outranks an artist or album match. Accents and case are ignored.
 */
object SearchEngine {

    fun search(
        query: String,
        tracks: List<Track>,
        index: LibraryIndex,
        playlists: List<Playlist>,
        labelsOf: (Track) -> Collection<String> = { it.genres },
        maxSongs: Int = 100,
    ): SearchResults {
        val tokens = TextFold.tokens(query)
        if (tokens.isEmpty()) return SearchResults()
        val folded = tokens.joinToString(" ")

        val songs = tracks
            .mapNotNull { track -> scoreSong(track, tokens, folded, labelsOf(track))?.let { track to it } }
            .sortedWith(compareByDescending<Pair<Track, Double>> { it.second }.thenBy { TextFold.fold(it.first.title) })
            .take(maxSongs)
            .map { it.first }

        val artists = index.artists
            .mapNotNull { a -> multiScore(tokens, listOf(TextFold.fold(a.name) to 1.0))?.let { a to it } }
            .sortedWith(compareByDescending<Pair<ArtistEntry, Double>> { it.second }.thenBy { TextFold.fold(it.first.name) })
            .map { it.first }

        val albums = index.albums
            .mapNotNull { a ->
                multiScore(tokens, listOf(TextFold.fold(a.name) to 1.0, TextFold.fold(a.artist) to 0.5))?.let { a to it }
            }
            .sortedWith(compareByDescending<Pair<AlbumEntry, Double>> { it.second }.thenBy { TextFold.fold(it.first.name) })
            .map { it.first }

        val matchedPlaylists = playlists
            .mapNotNull { p -> multiScore(tokens, listOf(TextFold.fold(p.name) to 1.0))?.let { p to it } }
            .sortedWith(compareByDescending<Pair<Playlist, Double>> { it.second }.thenBy { TextFold.fold(it.first.name) })
            .map { it.first }

        return SearchResults(songs, artists, albums, matchedPlaylists)
    }

    private fun scoreSong(track: Track, tokens: List<String>, query: String, labels: Collection<String>): Double? {
        val title = TextFold.fold(track.title)
        val artist = TextFold.fold(track.artist)
        val primary = TextFold.fold(track.lookupArtist)
        val labelText = labels.joinToString(" ") { TextFold.fold(it) }
        var score = multiScore(
            tokens,
            listOf(
                title to 1.0,
                artist to 0.7,
                TextFold.fold(track.album) to 0.4,
                labelText to 0.4,
            ),
        ) ?: return null

        if (title == query) score += 100.0
        else if (title.startsWith(query)) score += 40.0
        if (artist.isNotEmpty() && (query == "$artist $title" || query == "$title $artist")) score += 60.0
        if (primary.isNotEmpty() && (query == "$primary $title" || query == "$title $primary")) score += 60.0
        return score
    }

    /** Sum of the best per-word score across [fields]; null when any word matches nothing. */
    private fun multiScore(tokens: List<String>, fields: List<Pair<String, Double>>): Double? {
        var total = 0.0
        for (token in tokens) {
            var best = 0.0
            for ((field, weight) in fields) {
                val s = tokenScore(token, field) * weight
                if (s > best) best = s
            }
            if (best == 0.0) return null
            total += best
        }
        return total
    }

    private fun tokenScore(token: String, field: String): Int = when {
        field.isEmpty() -> 0
        field == token -> 100
        field.startsWith(token) -> 80
        " $field".contains(" $token") -> 60
        field.contains(token) -> 30
        else -> 0
    }
}
