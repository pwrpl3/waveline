package com.example.waveline.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.waveline.data.DownloadItem
import com.example.waveline.data.DownloadState
import com.example.waveline.data.Links
import com.example.waveline.data.QueuePlanner
import com.example.waveline.data.QueueSource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The upcoming part of the queue as draggable rows: section headings and songs. */
private sealed interface QueueListRow {
    val key: String

    data class Heading(val group: QueueSource, val text: String) : QueueListRow {
        override val key: String get() = "heading-" + group.key
    }

    data class Song(val entry: QueueEntry, override val key: String) : QueueListRow
}

private fun queueRows(upcoming: List<QueueEntry>, autoHeading: String): List<QueueListRow> {
    val rows = ArrayList<QueueListRow>()
    val seen = HashMap<String, Int>() // the same song can be queued twice; keys must differ
    val groups = listOf(QueueSource.User to "Next in queue", QueueSource.Context to "Next up", QueueSource.Auto to autoHeading)
    for ((group, heading) in groups) {
        val songs = upcoming.filter { it.source == group }
        if (songs.isEmpty()) continue
        rows += QueueListRow.Heading(group, heading)
        for (entry in songs) {
            val count = (seen[entry.track.id] ?: 0) + 1
            seen[entry.track.id] = count
            rows += QueueListRow.Song(entry, "song/${entry.track.id}#$count")
        }
    }
    return rows
}

