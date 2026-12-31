package com.plauto.waveline.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.plauto.waveline.BuildConfig
import com.plauto.waveline.PlaybackService
import com.plauto.waveline.QueueExtras
import com.plauto.waveline.SleepState
import com.plauto.waveline.StreamResolver
import com.plauto.waveline.WavelineApp
import com.plauto.waveline.data.AccentColor
import com.plauto.waveline.data.AppFont
import com.plauto.waveline.data.AppLanguage
import com.plauto.waveline.data.AppRelease
import com.plauto.waveline.data.AppSettings
import com.plauto.waveline.data.AppUpdater
import com.plauto.waveline.data.AudioQuality
import com.plauto.waveline.data.BackgroundTheme
import com.plauto.waveline.data.BackupArchive
import com.plauto.waveline.data.BackupException
import com.plauto.waveline.data.EqPreset
import com.plauto.waveline.data.EqualizerSettings
import com.plauto.waveline.data.LyricsAlign
import com.plauto.waveline.data.StorageStats
import com.plauto.waveline.data.DownloadException
import com.plauto.waveline.data.DownloadItem
import com.plauto.waveline.data.DownloadList
import com.plauto.waveline.data.DownloadState
import com.plauto.waveline.data.ImportTrack
import com.plauto.waveline.data.LyricsMatch
import com.plauto.waveline.data.LyricsResult
import com.plauto.waveline.data.LyricsState
import com.plauto.waveline.data.MediaExporter
import com.plauto.waveline.data.OnlineSong
import com.plauto.waveline.data.PlaySource
import com.plauto.waveline.data.QueuePlanner
import com.plauto.waveline.data.QueueRestore
import com.plauto.waveline.data.SavedMeta
import com.plauto.waveline.data.SavedQueue
import com.plauto.waveline.data.SavedStream
import com.plauto.waveline.data.QueueSource
import com.plauto.waveline.data.Planned
import com.plauto.waveline.data.SearchEntry
import com.plauto.waveline.data.SyncDelay
import com.plauto.waveline.data.Track
import com.plauto.waveline.data.UserData
import com.plauto.waveline.data.WaveformExtractor
import com.plauto.waveline.data.decodePicture
import com.plauto.waveline.data.primaryArtist
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

data class ImportUi(
    val name: String = "",
    val tracks: List<ImportTrack> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null,
)

data class YtDlpUi(
    val version: String? = null,
    val updating: Boolean = false,
    val message: String? = null,
)

/** A YouTube search. [query] is what the shown state belongs to. */
data class OnlineSearchUi(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<OnlineSong> = emptyList(),
    val error: String? = null,
)

/** What the button of a snackbar does. */
sealed interface SnackAction {
    data class Play(val trackId: String) : SnackAction
    data class UndoDelay(val trackId: String, val previousMs: Int) : SnackAction
}

data class UiMessage(val text: String, val actionLabel: String? = null, val action: SnackAction? = null)

/** The "Choose lyrics" sheet. [track] is the song it was opened for, even if playback moves on. */
data class LyricsPickerUi(
    val track: Track,
    val loading: Boolean = true,
    val matches: List<LyricsMatch> = emptyList(),
    val error: String? = null,
)

/** A backup being exported or imported. */
data class BackupUi(val message: String, val cancellable: Boolean = true)

/** In-app GitHub Release update check & APK download state. */
data class AppUpdateUi(
    val checking: Boolean = false,
    val release: AppRelease? = null,
    val visible: Boolean = false,
    val downloading: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val apkPath: String? = null,
    val installRequested: Boolean = false,
    val error: String? = null,
)

/** One slot of the player queue as the UI sees it. [index] is the position in the player's playlist. */
data class QueueEntry(val index: Int, val track: Track, val source: QueueSource)

