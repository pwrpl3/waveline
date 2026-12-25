package com.example.waveline.data

import kotlin.random.Random

/**
 * Picks songs from the user's own library that are similar to a seed song, for the auto-built
 * queue and the "More like ..." shelf on Home.
 *
 * Similarity is a weighted overlap of the traits in [TrackTraits] (genre, mood, style) plus
 * same-artist and same-album. Weights are re-normalised over the signals the *seed* actually has,
 * so a seed with no genre data is still matched on whatever it does have instead of scoring zero.
 */
class Recommender(private val random: Random = Random.Default) {

    private val cache = HashMap<String, Pair<Track, TrackTraits>>()

    @Synchronized
    fun traits(track: Track): TrackTraits {
        val hit = cache[track.id]
        if (hit != null && hit.first == track) return hit.second
        val traits = TraitExtractor.extract(track)
        cache[track.id] = track to traits
        return traits
    }

    /** 0..1 - how alike [other] is to [seed]. */
    fun similarity(seed: Track, other: Track): Double {
        val a = traits(seed)
        val b = traits(other)
        var weighted = 0.0
        var total = 0.0
        fun add(weight: Double, score: Double) {
            weighted += weight * score
            total += weight
        }

        if (a.genres.isNotEmpty()) {
            add(W_GENRE, 0.7 * jaccard(a.genres, b.genres) + 0.3 * jaccard(a.families, b.families))
        }
        if (a.moods.isNotEmpty()) add(W_MOOD, jaccard(a.moods, b.moods))
        if (a.styles.isNotEmpty()) add(W_STYLE, jaccard(a.styles, b.styles))

        val artist = LibraryIndex.artistKeyOf(seed)
        if (artist != LibraryIndex.UNKNOWN_ARTIST_KEY) {
            add(W_ARTIST, if (artist == LibraryIndex.artistKeyOf(other)) 1.0 else 0.0)
        }
        val album = LibraryIndex.albumKeyOf(seed)
        if (album != null) add(W_ALBUM, if (album == LibraryIndex.albumKeyOf(other)) 1.0 else 0.0)

        return if (total == 0.0) 0.0 else weighted / total
    }

    /**
     * The best [limit] matches for [seed], most similar first.
     *
     * @param excludedIds songs that must never be returned (the search history, anything already
     *   queued). This is a hard filter, applied before ranking.
     * @param recentIds songs played lately; they stay eligible but rank lower so a small library
     *   doesn't ping-pong between the same few songs.
     */
    fun similar(
        seed: Track,
        library: List<Track>,
        excludedIds: Set<String> = emptySet(),
        recentIds: Collection<String> = emptyList(),
        likedIds: Set<String> = emptySet(),
        playCounts: Map<String, Int> = emptyMap(),
        limit: Int = DEFAULT_LIMIT,
    ): List<Track> {
        if (limit <= 0) return emptyList()
        val recent = recentIds.toHashSet()
        val ranked = library.asSequence()
            .filter { it.id != seed.id && it.id !in excludedIds }
            .map { candidate ->
                var score = similarity(seed, candidate)
                if (candidate.id in likedIds) score += LIKED_BONUS
                score += minOf(PLAYS_BONUS_MAX, (playCounts[candidate.id] ?: 0) * PLAYS_BONUS_STEP)
                if (candidate.id in recent) score -= RECENT_PENALTY
                Scored(candidate, score, random.nextDouble())
            }
            .sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.tieBreak })
            .map { it.track }
            .toList()
        return diversify(ranked, limit)
    }

    /** The most common genres and moods across [library], for the Search tab's browse tiles. */
    fun topLabels(library: List<Track>, limit: Int): List<String> {
        val counts = HashMap<String, Int>()
        for (track in library) {
            val t = traits(track)
            for (label in t.genres + t.moods) counts[label] = (counts[label] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
    }

    private class Scored(val track: Track, val score: Double, val tieBreak: Double)

    /** Keeps the ranking but never lets one artist fill more than two slots in a row. */
    private fun diversify(ranked: List<Track>, limit: Int): List<Track> {
        val pending = ArrayDeque(ranked)
        val result = ArrayList<Track>(minOf(limit, ranked.size))
        while (result.size < limit && pending.isNotEmpty()) {
            val lastTwo = result.takeLast(2)
            val index = if (lastTwo.size == 2) {
                val artist = LibraryIndex.artistKeyOf(lastTwo[1])
                val run = lastTwo.all { LibraryIndex.artistKeyOf(it) == artist }
                if (run) pending.indexOfFirst { LibraryIndex.artistKeyOf(it) != artist } else 0
            } else {
                0
            }
            result += pending.removeAt(if (index >= 0) index else 0)
        }
        return result
    }

    private fun <T> jaccard(a: Set<T>, b: Set<T>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val shared = a.count { it in b }
        return shared.toDouble() / (a.size + b.size - shared)
    }

    companion object {
        const val DEFAULT_LIMIT = 20

        private const val W_GENRE = 0.40
        private const val W_MOOD = 0.25
        private const val W_STYLE = 0.15
        private const val W_ARTIST = 0.12
        private const val W_ALBUM = 0.05

        private const val LIKED_BONUS = 0.04
        private const val PLAYS_BONUS_STEP = 0.005
        private const val PLAYS_BONUS_MAX = 0.03
        private const val RECENT_PENALTY = 0.15
    }
}
