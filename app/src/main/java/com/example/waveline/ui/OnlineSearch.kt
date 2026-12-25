package com.example.waveline.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.waveline.data.OnlineSong

/** The "YouTube" side of the Search tab. Tap a result to play it; the menu queues or saves it. */
@Composable
fun ColumnScope.OnlineSearchContent(query: String, ui: PlayerUi, actions: AppActions, focus: FocusManager) {
    val vm = actions.vm
    val state = ui.online
    val typed = query.trim()

    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        if (typed.isNotEmpty() && typed != state.query) {
            item(key = "go") {
                ListRow(
                    title = "Search YouTube for \u201C$typed\u201D",
                    subtitle = "Listen to a result or add it to your queue",
                    onClick = {
                        focus.clearFocus()
                        vm.searchOnline(typed)
                    },
                ) { m -> IconCover(m) { Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White) } }
            }
        }
        if (state.loading) {
            item(key = "loading") {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = WaveColors.Accent)
                    Spacer(Modifier.height(12.dp))
                    Text("Searching YouTube\u2026", color = WaveColors.TextSecondary)
                }
            }
        }
        val error = state.error
        if (error != null) {
            item(key = "error") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyHint(error)
                    TextButton(onClick = { vm.searchOnline(state.query) }) { Text("Try again", color = WaveColors.Accent) }
                }
            }
        }
        items(state.results, key = { it.videoId }) { song ->
            OnlineRow(
                song = song,
                busy = song.videoId in ui.preparing,
                actions = actions,
                onClick = {
                    focus.clearFocus()
                    vm.playOnline(song)
                },
            )
        }
        if (!state.loading && error == null && state.results.isEmpty()) {
            val done = state.query.isNotEmpty() && typed == state.query
            item(key = "hint") {
                EmptyHint(
                    if (done) "Nothing found on YouTube for \u201C${state.query}\u201D."
                    else "Search for a song, or paste a YouTube video link.",
                )
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun OnlineRow(song: OnlineSong, busy: Boolean, actions: AppActions, onClick: () -> Unit) {
    val vm = actions.vm
    var menuOpen by remember { mutableStateOf(false) }
    val length = if (song.durationMs > 0) " \u00B7 " + formatTime(song.durationMs) else ""

    ListRow(
        title = song.title,
        subtitle = song.channel + length,
        onClick = onClick,
        trailing = {
            if (busy) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = WaveColors.Accent, strokeWidth = 2.dp)
                }
            } else {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = Color.White.copy(alpha = 0.8f))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Play next") },
                            onClick = { menuOpen = false; vm.playOnlineNext(song) },
                        )
                        DropdownMenuItem(
                            text = { Text("Add to queue") },
                            onClick = { menuOpen = false; vm.addOnlineToQueue(song) },
                        )
                        DropdownMenuItem(
                            text = { Text("Download to library") },
                            onClick = { menuOpen = false; actions.openDownload(song.url) },
                        )
                    }
                }
            }
        },
    ) { m -> CoverArt(song.thumbnailUrl, m, cornerDp = 6, targetPx = 160) }
}