data class PlayerUi(
    /** False until the library and user data have been read from disk (screens shouldn't show "empty" before that). */
    val loaded: Boolean = false,
    val library: List<Track> = emptyList(),
    /** Playlists, liked songs, recent searches and listening history. */
    val userData: UserData = UserData(),
    val current: Track? = null,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    /** The whole player queue (already-played songs, the current one, and what is coming up). */
    val queue: List<QueueEntry> = emptyList(),
    /** Position of the current song in [queue]'s player playlist, or -1 when nothing is loaded. */
    val currentIndex: Int = -1,
    /** The song the auto-built similar songs in the queue were chosen for. */
    val autoplaySeed: Track? = null,
    val lyrics: LyricsState = LyricsState.Idle,
    /** Real loudness envelope once decoded; null while loading (UI shows an animated placeholder). */
    val peaks: FloatArray? = null,
    val downloads: List<DownloadItem> = emptyList(),
    val lyricsPicker: LyricsPickerUi? = null,
    val sleep: SleepState? = null,
    /** Where "Next up" came from. */
    val source: PlaySource? = null,
    val ytdlp: YtDlpUi = YtDlpUi(),
    val message: UiMessage? = null,
    val backup: BackupUi? = null,
    /** Text shared into the app from another app (a link), used to prefill the download sheet. */
    val sharedText: String? = null,
    val online: OnlineSearchUi = OnlineSearchUi(),
    /** Online songs whose stream is being looked up after a tap. */
    val preparing: Set<String> = emptySet(),
    /** The options listed in the add-music sheet, separate from the Search tab's. */
    val downloadSearch: OnlineSearchUi = OnlineSearchUi(),
    val settings: AppSettings = AppSettings(),
    val storage: StorageStats = StorageStats(),
    val appUpdate: AppUpdateUi = AppUpdateUi(),
) {
    /** Lyrics timing offset of the current song. Each song keeps its own. */
    val syncDelayMs: Int get() = current?.let { userData.lyricDelay(it.id) } ?: 0
}

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as WavelineApp
    private val prefs = application.getSharedPreferences("waveline", 0)
    private val random = Random.Default

    private val _ui = MutableStateFlow(PlayerUi(settings = loadSettings()))
    val ui: StateFlow<PlayerUi> = _ui.asStateFlow()

    /** Kept separate from [ui]: it changes ~30x/second and only a few leaf composables read it. */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var tickerJob: Job? = null
    private var waveformJob: Job? = null
    private var lyricsJob: Job? = null
    private var downloadJob: Job? = null
    private var playRecordJob: Job? = null
    private var searchJob: Job? = null
    private var playOnlineJob: Job? = null
    private var downloadSearchJob: Job? = null
    private var backupJob: Job? = null
    private var pickerJob: Job? = null
    private var appUpdateCheckJob: Job? = null
    private var appUpdateDownloadJob: Job? = null
    private val appUpdateCancelled = AtomicBoolean(false)

    private var lastDownloadId = 0L
    /** One per running download, so cancelling one never touches another. */
    private val cancelFlags = HashMap<Long, AtomicBoolean>()
    /** Playlists an import has already made: one the user deletes meanwhile is not brought back. */
    private val importedPlaylists = HashSet<String>()

    /** Set while the current song is a streamed one that hasn't been asked to play yet. */
    private var waveformDeferred = false

    /** Streamed songs of this session, by track id. A downloaded copy with the same id wins. */
    private val remoteTracks = HashMap<String, Track>()

    /** Stops auto-skipping from running through a whole queue of broken streams. */
    private var skippedInARow = 0

    /** What "shuffle off" restores: the non-user upcoming songs in their original order. */
    private var preShuffleOrder: List<String> = emptyList()

    /** Set by "Clear queue" so the autoplay top-up doesn't immediately refill it. */
    private var autoplayPaused = false
    private var topUpKey: String? = null

    /** Latest user data waiting to be written; conflated so a burst of edits costs one write. */
    private val pendingSave = Channel<UserData>(Channel.CONFLATED)

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) skippedInARow = 0
            syncFromController()
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = syncFromController()
        override fun onPlaybackStateChanged(playbackState: Int) = syncFromController()
        override fun onTimelineChanged(timeline: Timeline, reason: Int) = syncFromController()
        override fun onRepeatModeChanged(repeatMode: Int) = syncFromController()
        override fun onPlayerError(error: PlaybackException) = handlePlayerError(error)
    }

    init {
        app.downloader.audioFormat = _ui.value.settings.audioQuality.ytdlpFormat
        app.audioEffects.update(_ui.value.settings.equalizer)
        viewModelScope.launch {
            val tracks = withContext(Dispatchers.IO) { app.library.load() }
            val userData = withContext(Dispatchers.IO) { app.userData.load() }
            val saved = withContext(Dispatchers.IO) { app.queue.load() }
            _ui.update {
                it.copy(
                    loaded = true,
                    library = tracks,
                    userData = userData,
                    shuffle = prefs.getBoolean(PREF_SHUFFLE, false),
                )
            }
            saved?.meta?.let { meta ->
                preShuffleOrder = meta.preShuffleOrder
                autoplayPaused = meta.autoplayPaused
                val seed = tracks.firstOrNull { it.id == meta.autoplaySeedId }
                _ui.update { it.copy(autoplaySeed = seed, source = meta.source) }
            }
            connectController(saved)
        }
        viewModelScope.launch {
            app.sleepTimer.state.collect { sleep -> _ui.update { it.copy(sleep = sleep) } }
        }
        viewModelScope.launch {
            val version = app.downloader.warmUp()
            _ui.update { it.copy(ytdlp = it.ytdlp.copy(version = version)) }
        }
        viewModelScope.launch {
            for (snapshot in pendingSave) {
                withContext(Dispatchers.IO) { runCatching { app.userData.save(snapshot) } }
            }
        }
        checkForAppUpdate(manual = false)
    }

    // ------------------------------------------------------------------------------------
    // Player connection
    // ------------------------------------------------------------------------------------

    private fun connectController(saved: SavedQueue?) {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener({
            try {
                val c = future.get()
                controller = c
                c.addListener(playerListener)
                adoptStreamItems(c)
                restoreQueueIfEmpty(c, saved)
                syncFromController()
                startTicker()
            } catch (e: Exception) {
                postMessage("Couldn't connect to the audio service: ${e.message ?: e.javaClass.simpleName}")
            }
        }, ContextCompat.getMainExecutor(app))
    }

    /**
     * On a cold start the saved queue comes back, paused. With nothing saved yet, the last song is
     * shown paused, with similar songs lined up behind it.
     */
    private fun restoreQueueIfEmpty(c: MediaController, saved: SavedQueue?) {
        if (c.mediaItemCount > 0) return // the service kept playing while the UI was closed
        if (saved != null && restoreQueue(c, saved)) return
        val library = _ui.value.library
        if (library.isEmpty()) return
        val lastId = prefs.getString(PREF_LAST_TRACK, null)
        val seed = library.firstOrNull { it.id == lastId } ?: library.last()
        startPlayback(seed.id, null, PlaySource(PlaySource.Kind.Songs), forceShuffle = null, autoStart = false)
    }

    /** Not prepared on purpose: nothing is loaded or fetched until the user presses play. */
    private fun restoreQueue(c: MediaController, saved: SavedQueue): Boolean {
        val downloaded = _ui.value.library.associateBy { it.id }
        val plan = QueueRestore.plan(saved.items, saved.place) { item ->
            downloaded[item.trackId]?.durationMs ?: item.stream?.durationMs
        } ?: return false
        for (item in plan.items) {
            val stream = item.stream ?: continue
            if (item.trackId !in downloaded) remoteTracks[item.trackId] = streamTrack(item.trackId, stream)
        }
        val byId = tracksById()
        val items = plan.items.mapNotNull { p -> byId[p.trackId]?.let { toMediaItem(it, p.source) } }
        c.playWhenReady = false
        c.repeatMode = saved.place.repeatMode.coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)
        c.setMediaItems(items, plan.index, plan.positionMs)
        return true
    }

    private fun saveQueueMeta() {
        app.queue.saveMeta(SavedMeta(preShuffleOrder, autoplayPaused, _ui.value.autoplaySeed?.id, _ui.value.source))
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive) {
                if (_position.subscriptionCount.value == 0) {
                    _position.subscriptionCount.first { it > 0 }
                }
                val c = controller
                if (c != null) _position.value = c.currentPosition.coerceAtLeast(0L)
                delay(if (_ui.value.isPlaying) 33L else 250L)
            }
        }
    }

    private fun syncFromController() {
        val c = controller ?: return
        // Shuffle is managed here, not by ExoPlayer; another controller (car, Bluetooth, assistant) may not know that.
        if (c.shuffleModeEnabled) c.shuffleModeEnabled = false
        val byId = tracksById()
        val id = c.currentMediaItem?.mediaId
        val track = id?.let { byId[it] }
        val duration = c.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: track?.durationMs ?: 0L
        val changed = track?.id != _ui.value.current?.id
        val queue = snapshotQueue(c, byId)

        _ui.update {
            it.copy(
                current = track,
                isPlaying = c.isPlaying,
                durationMs = duration,
                repeatMode = c.repeatMode,
                queue = queue,
                currentIndex = if (c.mediaItemCount == 0) -1 else c.currentMediaItemIndex,
            )
        }
        _position.value = c.currentPosition.coerceAtLeast(0L)

        if (changed) {
            // A streamed song that was only restored is not fetched just to draw its waveform.
            waveformDeferred = track != null && track.isRemote && c.playbackState == Player.STATE_IDLE
            if (track != null) {
                if (waveformDeferred) {
                    waveformJob?.cancel()
                    _ui.update { it.copy(peaks = null) }
                } else {
                    loadWaveform(track)
                }
                loadLyrics(track, force = false)
                if (track.isRemote) {
                    playRecordJob?.cancel()
                } else {
                    prefs.edit().putString(PREF_LAST_TRACK, track.id).apply()
                    scheduleListenRecord(track)
                }
            } else {
                playRecordJob?.cancel()
                waveformJob?.cancel()
                lyricsJob?.cancel()
                _ui.update { it.copy(lyrics = LyricsState.Idle, peaks = null) }
            }
        } else if (waveformDeferred && track != null && c.playbackState != Player.STATE_IDLE) {
            waveformDeferred = false
            loadWaveform(track)
        }
        topUpAutoplayIfNeeded(c, track)
    }

    private fun snapshotQueue(c: MediaController, byId: Map<String, Track>): List<QueueEntry> {
        val out = ArrayList<QueueEntry>(c.mediaItemCount)
        for (i in 0 until c.mediaItemCount) {
            val item = c.getMediaItemAt(i)
            val track = byId[item.mediaId] ?: continue
            out += QueueEntry(i, track, sourceOf(item))
        }
        return out
    }

    private fun sourceOf(item: MediaItem): QueueSource =
        QueueSource.fromKey(item.mediaMetadata.extras?.getString(QueueExtras.SOURCE))

    private fun toMediaItem(track: Track, source: QueueSource): MediaItem {
        val uri = if (track.isRemote) {
            StreamResolver.uriFor(track.id.removePrefix(YOUTUBE_ID_PREFIX))
        } else {
            Uri.fromFile(File(track.filePath))
        }
        val artwork = track.coverPath?.let { if (track.isRemote) Uri.parse(it) else Uri.fromFile(File(it)) }
        val extras = Bundle().apply {
            putString(QueueExtras.SOURCE, source.key)
            // Enough to rebuild a streamed song if the UI is recreated while the service keeps playing.
            if (track.isRemote) {
                putBoolean(QueueExtras.STREAM, true)
                putString(QueueExtras.LOOKUP_ARTIST, track.lookupArtist)
                putLong(QueueExtras.DURATION, track.durationMs)
            }
        }
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            // The service resolves the playable URI from here when a controller's item arrives without one.
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album.ifBlank { null })
                    .setArtworkUri(artwork)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }

    /** Counts a listen once the song has actually been playing for a bit, not on every skip. */
    private fun scheduleListenRecord(track: Track) {
        playRecordJob?.cancel()
        playRecordJob = viewModelScope.launch {
            val needed = minOf(LISTEN_COUNTS_AFTER_MS, track.durationMs / 2).coerceAtLeast(1_000L)
            var played = 0L
            // Only time spent actually playing counts: a restored-but-paused song never gets a listen.
            while (played < needed) {
                delay(LISTEN_POLL_MS)
                if (_ui.value.current?.id != track.id) return@launch
                if (_ui.value.isPlaying) played += LISTEN_POLL_MS
            }
            mutateUserData { it.recordPlay(track.id, System.currentTimeMillis()) }
        }
    }

    // ------------------------------------------------------------------------------------
    // Per-track assets: waveform + lyrics
    // ------------------------------------------------------------------------------------

    private fun loadWaveform(track: Track) {
        waveformJob?.cancel()
        _ui.update { it.copy(peaks = null) }
        waveformJob = viewModelScope.launch {
            val cache = WaveformExtractor.cacheFile(app.paths, track.id)
            // A song you're only listening to is analysed from its temporary file.
            val file = if (!track.isRemote) track.file else withContext(Dispatchers.IO) {
                try {
                    app.downloader.fetchForListening(track.id.removePrefix(YOUTUBE_ID_PREFIX))
                } catch (e: DownloadException) {
                    null // the player reports the problem; the placeholder stays
                }
            } ?: return@launch
            val peaks = withContext(Dispatchers.Default) {
                if (track.isRemote) {
                    WaveformExtractor.extract(file, track.durationMs) { isActive }
                } else {
                    WaveformExtractor.loadCached(cache)
                        ?: WaveformExtractor.extract(file, track.durationMs) { isActive }
                            ?.also { WaveformExtractor.save(cache, it) }
                }
            }
            if (peaks != null) {
                _ui.update { if (it.current?.id == track.id) it.copy(peaks = peaks) else it }
            }
        }
    }

    private fun loadLyrics(track: Track, force: Boolean) {
        lyricsJob?.cancel()
        _ui.update { it.copy(lyrics = LyricsState.Loading) }
        lyricsJob = viewModelScope.launch {
            val chosen = _ui.value.userData.lyricChoice(track.id)
            val state = when (val result = app.lyrics.get(track, force, chosen)) {
                is LyricsResult.Found -> LyricsState.Ready(result.lyrics)
                is LyricsResult.NotFound -> LyricsState.Missing
                is LyricsResult.Failed -> LyricsState.Failed(result.message)
            }
            _ui.update { if (it.current?.id == track.id) it.copy(lyrics = state) else it }
        }
    }

    fun refreshLyrics() {
        _ui.value.current?.let { loadLyrics(it, force = true) }
    }

    fun openLyricsPicker() {
        val track = _ui.value.current ?: return
        pickerJob?.cancel()
        _ui.update { it.copy(lyricsPicker = LyricsPickerUi(track)) }
        pickerJob = viewModelScope.launch {
            val matches = app.lyrics.search(track)
            _ui.update { state ->
                val picker = state.lyricsPicker
                if (picker == null || picker.track.id != track.id) return@update state
                state.copy(
                    lyricsPicker = picker.copy(
                        loading = false,
                        matches = matches.orEmpty(),
                        error = if (matches == null) "Couldn't reach the lyrics service. Check your connection." else null,
                    ),
                )
            }
        }
    }

    fun closeLyricsPicker() {
        pickerJob?.cancel()
        _ui.update { it.copy(lyricsPicker = null) }
    }

    fun pickLyrics(match: LyricsMatch) {
        val track = _ui.value.lyricsPicker?.track ?: return
        closeLyricsPicker()
        mutateUserData { it.setLyricChoice(track.id, match.id) }
        val playing = _ui.value.current?.id == track.id
        if (playing) lyricsJob?.cancel()
        val job = viewModelScope.launch {
            val lyrics = app.lyrics.choose(track.id, match)
            _ui.update { if (it.current?.id == track.id) it.copy(lyrics = LyricsState.Ready(lyrics)) else it }
        }
        if (playing) lyricsJob = job
    }

    /** Back to the best match LRCLIB finds on its own. */
    fun useAutomaticLyrics() {
        val track = _ui.value.lyricsPicker?.track ?: return
        closeLyricsPicker()
        mutateUserData { it.setLyricChoice(track.id, null) }
        viewModelScope.launch {
            app.lyrics.forget(track.id)
            _ui.value.current?.takeIf { it.id == track.id }?.let { loadLyrics(it, force = true) }
        }
    }

    // ------------------------------------------------------------------------------------
    // Starting playback + the auto-built queue
    // ------------------------------------------------------------------------------------

    /** Plays one song. The queue behind it is filled with similar songs. */
    fun playTrack(id: String, source: PlaySource = PlaySource(PlaySource.Kind.Songs)) =
        startPlayback(id, context = null, source = source, forceShuffle = null)

    /** Plays [trackId] from inside a list (playlist, album, ...): the list becomes the queue, similar songs follow it. */
    fun playFrom(context: List<String>, trackId: String, source: PlaySource) =
        startPlayback(trackId, context, source, forceShuffle = null)

    /** The Play / Shuffle buttons on a playlist, album, artist or Liked Songs. */
    fun playAll(context: List<String>, shuffle: Boolean, source: PlaySource) {
        // Playlists can still hold songs whose file vanished; they must not be picked as the starting song.
        val known = _ui.value.library.mapTo(HashSet()) { it.id }
        val ids = context.filter { it in known }
        if (ids.isEmpty()) return
        val seed = if (shuffle) ids[random.nextInt(ids.size)] else ids.first()
        startPlayback(seed, ids, source, forceShuffle = if (shuffle) true else null)
    }

    private fun startPlayback(
        seedId: String,
        context: List<String>?,
        source: PlaySource?,
        forceShuffle: Boolean?,
        autoStart: Boolean = true,
    ) {
        val c = controller ?: return postMessage("The audio service isn't ready yet.")
        val byId = tracksById()
        val seed = byId[seedId] ?: return
        val shuffle = forceShuffle ?: _ui.value.shuffle

        val contextIds = context?.filter { it in byId }
        val userQueued = upcomingUserQueue(c)
        val alreadyPlaced = (contextIds.orEmpty() + userQueued).toSet() + seed.id
        val similar = if (_ui.value.settings.autoplaySimilar) {
            similarSongs(seed, alreadyPlaced, INITIAL_TAIL, queuedHistory = emptyList())
        } else {
            emptyList()
        }

        val plan = QueuePlanner.planStart(
            seedId = seed.id,
            context = contextIds,
            shuffle = shuffle,
            userQueued = userQueued,
            auto = similar.map { it.id },
            random = random,
        )
        val items = plan.items.mapNotNull { p -> byId[p.trackId]?.let { toMediaItem(it, p.source) } }
        val startIndex = plan.items.take(plan.startIndex).count { it.trackId in byId }

        autoplayPaused = false
        topUpKey = null
        preShuffleOrder = plan.unshuffled
        _ui.update { it.copy(source = source) }
        c.setMediaItems(items, startIndex, 0L)
        c.prepare()
        if (autoStart) c.play()

        if (forceShuffle != null && forceShuffle != _ui.value.shuffle) {
            prefs.edit().putBoolean(PREF_SHUFFLE, forceShuffle).apply()
        }
        _ui.update {
            it.copy(
                shuffle = shuffle,
                autoplaySeed = if (similar.isEmpty()) null else seed,
            )
        }
        saveQueueMeta()
    }

    /**
     * The songs the auto-built queue (and Home's "More like ..." shelf) may offer for [seed].
     *
     * Songs from the user's search history are always excluded. [alreadyQueued] are excluded too so
     * nothing is suggested twice; [queuedHistory] (songs already played this session) only rank lower.
     */
    private fun similarSongs(
        seed: Track,
        alreadyQueued: Set<String>,
        limit: Int,
        queuedHistory: List<String>,
    ): List<Track> {
        val state = _ui.value
        val data = state.userData
        return app.recommender.similar(
            seed = seed,
            library = state.library,
            excludedIds = data.searchHistoryTrackIds(state.library) + alreadyQueued,
            recentIds = queuedHistory + data.recentTrackIds(RECENT_WINDOW),
            likedIds = data.likedIds,
            playCounts = data.playCounts,
            limit = limit,
        )
    }

    /** Similar songs for the Home screen. Same rules as the queue, so search-history songs never show up. */
    fun similarTo(seed: Track, limit: Int): List<Track> =
        similarSongs(seed, emptySet(), limit, queuedHistory = emptyList())

    /** Everything genre/mood/style based the app knows about a song, for searching and browse tiles. */
    fun traitLabels(track: Track): List<String> = app.recommender.traits(track).labels

    fun browseLabels(limit: Int): List<String> = app.recommender.topLabels(_ui.value.library, limit)

    private fun upcomingUserQueue(c: MediaController): List<String> {
        val ids = ArrayList<String>()
        for (i in c.currentMediaItemIndex + 1 until c.mediaItemCount) {
            val item = c.getMediaItemAt(i)
            if (sourceOf(item) == QueueSource.User) ids += item.mediaId
        }
        return ids
    }

    /**
     * Keeps the music going: when the last queued song starts (and repeat is off), similar songs are
     * appended. Songs still in the queue are never repeated; songs played earlier just rank lower, so a
     * small library cycles instead of running dry.
     */
    private fun topUpAutoplayIfNeeded(c: MediaController, current: Track?) {
        if (current == null || autoplayPaused || !_ui.value.settings.autoplaySimilar) return
        if (c.repeatMode != Player.REPEAT_MODE_OFF || c.hasNextMediaItem()) return
        val key = "${c.currentMediaItemIndex}:${c.mediaItemCount}:${current.id}"
        if (key == topUpKey) return
        topUpKey = key

        val queueIds = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        val upcomingAndCurrent = queueIds.drop(c.currentMediaItemIndex).toSet()
        val played = queueIds.take(c.currentMediaItemIndex)
        val similar = similarSongs(current, upcomingAndCurrent, TOP_UP_SIZE, queuedHistory = played)
        if (similar.isEmpty()) return

        c.addMediaItems(similar.map { toMediaItem(it, QueueSource.Auto) })
        topUpKey = null
        _ui.update { it.copy(autoplaySeed = current) }
        saveQueueMeta()
    }

    // ------------------------------------------------------------------------------------
    // Transport controls
    // ------------------------------------------------------------------------------------

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
            c.prepare()
            c.play()
        }
    }

    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }

    /** A swipe goes to the neighbouring song; unlike the button it doesn't restart the current one first. */
    fun swipeToNext() { controller?.seekToNextMediaItem() }

    fun swipeToPrevious() {
        val c = controller ?: return
        if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem() else c.seekTo(0L)
    }

    // ------------------------------------------------------------------------------------
    // Sleep timer
    // ------------------------------------------------------------------------------------

    fun sleepAfter(minutes: Int) {
        if (app.sleepTimer.startMinutes(minutes)) {
            postMessage("Playback will pause in $minutes minutes")
        } else {
            postMessage("Audio service isn\u2019t ready yet")
        }
    }

    fun sleepAfterSong() {
        if (app.sleepTimer.stopAfterSong()) {
            postMessage("Playback will pause after this song")
        } else {
            postMessage("Audio service isn\u2019t ready yet")
        }
    }

    fun cancelSleep() {
        app.sleepTimer.clear()
        postMessage("Sleep timer off")
    }

    fun seekTo(positionMs: Long) {
        val c = controller ?: return
        c.seekTo(positionMs.coerceAtLeast(0L))
        _position.value = positionMs.coerceAtLeast(0L)
    }

    /**
     * Shuffle is handled here rather than by ExoPlayer's own shuffle mode, so it only reorders what is
     * coming up (the user's queue stays on top, the similar songs stay behind the playlist) and turning
     * it off puts the songs back in their original order.
     */
    fun toggleShuffle() {
        val on = !_ui.value.shuffle
        _ui.update { it.copy(shuffle = on) }
        prefs.edit().putBoolean(PREF_SHUFFLE, on).apply()
        val c = controller ?: return
        if (on) {
            // What "shuffle off" restores. Taken here (not inside reorderUpcoming, which does nothing when
            // nothing is queued) so it is never left over from an earlier queue.
            val first = c.currentMediaItemIndex + 1
            preShuffleOrder = (first until c.mediaItemCount)
                .map { c.getMediaItemAt(it) }
                .filter { sourceOf(it) != QueueSource.User }
                .map { it.mediaId }
        }
        reorderUpcoming(c) { upcoming ->
            if (on) QueuePlanner.shuffleUpcoming(upcoming, random)
            else QueuePlanner.restoreUpcoming(upcoming, preShuffleOrder)
        }
        saveQueueMeta()
    }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Queue editing
    // ------------------------------------------------------------------------------------

    /** Replaces everything after the current song with [transform]'s result. Items are rebuilt from the library. */
    private fun reorderUpcoming(c: MediaController, transform: (List<Planned>) -> List<Planned>) {
        val first = c.currentMediaItemIndex + 1
        val count = c.mediaItemCount
        if (first >= count) return
        val upcoming = (first until count).map { i ->
            val item = c.getMediaItemAt(i)
            Planned(item.mediaId, sourceOf(item), i - first)
        }
        val reordered = transform(upcoming)
        if (reordered.map { it.ref } == upcoming.map { it.ref }) return
        val byId = tracksById()
        val items = reordered.mapNotNull { p -> byId[p.trackId]?.let { toMediaItem(it, p.source) } }
        c.replaceMediaItems(first, count, items)
    }

    fun playNext(trackId: String) = enqueue(trackId, atFront = true)

    fun addToQueue(trackId: String) = enqueue(trackId, atFront = false)

    private fun enqueue(trackId: String, atFront: Boolean) {
        val c = controller ?: return postMessage("The audio service isn't ready yet.")
        val track = tracksById()[trackId] ?: return
        if (c.mediaItemCount == 0) return startPlayback(trackId, null, source = null, forceShuffle = null)
        val current = c.currentMediaItemIndex
        val at = if (atFront) {
            current + 1
        } else {
            val sources = (0 until c.mediaItemCount).map { sourceOf(c.getMediaItemAt(it)) }
            QueuePlanner.insertionIndexForQueue(sources, current)
        }
        c.addMediaItem(at, toMediaItem(track, QueueSource.User))
        autoplayPaused = false
        saveQueueMeta()
        postMessage(if (atFront) "Playing next" else "Added to queue")
    }

    fun jumpToQueueItem(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        c.seekTo(index, 0L)
        c.prepare()
        c.play()
    }

    /** Only songs that haven't played yet can be removed from the queue. */
    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index <= c.currentMediaItemIndex || index >= c.mediaItemCount) return
        c.removeMediaItem(index)
    }

    fun moveQueueItemToNext(index: Int) {
        val c = controller ?: return
        val current = c.currentMediaItemIndex
        if (index <= current + 1 || index >= c.mediaItemCount) return
        val track = tracksById()[c.getMediaItemAt(index).mediaId] ?: return
        c.removeMediaItem(index)
        c.addMediaItem(current + 1, toMediaItem(track, QueueSource.User))
    }

    /**
     * A drag in the queue: [song] now sits below [above] (null: right after the current song), in
     * [group]. False if the queue changed under the drag, so nothing was moved.
     */
    fun moveInQueue(song: QueueEntry, above: QueueEntry?, group: QueueSource): Boolean {
        val c = controller ?: return false
        val current = c.currentMediaItemIndex
        fun isStill(entry: QueueEntry) = entry.index in (current + 1) until c.mediaItemCount &&
            c.getMediaItemAt(entry.index).mediaId == entry.track.id
        if (!isStill(song) || (above != null && !isStill(above))) return false

        val from = song.index
        // The index the song has once it has been taken out and put back.
        val to = when {
            above == null -> current + 1
            from < above.index -> above.index
            else -> above.index + 1
        }
        if (sourceOf(c.getMediaItemAt(from)) == group) {
            if (to != from) c.moveMediaItem(from, to)
        } else {
            val track = tracksById()[song.track.id] ?: return false
            c.removeMediaItem(from)
            c.addMediaItem(to, toMediaItem(track, group))
        }
        return true
    }

    fun reorderPlaylist(playlistId: String, order: List<String>) {
        mutateUserData { it.reorderPlaylist(playlistId, order, System.currentTimeMillis()) }
    }

    fun clearUpcoming() {
        val c = controller ?: return
        val first = c.currentMediaItemIndex + 1
        if (first >= c.mediaItemCount) return
        autoplayPaused = true
        c.removeMediaItems(first, c.mediaItemCount)
        _ui.update { it.copy(autoplaySeed = null) }
        saveQueueMeta()
        postMessage("Queue cleared")
    }

    // ------------------------------------------------------------------------------------
    // Liked songs, playlists, search history
    // ------------------------------------------------------------------------------------

    private fun mutateUserData(change: (UserData) -> UserData): UserData {
        val next = change(_ui.value.userData)
        _ui.update { it.copy(userData = next) }
        pendingSave.trySend(next)
        return next
    }

    fun toggleLike(trackId: String) {
        if (isStreamOnly(trackId)) return postMessage("Download this song first to like it")
        val wasLiked = _ui.value.userData.isLiked(trackId)
        mutateUserData { it.toggleLike(trackId, System.currentTimeMillis()) }
        postMessage(if (wasLiked) "Removed from Liked Songs" else "Added to Liked Songs")
    }

    /** Returns the new playlist's id so the caller can open it. */
    fun createPlaylist(name: String, trackIds: List<String> = emptyList()): String {
        val id = UUID.randomUUID().toString()
        val next = mutateUserData { it.createPlaylist(id, name, System.currentTimeMillis(), trackIds) }
        postMessage("Created \u201C${next.playlist(id)?.name.orEmpty()}\u201D")
        return id
    }

    fun renamePlaylist(id: String, name: String, description: String) {
        mutateUserData { it.renamePlaylist(id, name, description, System.currentTimeMillis()) }
    }

    fun deletePlaylist(id: String) {
        val name = _ui.value.userData.playlist(id)?.name ?: return
        mutateUserData { it.deletePlaylist(id) }
        postMessage("Deleted \u201C$name\u201D")
    }

    fun addToPlaylist(playlistId: String, trackIds: List<String>) {
        val before = _ui.value.userData.playlist(playlistId) ?: return
        val next = mutateUserData { it.addToPlaylist(playlistId, trackIds, System.currentTimeMillis()) }
        val added = (next.playlist(playlistId)?.trackIds?.size ?: 0) - before.trackIds.size
        postMessage(
            if (added > 0) "Added to \u201C${before.name}\u201D" else "Already in \u201C${before.name}\u201D",
        )
    }

    fun removeFromPlaylist(playlistId: String, trackId: String) {
        mutateUserData { it.removeFromPlaylist(playlistId, trackId, System.currentTimeMillis()) }
    }

    fun movePlaylistTrack(playlistId: String, from: Int, to: Int) {
        mutateUserData { it.movePlaylistTrack(playlistId, from, to, System.currentTimeMillis()) }
    }

    fun recordSearch(query: String, trackId: String? = null) {
        mutateUserData { it.recordSearch(query, trackId, System.currentTimeMillis()) }
    }

    fun removeSearch(entry: SearchEntry) {
        mutateUserData { it.removeSearch(entry) }
    }

    fun clearSearchHistory() {
        mutateUserData { it.clearSearches() }
    }

    // ------------------------------------------------------------------------------------
    // Downloading
    // ------------------------------------------------------------------------------------

    fun startDownload(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val option = _ui.value.downloadSearch.results.firstOrNull { it.url == trimmed }
        enqueueDownloads(
            listOf(
                DownloadItem(
                    id = ++lastDownloadId,
                    title = option?.title ?: trimmed,
                    subtitle = option?.channel.orEmpty(),
                    query = trimmed,
                ),
            ),
        )
    }

    private fun enqueueDownloads(items: List<DownloadItem>) {
        if (backupJob?.isActive == true) return postMessage("Wait for the backup to finish")
        val before = _ui.value.downloads
        val after = DownloadList.add(before, items)
        if (after == before) return postMessage("Already in the download queue")
        _ui.update { it.copy(downloads = after) }
        runDownloads()
    }

    /** One download at a time, in order, until nothing is waiting. */
    private fun runDownloads() {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            _ui.first { it.loaded }
            while (true) {
                val item = DownloadList.next(_ui.value.downloads) ?: break
                runDownload(item)
            }
        }
    }

    private suspend fun runDownload(item: DownloadItem) {
        val cancel = AtomicBoolean(false)
        cancelFlags[item.id] = cancel
        editDownload(item.id) { it.copy(state = DownloadState.Running, progress = -1f, message = "Starting") }
        try {
            val wanted = item.wanted
            val url = if (wanted != null) wanted.url.ifEmpty { app.downloader.matchSong(wanted) } else item.query
            if (cancel.get()) throw DownloadException("Cancelled", cancelled = true)
            // An imported song that is already here only has to be added to the playlist.
            val have = if (wanted != null) _ui.value.library.firstOrNull { it.sourceUrl == url } else null
            val track = have ?: fetchSong(item, url, cancel)
            item.playlistId?.let { addImported(it, item.playlistName, track.id) }
            editDownload(item.id) {
                it.copy(state = DownloadState.Done, title = track.title, subtitle = track.artist, message = "")
            }
            if (wanted == null) {
                // Whatever is playing carries on; the snackbar offers to play the new song.
                val added = "Added \u201C${track.title}\u201D"
                _ui.update { it.copy(message = UiMessage(added, "Play", SnackAction.Play(track.id))) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val stopped = cancel.get() || (e is DownloadException && e.cancelled)
            editDownload(item.id) {
                it.copy(
                    state = if (stopped) DownloadState.Cancelled else DownloadState.Failed,
                    message = if (stopped) "" else e.message ?: "Download failed.",
                )
            }
        } finally {
            cancelFlags.remove(item.id)
        }
        item.playlistId?.let(::reportImport)
    }

    private suspend fun fetchSong(item: DownloadItem, url: String, cancel: AtomicBoolean): Track {
        var track = app.downloader.download(url, cancel::get) { progress, message ->
            editDownload(item.id) {
                if (it.state == DownloadState.Running) it.copy(progress = progress, message = message) else it
            }
        }
        if (cancel.get()) {
            // Too late to stop the transfer: drop the file, unless it belongs to a saved song.
            if (_ui.value.library.none { it.id == track.id }) {
                withContext(Dispatchers.IO) {
                    track.file.delete()
                    track.coverPath?.let { File(it).delete() }
                }
            }
            throw DownloadException("Cancelled", cancelled = true)
        }
        // Spotify, Apple and Deezer names are cleaner than video titles (better lyrics).
        val wanted = item.wanted
        if (wanted != null && wanted.url.isEmpty() && wanted.artist.isNotEmpty()) {
            track = track.copy(
                title = wanted.title,
                artist = wanted.artist,
                lookupArtist = wanted.artist.substringBefore(",").trim(),
            )
        }
        val library = withContext(Dispatchers.IO) { app.library.upsert(track) }
        remoteTracks.remove(track.id)
        _ui.update { it.copy(library = library) }
        syncFromController()
        return library.firstOrNull { it.id == track.id } ?: track
    }

    private fun editDownload(id: Long, change: (DownloadItem) -> DownloadItem) {
        _ui.update { it.copy(downloads = DownloadList.edit(it.downloads, id, change)) }
    }

    private fun addImported(playlistId: String, name: String, trackId: String) {
        val now = System.currentTimeMillis()
        if (_ui.value.userData.playlist(playlistId) != null) {
            importedPlaylists += playlistId
            mutateUserData { it.addToPlaylist(playlistId, listOf(trackId), now) }
        } else if (importedPlaylists.add(playlistId)) {
            mutateUserData { it.createPlaylist(playlistId, name, now, listOf(trackId)) }
        }
    }

    /** One summary when an import's last song is through, instead of a snackbar per song. */
    private fun reportImport(playlistId: String) {
        val songs = _ui.value.downloads.filter { it.playlistId == playlistId }
        if (songs.isEmpty() || songs.any { it.pending }) return
        val done = songs.count { it.state == DownloadState.Done }
        postMessage("Imported $done of ${songCount(songs.size)}")
    }

    fun cancelDownload(id: Long) {
        cancelFlags[id]?.set(true)
        _ui.update { it.copy(downloads = DownloadList.cancel(it.downloads, id)) }
    }

    fun retryDownload(id: Long) {
        _ui.update { it.copy(downloads = DownloadList.retry(it.downloads, id)) }
        runDownloads()
    }

    fun cancelAllDownloads() {
        _ui.value.downloads.filter { it.pending }.forEach { cancelDownload(it.id) }
    }

    fun clearFinishedDownloads() {
        _ui.update { state ->
            // An import that is still running keeps its finished songs, so its final count is right.
            val importing = state.downloads.filter { it.pending }.mapNotNull { it.playlistId }.toSet()
            state.copy(downloads = state.downloads.filter { it.pending || importing.contains(it.playlistId.orEmpty()) })
        }
    }

    fun updateYtDlp() {
        if (_ui.value.ytdlp.updating) return
        if (_ui.value.downloads.any { it.pending }) {
            postMessage("Wait for downloads to finish before updating yt-dlp")
            return
        }
        _ui.update { it.copy(ytdlp = it.ytdlp.copy(updating = true, message = "Checking for updates\u2026")) }
        viewModelScope.launch {
            val result = app.downloader.updateYtDlp()
            _ui.update {
                it.copy(
                    ytdlp = YtDlpUi(
                        version = result.version?.takeIf { v -> v.isNotBlank() } ?: it.ytdlp.version,
                        updating = false,
                        message = result.message,
                    ),
                )
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Online search, streaming and playlist import
    // ------------------------------------------------------------------------------------

    fun searchOnline(query: String) {
        val wanted = query.trim()
        if (wanted.isEmpty()) return
        searchJob?.cancel() // a newer search replaces the running one
        _ui.update { it.copy(online = OnlineSearchUi(query = wanted, loading = true)) }
        searchJob = viewModelScope.launch {
            val next = lookUp(wanted)
            _ui.update { it.copy(online = next) }
        }
    }

    fun searchForDownload(query: String) {
        val wanted = query.trim()
        if (wanted.isEmpty()) return
        downloadSearchJob?.cancel()
        _ui.update { it.copy(downloadSearch = OnlineSearchUi(query = wanted, loading = true)) }
        downloadSearchJob = viewModelScope.launch {
            val next = lookUp(wanted)
            _ui.update { it.copy(downloadSearch = next) }
        }
    }

    fun clearDownloadSearch() {
        downloadSearchJob?.cancel()
        _ui.update { it.copy(downloadSearch = OnlineSearchUi()) }
    }

    private suspend fun lookUp(query: String): OnlineSearchUi = try {
        OnlineSearchUi(query = query, results = app.downloader.search(query))
    } catch (e: DownloadException) {
        OnlineSearchUi(query = query, error = e.message)
    }

    fun playOnline(song: OnlineSong) {
        playOnlineJob?.cancel() // only the latest tap should start playing
        _ui.update { it.copy(preparing = emptySet()) }
        playOnlineJob = withStream(song) { id -> playTrack(id, PlaySource(PlaySource.Kind.Search)) }
    }

    fun playOnlineNext(song: OnlineSong) {
        withStream(song) { id -> playNext(id) }
    }

    fun addOnlineToQueue(song: OnlineSong) {
        withStream(song) { id -> addToQueue(id) }
    }

    /** Checks the song can be streamed (so a private or removed video says why), then runs [action]. */
    private fun withStream(song: OnlineSong, action: (String) -> Unit): Job = viewModelScope.launch {
        if (_ui.value.library.any { it.id == song.trackId }) {
            action(song.trackId) // already downloaded: play the file
            return@launch
        }
        _ui.update { it.copy(preparing = it.preparing + song.videoId) }
        try {
            withContext(Dispatchers.IO) { app.downloader.fetchForListening(song.videoId) }
            remoteTracks[song.trackId] = song.toTrack()
            action(song.trackId)
        } catch (e: DownloadException) {
            postMessage(e.message ?: "That song can't be played.")
        } finally {
            _ui.update { it.copy(preparing = it.preparing - song.videoId) }
        }
    }

    private fun tracksById(): Map<String, Track> {
        val saved = _ui.value.library.associateBy { it.id }
        return if (remoteTracks.isEmpty()) saved else remoteTracks + saved
    }

    private fun isStreamOnly(trackId: String): Boolean =
        trackId in remoteTracks && _ui.value.library.none { it.id == trackId }

    /** The service can outlive the UI, so streamed songs already queued are read back from their items. */
    private fun adoptStreamItems(c: MediaController) {
        for (i in 0 until c.mediaItemCount) {
            val item = c.getMediaItemAt(i)
            val meta = item.mediaMetadata
            val extras = meta.extras ?: continue
            if (!extras.getBoolean(QueueExtras.STREAM)) continue
            val stream = SavedStream(
                title = meta.title?.toString().orEmpty(),
                artist = meta.artist?.toString().orEmpty(),
                lookupArtist = extras.getString(QueueExtras.LOOKUP_ARTIST).orEmpty(),
                durationMs = extras.getLong(QueueExtras.DURATION),
                coverUrl = meta.artworkUri?.toString(),
            )
            remoteTracks[item.mediaId] = streamTrack(item.mediaId, stream)
        }
    }

    private fun streamTrack(id: String, stream: SavedStream) = Track(
        id = id,
        title = stream.title,
        artist = stream.artist,
        lookupArtist = stream.lookupArtist.ifEmpty { stream.artist },
        album = "",
        durationMs = stream.durationMs,
        filePath = "",
        coverPath = stream.coverUrl,
        sourceUrl = "https://www.youtube.com/watch?v=" + id.removePrefix(YOUTUBE_ID_PREFIX),
        addedAt = 0L,
    )

    private fun handlePlayerError(error: PlaybackException) {
        val c = controller ?: return
        val byId = tracksById()
        fun trackAt(index: Int) = byId[c.getMediaItemAt(index).mediaId]

        val current = c.currentMediaItemIndex
        // The player may report a broken next song while it still counts the previous one as current.
        val nearby = (current until minOf(current + 2, c.mediaItemCount)).toList()
        val broken = nearby.firstOrNull { i ->
            val track = trackAt(i)
            track != null && track.isRemote &&
                app.downloader.streamError(track.id.removePrefix(YOUTUBE_ID_PREFIX)) != null
        }
        if (broken != null) {
            val track = trackAt(broken) ?: return
            val reason = app.downloader.streamError(track.id.removePrefix(YOUTUBE_ID_PREFIX))
            if (broken + 1 < c.mediaItemCount && skippedInARow < MAX_SKIPS) {
                skippedInARow++
                postMessage("Skipped \u201C${track.title}\u201D: $reason")
                c.seekTo(broken + 1, 0L)
                c.prepare()
                c.play()
            } else {
                postMessage(reason ?: "That song can't be played.")
            }
            return
        }
        val playing = if (current in 0 until c.mediaItemCount) trackAt(current) else null
        if (playing != null && playing.isRemote) {
            // The temporary file may be damaged: fetch it again on the next try.
            app.downloader.invalidateStream(playing.id.removePrefix(YOUTUBE_ID_PREFIX))
            postMessage("Couldn't play this song (${error.errorCodeName}). Press play to retry.")
        } else {
            postMessage("Can't play this file (${error.errorCodeName}).")
        }
    }

    // ------------------------------------------------------------------------------------
    // Lyrics timing
    // ------------------------------------------------------------------------------------

    fun adjustSyncDelay(steps: Int) = setSyncDelay(SyncDelay.step(_ui.value.syncDelayMs, steps))

    fun resetSyncDelay() = setSyncDelay(0)

    private fun setSyncDelay(ms: Int) {
        val id = _ui.value.current?.id ?: return
        mutateUserData { it.setLyricDelay(id, ms) }
    }

    /** "This line is being sung now." [positionMs] is where playback was when the finger went down. */
    fun syncLyricsToLine(positionMs: Long, lineTimeMs: Long) {
        val id = _ui.value.current?.id ?: return
        val previous = _ui.value.syncDelayMs
        val next = SyncDelay.forLine(positionMs, lineTimeMs)
        if (next == previous) return postMessage("Already in sync with that line")
        setSyncDelay(next)
        val limit = if (SyncDelay.reaches(positionMs, lineTimeMs)) "" else " (the most it can be)"
        val text = "Lyrics delay ${SyncDelay.label(next)}$limit"
        _ui.update { it.copy(message = UiMessage(text, "Undo", SnackAction.UndoDelay(id, previous))) }
    }

    fun undoSyncDelay(trackId: String, previousMs: Int) {
        mutateUserData { it.setLyricDelay(trackId, previousMs) }
    }

    // ------------------------------------------------------------------------------------
    // Library management
    // ------------------------------------------------------------------------------------

    fun deleteTrack(id: String) {
        val track = _ui.value.library.firstOrNull { it.id == id }
        // Drop it from the in-memory library first. Taking it out of the player fires callbacks that may
        // top up the autoplay queue, and that must not pick the song that is being deleted.
        _ui.update { state -> state.copy(library = state.library.filterNot { it.id == id }) }
        remoteTracks.remove(id)
        viewModelScope.launch {
            controller?.let { c ->
                // Remove every copy from the queue, last first so earlier indices stay valid.
                for (i in c.mediaItemCount - 1 downTo 0) {
                    if (c.getMediaItemAt(i).mediaId == id) c.removeMediaItem(i)
                }
            }
            val library = withContext(Dispatchers.IO) {
                val remaining = app.library.remove(id)
                track?.let {
                    File(it.filePath).delete()
                    it.coverPath?.let { cover -> File(cover).delete() }
                    File(app.paths.lyrics, "${it.id}.json").delete()
                    WaveformExtractor.cacheFile(app.paths, it.id).delete()
                }
                remaining
            }
            _ui.update { it.copy(library = library) }
            mutateUserData { it.forgetTrack(id) }
            syncFromController()
        }
    }

    fun deleteTracks(ids: Collection<String>) {
        val target = ids.toSet()
        if (target.isEmpty()) return
        val tracks = _ui.value.library.filter { it.id in target }
        _ui.update { state -> state.copy(library = state.library.filterNot { it.id in target }) }
        target.forEach { remoteTracks.remove(it) }
        viewModelScope.launch {
            controller?.let { c ->
                for (i in c.mediaItemCount - 1 downTo 0) {
                    if (c.getMediaItemAt(i).mediaId in target) c.removeMediaItem(i)
                }
            }
            val library = withContext(Dispatchers.IO) {
                var remaining = _ui.value.library
                for (id in target) {
                    remaining = app.library.remove(id)
                }
                tracks.forEach {
                    File(it.filePath).delete()
                    it.coverPath?.let { cover -> File(cover).delete() }
                    File(app.paths.lyrics, "${it.id}.json").delete()
                    WaveformExtractor.cacheFile(app.paths, it.id).delete()
                }
                remaining
            }
            _ui.update { it.copy(library = library) }
            mutateUserData { data -> target.fold(data) { acc, id -> acc.forgetTrack(id) } }
            syncFromController()
        }
    }

    /** Changes what a song is called and looks like. Its id stays, so likes and playlists do too. */
    fun editSong(id: String, title: String, artist: String, album: String, newCover: Uri?) {
        viewModelScope.launch {
            val old = _ui.value.library.firstOrNull { it.id == id } ?: return@launch
            val newArtist = artist.trim().ifEmpty { old.artist }
            try {
                val library = withContext(Dispatchers.IO) {
                    var coverPath = old.coverPath
                    if (newCover != null) {
                        // A new file name, so no image cache shows the old picture.
                        val file = File(app.paths.music, "$id-${System.currentTimeMillis()}.cover")
                        val bitmap = decodePicture(app.contentResolver, newCover, COVER_MAX_PX)
                        file.outputStream().use {
                            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) {
                                throw IOException("Couldn't save the picture.")
                            }
                        }
                        coverPath = file.absolutePath
                    }
                    val next = old.copy(
                        title = title.trim().ifEmpty { old.title },
                        artist = newArtist,
                        lookupArtist = if (newArtist == old.artist) old.lookupArtist else primaryArtist(newArtist),
                        album = album.trim(),
                        coverPath = coverPath,
                        edited = true,
                    )
                    val list = app.library.update(next)
                    if (coverPath != old.coverPath) old.coverPath?.let { File(it).delete() }
                    // A "no lyrics found" for the old name shouldn't stick to the new one.
                    if (next.title != old.title || next.artist != old.artist) app.lyrics.forgetMissing(id)
                    list
                }
                _ui.update { it.copy(library = library) }
                refreshQueueItems(id)
                syncFromController()
                val current = _ui.value.current
                if (current?.id == id && _ui.value.lyrics == LyricsState.Missing) loadLyrics(current, force = false)
                postMessage("Saved")
            } catch (e: Exception) {
                postMessage("Couldn't save: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Rebuilds a song's queue items so the notification shows its current details. */
    private fun refreshQueueItems(id: String) {
        val c = controller ?: return
        val track = tracksById()[id] ?: return
        for (i in 0 until c.mediaItemCount) {
            val item = c.getMediaItemAt(i)
            // A streaming copy is left alone: giving it the file's address would restart it.
            if (item.mediaId != id || item.mediaMetadata.extras?.getBoolean(QueueExtras.STREAM) == true) continue
            c.replaceMediaItem(i, toMediaItem(track, sourceOf(item)))
        }
    }

    fun exportTrack(id: String) {
        val track = _ui.value.library.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { MediaExporter.exportToMusic(app, track) }
                postMessage("Saved to Music/Waveline")
            } catch (e: Exception) {
                postMessage("Couldn't save: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Backup
    // ------------------------------------------------------------------------------------

    fun exportBackup(uri: Uri) {
        if (backupJob?.isActive == true) return
        if (_ui.value.downloads.any { it.pending }) {
            postMessage("Wait for downloads to finish, then export")
            return
        }
        backupJob = viewModelScope.launch {
            showBackup("Preparing the backup")
            try {
                // The picker can outlive the process, so its answer may arrive before the data is read.
                val state = _ui.first { it.loaded }
                val tracks = state.library
                val data = state.userData
                withContext(Dispatchers.IO) {
                    val out = app.contentResolver.openOutputStream(uri, "wt")
                        ?: throw IOException("Couldn't open the file.")
                    out.use {
                        BackupArchive.write(
                            out = it,
                            tracks = tracks,
                            userData = data,
                            lyricsDir = app.paths.lyrics,
                            onSong = { done, total -> showBackup("Saving song $done of $total") },
                            checkCancelled = { ensureActive() },
                        )
                    }
                }
                postMessage("Backup saved")
            } catch (e: CancellationException) {
                discard(uri)
                postMessage("Export cancelled")
                throw e
            } catch (e: Exception) {
                discard(uri)
                postMessage("Couldn't export: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _ui.update { it.copy(backup = null) }
            }
        }
    }

    fun importBackup(uri: Uri) {
        if (backupJob?.isActive == true) return
        if (_ui.value.downloads.any { it.pending }) {
            postMessage("Wait for downloads to finish, then import")
            return
        }
        backupJob = viewModelScope.launch {
            val staging = File(app.paths.music, ".import")
            var committing = false
            showBackup("Checking the backup")
            try {
                // Never merge into data that hasn't been read yet: that would overwrite it.
                val onPhone = _ui.first { it.loaded }.library.associateBy { it.id }
                val staged = withContext(Dispatchers.IO) {
                    val input = app.contentResolver.openInputStream(uri)
                        ?: throw IOException("Couldn't open the file.")
                    input.use {
                        BackupArchive.read(
                            input = it,
                            staging = staging,
                            onPhone = onPhone,
                            onSong = { done, total -> showBackup("Reading song $done of $total") },
                            checkCancelled = { ensureActive() },
                        )
                    }
                }
                // Everything is checked. From here on it runs to the end.
                committing = true
                withContext(NonCancellable) {
                    showBackup("Adding to your library", cancellable = false)
                    val library = withContext(Dispatchers.IO) {
                        val installed = BackupArchive.install(staged, onPhone, app.paths.music, app.paths.lyrics)
                        try {
                            app.library.merge(installed.tracks)
                        } catch (e: Exception) {
                            installed.newFiles.forEach { it.delete() }
                            throw e
                        }
                    }
                    _ui.update { it.copy(library = library) }
                    val known = library.mapTo(HashSet()) { it.id }
                    val merged = mutateUserData { it.mergedWith(staged.userData, known) }
                    // Saved here too, in case the UI closes before the background writer gets to it.
                    withContext(Dispatchers.IO) { app.userData.save(merged) }
                    known.forEach { remoteTracks.remove(it) }
                    syncFromController()
                    _ui.value.current?.let { loadLyrics(it, force = false) }
                    val added = staged.tracks.count { it.track.id !in onPhone }
                    postMessage("Imported ${songCount(added)}, ${staged.tracks.size - added} already here")
                }
            } catch (e: CancellationException) {
                if (!committing) postMessage("Import cancelled. Nothing was changed.")
                throw e
            } catch (e: BackupException) {
                postMessage(e.message ?: "Couldn't import that file.")
            } catch (e: Exception) {
                postMessage("Couldn't import: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { staging.deleteRecursively() }
                _ui.update { it.copy(backup = null) }
            }
        }
    }

    fun cancelBackup() {
        backupJob?.cancel()
    }

    private fun showBackup(message: String, cancellable: Boolean = true) {
        _ui.update { it.copy(backup = BackupUi(message, cancellable)) }
    }

    /** Removes a half-written export. */
    private suspend fun discard(uri: Uri) {
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
        }
    }

    // ------------------------------------------------------------------------------------
    // Messages / shared text
    // ------------------------------------------------------------------------------------

    fun postMessage(text: String) {
        _ui.update { it.copy(message = UiMessage(text)) }
    }

    fun consumeMessage() {
        _ui.update { it.copy(message = null) }
    }

    fun onSharedText(text: String?) {
        if (!text.isNullOrBlank()) _ui.update { it.copy(sharedText = text.trim()) }
    }

    fun consumeSharedText() {
        _ui.update { it.copy(sharedText = null) }
    }

    override fun onCleared() {
        tickerJob?.cancel()
        // Downloads stop with the UI; the transfer itself has to be told.
        cancelFlags.values.forEach { it.set(true) }
        // The writer coroutine dies with the scope; flush whatever edit it hadn't picked up yet.
        pendingSave.tryReceive().getOrNull()?.let { runCatching { app.userData.save(it) } }
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onCleared()
    }

    private val _playlistImport = MutableStateFlow(ImportUi())
    val playlistImport: StateFlow<ImportUi> = _playlistImport.asStateFlow()
    private var importJob: Job? = null

    fun readPlaylist(text: String) {
        if (importJob?.isCompleted == false) return
        _playlistImport.value = ImportUi(busy = true, message = "Reading the list")
        importJob = viewModelScope.launch {
            _playlistImport.value = try {
                val list = app.downloader.readPlaylist(text)
                val note = if (list.truncated) ". The link may not show the whole playlist." else ""
                ImportUi(list.name, list.tracks, message = "${list.tracks.size} songs$note")
            } catch (e: DownloadException) {
                ImportUi(message = e.message)
            }
        }
    }

    /** Puts the songs of a list in the download queue; they are collected into a playlist as they arrive. */
    fun importTracks(chosen: List<ImportTrack>) {
        if (backupJob?.isActive == true) return postMessage("Wait for the backup to finish")
        val name = _playlistImport.value.name
        val playlistId = UUID.randomUUID().toString()
        enqueueDownloads(
            chosen.map {
                DownloadItem(
                    id = ++lastDownloadId,
                    title = it.title,
                    subtitle = it.artist,
                    query = it.url,
                    wanted = it,
                    playlistId = playlistId,
                    playlistName = name,
                )
            },
        )
        _playlistImport.value = ImportUi()
    }

    fun cancelImport() {
        importJob?.cancel()
        _playlistImport.value = ImportUi()
    }

    fun resetImport() {
        _playlistImport.value = ImportUi()
    }

    // ------------------------------------------------------------------------------------
    // Settings & cache management
    // ------------------------------------------------------------------------------------

    private fun loadSettings(): AppSettings = AppSettings(
        language = AppLanguage.fromKey(prefs.getString(PREF_LANGUAGE, null)),
        font = AppFont.fromKey(prefs.getString(PREF_FONT, null)),
        accent = AccentColor.fromKey(prefs.getString(PREF_ACCENT, null)),
        theme = BackgroundTheme.fromKey(prefs.getString(PREF_THEME, null)),
        showLyrics = prefs.getBoolean(PREF_SHOW_LYRICS, true),
        lyricsAlign = LyricsAlign.fromKey(prefs.getString(PREF_LYRICS_ALIGN, null)),
        ambientPlayerBg = prefs.getBoolean(PREF_AMBIENT_BG, false),
        progressStyle = com.plauto.waveline.data.ProgressBarStyle.fromKey(prefs.getString(PREF_PROGRESS_STYLE, null)),
        waveformAnimation = prefs.getBoolean(PREF_WAVEFORM_ANIM, true),
        audioQuality = AudioQuality.fromKey(prefs.getString(PREF_AUDIO_QUALITY, null)),
        autoplaySimilar = prefs.getBoolean(PREF_AUTOPLAY_SIMILAR, true),
        equalizer = EqualizerSettings(
            enabled = prefs.getBoolean(PREF_EQ_ENABLED, false),
            preset = EqPreset.fromKey(prefs.getString(PREF_EQ_PRESET, null)),
            bandsDb = EqualizerSettings.decodeBands(prefs.getString(PREF_EQ_BANDS, null)),
            bassBoost = prefs.getInt(PREF_EQ_BASS, 0).coerceIn(0, EqualizerSettings.MAX_BASS),
        ),
    )

    fun setShowLyrics(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_SHOW_LYRICS, enabled).apply()
        _ui.update { it.copy(settings = it.settings.copy(showLyrics = enabled)) }
    }

    fun toggleShowLyrics() = setShowLyrics(!_ui.value.settings.showLyrics)

    private fun updateEqualizer(transform: (EqualizerSettings) -> EqualizerSettings) {
        val next = transform(_ui.value.settings.equalizer)
        prefs.edit()
            .putBoolean(PREF_EQ_ENABLED, next.enabled)
            .putString(PREF_EQ_PRESET, next.preset.key)
            .putString(PREF_EQ_BANDS, next.encodeBands())
            .putInt(PREF_EQ_BASS, next.bassBoost)
            .apply()
        app.audioEffects.update(next)
        _ui.update { it.copy(settings = it.settings.copy(equalizer = next)) }
    }

    fun setEqEnabled(enabled: Boolean) = updateEqualizer { it.copy(enabled = enabled) }

    fun setEqPreset(preset: EqPreset) = updateEqualizer { current ->
        if (preset == EqPreset.CUSTOM) current.copy(preset = EqPreset.CUSTOM)
        else current.copy(preset = preset, bandsDb = preset.bandsDb, bassBoost = preset.bassBoost)
    }

    fun setEqBand(index: Int, db: Int) = updateEqualizer { current ->
        val updated = current.normalizedBands().toMutableList()
        if (index in updated.indices) {
            updated[index] = db.coerceIn(EqualizerSettings.MIN_DB, EqualizerSettings.MAX_DB)
        }
        current.copy(preset = EqPreset.CUSTOM, bandsDb = updated)
    }

    fun setEqBassBoost(strength: Int) = updateEqualizer { current ->
        current.copy(
            preset = EqPreset.CUSTOM,
            bassBoost = strength.coerceIn(0, EqualizerSettings.MAX_BASS),
        )
    }

    fun resetEq() = updateEqualizer { current ->
        current.copy(preset = EqPreset.FLAT, bandsDb = EqPreset.FLAT.bandsDb, bassBoost = 0)
    }

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(PREF_LANGUAGE, language.key).apply()
        _ui.update { it.copy(settings = it.settings.copy(language = language)) }
    }

    fun setFont(font: AppFont) {
        prefs.edit().putString(PREF_FONT, font.key).apply()
        _ui.update { it.copy(settings = it.settings.copy(font = font)) }
    }

    fun setAccent(accent: AccentColor) {
        prefs.edit().putString(PREF_ACCENT, accent.key).apply()
        _ui.update { it.copy(settings = it.settings.copy(accent = accent)) }
    }

    fun setTheme(theme: BackgroundTheme) {
        prefs.edit().putString(PREF_THEME, theme.key).apply()
        _ui.update { it.copy(settings = it.settings.copy(theme = theme)) }
    }

    fun setLyricsAlign(align: LyricsAlign) {
        prefs.edit().putString(PREF_LYRICS_ALIGN, align.key).apply()
        _ui.update { it.copy(settings = it.settings.copy(lyricsAlign = align)) }
    }

    fun setAmbientPlayerBg(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_AMBIENT_BG, enabled).apply()
        _ui.update { it.copy(settings = it.settings.copy(ambientPlayerBg = enabled)) }
    }

    fun setProgressStyle(style: com.plauto.waveline.data.ProgressBarStyle) {
        prefs.edit().putString(PREF_PROGRESS_STYLE, style.key).apply()
        _ui.update { it.copy(settings = it.settings.copy(progressStyle = style)) }
    }

    fun setWaveformAnimation(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_WAVEFORM_ANIM, enabled).apply()
        _ui.update { it.copy(settings = it.settings.copy(waveformAnimation = enabled)) }
    }

    fun setAudioQuality(quality: AudioQuality) {
        val changed = _ui.value.settings.audioQuality != quality
        prefs.edit().putString(PREF_AUDIO_QUALITY, quality.key).apply()
        app.downloader.audioFormat = quality.ytdlpFormat
        _ui.update { it.copy(settings = it.settings.copy(audioQuality = quality)) }
        if (changed) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) { app.downloader.clearListenCache() }
                refreshStorageStats()
            }
        }
    }

    fun setAutoplaySimilar(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_AUTOPLAY_SIMILAR, enabled).apply()
        _ui.update { it.copy(settings = it.settings.copy(autoplaySimilar = enabled)) }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                StorageStats(
                    listenCacheBytes = app.downloader.listenCacheSizeBytes(),
                    lyricsCacheBytes = dirSizeBytes(app.paths.lyrics),
                    waveformCacheBytes = dirSizeBytes(app.paths.waveforms),
                    searchHistoryCount = _ui.value.userData.searches.size,
                )
            }
            _ui.update { it.copy(storage = stats) }
        }
    }

    fun clearListenCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.downloader.clearListenCache() }
            refreshStorageStats()
            postMessage("Cleared listen cache")
        }
    }

    fun clearLyricsCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.paths.lyrics.listFiles()?.forEach { it.delete() }
            }
            refreshStorageStats()
            postMessage("Cleared lyrics cache")
        }
    }

    fun clearWaveformCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.paths.waveforms.listFiles()?.forEach { it.delete() }
            }
            refreshStorageStats()
            postMessage("Cleared waveform cache")
        }
    }

    private fun dirSizeBytes(dir: java.io.File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // ------------------------------------------------------------------------------------
    // GitHub Release app update check & APK download
    // ------------------------------------------------------------------------------------

    fun checkForAppUpdate(manual: Boolean = false, upToDateMessage: String? = null, failedMessage: String? = null) {
        if (appUpdateCheckJob?.isActive == true) return
        appUpdateCheckJob = viewModelScope.launch {
            _ui.update { it.copy(appUpdate = it.appUpdate.copy(checking = true)) }
            try {
                val latest = withContext(Dispatchers.IO) {
                    AppUpdater.fetchLatestRelease(BuildConfig.VERSION_NAME)
                }
                val isNewer = latest != null && AppUpdater.isNewer(
                    remote = latest,
                    currentVersion = BuildConfig.VERSION_NAME,
                    buildTimeMs = BuildConfig.BUILD_TIME_MS,
                )
                if (isNewer && latest != null) {
                    _ui.update { state ->
                        val prev = state.appUpdate
                        val sameRelease = prev.release?.tagName == latest.tagName
                        state.copy(
                            appUpdate = AppUpdateUi(
                                checking = false,
                                release = latest,
                                visible = true,
                                downloading = if (sameRelease) prev.downloading else false,
                                downloadedBytes = if (sameRelease) prev.downloadedBytes else 0L,
                                totalBytes = latest.apkSizeBytes,
                                apkPath = if (sameRelease) prev.apkPath else null,
                                installRequested = false,
                                error = null,
                            ),
                        )
                    }
                } else {
                    _ui.update { it.copy(appUpdate = it.appUpdate.copy(checking = false)) }
                    if (manual && !upToDateMessage.isNullOrBlank()) {
                        postMessage(upToDateMessage)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(appUpdate = it.appUpdate.copy(checking = false)) }
                if (manual) {
                    postMessage(failedMessage ?: e.message ?: "Couldn't check for updates")
                }
            }
        }
    }

    fun downloadAppUpdate() {
        val release = _ui.value.appUpdate.release ?: return
        if (appUpdateDownloadJob?.isActive == true) return
        appUpdateCancelled.set(false)
        _ui.update {
            it.copy(
                appUpdate = it.appUpdate.copy(
                    visible = true,
                    downloading = true,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes,
                    apkPath = null,
                    installRequested = false,
                    error = null,
                ),
            )
        }
        appUpdateDownloadJob = viewModelScope.launch {
            try {
                val apkFile = withContext(Dispatchers.IO) {
                    AppUpdater.downloadApk(
                        release = release,
                        updatesDir = app.paths.appUpdates,
                        userAgentVersion = BuildConfig.VERSION_NAME,
                        isCancelled = { appUpdateCancelled.get() },
                        onProgress = { done, total ->
                            _ui.update { state ->
                                state.copy(
                                    appUpdate = state.appUpdate.copy(
                                        downloadedBytes = done,
                                        totalBytes = if (total > 0L) total else state.appUpdate.totalBytes,
                                    ),
                                )
                            }
                        },
                    )
                }
                _ui.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            downloading = false,
                            apkPath = apkFile.absolutePath,
                            installRequested = true,
                            error = null,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                _ui.update { it.copy(appUpdate = it.appUpdate.copy(downloading = false)) }
                throw e
            } catch (e: InterruptedException) {
                _ui.update { it.copy(appUpdate = it.appUpdate.copy(downloading = false, error = null)) }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            downloading = false,
                            error = e.message ?: "Download failed",
                        ),
                    )
                }
            }
        }
    }

    fun cancelAppUpdateDownload() {
        appUpdateCancelled.set(true)
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = null
        _ui.update { it.copy(appUpdate = it.appUpdate.copy(downloading = false, error = null)) }
    }

    fun consumeAppUpdateInstallRequest() {
        _ui.update { it.copy(appUpdate = it.appUpdate.copy(installRequested = false)) }
    }

    fun dismissAppUpdate() {
        if (_ui.value.appUpdate.downloading) cancelAppUpdateDownload()
        _ui.update { it.copy(appUpdate = it.appUpdate.copy(visible = false, installRequested = false)) }
    }

    private companion object {
        const val PREF_LAST_TRACK = "last_track_id"
        const val PREF_SHUFFLE = "shuffle"
        const val PREF_LANGUAGE = "language"
        const val PREF_FONT = "font"
        const val PREF_ACCENT = "accent_color"
        const val PREF_THEME = "background_theme"
        const val PREF_SHOW_LYRICS = "show_lyrics"
        const val PREF_LYRICS_ALIGN = "lyrics_align"
        const val PREF_AMBIENT_BG = "ambient_player_bg"
        const val PREF_PROGRESS_STYLE = "progress_style"
        const val PREF_WAVEFORM_ANIM = "waveform_animation"
        const val PREF_AUDIO_QUALITY = "audio_quality"
        const val PREF_AUTOPLAY_SIMILAR = "autoplay_similar"
        const val PREF_EQ_ENABLED = "eq_enabled"
        const val PREF_EQ_PRESET = "eq_preset"
        const val PREF_EQ_BANDS = "eq_bands"
        const val PREF_EQ_BASS = "eq_bass"
        const val YOUTUBE_ID_PREFIX = "Youtube-"
        const val MAX_SKIPS = 3
        const val COVER_MAX_PX = 1200

        /** Similar songs queued when playback starts / appended when the queue runs out. */
        const val INITIAL_TAIL = 20
        const val TOP_UP_SIZE = 12

        /** How many recent listens count as "heard lately" when ranking suggestions. */
        const val RECENT_WINDOW = 15

        const val LISTEN_COUNTS_AFTER_MS = 10_000L
        const val LISTEN_POLL_MS = 500L
    }
}
