package com.example.waveline.data

/**
 * What makes two songs "similar" for the auto-built queue: genre (plus the wider genre family),
 * mood and production style. All of it is derived from the metadata the downloader stores, so it
 * works offline and never needs an audio-analysis service.
 */
data class TrackTraits(
    /** Canonical genres, e.g. "hip-hop", "lo-fi". */
    val genres: Set<String>,
    /** Wider groups the genres belong to, so "house" and "techno" are still related ("electronic"). */
    val families: Set<String>,
    /** "chill", "energetic", "happy", "sad", "romantic", "dark", "party", "focus". */
    val moods: Set<String>,
    /** How the recording is made: "acoustic", "live", "remix", "instrumental", ... */
    val styles: Set<String>,
) {
    /** Everything worth showing on a browse tile or matching in search. */
    val labels: List<String> get() = (genres + moods + styles).toList()

    companion object {
        val EMPTY = TrackTraits(emptySet(), emptySet(), emptySet(), emptySet())
    }
}

object TraitExtractor {

    private class GenreDef(val name: String, val family: String, aliases: List<String>) {
        /** Space-padded, folded phrases, so "house" matches the word but not "warehouse". */
        val phrases: List<String> =
            (aliases + name).map { TextFold.fold(it) }.filter { it.isNotEmpty() }.distinct().map { " $it " }
    }

    private class LexiconEntry(val label: String, words: List<String>) {
        val phrases: List<String> =
            words.map { TextFold.fold(it) }.filter { it.isNotEmpty() }.distinct().map { " $it " }
    }

    private val genreDefs = listOf(
        GenreDef("pop", "pop", listOf("pop music", "dance pop", "electropop", "teen pop", "art pop")),
        GenreDef("synth-pop", "pop", listOf("synthpop", "synth pop")),
        GenreDef("k-pop", "pop", listOf("kpop", "k pop")),
        GenreDef("j-pop", "pop", listOf("jpop", "j pop")),
        GenreDef("indie pop", "pop", listOf("bedroom pop", "dream pop")),
        GenreDef("rock", "rock", listOf("rock music", "classic rock", "hard rock", "soft rock", "psychedelic rock")),
        GenreDef("alternative", "rock", listOf("alternative rock", "alt rock", "alt")),
        GenreDef("indie", "rock", listOf("indie rock", "indie folk")),
        GenreDef("punk", "rock", listOf("punk rock", "pop punk", "post punk", "hardcore")),
        GenreDef("grunge", "rock", emptyList()),
        GenreDef("metal", "metal", listOf("heavy metal", "death metal", "black metal", "thrash metal", "metalcore", "nu metal")),
        GenreDef("hip-hop", "hip-hop", listOf("hip hop", "hiphop", "rap", "hip-hop/rap", "boom bap")),
        GenreDef("trap", "hip-hop", listOf("drill", "phonk", "cloud rap")),
        GenreDef("r&b", "r&b", listOf("rnb", "r and b", "rhythm and blues", "soul", "neo soul", "contemporary r&b")),
        GenreDef("funk", "r&b", listOf("disco", "funky")),
        GenreDef("electronic", "electronic", listOf("electronica", "edm", "electro", "dance", "electronic dance music")),
        GenreDef("house", "electronic", listOf("deep house", "tech house", "progressive house", "future house")),
        GenreDef("techno", "electronic", listOf("minimal techno", "hard techno")),
        GenreDef("trance", "electronic", listOf("psytrance", "progressive trance")),
        GenreDef("dubstep", "electronic", listOf("drum and bass", "dnb", "drum n bass", "bass music", "riddim")),
        GenreDef("synthwave", "electronic", listOf("retrowave", "vaporwave", "outrun", "futuresynth")),
        GenreDef("ambient", "chill", listOf("drone", "soundscape", "new age")),
        GenreDef("lo-fi", "chill", listOf("lofi", "lo fi", "chillhop", "lofi hip hop")),
        GenreDef("chillout", "chill", listOf("chill out", "downtempo", "trip hop", "lounge")),
        GenreDef("jazz", "jazz", listOf("smooth jazz", "bebop", "swing", "jazz fusion", "bossa nova")),
        GenreDef("blues", "blues", listOf("blues rock", "delta blues")),
        GenreDef("classical", "classical", listOf("baroque", "symphony", "opera", "chamber music", "neoclassical", "piano solo")),
        GenreDef("soundtrack", "classical", listOf("ost", "film score", "movie score", "game soundtrack", "score")),
        GenreDef("folk", "folk", listOf("singer songwriter", "singer-songwriter", "acoustic folk")),
        GenreDef("country", "folk", listOf("bluegrass", "americana", "country music")),
        GenreDef("latin", "latin", listOf("reggaeton", "salsa", "bachata", "cumbia", "latin pop", "latino")),
        GenreDef("reggae", "reggae", listOf("dancehall", "ska", "dub")),
        GenreDef("afrobeats", "world", listOf("afrobeat", "amapiano", "afropop")),
        GenreDef("world", "world", listOf("world music", "arabesk", "bollywood", "turkish folk")),
        GenreDef("gospel", "gospel", listOf("worship", "christian")),
    )

