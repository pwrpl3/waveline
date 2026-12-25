package com.example.waveline.data

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuePlannerTest {

    private fun ids(plan: StartPlan) = plan.items.map { it.trackId }
    private fun sources(plan: StartPlan) = plan.items.map { it.source }

    @Test fun singleSongStartQueuesTheSimilarSongsAfterIt() {
        val plan = QueuePlanner.planStart("s", null, false, emptyList(), listOf("x", "y", "z"))
        assertEquals(listOf("s", "x", "y", "z"), ids(plan))
        assertEquals(0, plan.startIndex)
        assertEquals(listOf(QueueSource.Context, QueueSource.Auto, QueueSource.Auto, QueueSource.Auto), sources(plan))
    }

    @Test fun contextStartKeepsOrderStartsAtTheTappedSongAndAppendsSimilarSongs() {
        val plan = QueuePlanner.planStart("c", listOf("a", "b", "c", "d"), false, emptyList(), listOf("x"))
        assertEquals(listOf("a", "b", "c", "d", "x"), ids(plan))
        assertEquals(2, plan.startIndex)
        assertEquals(QueueSource.Auto, plan.items.last().source)
    }

    @Test fun autoSongsAlreadyPlacedElsewhereAreNotRepeated() {
        val plan = QueuePlanner.planStart("c", listOf("a", "b", "c"), false, listOf("u"), listOf("a", "u", "c", "x", "x"))
        assertEquals(listOf("a", "b", "c", "u", "x"), ids(plan))
    }

    @Test fun userQueuedSongsPlayRightAfterTheSeed() {
        val plan = QueuePlanner.planStart("c", listOf("a", "b", "c", "d"), false, listOf("u1", "u2"), emptyList())
        assertEquals(listOf("a", "b", "c", "u1", "u2", "d"), ids(plan))
        assertEquals(QueueSource.User, plan.items[3].source)
    }

    @Test fun shuffledStartPlaysTheSeedFirstThenEveryOtherSongOnce() {
        val context = (1..8).map { "t$it" }
        val plan = QueuePlanner.planStart("t5", context, true, emptyList(), listOf("x"), Random(3))
        assertEquals("t5", ids(plan).first())
        assertEquals(0, plan.startIndex)
        assertEquals(context.toSet() + "x", ids(plan).toSet())
        assertEquals(9, ids(plan).size)
        assertEquals("x", ids(plan).last())
        assertEquals(context.filter { it != "t5" } + "x", plan.unshuffled)
    }

    @Test fun aSeedMissingFromTheContextStillPlaysFirst() {
        val plan = QueuePlanner.planStart("z", listOf("a", "b"), false, emptyList(), emptyList())
        assertEquals(listOf("z", "a", "b"), ids(plan))
        assertEquals(0, plan.startIndex)
    }

    @Test fun addToQueueGoesAfterEarlierUserSongsButBeforeTheContext() {
        val s = listOf(QueueSource.Context, QueueSource.User, QueueSource.User, QueueSource.Context, QueueSource.Auto)
        assertEquals(3, QueuePlanner.insertionIndexForQueue(s, 0))
        assertEquals(1, QueuePlanner.insertionIndexForQueue(listOf(QueueSource.Context, QueueSource.Context), 0))
        assertEquals(1, QueuePlanner.insertionIndexForQueue(listOf(QueueSource.Context), 0))
        assertEquals(0, QueuePlanner.insertionIndexForQueue(emptyList(), -1))
    }

    private val upcoming = listOf(
        Planned("u1", QueueSource.User, 0),
        Planned("c1", QueueSource.Context, 1),
        Planned("c2", QueueSource.Context, 2),
        Planned("c3", QueueSource.Context, 3),
        Planned("a1", QueueSource.Auto, 4),
        Planned("a2", QueueSource.Auto, 5),
        Planned("a3", QueueSource.Auto, 6),
    )

    @Test fun shuffleKeepsBlocksSeparateAndTheUserQueueOnTop() {
        repeat(20) { seed ->
            val out = QueuePlanner.shuffleUpcoming(upcoming, Random(seed))
            assertEquals("u1", out[0].trackId)
            assertEquals(setOf("c1", "c2", "c3"), out.subList(1, 4).map { it.trackId }.toSet())
            assertEquals(setOf("a1", "a2", "a3"), out.subList(4, 7).map { it.trackId }.toSet())
            assertEquals(upcoming.map { it.ref }.toSet(), out.map { it.ref }.toSet()) // refs survive
        }
    }

    @Test fun shuffleReallyReordersSomething() {
        assertTrue((0 until 20).any { QueuePlanner.shuffleUpcoming(upcoming, Random(it)) != upcoming })
    }

    @Test fun restoreBringsBackTheOriginalOrderAndKeepsNewcomersLast() {
        val shuffled = QueuePlanner.shuffleUpcoming(upcoming, Random(5)) + Planned("a9", QueueSource.Auto, 9)
        val original = listOf("c1", "c2", "c3", "a1", "a2", "a3")
        val restored = QueuePlanner.restoreUpcoming(shuffled, original)
        assertEquals(listOf("u1", "c1", "c2", "c3", "a1", "a2", "a3", "a9"), restored.map { it.trackId })
    }

    @Test fun shuffleOfAnEmptyOrUserOnlyQueueIsHarmless() {
        assertTrue(QueuePlanner.shuffleUpcoming(emptyList()).isEmpty())
        val only = listOf(Planned("u", QueueSource.User))
        assertEquals(only, QueuePlanner.shuffleUpcoming(only))
        assertEquals(only, QueuePlanner.restoreUpcoming(only, emptyList()))
    }
}
