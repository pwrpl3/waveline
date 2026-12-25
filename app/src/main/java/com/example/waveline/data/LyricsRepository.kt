package com.example.waveline.data

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.roundToInt

/** One LRCLIB record the user can pick. */
data class LyricsMatch(
    val id: Long,
    val title: String,
    val artist: String,
    val durationSec: Double,
    val synced: String?,
    val plain: String?,
    val instrumental: Boolean,
)

sealed interface LyricsResult {
    data class Found(val lyrics: Lyrics) : LyricsResult
    data object NotFound : LyricsResult
    data class Failed(val message: String) : LyricsResult
}

/**
 * Looks lyrics up on LRCLIB (https://lrclib.net, free, no API key) and caches the answer on disk.
 *
 * Order of attempts, stopping as soon as a *synced* match is found:
 *   1. GET /api/get          exact signature (title + artist + album + duration)
 *   2. GET /api/search       by track_name + artist_name
 *   3. GET /api/search?q=    free-text "artist title"
 * Time-synced lyrics are only accepted when the candidate's duration is within a few seconds of the
 * downloaded file, otherwise the timestamps would drift. Plain lyrics are the fallback.
 */
class LyricsRepository(private val paths: AppPaths) {

    /** [chosenId] is the record the user picked for this song; without one the best match is looked up. */
    suspend fun get(track: Track, forceRefresh: Boolean = false, chosenId: Long? = null): LyricsResult =
        withContext(Dispatchers.IO) {
            val cacheFile = cacheFile(track.id)
            if (chosenId != null) return@withContext chosen(cacheFile, chosenId, forceRefresh)
            if (!forceRefresh) readCache(cacheFile)?.let { return@withContext it }

            val result = try {
                fetch(track)
            } catch (e: Exception) {
                LyricsResult.Failed("Couldn't reach the lyrics service. Check your connection.")
            }
            when (result) {
                is LyricsResult.Found -> writeCache(cacheFile, result.lyrics)
                is LyricsResult.NotFound -> writeNegativeCache(cacheFile)
                is LyricsResult.Failed -> Unit // never cache network failures
            }
            result
        }

    /** The picked record: from the cache, or downloaded again when asked or missing. */
    private fun chosen(cacheFile: File, id: Long, forceRefresh: Boolean): LyricsResult {
        val cached = readCache(cacheFile)
        val isChosen = runCatching { JSONObject(cacheFile.readText()).optLong("lrclibId") == id }.getOrDefault(false)
        if (!forceRefresh && isChosen && cached != null) return cached
        val fetched = runCatching {
            httpGet("$BASE/api/get/$id")?.let { toMatch(JSONObject(it)) }
        }.getOrNull()
        if (fetched != null) {
            val lyrics = toLyrics(fetched)
            writeCache(cacheFile, lyrics, id)
            return LyricsResult.Found(lyrics)
        }
        // Offline, or the record is gone: whatever is stored is better than nothing.
        return cached ?: LyricsResult.Failed("Couldn't load the lyrics you picked. Check your connection.")
    }

    // --------------------------------------------------------------------------------------
    // Picking lyrics by hand
    // --------------------------------------------------------------------------------------

    /** Records that could be this song: synced first, then closest in length. Null if LRCLIB is unreachable. */
    suspend fun search(track: Track): List<LyricsMatch>? = withContext(Dispatchers.IO) {
        val artists = artistsOf(track)
        val urls = artists.map { "$BASE/api/search?track_name=${enc(track.title)}&artist_name=${enc(it)}" } +
            "$BASE/api/search?q=${enc((artists.firstOrNull().orEmpty() + " " + track.title).trim())}"
        var reached = false
        val found = LinkedHashMap<Long, LyricsMatch>()
        for (url in urls) {
            runCatching {
                val body = httpGet(url)
                reached = true
                if (body != null) forEachObject(JSONArray(body)) { json ->
                    toMatch(json)?.let { found.getOrPut(it.id) { it } }
                }
            }
        }
        val length = track.durationMs / 1000.0
        if (!reached) null
        else found.values.sortedWith(
            compareBy<LyricsMatch> { it.synced == null }.thenBy { abs(it.durationSec - length) },
        )
    }

    /** Stores [match] as this song's lyrics and returns them. */
    suspend fun choose(trackId: String, match: LyricsMatch): Lyrics = withContext(Dispatchers.IO) {
        toLyrics(match).also { writeCache(cacheFile(trackId), it, match.id) }
    }