    private val moodLexicon = listOf(
        LexiconEntry("chill", listOf("chill", "chillout", "relax", "relaxing", "calm", "mellow", "peaceful", "cozy", "sleep", "study", "lofi", "lo fi", "ambient", "rain")),
        LexiconEntry("energetic", listOf("energy", "energetic", "workout", "gym", "hype", "pump", "running", "intense", "banger", "adrenaline", "rage")),
        LexiconEntry("happy", listOf("happy", "joy", "sunshine", "sunny", "smile", "feel good", "good vibes", "summer", "celebrate", "fun")),
        LexiconEntry("sad", listOf("sad", "cry", "crying", "tears", "heartbreak", "heartbroken", "broken", "lonely", "alone", "miss you", "goodbye", "melancholy", "hurt", "pain")),
        LexiconEntry("romantic", listOf("love", "romantic", "romance", "kiss", "valentine", "lover", "forever")),
        LexiconEntry("dark", listOf("dark", "midnight", "shadow", "shadows", "ghost", "horror", "evil", "devil", "haunted", "nightmare")),
        LexiconEntry("party", listOf("party", "club", "dance floor", "dancefloor", "turn up", "festival", "party anthem")),
        LexiconEntry("focus", listOf("focus", "concentration", "deep work", "productivity")),
    )

    private val styleLexicon = listOf(
        LexiconEntry("acoustic", listOf("acoustic", "unplugged", "stripped")),
        LexiconEntry("live", listOf("live at", "live from", "live in", "live session", "live version", "live performance", "concert")),
        LexiconEntry("remix", listOf("remix", "remixed", "rmx", "bootleg")),
        LexiconEntry("instrumental", listOf("instrumental", "karaoke", "backing track", "no vocals")),
        LexiconEntry("cover", listOf("cover", "covered by", "tribute")),
        LexiconEntry("slowed", listOf("slowed", "slowed reverb", "slow reverb", "slowed down")),
        LexiconEntry("nightcore", listOf("nightcore", "sped up", "speed up", "spedup")),
        LexiconEntry("orchestral", listOf("orchestral", "orchestra", "symphonic", "string quartet")),
        LexiconEntry("piano", listOf("piano", "piano version")),
        LexiconEntry("8d", listOf("8d", "8d audio")),
    )

    /** Genres that imply a mood even when the title says nothing about it. */
    private val genreMoods = mapOf(
        "lo-fi" to "chill",
        "ambient" to "chill",
        "chillout" to "chill",
        "reggae" to "chill",
        "metal" to "energetic",
        "punk" to "energetic",
        "dubstep" to "energetic",
        "techno" to "energetic",
        "trance" to "energetic",
        "blues" to "sad",
    )

    /** Marks the boundary between fields/tags so a phrase can never match across two of them. */
    private const val BOUNDARY = " \u0000 "

    private fun padded(parts: List<String>): String =
        " " + parts.map { TextFold.fold(it) }.filter { it.isNotEmpty() }.joinToString(BOUNDARY) + " "

    fun extract(track: Track): TrackTraits {
        val genres = LinkedHashSet<String>()
        val families = LinkedHashSet<String>()

        // Structured genre labels are trusted: an unknown label ("bossa nova") is kept as its own genre.
        for (label in track.genres) {
            val folded = TextFold.fold(label)
            if (folded.isEmpty()) continue
            val text = " $folded "
            var known = false
            for (def in genreDefs) {
                if (def.phrases.any { text.contains(it) }) {
                    genres += def.name
                    families += def.family
                    known = true
                }
            }
            if (!known) genres += folded
        }

        // Tags are noisy (artist names, "official video"): only recognised genre words count.
        val tagText = padded(track.tags)
        for (def in genreDefs) {
            if (def.phrases.any { tagText.contains(it) }) {
                genres += def.name
                families += def.family
            }
        }

        val moodText = padded(listOf(track.title, track.album) + track.tags + track.genres)
        val moods = LinkedHashSet<String>()
        for (entry in moodLexicon) {
            if (entry.phrases.any { moodText.contains(it) }) moods += entry.label
        }
        for (genre in genres) genreMoods[genre]?.let { moods += it }

        val styles = LinkedHashSet<String>()
        for (entry in styleLexicon) {
            if (entry.phrases.any { moodText.contains(it) }) styles += entry.label
        }

        return TrackTraits(genres, families, moods, styles)
    }
}
