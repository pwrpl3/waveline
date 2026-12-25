package com.plauto.waveline

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SleepState {
    /** [endsAt] is on the [SystemClock.elapsedRealtime] clock. */
    data class Until(val endsAt: Long) : SleepState
    data object EndOfSong : SleepState
}

/**
 * Pauses playback later. It belongs to the app process and drives the service's own player, so it
 * keeps running while the UI is closed. Main thread only.
 */
class SleepTimer {
    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private val _state = MutableStateFlow<SleepState?>(null)
    val state: StateFlow<SleepState?> = _state.asStateFlow()

    private val tick = object : Runnable {
        override fun run() {
            val until = _state.value as? SleepState.Until ?: return
            if (SystemClock.elapsedRealtime() >= until.endsAt) {
                player?.pause()
                clear()
            } else {
                handler.postDelayed(this, TICK_MS)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val until = _state.value as? SleepState.Until
            // Ran out while paused (the phone may have been asleep): pressing play must not pause again.
            val ranOut = playWhenReady && until != null && SystemClock.elapsedRealtime() >= until.endsAt
            if (ranOut || reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) clear()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // The last song of the queue ends playback instead of pausing.
            if (playbackState == Player.STATE_ENDED && _state.value == SleepState.EndOfSong) clear()
        }
    }

    fun attach(player: ExoPlayer) {
        this.player = player
        player.addListener(listener)
    }

    fun detach() {
        clear()
        player?.removeListener(listener)
        player = null
    }

    fun startMinutes(minutes: Int): Boolean {
        if (player == null) return false
        clear()
        _state.value = SleepState.Until(SystemClock.elapsedRealtime() + minutes * 60_000L)
        handler.postDelayed(tick, TICK_MS)
        return true
    }

    fun stopAfterSong(): Boolean {
        val active = player ?: return false
        clear()
        active.pauseAtEndOfMediaItems = true
        _state.value = SleepState.EndOfSong
        return true
    }

    fun clear() {
        handler.removeCallbacks(tick)
        player?.pauseAtEndOfMediaItems = false
        _state.value = null
    }

    private companion object {
        const val TICK_MS = 1_000L
    }
}
