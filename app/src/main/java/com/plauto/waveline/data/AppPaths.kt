package com.plauto.waveline.data

import android.content.Context
import android.os.Environment
import java.io.File

/** All on-disk locations used by the app. Everything lives in app-specific storage (no permission needed). */
class AppPaths(context: Context) {
    /** Downloaded audio + cover art. Falls back to internal storage if external is unavailable. */
    val music: File =
        (context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: File(context.filesDir, "music"))
            .also { it.mkdirs() }

    /** Cached LRCLIB responses, one JSON file per track. */
    val lyrics: File = File(context.filesDir, "lyrics").also { it.mkdirs() }

    /** Cached waveform peaks, one small binary file per track. */
    val waveforms: File = File(context.filesDir, "waveforms").also { it.mkdirs() }

    /** Where hot-swapped yt-dlp releases are unpacked (see ytdl_bridge.update). */
    val ytdlpUpdates: File = File(context.filesDir, "ytdlp_updates").also { it.mkdirs() }

    /** Where downloaded Waveline release APKs are staged before launching the system installer. */
    val appUpdates: File = File(context.cacheDir, "updates").also { it.mkdirs() }

    val libraryFile: File = File(context.filesDir, "library.json")

    /** The player queue, restored on the next launch. */
    val queueFile: File = File(context.filesDir, "queue.json")

    /** Playlists, likes, recent searches and listening history. */
    val userDataFile: File = File(context.filesDir, "userdata.json")
}
