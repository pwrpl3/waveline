package com.example.waveline.data

/** Where the "Next up" songs came from, shown at the top of the player. */
data class PlaySource(val kind: Kind, val id: String = "", val name: String = "") {

    enum class Kind(val key: String) {
        Playlist("playlist"), Album("album"), Artist("artist"), Liked("liked"), Songs("songs"), Search("search");

        companion object {
            fun fromKey(key: String?): Kind? = entries.firstOrNull { it.key == key }
        }
    }

    companion object {
        /**
         * The player header as (caption, title); the caption may be empty. Queued and autoplay songs
         * name themselves, the rest name the list they were started from.
         */
        fun headline(song: QueueSource?, from: PlaySource?, playlistName: (String) -> String?): Pair<String, String> =
            when {
                song == QueueSource.Auto -> "" to "Autoplay"
                song == QueueSource.User -> "" to "Queue"
                from == null -> "" to "Now playing"
                from.kind == Kind.Playlist -> "PLAYLIST" to (playlistName(from.id) ?: from.name)
                from.kind == Kind.Album -> "ALBUM" to from.name
                from.kind == Kind.Artist -> "ARTIST" to from.name
                from.kind == Kind.Liked -> "" to "Liked Songs"
                from.kind == Kind.Songs -> "" to "Songs"
                else -> "" to "Search"
            }
    }
}
