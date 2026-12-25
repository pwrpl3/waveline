package com.example.waveline.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CancellationException
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The message is shown to the user. */
class BackupException(message: String) : Exception(message)

/** One song of a backup. A file is null when the phone already has that part. */
data class StagedTrack(val track: Track, val fileName: String, val audio: File?, val cover: File?, val lyrics: File?)

/** A backup that has been unpacked and checked, but has not changed anything yet. */
data class StagedBackup(val tracks: List<StagedTrack>, val userData: UserData)

/** [tracks] is what the library should merge; [newFiles] is what to delete if that fails. */
data class Installed(val tracks: List<Track>, val newFiles: List<File>)

/**
 * A backup is a zip: a manifest first (songs and user data), then audio, covers and cached lyrics.
 *
 * Restoring takes two steps so that a bad file changes nothing: [read] unpacks into a staging folder
 * and checks everything the manifest promises; only then does [install] move files into place.
 */
object BackupArchive {
    private const val MANIFEST = "waveline-backup.json"
    private const val FORMAT = "waveline-backup"
    private const val VERSION = 1
    private const val MAX_MANIFEST_BYTES = 32 * 1024 * 1024

    fun write(
        out: OutputStream,
        tracks: List<Track>,
        userData: UserData,
        lyricsDir: File,
        onSong: (done: Int, total: Int) -> Unit = { _, _ -> },
        checkCancelled: () -> Unit = {},
    ) {
        val songs = tracks.filter { it.file.isFile && isSafeName(it.id) }
        // Read up front: a lyrics cache can be rewritten while a long export runs.
        val lyrics = songs.mapNotNull { song ->
            File(lyricsDir, "${song.id}.json").takeIf { it.isFile }?.let { song.id to it.readBytes() }
        }.toMap()
        val covers = songs.mapNotNull { song ->
            song.coverPath?.let(::File)?.takeIf { it.isFile }?.let { song.id to it }
        }.toMap()

        val list = JSONArray()
        for (song in songs) {
            val json = song.toJson()
            json.remove("filePath")
            json.remove("coverPath")
            list.put(
                json.put("ext", song.file.extension)
                    .put("size", song.file.length())
                    .put("coverSize", covers[song.id]?.length() ?: -1L)
                    .put("hasLyrics", song.id in lyrics),
            )
        }
        val manifest = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("tracks", list)
            .put("userData", UserDataJson.encode(userData))

        ZipOutputStream(out.buffered()).use { zip ->
            zip.setLevel(Deflater.NO_COMPRESSION) // audio and pictures are compressed already
            fun entry(name: String, body: () -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                body()
                zip.closeEntry()
            }
            entry(MANIFEST) { zip.write(manifest.toString().toByteArray()) }
            songs.forEachIndexed { index, song ->
                checkCancelled()
                onSong(index + 1, songs.size)
                entry("audio/" + fileName(song.id, song.file.extension)) { copy(song.file, zip, checkCancelled) }
                covers[song.id]?.let { cover -> entry("covers/${song.id}.cover") { copy(cover, zip, checkCancelled) } }
                lyrics[song.id]?.let { bytes -> entry("lyrics/${song.id}.json") { zip.write(bytes) } }
            }
        }
    }

    private class Expected(val size: Long, val target: File?)

