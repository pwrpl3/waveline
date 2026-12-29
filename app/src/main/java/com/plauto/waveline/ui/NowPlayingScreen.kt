package com.plauto.waveline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.plauto.waveline.R
import com.plauto.waveline.data.PlaySource
import com.plauto.waveline.data.Track

/** Everything the player UI can ask for, bundled to keep composable signatures short. */
class PlayerActions(
    val onPlayPause: () -> Unit,
    val onNext: () -> Unit,
    val onPrevious: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onShuffle: () -> Unit,
    val onRepeat: () -> Unit,
    val onRefreshLyrics: () -> Unit,
    val onOpenQueue: () -> Unit,
    val onToggleLike: () -> Unit,
    val onAddToPlaylist: () -> Unit,
    val onCollapse: () -> Unit,
    val onSyncDelayStep: (Int) -> Unit,
    val onSyncDelayReset: () -> Unit,
    val onDownload: () -> Unit,
    val onChooseLyrics: () -> Unit,
    val onSyncLine: (positionMs: Long, lineTimeMs: Long) -> Unit,
    val onSleepAfter: (minutes: Int) -> Unit,
    val onSleepAfterSong: () -> Unit,
    val onSleepOff: () -> Unit,
    val onToggleLyrics: () -> Unit,
    val onOpenEqualizer: () -> Unit,
    val onGoToArtist: () -> Unit,
)

/**
 * The full-screen player (waveform + optional synced lyrics or large album artwork). MainScreen
 * slides it over the tabs when the mini player is tapped, so it holds no navigation or sheet state of its own.
 */
@Composable
fun NowPlayingScreen(ui: PlayerUi, position: State<Long>, actions: PlayerActions) {
    // Lyrics screens are meant to be read: keep the display awake while music plays, and let go on exit.
    val view = LocalView.current
    DisposableEffect(ui.isPlaying, ui.settings.showLyrics) {
        view.keepScreenOn = ui.isPlaying && ui.settings.showLyrics
        onDispose { view.keepScreenOn = false }
    }

    val coverTint = rememberCoverTint(ui.current?.coverPath, enabled = ui.settings.ambientPlayerBg)
    val targetTop = if (coverTint != null) {
        androidx.compose.ui.graphics.lerp(WaveColors.BackgroundTop, coverTint, 0.38f)
    } else {
        WaveColors.BackgroundTop
    }
    val bgTop by androidx.compose.animation.animateColorAsState(
        targetValue = targetTop,
        animationSpec = androidx.compose.animation.core.tween(600),
        label = "playerAmbientBg",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(bgTop, WaveColors.Background))),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val wide = maxWidth >= 640.dp // tablets, and phones held in landscape
            val short = maxHeight < 480.dp
            Column(Modifier.fillMaxSize()) {
                TopBar(ui, actions)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        ui.current == null -> Unit
                        wide -> WideLayout(ui, position, actions, short)
                        else -> PortraitLayout(ui, position, actions)
                    }
                }
                BottomBar(ui, actions)
            }
        }
    }
}

