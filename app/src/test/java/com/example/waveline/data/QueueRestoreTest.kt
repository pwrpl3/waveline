package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueRestoreTest {

    private val items = listOf("a", "b", "c").map { SavedItem(it, QueueSource.Context) }

    private fun plan(place: SavedPlace, gone: Set<String> = emptySet()) =
        QueueRestore.plan(items, place) { if (it.trackId in gone) null else 200_000L }

    @Test fun keepsTheSongAndPosition() {
        val p = plan(SavedPlace(1, "b", 42_000L))!!
        assertEquals(listOf("a", "b", "c"), p.items.map { it.trackId })
        assertEquals(1, p.index)
        assertEquals(42_000L, p.positionMs)
    }

    @Test fun followsTheSongWhenEarlierOnesWereDeleted() {
        val p = plan(SavedPlace(1, "b", 42_000L), gone = setOf("a"))!!
        assertEquals(0, p.index)
        assertEquals(42_000L, p.positionMs)
    }

    @Test fun aDeletedCurrentSongGivesWayToTheNextFromItsStart() {
        val p = plan(SavedPlace(1, "b", 42_000L), gone = setOf("b"))!!
        assertEquals("c", p.items[p.index].trackId)
        assertEquals(0L, p.positionMs)
    }

    @Test fun aFinishedSongStartsOver() {
        assertEquals(0L, plan(SavedPlace(2, "c", 199_900L))!!.positionMs)
    }

    @Test fun nothingPlayableMeansNoPlan() {
        assertNull(plan(SavedPlace(0, "a"), gone = setOf("a", "b", "c")))
    }
}
