package com.example.waveline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.waveline.data.Playlist
import com.example.waveline.data.TextFold
import com.example.waveline.data.Track

/** "Add to playlist": pick one of the user's playlists or start a new one that already contains the songs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    playlists: List<Playlist>,
    trackIds: List<String>,
    onPick: (String) -> Unit,
    onNewPlaylist: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WaveColors.Surface,
        contentColor = Color.White,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Text(
                "Add to playlist",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            LazyColumn {
                item(key = "new") {
                    PickerRow(
                        title = "New playlist",
                        subtitle = null,
                        onClick = onNewPlaylist,
                        trailing = null,
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White) },
                    )
                }
                items(playlists, key = { it.id }) { playlist ->
                    val alreadyThere = trackIds.isNotEmpty() && playlist.trackIds.containsAll(trackIds)
                    PickerRow(
                        title = playlist.name,
                        subtitle = songCount(playlist.trackIds.size),
                        onClick = { onPick(playlist.id) },
                        trailing = if (alreadyThere) {
                            { Icon(Icons.Rounded.Check, contentDescription = "Already added", tint = WaveColors.Accent) }
                        } else {
                            null
                        },
                        icon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = Color.White) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)?,
    icon: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(WaveColors.SurfaceHigh),
            contentAlignment = Alignment.Center,
        ) { icon() }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = WaveColors.TextSecondary)
        }
        if (trailing != null) trailing()
    }
}

/**
 * Name (and optionally description) dialog for creating or editing a playlist.
 * When creating, a blank name is allowed: the playlist becomes "My playlist #N".
 */
@Composable
fun PlaylistNameDialog(
    title: String,
    initialName: String,
    initialDescription: String,
    showDescription: Boolean,
    confirmLabel: String,
    onConfirm: (name: String, description: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var description by rememberSaveable { mutableStateOf(initialDescription) }
    val canConfirm = name.isNotBlank() || initialName.isEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Name") },
                    placeholder = { Text("My playlist") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (showDescription) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description (optional)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name, description) }, enabled = canConfirm) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Multi-select list of library songs that aren't in the playlist yet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongPickerSheet(
    library: List<Track>,
    alreadyIn: Set<String>,
    onAdd: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    val candidates = remember(library, alreadyIn) {
        library.filter { it.id !in alreadyIn }.sortedByDescending { it.addedAt }
    }
    val tokens = TextFold.tokens(query)
    val shown = if (tokens.isEmpty()) {
        candidates
    } else {
        candidates.filter { track ->
            val haystack = TextFold.fold(track.title + " " + track.artist + " " + track.album)
            tokens.all { haystack.contains(it) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WaveColors.Surface,
        contentColor = Color.White,
    ) {
        Column(Modifier.navigationBarsPadding().imePadding()) {
            Text(
                "Add songs",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            if (candidates.isEmpty()) {
                EmptyHint("Every song in your library is already in this playlist.")
            } else {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search your songs") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(shown, key = { it.id }) { track ->
                        val checked = track.id in picked
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { picked = if (checked) picked - track.id else picked + track.id }
                                .padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverArt(track.coverPath, Modifier.size(48.dp), cornerDp = 8, targetPx = 160)
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    track.artist,
                                    fontSize = 13.sp,
                                    color = WaveColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Checkbox(checked = checked, onCheckedChange = null)
                        }
                    }
                }
                Button(
                    onClick = { onAdd(picked.toList()) },
                    enabled = picked.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Text(if (picked.isEmpty()) "Select songs" else "Add ${songCount(picked.size)}")
                }
            }
        }
    }
}
