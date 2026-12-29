package com.plauto.waveline.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.R
import com.plauto.waveline.SleepState
import com.plauto.waveline.data.SyncDelay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Everything about the current song's lyrics: turning lyrics on/off, their timing, picking another version and reloading.
 * When lyrics are off, tapping the icon turns them right back on; when on, it opens the lyrics controls menu.
 */
@Composable
fun LyricsMenu(
    showLyrics: Boolean,
    delayMs: Int,
    enabled: Boolean,
    onToggleLyrics: () -> Unit,
    onStep: (Int) -> Unit,
    onReset: () -> Unit,
    onChoose: () -> Unit,
    onReload: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = {
                if (!showLyrics) onToggleLyrics() else open = true
            },
            enabled = enabled,
        ) {
            Icon(
                Icons.Rounded.Lyrics,
                contentDescription = if (showLyrics) str(R.string.lyrics_menu_hide) else str(R.string.lyrics_menu_show),
                tint = when {
                    !showLyrics -> Color.White.copy(alpha = 0.4f)
                    delayMs != 0 -> WaveColors.Accent
                    else -> Color.White
                },
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(if (showLyrics) str(R.string.lyrics_menu_hide) else str(R.string.lyrics_menu_show)) },
                onClick = { open = false; onToggleLyrics() },
            )
            HorizontalDivider()
            Column(
                Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(str(R.string.lyrics_delay_title), color = WaveColors.TextSecondary, fontSize = 13.sp)
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StepButton("\u2212", str(R.string.lyrics_delay_earlier)) { onStep(-1) }
                    Text(
                        SyncDelay.label(delayMs),
                        color = if (delayMs == 0) Color.White else WaveColors.Accent,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .width(96.dp)
                            .clickable(onClickLabel = str(R.string.lyrics_delay_reset), onClick = onReset),
                    )
                    StepButton("+", str(R.string.lyrics_delay_later)) { onStep(1) }
                }
                Text(str(R.string.lyrics_delay_tap_reset), color = WaveColors.TextSecondary, fontSize = 11.sp)
                Text(str(R.string.lyrics_delay_hold_line), color = WaveColors.TextSecondary, fontSize = 11.sp)
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text(str(R.string.lyrics_menu_choose)) }, onClick = { open = false; onChoose() })
            DropdownMenuItem(text = { Text(str(R.string.lyrics_menu_reload)) }, onClick = { open = false; onReload() })
        }
    }
}

/** The moon at the top of the player. */
@Composable
fun SleepTimerButton(state: SleepState?, onMinutes: (Int) -> Unit, onEndOfSong: () -> Unit, onOff: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.Rounded.Bedtime,
                contentDescription = str(R.string.sleep_timer),
                tint = if (state == null) Color.White.copy(alpha = 0.55f) else WaveColors.Accent,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val status = when (state) {
                null -> str(R.string.sleep_pause_after)
                is SleepState.EndOfSong -> str(R.string.sleep_pauses_after_song)
                is SleepState.Until -> {
                    val left = (state.endsAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    str(R.string.sleep_pauses_in_min, (left + 59_999) / 60_000)
                }
            }
            Text(
                status,
                color = WaveColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
            for (minutes in listOf(15, 30, 45, 60)) {
                DropdownMenuItem(
                    text = { Text(str(R.string.sleep_minutes, minutes)) },
                    onClick = { open = false; onMinutes(minutes) },
                )
            }
            DropdownMenuItem(text = { Text(str(R.string.sleep_end_of_song)) }, onClick = { open = false; onEndOfSong() })
            if (state != null) {
                DropdownMenuItem(text = { Text(str(R.string.sleep_turn_off)) }, onClick = { open = false; onOff() })
            }
        }
    }
}

@Composable
private fun StepButton(symbol: String, description: String, onStep: () -> Unit) {
    val step by rememberUpdatedState(onStep)
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(WaveColors.SurfaceHigh)
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick {
                    step()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        step()
                        coroutineScope {
                            val repeating = launch {
                                delay(450)
                                while (true) {
                                    step()
                                    delay(90)
                                }
                            }
                            tryAwaitRelease()
                            repeating.cancel()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}
