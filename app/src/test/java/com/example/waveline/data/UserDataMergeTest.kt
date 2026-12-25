package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Test

class UserDataMergeTest {

    private val known = setOf("a", "b", "c")

    private val phone = UserData()
        .createPlaylist("p", "Mine", 10, listOf("a"))
        .toggleLike("a", 5)
        .recordPlay("a", 7)
        .setLyricDelay("a", 100)

    private val backup = UserData()
        .createPlaylist("p", "Theirs", 10, listOf("b", "a", "gone"))
        .createPlaylist("q", "Other", 20, listOf("c"))
        .toggleLike("a", 1).toggleLike("b", 9)
        .recordPlay("a", 7).recordPlay("b", 8)
        .setLyricDelay("a", 500).setLyricDelay("c", -50)

    @Test fun combinesListsAndThePhoneWinsConflicts() {
        val m = phone.mergedWith(backup, known)
        assertEquals("Mine", m.playlist("p")?.name)
        assertEquals(listOf("a", "b"), m.playlist("p")?.trackIds)
        assertEquals(listOf("q", "p"), m.playlists.map { it.id })
        assertEquals(listOf("b", "a"), m.liked.map { it.trackId })
        assertEquals(5L, m.liked.last().at)
        assertEquals(listOf(PlayEntry("b", 8), PlayEntry("a", 7)), m.plays)
        assertEquals(100, m.lyricDelay("a"))
        assertEquals(-50, m.lyricDelay("c"))
    }

    @Test fun importingTheSameBackupTwiceChangesNothing() {
        val once = phone.mergedWith(backup, known)
        assertEquals(once, once.mergedWith(backup, known))
    }
}
