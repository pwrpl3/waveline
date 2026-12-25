package com.example.waveline.data

import java.io.File

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    /** Primary artist only ("A, B & C" -> "A"); used as a second lyrics lookup attempt. */
    val lookupArtist: String,
    val album: String,
    val durationMs: Long,
    val filePath: String,
    val coverPath: String?,
    val sourceUrl: String,
    val addedAt: Long,
    /** Genre labels from the source (yt-dlp), e.g. "Hip-Hop". Empty for downloads made before this was recorded. */
    val genres: List<String> = emptyList(),
    /** Free-form uploader tags and categories. Used (with the title) to infer mood and style. */
    val tags: List<String> = emptyList(),
    /** The user changed the details or cover; downloading the song again keeps their version. */
    val edited: Boolean = false,
) {
    val file: File get() = File(filePath)

    /** A YouTube song that is streamed rather than downloaded ([coverPath] is then a URL). */
    val isRemote: Boolean get() = filePath.isEmpty()
}

private val ARTIST_SPLIT = Regex("""\s*(?:,|&|;|\bfeat\.?(?=\s)|\bft\.?(?=\s))\s*""", RegexOption.IGNORE_CASE)

/** "A, B & C" -> "A". The same rule as the downloader's, for details typed by the user. */
fun primaryArtist(artist: String): String = artist.split(ARTIST_SPLIT, limit = 2).first().trim().ifEmpty { artist }

data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(
    /** Time-synced lines (from an LRC file). Empty when only plain lyrics exist. */
    val synced: List<LyricLine>,
    /** Plain, un-timed lyrics. May be null. */
    val plain: String?,
    val instrumental: Boolean = false,
) {
    val hasSynced: Boolean get() = synced.isNotEmpty()
    val plainLines: List<String>
        get() = plain?.lines()?.map { it.trimEnd() }.orEmpty()
}

sealed interface LyricsState {
    data object Idle : LyricsState
    data object Loading : LyricsState
    data class Ready(val lyrics: Lyrics) : LyricsState
    data object Missing : LyricsState
    data class Failed(val message: String) : LyricsState
}
