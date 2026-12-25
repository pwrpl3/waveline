package com.example.waveline.data

import android.content.Context
import android.media.MediaMetadataRetriever
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class DownloadException(message: String, val cancelled: Boolean = false, val code: String = "") : Exception(message)

data class ImportTrack(val title: String, val artist: String, val durationSec: Double, val url: String)

data class ImportList(val name: String, val truncated: Boolean, val tracks: List<ImportTrack>)

data class UpdateResult(val ok: Boolean, val message: String, val version: String?)

/**
 * Kotlin facade over the Python module `ytdl_bridge` (see app/src/main/python).
 *
 * Python is started lazily on a worker thread, never on the UI thread. All calls are blocking
 * Python calls wrapped in `withContext(Dispatchers.IO)`.
 */
class Downloader(private val context: Context, private val paths: AppPaths) {

    /** Called *from Python*, so it must be a public interface implemented by a public class. */
    interface Listener {
        fun onStatus(percent: Double, message: String)

        /** Asked while the transfer runs: should this one download stop? */
        fun isCancelled(): Boolean
    }

    class ProgressListener(
        private val cancelled: () -> Boolean,
        private val callback: (Float, String) -> Unit,
    ) : Listener {
        override fun isCancelled(): Boolean = cancelled()


        override fun onStatus(percent: Double, message: String) {
            val fraction = if (percent < 0) -1f else (percent / 100.0).toFloat().coerceIn(0f, 1f)
            callback(fraction, message)
        }
    }

    private val startLock = Any()
    @Volatile private var module: PyObject? = null

    /** yt-dlp format selector used for downloads and temporary listening streams. */
    @Volatile var audioFormat: String = AudioQuality.M4A.ytdlpFormat

    /** Songs fetched for listening only. Kept out of the library; emptied when playback shuts down. */
    private val listenCache = File(context.cacheDir, "listen")
    private val fetchLocks = ConcurrentHashMap<String, Any>()

    /** The last fetch failure per video, kept briefly so the player's retries don't repeat the work. */
    private val streamErrors = ConcurrentHashMap<String, Pair<Long, DownloadException>>()

