package com.example.waveline.data

/** Compact [Track] factory for tests; only the fields a test cares about need to be given. */
fun testTrack(
    id: String,
    title: String = "Song $id",
    artist: String = "Artist $id",
    album: String = "",
    genres: List<String> = emptyList(),
    tags: List<String> = emptyList(),
    addedAt: Long = 0L,
    lookupArtist: String = artist.substringBefore(',').substringBefore('&').trim(),
) = Track(
    id = id,
    title = title,
    artist = artist,
    lookupArtist = lookupArtist,
    album = album,
    durationMs = 180_000,
    filePath = "/nonexistent/$id.m4a",
    coverPath = null,
    sourceUrl = "",
    addedAt = addedAt,
    genres = genres,
    tags = tags,
)
