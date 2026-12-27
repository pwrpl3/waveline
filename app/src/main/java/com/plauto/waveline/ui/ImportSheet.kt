package com.plauto.waveline.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSheet(
    vm: PlayerViewModel,
    onQueued: () -> Unit,
    onDismiss: () -> Unit,
    initialText: String = "",
) {
    val state by vm.playlistImport.collectAsState()
    var text by remember(initialText) { mutableStateOf(initialText) }
    var skipped by remember(state.tracks) { mutableStateOf(emptySet<Int>()) }

    LaunchedEffect(initialText) {
        if (initialText.isNotBlank()) {
            vm.resetImport()
            vm.readPlaylist(initialText)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = WaveColors.Surface,
        contentColor = Color.White,
    ) {
        Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 24.dp).padding(bottom = 20.dp)) {
            Text(state.name.ifEmpty { "Import playlist" }, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            state.message?.let { Text(it, color = WaveColors.TextSecondary, modifier = Modifier.padding(vertical = 8.dp)) }

            when {
                state.busy -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = vm::cancelImport) { Text("Cancel") }
                }
                state.tracks.isEmpty() -> {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = { Text("Playlist link, or one \"Artist - Title\" per line") },
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    )
                    Button(onClick = { vm.readPlaylist(text) }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text("Find songs")
                    }
                }
                else -> {
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(state.tracks.size) { i ->
                            val track = state.tracks[i]
                            val toggle = { skipped = if (i in skipped) skipped - i else skipped + i }
                            Row(Modifier.fillMaxWidth().clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = i !in skipped, onCheckedChange = { toggle() })
                                Column {
                                    Text(track.title, maxLines = 1)
                                    Text(track.artist, color = WaveColors.TextSecondary, fontSize = 13.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                    val chosen = state.tracks.filterIndexed { i, _ -> i !in skipped }
                    Button(
                        onClick = {
                            vm.importTracks(chosen)
                            onQueued()
                        },
                        enabled = chosen.isNotEmpty(), modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Download ${chosen.size} songs")
                    }
                }
            }
            if (!state.busy && state.name.isNotEmpty()) {
                TextButton(onClick = vm::resetImport) { Text("Start over") }
            }
        }
    }
}
