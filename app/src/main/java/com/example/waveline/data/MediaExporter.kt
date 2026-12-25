package com.example.waveline.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

/** Copies a downloaded track into the shared Music/Waveline folder via MediaStore (no permission needed). */
object MediaExporter {

    fun exportToMusic(context: Context, track: Track): Uri {
        val source = File(track.filePath)
        if (!source.isFile) throw IOException("The audio file is missing.")

        val ext = source.extension.lowercase()
        val mime = when (ext) {
            "m4a", "mp4", "aac" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "webm" -> "audio/webm"
            "wav" -> "audio/x-wav"
            else -> "audio/mpeg"
        }
        val safeName = "${track.artist} - ${track.title}".replace(Regex("""[\\/:*?"<>|]"""), "_").take(120)

        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$safeName.$ext")
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.TITLE, track.title)
            put(MediaStore.Audio.Media.ARTIST, track.artist)
            if (track.album.isNotBlank()) put(MediaStore.Audio.Media.ALBUM, track.album)
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Waveline")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("Couldn't create the file in Music.")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: throw IOException("Couldn't open the destination file.")
            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) } // don't leave a half-written pending row
            throw if (e is IOException) e else IOException(e.message ?: "Export failed.", e)
        }
    }
}
