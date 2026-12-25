package com.example.waveline.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Keeps the player queue across restarts. The list goes to a JSON file (written off the main thread,
 * only when it changes); the playback position is small and frequent, so it goes to preferences.
 */
class QueueStore(context: Context, private val file: File) {

    private val prefs = context.getSharedPreferences("playback", Context.MODE_PRIVATE)
    private val disk = Executors.newSingleThreadExecutor()

    fun saveItems(items: List<SavedItem>) {
        disk.execute { runCatching { write(items) } }
    }

    /** [now] writes before returning, for when the process may be about to go away. */
    fun savePlace(place: SavedPlace, now: Boolean = false) {
        val edit = prefs.edit()
            .putInt("index", place.index)
            .putString("track", place.trackId)
            .putLong("position", place.positionMs)
            .putInt("repeat", place.repeatMode)
        if (now) edit.commit() else edit.apply()
    }

    fun saveMeta(meta: SavedMeta) {
        prefs.edit()
            .putString("unshuffled", meta.preShuffleOrder.toJsonArray().toString())
            .putBoolean("autoplayPaused", meta.autoplayPaused)
            .putString("seed", meta.autoplaySeedId)
            .putString("fromKind", meta.source?.kind?.key)
            .putString("fromId", meta.source?.id)
            .putString("fromName", meta.source?.name)
            .apply()
    }

    /** Blocking. Waits for writes already under way, then reads. Null if nothing usable was saved. */
    fun load(): SavedQueue? = runCatching { disk.submit(Callable { read() }).get() }.getOrNull()

    private fun read(): SavedQueue? {
        if (!file.isFile) return null
        val items = JSONObject(file.readText()).optJSONArray("items").toObjectList().mapNotNull { json ->
            val id = json.optString("id", "")
            if (id.isEmpty()) return@mapNotNull null
            val stream = json.optJSONObject("stream")?.let {
                SavedStream(
                    title = it.optString("title", ""),
                    artist = it.optString("artist", ""),
                    lookupArtist = it.optString("lookupArtist", ""),
                    durationMs = it.optLong("durationMs", 0L),
                    coverUrl = it.optString("cover", "").takeIf { url -> url.isNotBlank() },
                )
            }
            SavedItem(id, QueueSource.fromKey(json.optString("source", "")), stream)
        }
        if (items.isEmpty()) return null
        val unshuffled = prefs.getString("unshuffled", null)
            ?.let { runCatching { JSONArray(it).toStringList() }.getOrNull() }.orEmpty()
        return SavedQueue(
            items,
            SavedPlace(
                index = prefs.getInt("index", 0),
                trackId = prefs.getString("track", null),
                positionMs = prefs.getLong("position", 0L),
                repeatMode = prefs.getInt("repeat", 0),
            ),
            SavedMeta(
                unshuffled,
                prefs.getBoolean("autoplayPaused", false),
                prefs.getString("seed", null),
                PlaySource.Kind.fromKey(prefs.getString("fromKind", null))?.let {
                    PlaySource(it, prefs.getString("fromId", null).orEmpty(), prefs.getString("fromName", null).orEmpty())
                },
            ),
        )
    }

    private fun write(items: List<SavedItem>) {
        val array = JSONArray()
        for (item in items) {
            val json = JSONObject().put("id", item.trackId).put("source", item.source.key)
            item.stream?.let {
                json.put(
                    "stream",
                    JSONObject()
                        .put("title", it.title)
                        .put("artist", it.artist)
                        .put("lookupArtist", it.lookupArtist)
                        .put("durationMs", it.durationMs)
                        .put("cover", it.coverUrl.orEmpty()),
                )
            }
            array.put(json)
        }
        val text = JSONObject().put("items", array).toString()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }
}