    /** Throws [BackupException] (or [CancellationException]); [staging] is removed again in that case. */
    fun read(
        input: InputStream,
        staging: File,
        onPhone: Map<String, Track>,
        onSong: (done: Int, total: Int) -> Unit = { _, _ -> },
        checkCancelled: () -> Unit = {},
    ): StagedBackup {
        var finished = false
        try {
            staging.deleteRecursively()
            if (!staging.mkdirs()) throw BackupException("Couldn't prepare space for the import.")

            val result = ZipInputStream(input.buffered()).use { zip ->
                if (zip.nextEntry?.name != MANIFEST) throw notABackup()
                val manifest = JSONObject(readText(zip))
                if (manifest.optString("format") != FORMAT) throw notABackup()
                if (manifest.optInt("version") > VERSION) {
                    throw BackupException("This backup was made by a newer version of Waveline.")
                }

                val expected = HashMap<String, Expected>()
                val staged = ArrayList<StagedTrack>()
                val seen = HashSet<String>()
                var needed = 0L
                var files = 0
                fun expect(name: String, size: Long, wanted: Boolean): File? {
                    val target = if (wanted) File(staging, "file${files++}") else null
                    if (target != null) needed += size.coerceAtLeast(0L)
                    expected[name] = Expected(size, target)
                    return target
                }

                val list = manifest.getJSONArray("tracks")
                for (i in 0 until list.length()) {
                    val json = list.getJSONObject(i)
                    val id = json.getString("id")
                    val ext = json.getString("ext")
                    if (!isSafeName(id) || (ext.isNotEmpty() && !isSafeName(ext))) throw damaged()
                    if (!seen.add(id)) continue
                    val name = fileName(id, ext)
                    val have = onPhone[id]
                    val track = JSONObject(json.toString()).put("filePath", name).put("coverPath", "").toTrack()
                    val coverSize = json.optLong("coverSize", -1L)
                    staged += StagedTrack(
                        track = track,
                        fileName = name,
                        audio = expect("audio/$name", json.getLong("size"), wanted = have == null),
                        cover = if (coverSize < 0) null
                        else expect("covers/$id.cover", coverSize, wanted = have?.coverPath == null),
                        lyrics = if (!json.optBoolean("hasLyrics")) null
                        else expect("lyrics/$id.json", -1L, wanted = true),
                    )
                }
                val userData = UserDataJson.decode(manifest.getJSONObject("userData"))

                val free = staging.usableSpace
                if (free in 1 until needed) {
                    throw BackupException("Not enough free space: this backup needs ${needed / 1_000_000 + 1} MB.")
                }

                var done = 0
                var entry = zip.nextEntry
                while (entry != null) {
                    checkCancelled()
                    val want = expected.remove(entry.name)
                    if (want != null) {
                        if (entry.name.startsWith("audio/")) onSong(++done, staged.size)
                        val copied = unpack(zip, want.target, checkCancelled)
                        if (want.size >= 0 && copied != want.size) throw damaged()
                    }
                    entry = zip.nextEntry
                }
                if (expected.isNotEmpty()) throw damaged() // cut short, or files were removed

                StagedBackup(staged, userData)
            }
            finished = true
            return result
        } catch (e: BackupException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: ZipException) {
            throw damaged()
        } catch (e: EOFException) {
            throw damaged()
        } catch (e: IOException) {
            throw BackupException("Couldn't unpack the backup: ${e.message ?: "read error"}")
        } catch (e: JSONException) {
            throw damaged()
        } catch (e: IllegalArgumentException) {
            throw damaged() // e.g. an entry name that isn't valid text
        } finally {
            if (!finished) staging.deleteRecursively()
        }
    }

    /** Moves the unpacked files into place. If anything fails, the files added so far are removed. */
    fun install(staged: StagedBackup, onPhone: Map<String, Track>, musicDir: File, lyricsDir: File): Installed {
        val created = ArrayList<File>()
        try {
            val tracks = staged.tracks.mapNotNull { item ->
                val id = item.track.id
                val have = onPhone[id]
                val cover = item.cover?.let { move(it, File(musicDir, "$id.cover"), created) }
                item.lyrics?.let { installLyrics(it, File(lyricsDir, "$id.json"), created) }
                when {
                    have == null -> {
                        val audio = move(requireNotNull(item.audio), File(musicDir, item.fileName), created)
                        item.track.copy(filePath = audio.absolutePath, coverPath = cover?.absolutePath)
                    }
                    cover != null -> have.copy(coverPath = cover.absolutePath)
                    else -> null
                }
            }
            return Installed(tracks, created)
        } catch (e: Exception) {
            created.forEach { it.delete() }
            throw e
        }
    }

    private fun installLyrics(source: File, target: File, created: MutableList<File>) {
        fun found(file: File) = runCatching { JSONObject(file.readText()).optString("status") == "found" }
            .getOrDefault(false)
        val missing = !target.isFile
        // The phone wins, except that real lyrics replace a remembered "none found".
        if (found(source) && (missing || !found(target))) {
            source.copyTo(target, overwrite = true)
            if (missing) created += target
        }
    }

    private fun move(from: File, to: File, created: MutableList<File>): File {
        val existed = to.isFile
        if (!from.renameTo(to)) from.copyTo(to, overwrite = true)
        if (!existed) created += to
        return to
    }

    /** Ids and extensions become file names, so they must not be able to leave their folder. */
    private fun isSafeName(name: String): Boolean =
        name.isNotEmpty() && name.length <= 200 && !name.startsWith(".") &&
            name.none { it == '/' || it == '\\' || it.code == 0 }

    private fun fileName(id: String, ext: String) = if (ext.isEmpty()) id else "$id.$ext"

    private fun notABackup() = BackupException("That file isn't a Waveline backup.")

    private fun damaged() = BackupException("This backup is damaged or incomplete. Nothing was changed.")

    private fun readText(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
            if (out.size() > MAX_MANIFEST_BYTES) throw damaged()
        }
        return out.toString("UTF-8")
    }

    private fun copy(file: File, out: OutputStream, checkCancelled: () -> Unit) {
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                checkCancelled()
                val count = input.read(buffer)
                if (count < 0) break
                out.write(buffer, 0, count)
            }
        }
    }

    /** Reads the current entry to its end (which also checks its CRC) and returns its size. */
    private fun unpack(input: InputStream, target: File?, checkCancelled: () -> Unit): Long {
        val out = target?.outputStream()
        var total = 0L
        try {
            val buffer = ByteArray(BUFFER)
            while (true) {
                checkCancelled()
                val count = input.read(buffer)
                if (count < 0) break
                out?.write(buffer, 0, count)
                total += count
            }
        } finally {
            out?.close()
        }
        return total
    }

    private const val BUFFER = 64 * 1024
}