    /** Drops the cached answer, so the next look-up starts over. */
    suspend fun forget(trackId: String) {
        withContext(Dispatchers.IO) { cacheFile(trackId).delete() }
    }

    /** Drops a remembered "no lyrics found". Blocking. */
    fun forgetMissing(trackId: String) {
        val file = cacheFile(trackId)
        val none = runCatching { JSONObject(file.readText()).optString("status") == "none" }.getOrDefault(false)
        if (none) file.delete()
    }

    private fun cacheFile(trackId: String) = File(paths.lyrics, "$trackId.json")

    private fun toMatch(json: JSONObject): LyricsMatch? {
        val id = json.optLong("id", 0L)
        val synced = json.str("syncedLyrics")
        val plain = json.str("plainLyrics")
        val instrumental = json.optBoolean("instrumental", false)
        if (id <= 0 || (synced == null && plain == null && !instrumental)) return null
        return LyricsMatch(
            id = id,
            title = json.str("trackName") ?: json.str("name") ?: "Unknown title",
            artist = json.str("artistName") ?: "Unknown artist",
            durationSec = json.optDouble("duration", 0.0),
            synced = synced,
            plain = plain,
            instrumental = instrumental,
        )
    }

    private fun toLyrics(match: LyricsMatch): Lyrics {
        val synced = match.synced?.let { LrcParser.parse(it) }.orEmpty()
        val plain = match.plain ?: synced.takeIf { it.isNotEmpty() }?.joinToString("\n") { it.text }
        return Lyrics(synced, plain, instrumental = synced.isEmpty() && plain == null && match.instrumental)
    }

