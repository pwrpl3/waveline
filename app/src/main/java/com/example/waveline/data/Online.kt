package com.example.waveline.data

/** A YouTube search result: metadata only, no audio has been fetched. */
data class OnlineSong(
    val videoId: String,
    /** The video title and channel as YouTube shows them. */
    val title: String,
    val channel: String,
    /** Cleaned-up song name and artist, used in the player and for the lyrics lookup. */
    val songTitle: String,
    val artist: String,
    val lookupArtist: String,
    val durationMs: Long,
    val thumbnailUrl: String,
) {
    /** The same id a download of this video gets, so an already saved copy is recognised. */
    val trackId: String get() = "Youtube-$videoId"

    val url: String get() = "https://www.youtube.com/watch?v=$videoId"

    fun toTrack(): Track = Track(
        id = trackId,
        title = songTitle,
        artist = artist,
        lookupArtist = lookupArtist,
        album = "",
        durationMs = durationMs,
        filePath = "",
        coverPath = thumbnailUrl,
        sourceUrl = url,
        addedAt = 0L,
    )
}
