package com.plauto.waveline.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** Deterministic, plausible-looking envelope used while the real one is still being decoded. */
private fun syntheticPeaks(seed: String): FloatArray {
    val rnd = Random(seed.hashCode().toLong())
    val offset = rnd.nextFloat() * 6f
    return FloatArray(256) { i ->
        val body = 0.45f + 0.35f * abs(sin(i * 0.19f + offset)) + 0.20f * rnd.nextFloat()
        body.coerceIn(0.12f, 1f)
    }
}

/**
 * Apple-Music-style waveform scrubber.
 *
 * - Bars before the playhead are white, bars after it are dimmed.
 * - While playing, bars near the playhead "breathe" (a travelling sine wave under a Gaussian
 *   envelope), which is the animation; it freezes smoothly when paused.
 * - Tap to seek, drag to scrub.
 * - [positionMs] is a lambda so that reading the clock only invalidates *drawing*, never composition.
 */
@Composable
fun WaveformView(
    peaks: FloatArray?,
    seed: String,
    positionMs: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    onScrubPreview: (Long?) -> Unit = {},
) {
    val loading = peaks == null
    val base = remember(peaks, seed) { peaks ?: syntheticPeaks(seed) }
    val seek by rememberUpdatedState(onSeek)
    val scrubPreview by rememberUpdatedState(onScrubPreview)
    val shouldAnimate = loading || (isPlaying && animate)

    val phase = remember { Animatable(0f) }
    LaunchedEffect(shouldAnimate) {
        if (shouldAnimate) {
            while (true) {
                phase.snapTo(0f)
                phase.animateTo((2 * PI).toFloat(), tween(1800, easing = LinearEasing))
            }
        }
    }
    val energy by animateFloatAsState(if (shouldAnimate) 1f else 0f, tween(600), label = "waveEnergy")
    var dragFraction by remember { mutableStateOf<Float?>(null) }

    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = "Playback scrubber"
                if (durationMs > 0) {
                    val current = (dragFraction ?: (positionMs().toFloat() / durationMs)).coerceIn(0f, 1f)
                    progressBarRangeInfo = ProgressBarRangeInfo(current, 0f..1f)
                    setProgress { target ->
                        seek((target.coerceIn(0f, 1f) * durationMs).toLong())
                        true
                    }
                }
            }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0) {
                        seek((offset.x / size.width).coerceIn(0f, 1f).times(durationMs).toLong())
                    }
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        dragFraction = f
                        if (durationMs > 0) scrubPreview((f * durationMs).toLong())
                    },
                    onDragEnd = {
                        val f = dragFraction
                        if (f != null && durationMs > 0) seek((f * durationMs).toLong())
                        dragFraction = null
                        scrubPreview(null)
                    },
                    onDragCancel = {
                        dragFraction = null
                        scrubPreview(null)
                    },
                ) { change, _ ->
                    change.consume()
                    val f = (change.position.x / size.width).coerceIn(0f, 1f)
                    dragFraction = f
                    if (durationMs > 0) scrubPreview((f * durationMs).toLong())
                }
            },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val barWidth = (w / 95f).coerceIn(2.5.dp.toPx(), 5.dp.toPx())
        val gap = barWidth * 0.85f
        val step = barWidth + gap
        val count = ((w + gap) / step).toInt().coerceAtLeast(8)
        val used = count * step - gap
        val startX = (w - used) / 2f + barWidth / 2f

        val progress = dragFraction
            ?: if (durationMs > 0) (positionMs().toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val playhead = progress * count
        val maxLen = h * 0.96f
        val phaseValue = phase.value
        val pulse = 0.5f + 0.5f * sin(phaseValue * 2f) // loading shimmer

        for (i in 0 until count) {
            // Average the source peaks that fall under this bar.
            val from = (i * base.size) / count
            val to = max(from + 1, ((i + 1) * base.size) / count).coerceAtMost(base.size)
            var sum = 0f
            for (j in from until to) sum += base[j]
            val amp = sum / (to - from)

            val distance = abs(i + 0.5f - playhead)
            val envelope = exp(-(distance * distance) / 72f) // Gaussian, sigma ~ 6 bars
            val wobble = 1f + energy * (0.04f + 0.24f * envelope) * sin(phaseValue + i * 0.55f)

            val length = (barWidth + (maxLen - barWidth) * amp * wobble).coerceIn(barWidth, h)
            val played = i + 0.5f <= playhead
            val color = when {
                played -> Color.White // progress shows even while the real waveform isn't ready
                loading -> Color.White.copy(alpha = 0.18f + 0.22f * pulse)
                else -> Color.White.copy(alpha = 0.28f)
            }
            val x = startX + i * step
            val half = (length - barWidth) / 2f // round caps add barWidth/2 on each end
            drawLine(
                color = color,
                start = Offset(x, h / 2f - half),
                end = Offset(x, h / 2f + half),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Clean minimal line scrubber with a smooth rounded track and interactive thumb dot.
 * Uses the same lazy [positionMs] draw-phase read and live [onScrubPreview] callbacks as [WaveformView].
 */
@Composable
fun LineProgressBar(
    positionMs: () -> Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onScrubPreview: (Long?) -> Unit = {},
) {
    val seek by rememberUpdatedState(onSeek)
    val scrubPreview by rememberUpdatedState(onScrubPreview)
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val thumbScale by animateFloatAsState(
        targetValue = if (dragFraction != null) 1.45f else 1f,
        animationSpec = tween(140),
        label = "lineThumbScale",
    )

    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = "Playback scrubber"
                if (durationMs > 0) {
                    val current = (dragFraction ?: (positionMs().toFloat() / durationMs)).coerceIn(0f, 1f)
                    progressBarRangeInfo = ProgressBarRangeInfo(current, 0f..1f)
                    setProgress { target ->
                        seek((target.coerceIn(0f, 1f) * durationMs).toLong())
                        true
                    }
                }
            }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0) {
                        seek((offset.x / size.width).coerceIn(0f, 1f).times(durationMs).toLong())
                    }
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        dragFraction = f
                        if (durationMs > 0) scrubPreview((f * durationMs).toLong())
                    },
                    onDragEnd = {
                        val f = dragFraction
                        if (f != null && durationMs > 0) seek((f * durationMs).toLong())
                        dragFraction = null
                        scrubPreview(null)
                    },
                    onDragCancel = {
                        dragFraction = null
                        scrubPreview(null)
                    },
                ) { change, _ ->
                    change.consume()
                    val f = (change.position.x / size.width).coerceIn(0f, 1f)
                    dragFraction = f
                    if (durationMs > 0) scrubPreview((f * durationMs).toLong())
                }
            },
    ) {
        val progress = when {
            dragFraction != null -> dragFraction!!
            durationMs > 0L -> (positionMs().toFloat() / durationMs).coerceIn(0f, 1f)
            else -> 0f
        }
        val trackHeight = (if (dragFraction != null) 5.dp else 4.dp).toPx()
        val thumbRadius = 6.dp.toPx() * thumbScale
        val pad = thumbRadius
        val startX = pad
        val endX = (size.width - pad).coerceAtLeast(startX)
        val centerY = size.height / 2f
        val thumbX = startX + (endX - startX) * progress

        drawLine(
            color = Color.White.copy(alpha = 0.24f),
            start = Offset(startX, centerY),
            end = Offset(endX, centerY),
            strokeWidth = trackHeight,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color.White,
            start = Offset(startX, centerY),
            end = Offset(thumbX, centerY),
            strokeWidth = trackHeight,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = Color.White,
            radius = thumbRadius,
            center = Offset(thumbX, centerY),
        )
    }
}
