package com.example.waveline.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavStateTest {

    @Test fun pushAndPopStayWithinTheCurrentTab() {
        var nav = NavState().push(Route.Playlist("p1")).push(Route.Artist("daft punk"))
        assertEquals(Route.Artist("daft punk"), nav.top)
        nav = nav.pop()
        assertEquals(Route.Playlist("p1"), nav.top)
        nav = nav.pop()
        assertFalse(nav.canPop)
        assertEquals(null, nav.top)
    }

    @Test fun eachTabKeepsItsOwnStack() {
        val nav = NavState().push(Route.Liked)
            .select(MainTab.Library).push(Route.Album("a/b"))
            .select(MainTab.Home)
        assertEquals(Route.Liked, nav.top)
        assertEquals(Route.Album("a/b"), nav.select(MainTab.Library).top)
    }

    @Test fun tappingTheActiveTabReturnsToItsRoot() {
        val nav = NavState().push(Route.Liked).push(Route.Artist("x")).select(MainTab.Home)
        assertEquals(MainTab.Home, nav.tab)
        assertTrue(nav.stack.isEmpty())
    }

    @Test fun backStackSurvivesEncodeDecode() {
        val nav = NavState()
            .push(Route.Playlist("id-1"))
            .push(Route.Settings)
            .select(MainTab.Search).push(Route.Artist("beyonce"))
            .select(MainTab.Library).push(Route.Liked).push(Route.Album("beyonce/lemonade"))
        val back = NavState.decode(nav.encode())
        assertEquals(MainTab.Library, back.tab)
        assertEquals(listOf<Route>(Route.Liked, Route.Album("beyonce/lemonade")), back.stack)
        assertEquals(listOf<Route>(Route.Playlist("id-1"), Route.Settings), back.select(MainTab.Home).stack)
        assertEquals(listOf<Route>(Route.Artist("beyonce")), back.select(MainTab.Search).stack)
    }

    @Test fun garbageDecodesToAFreshState() {
        assertEquals(MainTab.Home, NavState.decode(emptyList()).tab)
        assertEquals(MainTab.Home, NavState.decode(listOf("nonsense")).tab)
        val partial = NavState.decode(listOf("Search", "#Search", "bogus:1", "liked", "#Nope", "liked"))
        assertEquals(listOf<Route>(Route.Liked), partial.stack)
    }
}
