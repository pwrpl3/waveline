package com.example.waveline.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists [UserData] (playlists, likes, recent searches, listening history, lyrics timing)
 * as one small JSON file. Writes are atomic (temp file + rename) and a corrupt file is set aside instead of crashing.
 */
class UserDataStore(private val paths: AppPaths) {

    @Synchronized
    fun load(): UserData {
        val file = paths.userDataFile
        if (!file.isFile) return UserData()
        return try {
            UserDataJson.decode(JSONObject(file.readText()))
        } catch (e: Exception) {
            file.renameTo(File(file.parentFile, "userdata.corrupt.json"))
            UserData()
        }
    }

    @Synchronized
    fun save(data: UserData) {
        val file = paths.userDataFile
        val tmp = File(file.parentFile, "userdata.json.tmp")
        val text = UserDataJson.encode(data).toString()
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }
}

/** The JSON form of [UserData], shared by the store and by backups. */
internal object UserDataJson {

    fun encode(data: UserData): JSONObject = JSONObject()
        .put("version", 1)
        .put("playlists", JSONArray().also { a -> data.playlists.forEach { a.put(it.toJson()) } })
        .put("liked", JSONArray().also { a -> data.liked.forEach { a.put(it.toJson()) } })
        .put("searches", JSONArray().also { a -> data.searches.forEach { a.put(it.toJson()) } })
        .put("plays", JSONArray().also { a -> data.plays.forEach { a.put(it.toJson()) } })
        .put("lyricDelays", JSONObject().also { o -> data.lyricDelays.forEach { (id, ms) -> o.put(id, ms) } })
        .put("lyricChoices", JSONObject().also { o -> data.lyricChoices.forEach { (id, record) -> o.put(id, record) } })

    fun decode(root: JSONObject): UserData = UserData(
        playlists = root.optJSONArray("playlists").toObjectList().mapNotNull { runCatching { it.toPlaylist() }.getOrNull() },
        liked = root.optJSONArray("liked").toObjectList().mapNotNull { runCatching { it.toLiked() }.getOrNull() },
        searches = root.optJSONArray("searches").toObjectList().mapNotNull { runCatching { it.toSearch() }.getOrNull() },
        plays = root.optJSONArray("plays").toObjectList().mapNotNull { runCatching { it.toPlay() }.getOrNull() },
        lyricDelays = root.optJSONObject("lyricDelays").toDelays(),
        lyricChoices = root.optJSONObject("lyricChoices").toChoices(),
    )

    private fun JSONObject?.toChoices(): Map<String, Long> {
        if (this == null) return emptyMap()
        return names().toStringList().associateWith { optLong(it, 0L) }.filterValues { it > 0 }
    }

    private fun JSONObject?.toDelays(): Map<String, Int> {
        if (this == null) return emptyMap()
        return names().toStringList()
            .associateWith { SyncDelay.clamp(optInt(it, 0)) }
            .filterValues { it != 0 }
    }

    private fun Playlist.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("description", description)
        .put("trackIds", trackIds.toJsonArray())
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun JSONObject.toPlaylist(): Playlist = Playlist(
        id = getString("id"),
        name = optString("name", "Playlist"),
        description = optString("description", ""),
        trackIds = optJSONArray("trackIds").toStringList(),
        createdAt = optLong("createdAt", 0L),
        updatedAt = optLong("updatedAt", 0L),
    )

    private fun LikedEntry.toJson(): JSONObject = JSONObject().put("id", trackId).put("at", at)

    private fun JSONObject.toLiked(): LikedEntry = LikedEntry(trackId = getString("id"), at = optLong("at", 0L))

    private fun SearchEntry.toJson(): JSONObject {
        val json = JSONObject().put("q", query).put("at", at)
        if (trackId != null) json.put("trackId", trackId)
        return json
    }

    private fun JSONObject.toSearch(): SearchEntry = SearchEntry(
        query = optString("q", ""),
        at = optLong("at", 0L),
        trackId = optString("trackId", "").takeIf { it.isNotBlank() },
    )

    private fun PlayEntry.toJson(): JSONObject = JSONObject().put("id", trackId).put("at", at)

    private fun JSONObject.toPlay(): PlayEntry = PlayEntry(trackId = getString("id"), at = optLong("at", 0L))
}
