package com.plauto.waveline.data

data class ArtistEntry(val key: String, val name: String, val tracks: List<Track>) {
    val coverPath: String? get() = tracks.firstNotNullOfOrNull { it.coverPath }
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
}

data class AlbumEntry(
    val key: String,
    val artistKey: String,
    val name: String,
    val artist: String,
    val tracks: List<Track>,
) {
    val coverPath: String? get() = tracks.firstNotNullOfOrNull { it.coverPath }
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
}

/**
 * The library grouped into artists and albums.
 *
 * A song belongs to its *primary* artist (the first name in "A, B & C", the same artist Waveline
 * already uses for lyrics lookups) and to an album only when it has album metadata.
 */
class LibraryIndex private constructor(
    val artists: List<ArtistEntry>,
    val albums: List<AlbumEntry>,
) {
    private val artistsByKey = artists.associateBy { it.key }
    private val albumsByKey = albums.associateBy { it.key }

    fun artist(key: String): ArtistEntry? = artistsByKey[key]
    fun album(key: String): AlbumEntry? = albumsByKey[key]
    fun albumsOf(artistKey: String): List<AlbumEntry> = albums.filter { it.artistKey == artistKey }

    companion object {
        const val UNKNOWN_ARTIST_KEY = "unknown artist"
        val EMPTY = LibraryIndex(emptyList(), emptyList())

        private fun primaryArtist(track: Track): String = track.lookupArtist.ifBlank { track.artist }

        fun artistKeyOf(track: Track): String =
            TextFold.fold(primaryArtist(track)).ifEmpty { UNKNOWN_ARTIST_KEY }

        private val SINGLE_SUFFIX = Regex("""\s*-\s*(?:single|ep)\s*$""", RegexOption.IGNORE_CASE)

        private fun cleanAlbumName(raw: String): String = SINGLE_SUFFIX.replace(raw.trim(), "").trim()

        /** Null for songs without album metadata. Album names only mean something per artist. */
        fun albumKeyOf(track: Track): String? {
            val album = TextFold.fold(cleanAlbumName(track.album))
            return if (album.isEmpty()) null else artistKeyOf(track) + "/" + album
        }

        fun build(tracks: List<Track>): LibraryIndex {
            if (tracks.isEmpty()) return EMPTY

            val artists = tracks.groupBy { artistKeyOf(it) }.map { (key, group) ->
                val first = group.first()
                ArtistEntry(
                    key = key,
                    name = primaryArtist(first).ifBlank { "Unknown artist" },
                    tracks = group.sortedBy { it.addedAt },
                )
            }.sortedBy { TextFold.fold(it.name) }

            val albums = tracks.filter { albumKeyOf(it) != null }
                .groupBy { albumKeyOf(it)!! }
                .map { (key, group) ->
                    val first = group.first()
                    AlbumEntry(
                        key = key,
                        artistKey = artistKeyOf(first),
                        name = cleanAlbumName(first.album),
                        artist = primaryArtist(first).ifBlank { "Unknown artist" },
                        // Album track numbers aren't stored; download order is the best available order.
                        tracks = group.sortedBy { it.addedAt },
                    )
                }.sortedBy { TextFold.fold(it.name) }

            return LibraryIndex(artists, albums)
        }
    }
}
