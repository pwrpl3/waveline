package com.example.waveline

import android.app.Application
import com.example.waveline.data.AppPaths
import com.example.waveline.data.Downloader
import com.example.waveline.data.LibraryStore
import com.example.waveline.data.LyricsRepository
import com.example.waveline.data.QueueStore
import com.example.waveline.data.Recommender
import com.example.waveline.data.UserDataStore

/** Tiny hand-rolled service locator; the app is small enough that DI frameworks would be overkill. */
class WavelineApp : Application() {
    val paths: AppPaths by lazy { AppPaths(this) }
    val library: LibraryStore by lazy { LibraryStore(paths) }
    val downloader: Downloader by lazy { Downloader(this, paths) }
    val lyrics: LyricsRepository by lazy { LyricsRepository(paths) }
    val userData: UserDataStore by lazy { UserDataStore(paths) }
    val queue: QueueStore by lazy { QueueStore(this, paths.queueFile) }
    val sleepTimer = SleepTimer()
    val recommender: Recommender by lazy { Recommender() }
}
