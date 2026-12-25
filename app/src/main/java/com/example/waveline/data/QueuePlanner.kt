package com.example.waveline.data

import kotlin.random.Random

/** Why a song is in the queue. The player stores this on each item so the queue UI can group them. */
enum class QueueSource(val key: String) {
    /** Added with "Play next" / "Add to queue". Always plays before everything else. */
    User("queue"),

    /** The playlist, album or list the user started playback from. */
    Context("context"),

    /** Similar songs added automatically. */
    Auto("auto");

    companion object {
        fun fromKey(key: String?): QueueSource = entries.firstOrNull { it.key == key } ?: Context
    }
}

/** One slot in a queue. [ref] lets callers map a re-ordered slot back to the player item it came from. */
data class Planned(val trackId: String, val source: QueueSource, val ref: Int = -1)

data class StartPlan(
    val items: List<Planned>,
    val startIndex: Int,
    /** The non-user items in their original order; what "shuffle off" restores. Empty unless shuffling. */
    val unshuffled: List<String>,
)

/**
 * The queue rules, kept free of Android types so they can be unit tested.
 *
 * Upcoming songs always sit in three blocks: the user's own queue first, then the rest of the
 * context (playlist/album/...), then the auto-built similar songs.
 */
object QueuePlanner {

    /**
     * Lays out the queue for starting playback at [seedId].
     *
     * @param context ordered song ids of the list the user started from, or null for a single song.
     * @param shuffle start the context in random order (the seed still plays first).
     * @param userQueued songs the user already queued; they survive the restart and play right after the seed.
     * @param auto similar songs, best first. Anything already placed above is dropped from it.
     */
    fun planStart(
        seedId: String,
        context: List<String>?,
        shuffle: Boolean,
        userQueued: List<String>,
        auto: List<String>,
        random: Random = Random.Default,
    ): StartPlan {
        val ids = context?.distinct().orEmpty()
        val seedPos = ids.indexOf(seedId)
        val others = ids.filter { it != seedId }

        val before: List<String>
        val after: List<String>
        when {
            context == null -> { before = emptyList(); after = emptyList() }
            shuffle -> { before = emptyList(); after = others.shuffled(random) }
            seedPos >= 0 -> { before = ids.take(seedPos); after = ids.drop(seedPos + 1) }
            else -> { before = emptyList(); after = others }
        }

        val placed = HashSet<String>().apply {
            addAll(before); add(seedId); addAll(userQueued); addAll(after)
        }
        val autoTail = auto.filter { it !in placed }.distinct()

        val items = ArrayList<Planned>()
        before.forEach { items += Planned(it, QueueSource.Context) }
        items += Planned(seedId, QueueSource.Context)
        userQueued.forEach { items += Planned(it, QueueSource.User) }
        after.forEach { items += Planned(it, QueueSource.Context) }
        autoTail.forEach { items += Planned(it, QueueSource.Auto) }

        return StartPlan(
            items = items,
            startIndex = before.size,
            unshuffled = if (shuffle) others + autoTail else emptyList(),
        )
    }

    /** Where "Add to queue" goes: after the current song and any songs the user queued earlier. */
    fun insertionIndexForQueue(sources: List<QueueSource>, currentIndex: Int): Int {
        var i = currentIndex.coerceAtLeast(-1) + 1
        while (i < sources.size && sources[i] == QueueSource.User) i++
        return i
    }

    /**
     * Where a dragged song ended up. [rows] is the upcoming queue after the drag: a section heading is
     * its group, a song is null. Returns the group of the song at [position] (above every heading it
     * is in the user's own queue) and how many upcoming songs come before it.
     */
    fun dropPlace(rows: List<QueueSource?>, position: Int): Pair<QueueSource, Int> {
        val above = rows.take(position)
        return (above.lastOrNull { it != null } ?: QueueSource.User) to above.count { it == null }
    }

    /** Randomises the context and auto blocks separately; the user's own queue stays on top, in order. */
    fun shuffleUpcoming(upcoming: List<Planned>, random: Random = Random.Default): List<Planned> {
        val (lead, middle, autos) = split(upcoming)
        return lead + middle.shuffled(random) + autos.shuffled(random)
    }

    /** Undoes [shuffleUpcoming]: songs the shuffle didn't know about (added since) go last, in their current order. */
    fun restoreUpcoming(upcoming: List<Planned>, original: List<String>): List<Planned> {
        val position = HashMap<String, Int>()
        original.forEachIndexed { i, id -> position.putIfAbsent(id, i) }
        val (lead, middle, autos) = split(upcoming)
        val byOriginal = compareBy<Planned> { position[it.trackId] ?: Int.MAX_VALUE }
        return lead + middle.sortedWith(byOriginal) + autos.sortedWith(byOriginal)
    }

    private fun split(upcoming: List<Planned>): Triple<List<Planned>, List<Planned>, List<Planned>> {
        val lead = upcoming.takeWhile { it.source == QueueSource.User }
        val rest = upcoming.drop(lead.size)
        return Triple(lead, rest.filter { it.source != QueueSource.Auto }, rest.filter { it.source == QueueSource.Auto })
    }
}