    private fun artistsOf(track: Track): List<String> = listOf(track.artist, track.lookupArtist)
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("Unknown", ignoreCase = true) }
        .distinct()

    // --------------------------------------------------------------------------------------
    // Network
    // --------------------------------------------------------------------------------------

    private class Candidate(val synced: String?, val plain: String?, val diffSec: Double)

    private fun fetch(track: Track): LyricsResult {
        val deadline = SystemClock.elapsedRealtime() + TOTAL_BUDGET_MS
        val durationSec = track.durationMs / 1000.0
        val artists = artistsOf(track)

        var bestSynced: Candidate? = null
        var bestPlain: Candidate? = null
        var instrumental = false
        var gotAnyResponse = false

        fun consider(json: JSONObject, exact: Boolean) {
            val synced = json.str("syncedLyrics")
            val plain = json.str("plainLyrics")
            if (exact && json.optBoolean("instrumental", false)) instrumental = true
            val candidateDuration = json.optDouble("duration", Double.NaN)
            val diff = if (candidateDuration.isNaN() || durationSec <= 0) 0.0 else abs(candidateDuration - durationSec)
            val currentSynced = bestSynced
            if (synced != null && diff <= SYNC_TOLERANCE_SEC && (currentSynced == null || diff < currentSynced.diffSec)) {
                bestSynced = Candidate(synced, plain, diff)
            }
            val currentPlain = bestPlain
            if (plain != null && diff <= PLAIN_TOLERANCE_SEC && (currentPlain == null || diff < currentPlain.diffSec)) {
                bestPlain = Candidate(null, plain, diff)
            }
        }

        /** One request; a failure just means "try the next strategy", never aborts the whole lookup. */
        fun request(url: String, onBody: (String) -> Unit) {
            if (SystemClock.elapsedRealtime() >= deadline) return
            try {
                val body = httpGet(url)
                gotAnyResponse = true // the server answered (even if "not found")
                if (body != null) onBody(body)
            } catch (e: Exception) {
                // network error / bad JSON / HTTP 5xx: fall through to the next strategy
            }
        }

        // 1) exact signature lookup
        for (artist in artists) {
            if (bestSynced != null) break
            val url = buildString {
                append("$BASE/api/get?track_name=${enc(track.title)}&artist_name=${enc(artist)}")
                if (track.album.isNotBlank()) append("&album_name=${enc(track.album)}")
                if (durationSec > 0) append("&duration=${durationSec.roundToInt()}")
            }
            request(url) { consider(JSONObject(it), exact = true) }
        }

        // 2) structured search
        for (artist in artists) {
            if (bestSynced != null) break
            request("$BASE/api/search?track_name=${enc(track.title)}&artist_name=${enc(artist)}") { body ->
                forEachObject(JSONArray(body)) { consider(it, exact = false) }
            }
        }

        // 3) free-text search
        if (bestSynced == null) {
            val q = (artists.firstOrNull().orEmpty() + " " + track.title).trim()
            request("$BASE/api/search?q=${enc(q)}") { body ->
                forEachObject(JSONArray(body)) { consider(it, exact = false) }
            }
        }

        val syncedCandidate = bestSynced
        val synced = syncedCandidate?.synced?.let { LrcParser.parse(it) }.orEmpty()
        val plain = syncedCandidate?.plain ?: bestPlain?.plain
        return when {
            synced.isNotEmpty() ->
                LyricsResult.Found(Lyrics(synced, plain ?: synced.joinToString("\n") { it.text }))
            plain != null -> LyricsResult.Found(Lyrics(emptyList(), plain))
            instrumental -> LyricsResult.Found(Lyrics(emptyList(), null, instrumental = true))
            gotAnyResponse -> LyricsResult.NotFound
            else -> LyricsResult.Failed("Couldn't reach the lyrics service. Check your connection.")
        }
    }

    /** Returns the body on HTTP 200, null on 400/404 ("no such track"), throws on anything else. */
    private fun httpGet(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.requestMethod = "GET"
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        try {
            return when (val code = conn.responseCode) {
                200 -> conn.inputStream.bufferedReader().use { it.readText() }
                400, 404 -> null
                else -> throw IOException("HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun forEachObject(array: JSONArray, block: (JSONObject) -> Unit) {
        for (i in 0 until array.length()) array.optJSONObject(i)?.let(block)
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** org.json returns the string "null" for JSON nulls on Android; treat null/blank as absent. */
    private fun JSONObject.str(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }

    // --------------------------------------------------------------------------------------
    // Cache
    // --------------------------------------------------------------------------------------

    private fun readCache(file: File): LyricsResult? {
        if (!file.isFile) return null
        return try {
            val json = JSONObject(file.readText())
            val age = System.currentTimeMillis() - json.optLong("fetchedAt", 0L)
            when (json.optString("status")) {
                "found" -> {
                    val synced = LrcParser.parse(json.optString("synced", ""))
                    val plain = json.str("plain")
                    val instrumental = json.optBoolean("instrumental", false)
                    if (synced.isEmpty() && plain == null && !instrumental) null
                    else LyricsResult.Found(Lyrics(synced, plain, instrumental))
                }
                "none" -> if (age < NEGATIVE_CACHE_MS) LyricsResult.NotFound else null
                else -> null
            }
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    private fun writeCache(file: File, lyrics: Lyrics, chosenId: Long? = null) {
        runCatching {
            // Re-serialise synced lines as LRC so the cache is human-readable and re-parsable.
            val lrc = lyrics.synced.joinToString("\n") { "[${stamp(it.timeMs)}]${it.text}" }
            val json = JSONObject()
                .put("status", "found")
                .put("source", "lrclib")
                .put("synced", lrc)
                .put("plain", lyrics.plain ?: JSONObject.NULL)
                .put("instrumental", lyrics.instrumental)
                .put("fetchedAt", System.currentTimeMillis())
            if (chosenId != null) json.put("lrclibId", chosenId)
            file.writeText(json.toString())
        }
    }

    private fun writeNegativeCache(file: File) {
        runCatching {
            file.writeText(
                JSONObject().put("status", "none").put("fetchedAt", System.currentTimeMillis()).toString(),
            )
        }
    }

    private fun stamp(ms: Long): String {
        val minutes = ms / 60_000
        val seconds = (ms / 1000) % 60
        val hundredths = (ms % 1000) / 10
        return "%02d:%02d.%02d".format(java.util.Locale.ROOT, minutes, seconds, hundredths)
    }

    private companion object {
        const val BASE = "https://lrclib.net"
        const val USER_AGENT = "Waveline/1.0 (Android lyrics player)"
        const val CONNECT_TIMEOUT_MS = 8_000
        const val READ_TIMEOUT_MS = 12_000
        const val TOTAL_BUDGET_MS = 35_000L
        const val SYNC_TOLERANCE_SEC = 4.0
        const val PLAIN_TOLERANCE_SEC = 12.0
        const val NEGATIVE_CACHE_MS = 6 * 60 * 60 * 1000L
    }
}
