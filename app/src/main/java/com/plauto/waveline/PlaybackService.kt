package com.plauto.waveline

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * The one and only owner of the audio player.
 *
 * Keeping ExoPlayer in a foreground MediaSessionService (instead of inside an Activity or
 * ViewModel) is what prevents playback conflicts: audio focus, noisy-output handling, the media
 * notification and lock-screen controls are all handled by Media3 in one place, playback survives
 * the UI being closed, and yt-dlp downloads running in Python never touch the player.
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private var keeper: QueueKeeper? = null

    private fun pushWidgetUpdate(player: Player?) {
        val item = player?.currentMediaItem
        val meta = item?.mediaMetadata
        val coverPath = meta?.artworkUri?.takeIf { it.scheme == "file" }?.path
        WavelineWidgetProvider.updateAll(
            context = this,
            title = meta?.title?.toString(),
            artist = meta?.artist?.toString(),
            coverPath = coverPath,
            isPlaying = player?.isPlaying == true,
        )
    }

    override fun onCreate() {
        super.onCreate()

        // Downloaded files pass straight through; other songs are fetched to a temporary file at load time.
        val sources = ResolvingDataSource.Factory(
            DefaultDataSource.Factory(this),
            StreamResolver((application as WavelineApp).downloader),
        )

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(sources))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK) // keeps Wi-Fi awake to fetch songs with the screen off
            .build()

        keeper = QueueKeeper(player, (application as WavelineApp).queue).also { player.addListener(it) }
        (application as WavelineApp).sleepTimer.attach(player)
        (application as WavelineApp).audioEffects.attach(player)

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = pushWidgetUpdate(player)
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = pushWidgetUpdate(player)
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = pushWidgetUpdate(player)
        })

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(object : MediaSession.Callback {
                // Controllers send items without a resolved URI; copy it back from the request metadata.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> {
                    val resolved = mediaItems.map { item ->
                        item.buildUpon()
                            .setUri(item.requestMetadata.mediaUri ?: item.localConfiguration?.uri)
                            .build()
                    }.toMutableList()
                    return Futures.immediateFuture(resolved)
                }
            })
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val player = session?.player
        when (intent?.action) {
            WavelineWidgetProvider.ACTION_PLAY_PAUSE -> {
                if (player != null && player.mediaItemCount > 0) {
                    if (player.isPlaying) player.pause() else player.play()
                    pushWidgetUpdate(player)
                }
            }
            WavelineWidgetProvider.ACTION_NEXT -> {
                if (player != null && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    pushWidgetUpdate(player)
                }
            }
            WavelineWidgetProvider.ACTION_PREV -> {
                if (player != null && player.mediaItemCount > 0) {
                    player.seekToPrevious()
                    pushWidgetUpdate(player)
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app out of Recents means "stop", even while music is playing. Minimising the
        // app or turning the screen off does not come through here, so playback carries on then.
        keeper?.saveNow() // the next launch restores this, paused
        (application as WavelineApp).sleepTimer.clear()
        session?.player?.run {
            playWhenReady = false
            stop()
            clearMediaItems()
        }
        pushWidgetUpdate(null)
        stopForeground(Service.STOP_FOREGROUND_REMOVE) // takes the media notification with it
        stopSelf() // onDestroy releases the player and session
    }

    override fun onDestroy() {
        keeper?.saveNow()
        keeper?.release()
        keeper = null
        (application as WavelineApp).sleepTimer.detach()
        (application as WavelineApp).audioEffects.detach()
        session?.run {
            player.release()
            release()
        }
        session = null
        pushWidgetUpdate(null)
        (application as WavelineApp).downloader.clearListenCache()
        super.onDestroy()
    }
}