@Composable
private fun TopBar(ui: PlayerUi, actions: PlayerActions) {
    val song = ui.queue.firstOrNull { it.index == ui.currentIndex }
    val (caption, title) = PlaySource.headline(song?.source, ui.source) { ui.userData.playlist(it)?.name }
    Row(
        Modifier.fillMaxWidth().swipeDownToClose(actions.onCollapse).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = actions.onCollapse) {
            Icon(Icons.Rounded.KeyboardArrowDown, str(R.string.cd_close_player), tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (caption.isNotEmpty()) {
                Text(caption, color = WaveColors.TextSecondary, fontSize = 10.sp, letterSpacing = 1.5.sp)
            }
            Text(
                title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        IconButton(onClick = actions.onOpenEqualizer) {
            Icon(
                Icons.Rounded.Equalizer,
                contentDescription = str(R.string.eq_title),
                tint = if (ui.settings.equalizer.enabled) WaveColors.Accent else Color.White.copy(alpha = 0.55f),
            )
        }
        SleepTimerButton(ui.sleep, actions.onSleepAfter, actions.onSleepAfterSong, actions.onSleepOff)
    }
}

/** Dragging downwards on a header closes the player. */
@Composable
private fun Modifier.swipeDownToClose(onClose: () -> Unit): Modifier {
    val close by rememberUpdatedState(onClose)
    var dragged by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    return draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { dragged += it },
        onDragStarted = { dragged = 0f },
        onDragStopped = { velocity ->
            // Far enough, or a quick flick.
            if (dragged > threshold || (dragged > 0 && velocity > threshold * 12)) close()
            dragged = 0f
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Layouts
// ---------------------------------------------------------------------------------------------

/** Tablet / landscape: waveform + transport on the left, big lyrics on the right (or centered cover + info side-by-side when lyrics are off). */
@Composable
private fun WideLayout(ui: PlayerUi, position: State<Long>, actions: PlayerActions, short: Boolean) {
    val track = ui.current ?: return
    if (!ui.settings.showLyrics) {
        Box(
            Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.widthIn(max = 820.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(
                    track.coverPath,
                    Modifier.size(if (short) 200.dp else 280.dp),
                    cornerDp = 16,
                    targetPx = 1000,
                )
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    TrackTitle(track, Modifier.fillMaxWidth(), titleSize = if (short) 26 else 34, onArtistClick = actions.onGoToArtist)
                    Spacer(Modifier.height(if (short) 10.dp else 16.dp))
                    WaveformBlock(ui, position, actions, Modifier.height(if (short) 44.dp else 56.dp))
                    Spacer(Modifier.height(if (short) 4.dp else 10.dp))
                    TransportRow(ui, actions, Modifier.fillMaxWidth())
                }
            }
        }
        return
    }
    Row(
        Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp),
    ) {
        Column(
            Modifier.weight(0.42f).fillMaxHeight(),
            verticalArrangement = Arrangement.Center,
        ) {
            if (!short) {
                CoverArt(
                    track.coverPath,
                    Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1f).align(Alignment.CenterHorizontally),
                    cornerDp = 16,
                )
                Spacer(Modifier.height(20.dp))
            }
            TrackTitle(track, Modifier.fillMaxWidth(), titleSize = 24, onArtistClick = actions.onGoToArtist)
            Spacer(Modifier.height(14.dp))
            WaveformBlock(ui, position, actions, Modifier.height(if (short) 56.dp else 72.dp))
            Spacer(Modifier.height(if (short) 4.dp else 12.dp))
            TransportRow(ui, actions, Modifier.fillMaxWidth())
        }
        LyricsPanel(
            state = ui.lyrics,
            track = track,
            position = position,
            fontSize = if (short) 28.sp else 40.sp,
            onSeek = actions.onSeek,
            onRetry = actions.onRefreshLyrics,
            onSyncLine = actions.onSyncLine,
            modifier = Modifier.weight(0.58f).fillMaxHeight(),
            delayMs = ui.syncDelayMs,
            align = ui.settings.lyricsAlign,
        )
    }
}

/**
 * Portrait phones:
 * - Lyrics ON: compact cover + title, waveform, synced lyrics, transport at the bottom.
 * - Lyrics OFF: large centered cover artwork on top, with song title, artist, waveform, and controls pushed directly underneath.
 */
@Composable
private fun PortraitLayout(ui: PlayerUi, position: State<Long>, actions: PlayerActions) {
    val track = ui.current ?: return
    if (!ui.settings.showLyrics) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 12.dp)
                .swipeDownToClose(actions.onCollapse),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CoverArt(
                track.coverPath,
                Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1f),
                cornerDp = 18,
                targetPx = 1000,
            )
            Spacer(Modifier.height(24.dp))
            TrackTitle(track, Modifier.fillMaxWidth(), titleSize = 26, onArtistClick = actions.onGoToArtist)
            Spacer(Modifier.height(16.dp))
            WaveformBlock(ui, position, actions, Modifier.height(60.dp))
            Spacer(Modifier.height(10.dp))
            TransportRow(ui, actions, Modifier.fillMaxWidth())
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(Modifier.swipeDownToClose(actions.onCollapse), verticalAlignment = Alignment.CenterVertically) {
            CoverArt(track.coverPath, Modifier.size(60.dp), cornerDp = 10, targetPx = 240)
            Spacer(Modifier.size(14.dp))
            TrackTitle(track, Modifier.weight(1f), titleSize = 20, onArtistClick = actions.onGoToArtist)
        }
        Spacer(Modifier.height(14.dp))
        WaveformBlock(ui, position, actions, Modifier.height(60.dp))
        LyricsPanel(
            state = ui.lyrics,
            track = track,
            position = position,
            fontSize = 29.sp,
            onSeek = actions.onSeek,
            onRetry = actions.onRefreshLyrics,
            onSyncLine = actions.onSyncLine,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            delayMs = ui.syncDelayMs,
            align = ui.settings.lyricsAlign,
        )
        TransportRow(ui, actions, Modifier.fillMaxWidth())
    }
}

// ---------------------------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun TrackTitle(track: Track, modifier: Modifier, titleSize: Int, onArtistClick: () -> Unit = {}) {
    Column(modifier) {
        Text(
            track.title,
            color = Color.White,
            fontSize = titleSize.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            track.artist,
            color = WaveColors.TextSecondary,
            fontSize = (titleSize - 5).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (!track.isRemote) Modifier.clickable(onClick = onArtistClick) else Modifier,
        )
    }
}

