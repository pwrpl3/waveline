package com.example.waveline.ui

/** The three roots of the bottom bar. */
enum class MainTab(val label: String) {
    Home("Home"),
    Search("Search"),
    Library("Your Library"),
}

/** A screen pushed on top of a tab's root. Encoded as text so the back stack survives process death. */
sealed interface Route {
    data class Playlist(val id: String) : Route
    data object Liked : Route
    data class Artist(val key: String) : Route
    data class Album(val key: String) : Route
    data object Settings : Route

    fun encode(): String = when (this) {
        is Playlist -> "playlist:$id"
        is Liked -> "liked"
        is Artist -> "artist:$key"
        is Album -> "album:$key"
        is Settings -> "settings"
    }

    companion object {
        fun decode(text: String): Route? = when {
            text == "liked" -> Liked
            text == "settings" -> Settings
            text.startsWith("playlist:") -> Playlist(text.removePrefix("playlist:"))
            text.startsWith("artist:") -> Artist(text.removePrefix("artist:"))
            text.startsWith("album:") -> Album(text.removePrefix("album:"))
            else -> null
        }
    }
}

/**
 * Which tab is showing and, per tab, the screens pushed on top of its root.
 * Like Spotify, each tab remembers its own stack, and tapping the active tab returns to its root.
 */
class NavState(
    val tab: MainTab = MainTab.Home,
    private val stacks: Map<MainTab, List<Route>> = emptyMap(),
) {
    val stack: List<Route> get() = stacks[tab].orEmpty()
    val top: Route? get() = stack.lastOrNull()
    val canPop: Boolean get() = stack.isNotEmpty()

    fun select(target: MainTab): NavState =
        if (target == tab) NavState(tab, stacks + (tab to emptyList())) else NavState(target, stacks)

    fun push(route: Route): NavState = NavState(tab, stacks + (tab to (stack + route)))

    fun pop(): NavState = NavState(tab, stacks + (tab to stack.dropLast(1)))

    /** `[currentTab, "#Home", route, route, "#Search", ...]` */
    fun encode(): List<String> = buildList {
        add(tab.name)
        for (t in MainTab.entries) {
            add("#" + t.name)
            stacks[t].orEmpty().forEach { add(it.encode()) }
        }
    }

    companion object {
        fun decode(items: List<String>): NavState {
            val tab = items.firstOrNull()?.let { name -> MainTab.entries.firstOrNull { it.name == name } }
                ?: return NavState()
            val stacks = HashMap<MainTab, MutableList<Route>>()
            var section: MainTab? = null
            for (item in items.drop(1)) {
                if (item.startsWith("#")) {
                    section = MainTab.entries.firstOrNull { it.name == item.removePrefix("#") }
                } else {
                    val route = Route.decode(item)
                    if (section != null && route != null) stacks.getOrPut(section) { ArrayList() }.add(route)
                }
            }
            return NavState(tab, stacks)
        }
    }
}
