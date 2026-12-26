package com.plauto.waveline.ui

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.data.LrcParser
import com.plauto.waveline.data.LyricLine
import com.plauto.waveline.data.Lyrics
import com.plauto.waveline.data.LyricsState
import androidx.compose.ui.res.stringResource
import com.plauto.waveline.R
import com.plauto.waveline.data.LyricsAlign
import com.plauto.waveline.data.SyncDelay
import com.plauto.waveline.data.Track

/** The right-hand column (or the main area on phones): large, synchronised, scrolling lyrics. */
@Composable
fun LyricsPanel(
    state: LyricsState,
    track: Track?,
    position: State<Long>,
    fontSize: TextUnit,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    onSyncLine: (positionMs: Long, lineTimeMs: Long) -> Unit,
    modifier: Modifier = Modifier,
    delayMs: Int = 0,
    align: LyricsAlign = LyricsAlign.LEFT,
) {
    Box(modifier = modifier) {
        when (state) {
            is LyricsState.Idle -> Unit
            is LyricsState.Loading -> CenterMessage {
                CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.7f),
                    strokeWidth = 3.dp,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                Text(stringResource(R.string.lyrics_loading), color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp)
            }
            is LyricsState.Missing -> CenterMessage {
                Text(
                    stringResource(R.string.lyrics_missing_title),
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.lyrics_missing_body, track?.title.orEmpty()),
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                )
                RetryButton(onRetry)
            }
            is LyricsState.Failed -> CenterMessage {
                Text(
                    state.message,
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                RetryButton(onRetry)
            }
            is LyricsState.Ready -> {
                val lyrics = state.lyrics
                key(track?.id) {
                    when {
                        lyrics.instrumental && !lyrics.hasSynced && lyrics.plain == null -> CenterMessage {
                            Text(stringResource(R.string.lyrics_instrumental), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        }
                        lyrics.hasSynced -> SyncedLyrics(lyrics.synced, position, fontSize, delayMs, align, onSeek, onSyncLine)
                        else -> PlainLyrics(lyrics, fontSize, align)
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterMessage(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun RetryButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.14f), contentColor = Color.White),
    ) { Text(stringResource(R.string.retry)) }
}

private const val LOOKAHEAD_MS = 100L
private const val MANUAL_SCROLL_GRACE_MS = 3_000L

@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>,
    position: State<Long>,
    fontSize: TextUnit,
    delayMs: Int,
    align: LyricsAlign,
    onSeek: (Long) -> Unit,
    onSyncLine: (positionMs: Long, lineTimeMs: Long) -> Unit,
) {
    val listState = rememberLazyListState()
    // Only changes when the highlighted line changes -> recomposes ~once per lyric line, not per frame.
    val active by remember(lines, delayMs) {
        derivedStateOf { LrcParser.activeIndex(lines, SyncDelay.lyricClock(position.value, delayMs) + LOOKAHEAD_MS) }
    }
    var lastTouchAt by remember { mutableLongStateOf(0L) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Observe (never consume) touches so manual scrolling pauses auto-follow for a moment.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    lastTouchAt = SystemClock.elapsedRealtime()
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        lastTouchAt = SystemClock.elapsedRealtime()
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        LaunchedEffect(active) {
            val userIsBrowsing = SystemClock.elapsedRealtime() - lastTouchAt < MANUAL_SCROLL_GRACE_MS
            if (!userIsBrowsing) listState.animateScrollToItem(active.coerceAtLeast(0), 0)
        }

        LazyColumn(
            state = listState,
            // Top padding parks the active line ~30% down the pane, like Apple Music.
            contentPadding = PaddingValues(top = maxHeight * 0.30f, bottom = maxHeight * 0.55f),
            modifier = Modifier.fillMaxSize().fadingEdges(),
        ) {
            itemsIndexed(lines, key = { index, _ -> index }) { index, line ->
                LyricRow(
                    text = line.text,
                    index = index,
                    active = active,
                    fontSize = fontSize,
                    align = align,
                    position = position,
                    onTap = { onSeek(SyncDelay.seekTarget(line.timeMs, delayMs)) },
                    onSungNow = { pressedAt -> onSyncLine(pressedAt, line.timeMs) },
                )
            }
        }
    }
}

/** Tap seeks to the line. Long-press says "this line is being sung now" and moves the lyrics to match. */
@Composable
private fun LyricRow(
    text: String,
    index: Int,
    active: Int,
    fontSize: TextUnit,
    align: LyricsAlign,
    position: State<Long>,
    onTap: () -> Unit,
    onSungNow: (positionMs: Long) -> Unit,
) {
    val tap by rememberUpdatedState(onTap)
    val sungNow by rememberUpdatedState(onSungNow)
    val haptics = LocalHapticFeedback.current
    val isActive = index == active
    val targetAlpha = when {
        isActive -> 1f
        index < active -> 0.28f // already sung
        else -> 0.42f // coming up
    }
    val alphaValue by animateFloatAsState(targetAlpha, tween(400), label = "lyricAlpha")
    val scaleValue by animateFloatAsState(if (isActive) 1f else 0.93f, tween(400), label = "lyricScale")
    val centered = align == LyricsAlign.CENTER

    Text(
        text = text.ifBlank { "\u266A" },
        color = Color.White,
        fontSize = fontSize,
        lineHeight = fontSize * 1.18f,
        fontWeight = FontWeight.Bold,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(position) {
                // The song moves on while a finger rests, so remember where it was when it went down.
                var pressedAt = 0L
                detectTapGestures(
                    onPress = { pressedAt = position.value },
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        sungNow(pressedAt)
                    },
                    onTap = { tap() },
                )
            }
            .semantics {
                onClick(label = "Play from this line") {
                    tap()
                    true
                }
                onLongClick(label = "This line is being sung now") {
                    sungNow(position.value)
                    true
                }
            }
            .padding(vertical = 10.dp, horizontal = 4.dp)
            .graphicsLayer {
                alpha = alphaValue
                scaleX = scaleValue
                scaleY = scaleValue
                transformOrigin = TransformOrigin(if (centered) 0.5f else 0f, 0.5f)
            },
    )
}

@Composable
private fun PlainLyrics(lyrics: Lyrics, fontSize: TextUnit, align: LyricsAlign) {
    val lines = remember(lyrics) { lyrics.plainLines }
    val textAlign = if (align == LyricsAlign.CENTER) TextAlign.Center else TextAlign.Start
    LazyColumn(
        contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp),
        modifier = Modifier.fillMaxSize().fadingEdges(),
    ) {
        item {
            Text(
                stringResource(R.string.lyrics_unsynced),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
        itemsIndexed(lines) { _, line ->
            Text(
                text = line.ifBlank { " " },
                color = Color.White.copy(alpha = 0.88f),
                fontSize = fontSize * 0.72f,
                lineHeight = fontSize * 0.72f * 1.3f,
                fontWeight = FontWeight.SemiBold,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp),
            )
        }
    }
}

/** Fades the top and bottom of a scrolling pane into the background. */
private fun Modifier.fadingEdges(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.07f to Color.Black,
                0.88f to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
