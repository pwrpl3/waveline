package com.plauto.waveline.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Persists the list of downloaded tracks in a small JSON file (atomic writes, corruption-tolerant). */
class LibraryStore(private val paths: AppPaths) {

    @Synchronized
    fun load(): List<Track> {
        val file = paths.libraryFile
        if (!file.isFile) return emptyList()
        return try {
            val array = JSONArray(file.readText())
            (0 until array.length())
                .mapNotNull { runCatching { array.getJSONObject(it).toTrack() }.getOrNull() }
                .filter { File(it.filePath).isFile } // drop entries whose audio file was deleted
                .sortedBy { it.addedAt }
        } catch (e: Exception) {
            file.renameTo(File(file.parentFile, "library.corrupt.json"))
            emptyList()
        }
    }

    @Synchronized
    fun upsert(track: Track): List<Track> {
        val current = load()
        val old = current.firstOrNull { it.id == track.id }
        val next = if (old != null && old.edited) {
            // Downloading a song again must not undo what the user typed for it.
            track.copy(
                title = old.title,
                artist = old.artist,
                lookupArtist = old.lookupArtist,
                album = old.album,
                coverPath = old.coverPath?.takeIf { File(it).isFile } ?: track.coverPath,
                addedAt = old.addedAt,
                edited = true,
            )
        } else {
            track
        }
        val list = current.filterNot { it.id == track.id } + next
        write(list)
        if (old != null && old.filePath != next.filePath) {
            runCatching { File(old.filePath).delete() }
        }
        return list.sortedBy { it.addedAt }
    }

    /** Replaces a song's entry with [track], which has the same id. */
    @Synchronized
    fun update(track: Track): List<Track> {
        val list = load().map { if (it.id == track.id) track else it }
        write(list)
        return list
    }

    @Synchronized
    fun remove(id: String): List<Track> {
        val list = load().filterNot { it.id == id }
        write(list)
        return list
    }

    /** Adds songs that aren't here yet and fills in missing covers. What is already here stays. */
    @Synchronized
    fun merge(incoming: List<Track>): List<Track> {
        val byId = LinkedHashMap<String, Track>()
        load().forEach { byId[it.id] = it }
        for (track in incoming) {
            val have = byId[track.id]
            if (have == null) byId[track.id] = track
            else if (have.coverPath == null) byId[track.id] = have.copy(coverPath = track.coverPath)
        }
        val list = byId.values.sortedBy { it.addedAt }
        write(list)
        return list
    }

    private fun write(list: List<Track>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        val tmp = File(paths.libraryFile.parentFile, "library.json.tmp")
        tmp.writeText(array.toString())
        if (!tmp.renameTo(paths.libraryFile)) {
            paths.libraryFile.writeText(array.toString())
            tmp.delete()
        }
    }
}

internal fun Track.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("title", title)
    .put("artist", artist)
    .put("lookupArtist", lookupArtist)
    .put("album", album)
    .put("durationMs", durationMs)
    .put("filePath", filePath)
    .put("coverPath", coverPath ?: "")
    .put("sourceUrl", sourceUrl)
    .put("addedAt", addedAt)
    .put("genres", genres.toJsonArray())
    .put("tags", tags.toJsonArray())
    .put("edited", edited)

internal fun JSONObject.toTrack(): Track = Track(
    id = getString("id"),
    title = optString("title", "Unknown title"),
    artist = optString("artist", "Unknown artist"),
    lookupArtist = optString("lookupArtist", optString("artist", "")),
    album = optString("album", ""),
    durationMs = optLong("durationMs", 0L),
    filePath = getString("filePath"),
    coverPath = optString("coverPath", "").takeIf { it.isNotBlank() && File(it).isFile },
    sourceUrl = optString("sourceUrl", ""),
    addedAt = optLong("addedAt", 0L),
    // Absent in libraries saved by older versions of the app.
    genres = optJSONArray("genres").toStringList(),
    tags = optJSONArray("tags").toStringList(),
    edited = optBoolean("edited", false),
)