/**
 * The player queue, grouped the way it will play: what you queued yourself, the rest of the list you
 * started from, then the similar songs Waveline lined up (autoplay).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun QueueSheet(
    ui: PlayerUi,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMoveToNext: (Int) -> Unit,
    onDrag: (song: QueueEntry, above: QueueEntry?, group: QueueSource) -> Boolean,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val current = ui.queue.firstOrNull { it.index == ui.currentIndex }
    val upcoming = ui.queue.filter { it.index > ui.currentIndex }
    val nextIndex = ui.currentIndex + 1
    val seed = ui.autoplaySeed
    val autoHeading = if (seed != null) "Autoplay \u00B7 similar to \u201C${seed.title}\u201D" else "Autoplay"

    // A local copy that follows the finger; rebuilt whenever the player's queue changes.
    var rows by remember(ui.queue, ui.currentIndex, autoHeading) { mutableStateOf(queueRows(upcoming, autoHeading)) }
    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val a = rows.indexOfFirst { it.key == from.key }
        val b = rows.indexOfFirst { it.key == to.key }
        if (a >= 0 && b >= 0) rows = rows.toMutableList().apply { add(b, removeAt(a)) }
    }

    fun drop(key: String) {
        val position = rows.indexOfFirst { it.key == key }
        val moved = rows.getOrNull(position) as? QueueListRow.Song ?: return
        val original = queueRows(upcoming, autoHeading)
        if (rows == original) return // put back where it was
        val (group, before) = QueuePlanner.dropPlace(rows.map { (it as? QueueListRow.Heading)?.group }, position)
        val above = rows.filterIsInstance<QueueListRow.Song>().getOrNull(before - 1)?.entry
        if (!onDrag(moved.entry, above, group)) rows = original
    }
    // The gesture handler may outlive this composition, so it goes through the newest version.
    val latestDrop by rememberUpdatedState { key: String -> drop(key) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WaveColors.Surface,
        contentColor = Color.White,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Queue", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (upcoming.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear queue") }
            }
            LazyColumn(state = listState) {
                if (current != null) {
                    item(key = "heading-now") { QueueHeading("Now playing") }
                    item(key = "now") {
                        QueueRow(current, isCurrent = true, canMoveToNext = false, null, onJump, onRemove, onMoveToNext)
                    }
                }
                items(rows, key = { it.key }) { row ->
                    // Headings take part so a song can be dragged past them into another group.
                    ReorderableItem(reorder, key = row.key) { dragging ->
                        when (row) {
                            is QueueListRow.Heading -> QueueHeading(row.text)
                            is QueueListRow.Song -> {
                                val handle = Modifier.draggableHandle(onDragStopped = { latestDrop(row.key) })
                                val lifted = if (dragging) WaveColors.SurfaceHigh else Color.Transparent
                                Box(Modifier.background(lifted)) {
                                    QueueRow(
                                        entry = row.entry,
                                        isCurrent = false,
                                        canMoveToNext = row.entry.index > nextIndex,
                                        handle = handle,
                                        onJump = onJump,
                                        onRemove = onRemove,
                                        onMoveToNext = onMoveToNext,
                                    )
                                }
                            }
                        }
                    }
                }
                if (upcoming.isEmpty()) {
                    item(key = "empty") {
                        EmptyHint("Nothing is queued. Start a song and Waveline will line up similar ones.")
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueHeading(text: String) {
    Text(
        text,
        color = WaveColors.TextSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
    )
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    isCurrent: Boolean,
    canMoveToNext: Boolean,
    handle: Modifier?,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMoveToNext: (Int) -> Unit,
) {
    val track = entry.track
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (!isCurrent) onJump(entry.index) }
            .padding(start = 24.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(track.coverPath, Modifier.size(48.dp), cornerDp = 8, targetPx = 160)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) WaveColors.Accent else Color.White,
            )
            Text(
                track.artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
                color = WaveColors.TextSecondary,
            )
        }
        Text(formatTime(track.durationMs), fontSize = 13.sp, color = WaveColors.TextSecondary)
        if (isCurrent) {
            Spacer(Modifier.size(88.dp)) // keeps the durations aligned with the rows that have a handle and menu
        } else {
            if (handle != null) DragHandleIcon(handle)
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = Color.White.copy(alpha = 0.8f))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (canMoveToNext) {
                        DropdownMenuItem(
                            text = { Text("Play next") },
                            onClick = { menuOpen = false; onMoveToNext(entry.index) },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Remove from queue") },
                        onClick = { menuOpen = false; onRemove(entry.index) },
                    )
                }
            }
        }
    }
}

/**
 * Search or paste a link, and the download queue. Songs download one at a time, so more can be added
 * while one is running. Playlist imports show up here too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSheet(
    downloads: List<DownloadItem>,
    search: OnlineSearchUi,
    ytdlp: YtDlpUi,
    initialText: String,
    onSearch: (String) -> Unit,
    onStart: (String) -> Unit,
    onCancel: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    onCancelAll: () -> Unit,
    onClearFinished: () -> Unit,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by rememberSaveable(initialText) { mutableStateOf(initialText) }
    val focus = LocalFocusManager.current
    val isLink = Links.isLink(text)
    val pending = downloads.count { it.pending }
    // A link is one specific video, so it downloads directly. A name lists the options to pick from.
    fun submit() {
        focus.clearFocus()
        if (isLink) {
            onStart(text)
            text = ""
        } else {
            onSearch(text)
        }
    }
    // Opened with a song name already filled in: show the options straight away.
    LaunchedEffect(initialText) {
        if (initialText.isNotBlank() && !Links.isLink(initialText) && search.query.isEmpty()) onSearch(initialText)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WaveColors.Surface,
        contentColor = Color.White,
    ) {
        LazyColumn(
            Modifier.navigationBarsPadding().imePadding(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 20.dp),
        ) {
            item(key = "top") {
                Column {
                    Text("Add music", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Type a song name to choose from the matches, or paste a link (YouTube, SoundCloud, Bandcamp and more).",
                        color = WaveColors.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        placeholder = { Text("Artist - Song, or https://\u2026") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { if (text.isNotBlank()) submit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = { submit() }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text(if (isLink) "Download" else "Search")
                    }
                    if (!isLink) {
                        if (search.loading) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                        }
                        search.error?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                        val nothing = !search.loading && search.error == null && search.results.isEmpty()
                        if (search.results.isNotEmpty()) {
                            Text(
                                "Tap the ones you want to download",
                                color = WaveColors.TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                            )
                        } else if (nothing && search.query.isNotEmpty() && search.query == text.trim()) {
                            Text(
                                "No matches found.",
                                color = WaveColors.TextSecondary,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }
                }
            }

            if (!isLink) {
                items(search.results, key = { "option/" + it.videoId }) { song ->
                    val length = if (song.durationMs > 0) " \u00B7 " + formatTime(song.durationMs) else ""
                    val queued = downloads.lastOrNull { it.query == song.url }
                    val status = when {
                        queued == null -> ""
                        queued.state == DownloadState.Done -> " \u00B7 Added"
                        queued.pending -> " \u00B7 Queued"
                        else -> ""
                    }
                    ListRow(
                        title = song.title,
                        subtitle = song.channel + length + status,
                        onClick = {
                            focus.clearFocus()
                            onStart(song.url)
                        },
                    ) { m -> CoverArt(song.thumbnailUrl, m, cornerDp = 6, targetPx = 160) }
                }
            }

            if (downloads.isNotEmpty()) {
                item(key = "downloads-title") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            if (pending > 0) "Downloads \u00B7 $pending left" else "Downloads",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Row {
                            if (pending > 1) TextButton(onClick = onCancelAll) { Text("Cancel all") }
                            if (pending < downloads.size) TextButton(onClick = onClearFinished) { Text("Clear finished") }
                        }
                    }
                }
                items(downloads, key = { "download/" + it.id }) { item ->
                    DownloadRow(item, onCancel, onRetry)
                }
            }

            item(key = "ytdlp") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("yt-dlp ${ytdlp.version ?: "loading\u2026"}", fontSize = 13.sp, color = WaveColors.TextSecondary)
                        ytdlp.message?.let { Text(it, fontSize = 12.sp, color = WaveColors.TextSecondary) }
                    }
                    OutlinedButton(onClick = onUpdate, enabled = !ytdlp.updating && pending == 0) {
                        Text(if (ytdlp.updating) "Updating\u2026" else "Update yt-dlp")
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(item: DownloadItem, onCancel: (Long) -> Unit, onRetry: (Long) -> Unit) {
    val status = when (item.state) {
        DownloadState.Waiting -> "Waiting"
        DownloadState.Running -> item.message
        DownloadState.Cancelling -> "Cancelling\u2026"
        DownloadState.Done -> "Added"
        DownloadState.Failed -> item.message
        DownloadState.Cancelled -> "Cancelled"
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(
                    if (item.subtitle.isBlank()) status else item.subtitle + " \u00B7 " + status,
                    color = if (item.state == DownloadState.Failed) MaterialTheme.colorScheme.error else WaveColors.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when (item.state) {
                DownloadState.Waiting, DownloadState.Running -> IconButton(onClick = { onCancel(item.id) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel ${item.title}")
                }
                DownloadState.Failed, DownloadState.Cancelled -> TextButton(onClick = { onRetry(item.id) }) {
                    Text("Retry")
                }
                DownloadState.Done -> Icon(Icons.Rounded.Check, contentDescription = null, tint = WaveColors.Accent)
                DownloadState.Cancelling -> Unit
            }
        }
        if (item.state == DownloadState.Running) {
            val bar = Modifier.fillMaxWidth().padding(top = 6.dp)
            if (item.progress >= 0f) LinearProgressIndicator(progress = { item.progress }, modifier = bar)
            else LinearProgressIndicator(modifier = bar)
        }
    }
}
