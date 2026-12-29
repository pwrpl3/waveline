package com.plauto.waveline.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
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
import com.plauto.waveline.R
import com.plauto.waveline.data.OnlineSong

/** The "YouTube" side of the Search tab. Tap a result to play it; tap Download to save it right away. */
@Composable
fun ColumnScope.OnlineSearchContent(query: String, ui: PlayerUi, actions: AppActions, focus: FocusManager) {
    val vm = actions.vm
    val state = ui.online
    val typed = query.trim()

    val downloadedIds = remember(ui.library) { ui.library.map { it.id }.toSet() }
    val downloadedUrls = remember(ui.library) { ui.library.map { it.sourceUrl }.toSet() }
    val activeQueries = remember(ui.downloads) {
        ui.downloads.filter { it.pending }.map { it.query }.toSet()
    }

    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        if (typed.isNotEmpty() && typed != state.query) {
            item(key = "go") {
                ListRow(
                    title = str(R.string.search_youtube_for, typed),
                    subtitle = str(R.string.search_youtube_sub),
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
                    Text(str(R.string.searching_youtube), color = WaveColors.TextSecondary)
                }
            }
        }
        val error = state.error
        if (error != null) {
            item(key = "error") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyHint(error)
                    TextButton(onClick = { vm.searchOnline(state.query) }) { Text(str(R.string.retry), color = WaveColors.Accent) }
                }
            }
        }
        items(state.results, key = { it.videoId }) { song ->
            val localId = "Youtube-${song.videoId}"
            val isDownloaded = localId in downloadedIds || song.url in downloadedUrls
            val isDownloading = song.url in activeQueries
            OnlineRow(
                song = song,
                busy = song.videoId in ui.preparing,
                downloaded = isDownloaded,
                downloading = isDownloading,
                actions = actions,
                onPlay = {
                    focus.clearFocus()
                    vm.playOnline(song)
                },
                onDownload = {
                    focus.clearFocus()
                    vm.startDownload(song.url)
                },
            )
        }
        if (!state.loading && error == null && state.results.isEmpty()) {
            val done = state.query.isNotEmpty() && typed == state.query
            item(key = "hint") {
                EmptyHint(
                    if (done) str(R.string.search_youtube_empty, state.query)
                    else str(R.string.search_youtube_hint),
                )
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun OnlineRow(
    song: OnlineSong,
    busy: Boolean,
    downloaded: Boolean,
    downloading: Boolean,
    actions: AppActions,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
) {
    val vm = actions.vm
    var menuOpen by remember { mutableStateOf(false) }
    val length = if (song.durationMs > 0) " \u00B7 " + formatTime(song.durationMs) else ""

    ListRow(
        title = song.title,
        subtitle = song.channel + length,
        onClick = onPlay,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (busy) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = WaveColors.Accent, strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(onClick = onPlay, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = str(R.string.play),
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                when {
                    downloaded -> {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = str(R.string.downloaded),
                                tint = WaveColors.Accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    downloading -> {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = WaveColors.Accent, strokeWidth = 2.dp)
                        }
                    }
                    else -> {
                        IconButton(onClick = onDownload, modifier = Modifier.size(40.dp)) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = str(R.string.download_music),
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.cd_more_options), tint = Color.White.copy(alpha = 0.7f))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(str(R.string.menu_play_next)) },
                            onClick = { menuOpen = false; vm.playOnlineNext(song) },
                        )
                        DropdownMenuItem(
                            text = { Text(str(R.string.menu_add_to_queue)) },
                            onClick = { menuOpen = false; vm.addOnlineToQueue(song) },
                        )
                        if (!downloaded) {
                            DropdownMenuItem(
                                text = { Text(str(R.string.download_music)) },
                                onClick = { menuOpen = false; onDownload() },
                            )
                        }
                    }
                }
            }
        },
    ) { m -> CoverArt(song.thumbnailUrl, m, cornerDp = 6, targetPx = 160) }
}
