package com.example.waveline

import android.os.Handler
import androidx.media3.common.Player
import com.example.waveline.data.QueueSource
import com.example.waveline.data.QueueStore
import com.example.waveline.data.SavedItem
import com.example.waveline.data.SavedPlace
import com.example.waveline.data.SavedStream

/** Keys of the extra data each queued MediaItem carries. */
object QueueExtras {
    const val SOURCE = "waveline.queue_source"
    const val STREAM = "waveline.stream"
    const val LOOKUP_ARTIST = "waveline.lookup_artist"
    const val DURATION = "waveline.duration_ms"
}

/**
 * Saves the queue from inside the service, so it stays current while the UI is closed. An empty
 * player is never saved: that is the service starting up or shutting down, not the user's queue.
 */
class QueueKeeper(private val player: Player, private val store: QueueStore) : Player.Listener {

    private val handler = Handler(player.applicationLooper)
    private var lastItems: List<SavedItem> = emptyList()

    private val tick = object : Runnable {
        override fun run() {
            savePlace(now = false)
            handler.postDelayed(this, SAVE_EVERY_MS)
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.contains(Player.EVENT_TIMELINE_CHANGED)) saveItems()
        if (events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED,
            )
        ) {
            savePlace(now = false)
        }
        if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
            handler.removeCallbacks(tick)
            if (player.isPlaying) handler.postDelayed(tick, SAVE_EVERY_MS)
        }
    }

    /** Call before the queue is cleared or the player released. */
    fun saveNow() {
        saveItems()
        savePlace(now = true)
    }

    fun release() = handler.removeCallbacks(tick)

    private fun savePlace(now: Boolean) {
        val id = player.currentMediaItem?.mediaId ?: return
        store.savePlace(
            SavedPlace(player.currentMediaItemIndex, id, player.currentPosition.coerceAtLeast(0L), player.repeatMode),
            now,
        )
    }

    private fun saveItems() {
        if (player.mediaItemCount == 0) return
        val items = (0 until player.mediaItemCount).map { index ->
            val item = player.getMediaItemAt(index)
            val meta = item.mediaMetadata
            val extras = meta.extras
            val stream = if (extras != null && extras.getBoolean(QueueExtras.STREAM)) {
                SavedStream(
                    title = meta.title?.toString().orEmpty(),
                    artist = meta.artist?.toString().orEmpty(),
                    lookupArtist = extras.getString(QueueExtras.LOOKUP_ARTIST).orEmpty(),
                    durationMs = extras.getLong(QueueExtras.DURATION),
                    coverUrl = meta.artworkUri?.toString(),
                )
            } else {
                null
            }
            SavedItem(item.mediaId, QueueSource.fromKey(extras?.getString(QueueExtras.SOURCE)), stream)
        }
        if (items != lastItems) {
            lastItems = items
            store.saveItems(items)
        }
    }

    private companion object {
        const val SAVE_EVERY_MS = 5_000L
    }
}