    private fun bridge(): PyObject {
        module?.let { return it }
        synchronized(startLock) {
            module?.let { return it }
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(context.applicationContext))
            }
            val mod = Python.getInstance().getModule("ytdl_bridge")
            mod.callAttr("init", paths.ytdlpUpdates.absolutePath)
            module = mod
            return mod
        }
    }

    /** Starts Python and imports yt-dlp ahead of the first download. Returns the yt-dlp version. */
    suspend fun warmUp(): String = withContext(Dispatchers.IO) {
        runCatching { bridge().callAttr("version").toString() }.getOrDefault("unavailable")
    }

    /**
     * Downloads best-quality audio for [query] (search text or URL) and returns the new [Track].
     * [cancelled] is polled while it runs; it belongs to this download only.
     * Throws [DownloadException] on failure, cancellation, or timeout.
     */
    suspend fun download(query: String, cancelled: () -> Boolean, onProgress: (Float, String) -> Unit): Track =
        withContext(Dispatchers.IO) {
            val timedOut = AtomicBoolean(false)
            val raw = try {
                val mod = bridge()
                val listener = ProgressListener(cancelled, onProgress)
                coroutineScope {
                    // Watchdog: the whole download must finish within the limit, otherwise abort it.
                    val watchdog = launch {
                        delay(DOWNLOAD_TIMEOUT_MS)
                        timedOut.set(true)
                        runCatching { mod.callAttr("cancel") }
                    }
                    try {
                        mod.callAttr("download", query, paths.music.absolutePath, listener, audioFormat).toString()
                    } finally {
                        watchdog.cancel()
                    }
                }
            } catch (e: Exception) {
                throw DownloadException("Download failed: ${e.message ?: e.javaClass.simpleName}")
            }

            val json = JSONObject(raw)
            if (!json.optBoolean("ok", false)) {
                if (timedOut.get()) {
                    throw DownloadException("The download timed out. Check your connection and try again.")
                }
                throw DownloadException(
                    json.optString("error", "Download failed."),
                    cancelled = json.optBoolean("cancelled", false),
                )
            }
            buildTrack(json)
        }

    suspend fun search(query: String, limit: Int = SEARCH_LIMIT): List<OnlineSong> = withContext(Dispatchers.IO) {
        callBridge("search", query, limit).optJSONArray("results").toOnlineSongs()
    }

    /**
     * A video's audio as a temporary file, fetched first if needed. Blocking: call it from a worker
     * thread only (the player's loading thread does). Throws [DownloadException] with a readable message.
     */
    fun fetchForListening(videoId: String): File {
        val lock = fetchLocks.computeIfAbsent(videoId) { Any() }
        return synchronized(lock) { cachedAudio(videoId) ?: fetch(videoId) }
    }

    private fun fetch(videoId: String): File {
        streamErrors[videoId]?.let { (at, error) ->
            if (System.currentTimeMillis() - at < ERROR_CACHE_MS) throw error
        }
        try {
            val file = File(callBridge("fetch_audio", videoId, listenCache.absolutePath, audioFormat).getString("file"))
            file.setLastModified(System.currentTimeMillis()) // yt-dlp stamps the upload date
            streamErrors.remove(videoId)
            trimListenCache()
            return file
        } catch (e: DownloadException) {
            streamErrors[videoId] = System.currentTimeMillis() to e
            throw e
        }
    }

    private fun cachedAudio(videoId: String): File? = listenCache.listFiles()
        ?.firstOrNull { it.nameWithoutExtension == "Youtube-$videoId" && it.length() > 0 }

    private fun trimListenCache() {
        listenCache.listFiles()
            ?.filter { it.extension != "part" && it.extension != "ytdl" } // still being written
            ?.sortedByDescending { it.lastModified() }
            ?.drop(LISTEN_CACHE_SONGS)
            ?.forEach { it.delete() }
    }

    fun clearListenCache() {
        listenCache.deleteRecursively()
        streamErrors.clear()
    }

    fun listenCacheSizeBytes(): Long =
        listenCache.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun streamError(videoId: String): String? = streamErrors[videoId]?.second?.message

    /** Forgets what is cached for a video so the next attempt starts fresh. */
    fun invalidateStream(videoId: String) {
        cachedAudio(videoId)?.delete()
        streamErrors.remove(videoId)
    }

    private fun callBridge(function: String, vararg args: Any): JSONObject {
        val json = try {
            JSONObject(bridge().callAttr(function, *args).toString())
        } catch (e: Exception) {
            throw DownloadException("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
        }
        if (!json.optBoolean("ok", false)) {
            throw DownloadException(json.optString("error", "Request failed."), code = json.optString("code", ""))
        }
        return json
    }

    private fun JSONArray?.toOnlineSongs(): List<OnlineSong> {
        if (this == null) return emptyList()
        return (0 until length()).map { index ->
            val item = getJSONObject(index)
            OnlineSong(
                videoId = item.getString("video_id"),
                title = item.optString("title", "Unknown title"),
                channel = item.optString("channel", "Unknown artist"),
                songTitle = item.optString("song", "Unknown title"),
                artist = item.optString("artist", "Unknown artist"),
                lookupArtist = item.optString("lookup_artist", ""),
                durationMs = (item.optDouble("duration", 0.0) * 1000).toLong(),
                thumbnailUrl = item.optString("thumbnail", ""),
            )
        }
    }

    suspend fun readPlaylist(text: String): ImportList = withContext(Dispatchers.IO) {
        val json = importCall("read", text)
        val array = json.getJSONArray("tracks")
        val tracks = (0 until array.length()).map { i ->
            val t = array.getJSONObject(i)
            ImportTrack(t.getString("title"), t.getString("artist"), t.getDouble("duration"), t.getString("url"))
        }
        ImportList(json.getString("name"), json.getBoolean("truncated"), tracks)
    }

    suspend fun matchSong(track: ImportTrack): String = withContext(Dispatchers.IO) {
        importCall("match", track.title, track.artist, track.durationSec).getString("url")
    }

    private fun importCall(function: String, vararg args: Any): JSONObject {
        val json = try {
            bridge() // starts Python
            JSONObject(Python.getInstance().getModule("playlist_import").callAttr(function, *args).toString())
        } catch (e: Exception) {
            throw DownloadException("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
        }
        if (!json.optBoolean("ok", false)) throw DownloadException(json.optString("error", "Import failed."))
        return json
    }

    suspend fun updateYtDlp(): UpdateResult = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject(bridge().callAttr("update").toString())
            if (json.optBoolean("ok", false)) {
                UpdateResult(true, json.optString("message", "Done."), json.optString("version", ""))
            } else {
                UpdateResult(false, json.optString("error", "Update failed."), null)
            }
        } catch (e: Exception) {
            UpdateResult(false, "Update failed: ${e.message ?: e.javaClass.simpleName}", null)
        }
    }

    private fun buildTrack(json: JSONObject): Track {
        val file = File(json.getString("file"))
        var durationMs = (json.optDouble("duration", 0.0) * 1000).toLong()
        if (durationMs <= 0L) durationMs = probeDurationMs(file)
        val artist = json.optString("artist", "Unknown artist")
        return Track(
            id = json.getString("id"),
            title = json.optString("title", "Unknown title"),
            artist = artist,
            lookupArtist = json.optString("lookup_artist", artist),
            album = json.optString("album", ""),
            durationMs = durationMs,
            filePath = file.absolutePath,
            coverPath = json.optString("cover", "").takeIf { it.isNotBlank() },
            sourceUrl = json.optString("source_url", ""),
            addedAt = System.currentTimeMillis(),
            genres = json.optJSONArray("genres").toStringList(),
            tags = json.optJSONArray("tags").toStringList(),
        )
    }

    private fun probeDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private companion object {
        const val DOWNLOAD_TIMEOUT_MS = 10 * 60 * 1000L
        const val SEARCH_LIMIT = 20
        const val LISTEN_CACHE_SONGS = 8
        const val ERROR_CACHE_MS = 30 * 1000L
    }
}
