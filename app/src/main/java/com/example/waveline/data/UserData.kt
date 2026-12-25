package com.example.waveline.data

data class Playlist(
    val id: String,
    val name: String,
    val description: String = "",
    val trackIds: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

data class LikedEntry(val trackId: String, val at: Long)

/** One recent search. [trackId] is set when the user opened a song from the results. */
data class SearchEntry(val query: String, val at: Long, val trackId: String? = null)

data class PlayEntry(val trackId: String, val at: Long)

/**
 * Everything the user creates on top of the downloaded files: playlists, likes, recent searches,
 * listening history and lyrics timing. Immutable; every change returns a new copy, which keeps the logic here
 * trivial to test and lets the view model publish it as a single state value.
 */
data class UserData(
    /** Newest first. */
    val playlists: List<Playlist> = emptyList(),
    /** Newest first. */
    val liked: List<LikedEntry> = emptyList(),
    /** Newest first, at most [MAX_SEARCHES]. */
    val searches: List<SearchEntry> = emptyList(),
    /** Newest first, at most [MAX_PLAYS]. */
    val plays: List<PlayEntry> = emptyList(),
    /** Lyrics timing offset in milliseconds, by song id. Songs at 0 have no entry. */
    val lyricDelays: Map<String, Int> = emptyMap(),
    /** The LRCLIB record the user picked, by song id. Songs on automatic have no entry. */
    val lyricChoices: Map<String, Long> = emptyMap(),
) {
    val likedIds: Set<String> by lazy(LazyThreadSafetyMode.NONE) { liked.mapTo(HashSet()) { it.trackId } }

    val playCounts: Map<String, Int> by lazy(LazyThreadSafetyMode.NONE) {
        plays.groupingBy { it.trackId }.eachCount()
    }

    fun playlist(id: String): Playlist? = playlists.firstOrNull { it.id == id }
    fun isLiked(trackId: String): Boolean = trackId in likedIds

    // ---- playlists ---------------------------------------------------------------------------

    fun createPlaylist(id: String, name: String, now: Long, trackIds: List<String> = emptyList()): UserData {
        val clean = name.trim().ifEmpty { "My playlist #${playlists.size + 1}" }
        val playlist = Playlist(id, clean, "", trackIds.distinct(), now, now)
        return copy(playlists = listOf(playlist) + playlists)
    }

    fun renamePlaylist(id: String, name: String, description: String, now: Long): UserData {
        val clean = name.trim()
        if (clean.isEmpty()) return this
        return updatePlaylist(id) { it.copy(name = clean, description = description.trim(), updatedAt = now) }
    }

    fun deletePlaylist(id: String): UserData = copy(playlists = playlists.filterNot { it.id == id })

    /** Appends the songs that aren't in the playlist yet; a song can only be in a playlist once. */
    fun addToPlaylist(id: String, trackIds: List<String>, now: Long): UserData = updatePlaylist(id) { p ->
        val present = p.trackIds.toHashSet()
        val fresh = trackIds.filter { present.add(it) }
        if (fresh.isEmpty()) p else p.copy(trackIds = p.trackIds + fresh, updatedAt = now)
    }

    fun removeFromPlaylist(id: String, trackId: String, now: Long): UserData = updatePlaylist(id) { p ->
        if (trackId !in p.trackIds) p else p.copy(trackIds = p.trackIds - trackId, updatedAt = now)
    }

    fun movePlaylistTrack(id: String, from: Int, to: Int, now: Long): UserData = updatePlaylist(id) { p ->
        if (from !in p.trackIds.indices || to !in p.trackIds.indices || from == to) {
            p
        } else {
            val ids = p.trackIds.toMutableList()
            ids.add(to, ids.removeAt(from))
            p.copy(trackIds = ids, updatedAt = now)
        }
    }

    /**
     * Puts the songs in [order] (what a drag on screen produced). Songs of the playlist that aren't in
     * it, such as ones whose file is missing, keep their places.
     */
    fun reorderPlaylist(id: String, order: List<String>, now: Long): UserData = updatePlaylist(id) { p ->
        val present = p.trackIds.toHashSet()
        val wanted = order.distinct().filter { it in present }
        val moving = wanted.toHashSet()
        var next = 0
        val ids = p.trackIds.map { if (it in moving) wanted[next++] else it }
        if (ids == p.trackIds) p else p.copy(trackIds = ids, updatedAt = now)
    }

    private inline fun updatePlaylist(id: String, change: (Playlist) -> Playlist): UserData {
        if (playlists.none { it.id == id }) return this
        return copy(playlists = playlists.map { if (it.id == id) change(it) else it })
    }

    // ---- likes -------------------------------------------------------------------------------

    fun toggleLike(trackId: String, now: Long): UserData =
        if (isLiked(trackId)) copy(liked = liked.filterNot { it.trackId == trackId })
        else copy(liked = listOf(LikedEntry(trackId, now)) + liked)

    // ---- search history ----------------------------------------------------------------------

    /**
     * Remembers a search. Searching again moves it to the top instead of duplicating it, and a
     * query that led to a song is replaced by that song's entry.
     */
    fun recordSearch(query: String, trackId: String?, now: Long): UserData {
        val folded = TextFold.fold(query)
        if (folded.isEmpty() && trackId == null) return this
        val entry = SearchEntry(query.trim(), now, trackId)
        val kept = searches.filterNot { old ->
            if (trackId != null) old.trackId == trackId || (old.trackId == null && TextFold.fold(old.query) == folded)
            else old.trackId == null && TextFold.fold(old.query) == folded
        }
        return copy(searches = (listOf(entry) + kept).take(MAX_SEARCHES))
    }

    fun removeSearch(entry: SearchEntry): UserData = copy(searches = searches.filterNot { it == entry })

    fun clearSearches(): UserData = copy(searches = emptyList())

    /**
     * Songs that came from the user's search history, which the auto-built queue must not suggest:
     *  - every song the user opened from search results, and
     *  - every song whose title (or "artist title" / "title artist") is exactly a past query.
     * Only what is currently in the history counts, so removing an entry or clearing the history
     * makes those songs eligible again.
     */
    fun searchHistoryTrackIds(library: List<Track>): Set<String> {
        if (searches.isEmpty()) return emptySet()
        val ids = HashSet<String>()
        val queries = HashSet<String>()
        for (entry in searches) {
            entry.trackId?.let { ids += it }
            TextFold.fold(entry.query).takeIf { it.isNotEmpty() }?.let { queries += it }
        }
        if (queries.isNotEmpty()) {
            for (track in library) {
                if (track.id in ids) continue
                val title = TextFold.fold(track.title)
                val artists = listOf(TextFold.fold(track.artist), TextFold.fold(track.lookupArtist)).filter { it.isNotEmpty() }
                if (title in queries || artists.any { "$it $title" in queries || "$title $it" in queries }) {
                    ids += track.id
                }
            }
        }
        return ids
    }

    // ---- listening history -------------------------------------------------------------------

    fun recordPlay(trackId: String, now: Long): UserData =
        copy(plays = (listOf(PlayEntry(trackId, now)) + plays).take(MAX_PLAYS))

    /** Most recent first, each song once. */
    fun recentTrackIds(limit: Int): List<String> = plays.asSequence().map { it.trackId }.distinct().take(limit).toList()

    // ---- lyrics timing -----------------------------------------------------------------------

    fun lyricDelay(trackId: String): Int = lyricDelays[trackId] ?: 0

    fun setLyricDelay(trackId: String, ms: Int): UserData {
        val clean = SyncDelay.clamp(ms)
        if (clean == lyricDelay(trackId)) return this
        return copy(lyricDelays = if (clean == 0) lyricDelays - trackId else lyricDelays + (trackId to clean))
    }

    fun lyricChoice(trackId: String): Long? = lyricChoices[trackId]

    fun setLyricChoice(trackId: String, recordId: Long?): UserData = copy(
        lyricChoices = if (recordId == null) lyricChoices - trackId else lyricChoices + (trackId to recordId),
    )

    // ---- backups -----------------------------------------------------------------------------

    /**
     * Adds what [other] (a backup) has and this doesn't; where both describe the same thing, this one
     * wins. Playlists are matched by id. Only songs in [knownIds] are taken from [other].
     */
    fun mergedWith(other: UserData, knownIds: Set<String>): UserData {
        val theirs = other.playlists.associateBy { it.id }
        val mine = playlists.mapTo(HashSet()) { it.id }
        val combined = playlists.map { p ->
            val extra = theirs[p.id] ?: return@map p
            val present = p.trackIds.toHashSet()
            val fresh = extra.trackIds.filter { it in knownIds && present.add(it) }
            if (fresh.isEmpty()) p
            else p.copy(trackIds = p.trackIds + fresh, updatedAt = maxOf(p.updatedAt, extra.updatedAt))
        }
        val added = other.playlists.filter { it.id !in mine }.distinctBy { it.id }
            .map { p -> p.copy(trackIds = p.trackIds.filter { it in knownIds }.distinct()) }

        val songSearches = searches.mapNotNullTo(HashSet()) { it.trackId }
        val textSearches = searches.filter { it.trackId == null }.mapTo(HashSet()) { TextFold.fold(it.query) }
        val extraSearches = other.searches.filter { entry ->
            val id = entry.trackId
            if (id != null) id in knownIds && songSearches.add(id)
            else textSearches.add(TextFold.fold(entry.query))
        }

        return UserData(
            playlists = (combined + added).sortedByDescending { it.createdAt },
            liked = (liked + other.liked.filter { it.trackId in knownIds })
                .distinctBy { it.trackId }.sortedByDescending { it.at },
            searches = (searches + extraSearches).sortedByDescending { it.at }.take(MAX_SEARCHES),
            plays = (plays + other.plays.filter { it.trackId in knownIds })
                .distinct().sortedByDescending { it.at }.take(MAX_PLAYS),
            lyricDelays = other.lyricDelays.filterKeys { it in knownIds } + lyricDelays,
            lyricChoices = other.lyricChoices.filterKeys { it in knownIds } + lyricChoices,
        )
    }

    // ---- housekeeping ------------------------------------------------------------------------

    /** Drops every reference to a song that was deleted from the library. */
    fun forgetTrack(trackId: String): UserData = copy(
        playlists = playlists.map { p ->
            if (trackId in p.trackIds) p.copy(trackIds = p.trackIds - trackId) else p
        },
        liked = liked.filterNot { it.trackId == trackId },
        searches = searches.filterNot { it.trackId == trackId },
        plays = plays.filterNot { it.trackId == trackId },
        lyricDelays = lyricDelays - trackId,
        lyricChoices = lyricChoices - trackId,
    )

    companion object {
        const val MAX_SEARCHES = 30
        const val MAX_PLAYS = 200
    }
}
