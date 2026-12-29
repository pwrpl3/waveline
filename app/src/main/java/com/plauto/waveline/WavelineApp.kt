package com.plauto.waveline

import android.app.Application
import com.plauto.waveline.data.AppPaths
import com.plauto.waveline.data.Downloader
import com.plauto.waveline.data.LibraryStore
import com.plauto.waveline.data.LyricsRepository
import com.plauto.waveline.data.QueueStore
import com.plauto.waveline.data.Recommender
import com.plauto.waveline.data.UserDataStore

/** Tiny hand-rolled service locator; the app is small enough that DI frameworks would be overkill. */
class WavelineApp : Application() {
    val paths: AppPaths by lazy { AppPaths(this) }
    val library: LibraryStore by lazy { LibraryStore(paths) }
    val downloader: Downloader by lazy { Downloader(this, paths) }
    val lyrics: LyricsRepository by lazy { LyricsRepository(paths) }
    val userData: UserDataStore by lazy { UserDataStore(paths) }
    val queue: QueueStore by lazy { QueueStore(this, paths.queueFile) }
    val sleepTimer = SleepTimer()
    val audioEffects = AudioEffectsController()
    val recommender: Recommender by lazy { Recommender() }
}
