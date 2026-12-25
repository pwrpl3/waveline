package com.example.waveline.data

/** What is needed to rebuild a streamed (not downloaded) song after a restart. */
data class SavedStream(
    val title: String,
    val artist: String,
    val lookupArtist: String,
    val durationMs: Long,
    val coverUrl: String?,
)

data class SavedItem(val trackId: String, val source: QueueSource, val stream: SavedStream? = null)

/** Where playback was. Saved far more often than the list itself. */
data class SavedPlace(val index: Int = 0, val trackId: String? = null, val positionMs: Long = 0L, val repeatMode: Int = 0)

/** Queue bookkeeping that lives in the UI: what "shuffle off" restores, and the autoplay state. */
data class SavedMeta(
    val preShuffleOrder: List<String> = emptyList(),
    val autoplayPaused: Boolean = false,
    val autoplaySeedId: String? = null,
    val source: PlaySource? = null,
)

data class SavedQueue(val items: List<SavedItem>, val place: SavedPlace, val meta: SavedMeta)

data class RestorePlan(val items: List<SavedItem>, val index: Int, val positionMs: Long)

/** Turns a saved queue back into a playable one. Pure, so it can be unit tested. */
object QueueRestore {
    /** A song saved this close to its end starts over instead of finishing instantly. */
    private const val END_MARGIN_MS = 1_000L

    /**
     * @param durationOf a song's length (0 if unknown), or null if it can't be played any more
     * (deleted since), in which case it is dropped.
     * @return null when nothing playable is left.
     */
    fun plan(items: List<SavedItem>, place: SavedPlace, durationOf: (SavedItem) -> Long?): RestorePlan? {
        if (items.isEmpty()) return null
        val wanted = if (items.getOrNull(place.index)?.trackId == place.trackId) {
            place.index
        } else {
            items.indexOfFirst { it.trackId == place.trackId }.coerceAtLeast(0)
        }
        val kept = items.indices.filter { durationOf(items[it]) != null }
        if (kept.isEmpty()) return null

        // The song itself, or else the next one that still exists, or else the last one.
        val chosen = kept.firstOrNull { it >= wanted } ?: kept.last()
        val sameSong = items[chosen].trackId == place.trackId
        val duration = durationOf(items[chosen]) ?: 0L
        val finished = duration > 0 && place.positionMs >= duration - END_MARGIN_MS
        val position = if (sameSong && !finished) place.positionMs.coerceAtLeast(0L) else 0L
        return RestorePlan(kept.map { items[it] }, kept.indexOf(chosen), position)
    }
}