@Composable
private fun WaveformBlock(ui: PlayerUi, position: State<Long>, actions: PlayerActions, waveModifier: Modifier) {
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    Column(Modifier.fillMaxWidth()) {
        when (ui.settings.progressStyle) {
            com.plauto.waveline.data.ProgressBarStyle.WAVEFORM -> WaveformView(
                peaks = ui.peaks,
                seed = ui.current?.id.orEmpty(),
                positionMs = { position.value }, // read lazily, in the draw phase only
                durationMs = ui.durationMs,
                isPlaying = ui.isPlaying,
                onSeek = actions.onSeek,
                modifier = waveModifier.fillMaxWidth(),
                animate = ui.settings.waveformAnimation,
                onScrubPreview = { scrubMs = it },
            )
            com.plauto.waveline.data.ProgressBarStyle.LINE -> LineProgressBar(
                positionMs = { position.value },
                durationMs = ui.durationMs,
                onSeek = actions.onSeek,
                modifier = Modifier.fillMaxWidth().height(32.dp),
                onScrubPreview = { scrubMs = it },
            )
        }
        TimeRow(position, ui.durationMs, scrubMs)
    }
}

@Composable
private fun TimeRow(position: State<Long>, durationMs: Long, scrubMs: Long?) {
    // Whole seconds only, so this text recomposes once per second instead of 30 times per second.
    val seconds by remember(position) { derivedStateOf { position.value / 1000 } }
    val elapsed = scrubMs ?: (seconds * 1000)
    val remaining = (durationMs - elapsed).coerceAtLeast(0L)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatTime(elapsed), color = if (scrubMs != null) Color.White else WaveColors.TextSecondary, fontSize = 13.sp)
        Text("-" + formatTime(remaining), color = WaveColors.TextSecondary, fontSize = 13.sp)
    }
}

@Composable
private fun TransportRow(ui: PlayerUi, actions: PlayerActions, modifier: Modifier) {
    Row(
        modifier = modifier.padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BigIcon(Icons.Rounded.SkipPrevious, str(R.string.cd_previous), 40.dp, actions.onPrevious)
        Spacer(Modifier.size(20.dp))
        BigIcon(
            if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            str(R.string.cd_play_pause),
            56.dp,
            actions.onPlayPause,
        )
        Spacer(Modifier.size(20.dp))
        BigIcon(Icons.Rounded.SkipNext, str(R.string.cd_next), 40.dp, actions.onNext)
    }
}

@Composable
private fun BigIcon(icon: ImageVector, description: String, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(size + 24.dp)) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(size))
    }
}

/** Shuffle / repeat on the left; like, playlists, 1-tap lyrics toggle, lyrics timing, and queue on the right. */
@Composable
private fun BottomBar(ui: PlayerUi, actions: PlayerActions) {
    val track = ui.current
    val hasTrack = track != null
    val liked = track != null && ui.userData.isLiked(track.id)
    val dim = Color.White.copy(alpha = 0.55f)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row {
            IconButton(onClick = actions.onShuffle, enabled = hasTrack) {
                Icon(
                    Icons.Rounded.Shuffle, str(R.string.shuffle),
                    tint = if (ui.shuffle) WaveColors.Accent else dim,
                )
            }
            IconButton(onClick = actions.onRepeat, enabled = hasTrack) {
                Icon(
                    if (ui.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    str(R.string.cd_repeat),
                    tint = if (ui.repeatMode != Player.REPEAT_MODE_OFF) WaveColors.Accent else dim,
                )
            }
        }
        Row {
            // Likes and playlists hold saved songs, so a streamed song offers Download instead.
            if (track?.isRemote == true) {
                IconButton(onClick = actions.onDownload) {
                    Icon(Icons.Rounded.Download, str(R.string.download_music), tint = Color.White)
                }
            } else {
                IconButton(onClick = actions.onToggleLike, enabled = hasTrack) {
                    Icon(
                        if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        if (liked) str(R.string.menu_remove_liked) else str(R.string.menu_add_liked),
                        tint = if (liked) WaveColors.Accent else Color.White,
                    )
                }
                IconButton(onClick = actions.onAddToPlaylist, enabled = hasTrack) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, str(R.string.add_to_playlist), tint = Color.White)
                }
            }
            // Dedicated 1-tap Lyrics On/Off toggle
            IconButton(onClick = actions.onToggleLyrics, enabled = hasTrack) {
                Icon(
                    Icons.Rounded.Lyrics,
                    contentDescription = if (ui.settings.showLyrics) str(R.string.lyrics_menu_hide) else str(R.string.lyrics_menu_show),
                    tint = if (ui.settings.showLyrics) WaveColors.Accent else dim,
                )
            }
            if (ui.settings.showLyrics) {
                LyricsMenu(
                    showLyrics = ui.settings.showLyrics,
                    delayMs = ui.syncDelayMs,
                    enabled = hasTrack,
                    onToggleLyrics = actions.onToggleLyrics,
                    onStep = actions.onSyncDelayStep,
                    onReset = actions.onSyncDelayReset,
                    onChoose = actions.onChooseLyrics,
                    onReload = actions.onRefreshLyrics,
                )
            }
            IconButton(onClick = actions.onOpenQueue) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, str(R.string.cd_queue), tint = Color.White)
            }
        }
    }
}
