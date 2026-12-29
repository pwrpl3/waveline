package com.plauto.waveline.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.R
import com.plauto.waveline.data.AlbumEntry
import com.plauto.waveline.data.LibraryIndex
import com.plauto.waveline.data.PlaySource
import com.plauto.waveline.data.Track
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

// Playlist, Liked Songs, album and artist pages. They share one header (cover, title, Play / Shuffle).

private val CoverSize = 200.dp

/**
 * Pages that point at something that no longer exists (a playlist that was deleted, the last song
 * of an artist removed) go back. Not before the library has been read from disk, though: after the
 * process was restarted the saved navigation state is restored before the data is.
 */
@Composable
private fun GoBackIfMissing(ui: PlayerUi, actions: AppActions, key: Any) {
    if (ui.loaded) {
        LaunchedEffect(key) { actions.back() }
    }
}

private fun LazyListScope.collectionHeader(
    title: String,
    subtitle: String,
    description: String,
    canPlay: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    cover: @Composable (Modifier) -> Unit,
    onSubtitleClick: (() -> Unit)? = null,
    topActions: @Composable RowScope.() -> Unit = {},
) {
    item(key = "header") {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BackButton(onBack)
                Spacer(Modifier.weight(1f))
                topActions()
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                cover(Modifier.size(CoverSize))
            }
            Text(
                title,
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
            )
            if (description.isNotBlank()) {
                Text(
                    description,
                    color = WaveColors.TextSecondary,
                    fontSize = 14.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp),
                )
            }
            Text(
                subtitle,
                color = WaveColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier
                    .then(if (onSubtitleClick != null) Modifier.clickable(onClick = onSubtitleClick) else Modifier)
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
            )
            if (canPlay) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(onClick = onPlay, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(str(R.string.play))
                    }
                    OutlinedButton(
                        onClick = onShuffle,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(str(R.string.shuffle))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Playlist
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistScreen(id: String, ui: PlayerUi, actions: AppActions) {
    val playlist = ui.userData.playlist(id)
    if (playlist == null) {
        GoBackIfMissing(ui, actions, id)
        return
    }
    val vm = actions.vm
    val byId = remember(ui.library) { ui.library.associateBy { it.id } }
    val tracks = remember(playlist.trackIds, byId) { playlist.trackIds.mapNotNull { byId[it] } }
    val ids = remember(tracks) { tracks.map { it.id } }
    val positions = remember(playlist.trackIds) {
        playlist.trackIds.withIndex().associate { (i, id) -> id to i }
    }
    var menuOpen by remember { mutableStateOf(false) }
    var filterQuery by rememberSaveable(id) { mutableStateOf("") }
    val foldedQuery = remember(filterQuery) { com.plauto.waveline.data.TextFold.fold(filterQuery.trim()) }
    val source = PlaySource(PlaySource.Kind.Playlist, playlist.id, playlist.name)
    val playlistLabel = str(R.string.playlist_label)

    // The order on screen follows the finger; it is saved when the song is let go.
    var order by remember(tracks) { mutableStateOf(tracks) }
    val visibleTracks = remember(order, foldedQuery) {
        if (foldedQuery.isEmpty()) order else order.filter {
            com.plauto.waveline.data.TextFold.fold(it.title).contains(foldedQuery) ||
                com.plauto.waveline.data.TextFold.fold(it.artist).contains(foldedQuery)
        }
    }
    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val a = order.indexOfFirst { it.id == from.key }
        val b = order.indexOfFirst { it.id == to.key }
        if (a >= 0 && b >= 0) order = order.toMutableList().apply { add(b, removeAt(a)) }
    }
    val saveOrder by rememberUpdatedState { vm.reorderPlaylist(playlist.id, order.map { it.id }) }

    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        collectionHeader(
            title = playlist.name,
            subtitle = if (tracks.isEmpty()) playlistLabel else "$playlistLabel \u00B7 ${songCount(tracks.size)} \u00B7 ${formatTotal(tracks.sumOf { it.durationMs })}",
            description = playlist.description,
            canPlay = tracks.isNotEmpty(),
            onBack = actions.back,
            onPlay = { vm.playAll(ids, shuffle = false, source) },
            onShuffle = { vm.playAll(ids, shuffle = true, source) },
            cover = { m -> PlaylistCover(tracks, m, cornerDp = 10) },
            topActions = {
                IconButton(onClick = { actions.openAddSongs(playlist.id) }) {
                    Icon(Icons.Rounded.Add, contentDescription = str(R.string.add_songs), tint = Color.White)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.cd_more_options), tint = Color.White)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(str(R.string.menu_edit_details)) },
                            onClick = { menuOpen = false; actions.openEditPlaylist(playlist.id) },
                        )
                        DropdownMenuItem(
                            text = { Text(str(R.string.delete_playlist)) },
                            onClick = { menuOpen = false; actions.confirmDeletePlaylist(playlist.id) },
                        )
                    }
                }
            },
        )
        if (tracks.isEmpty()) {
            item(key = "empty") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyHint(str(R.string.empty_playlist_detail))
                    Button(onClick = { actions.openAddSongs(playlist.id) }, enabled = ui.library.isNotEmpty()) {
                        Text(str(R.string.add_songs))
                    }
                }
            }
        } else {
            item(key = "playlist-filter") {
                InlineFilterBar(
                    query = filterQuery,
                    onQueryChange = { filterQuery = it },
                    placeholder = str(R.string.filter_playlist_placeholder),
                )
            }
            if (foldedQuery.isEmpty()) {
                items(order, key = { it.id }) { track ->
                    ReorderableItem(reorder, key = track.id) { dragging ->
                        TrackRow(
                            track = track,
                            ui = ui,
                            actions = actions,
                            onClick = { vm.playFrom(ids, track.id, source) },
                            modifier = Modifier.background(if (dragging) WaveColors.SurfaceHigh else Color.Transparent),
                            // Indices into the stored list: ids of songs that no longer exist are skipped when displayed.
                            menu = TrackMenuOptions(
                                playlistId = playlist.id,
                                position = positions[track.id] ?: -1,
                                count = playlist.trackIds.size,
                            ),
                            dragHandle = Modifier.draggableHandle(onDragStopped = { saveOrder() }),
                        )
                    }
                }
            } else {
                items(visibleTracks, key = { "filtered/" + it.id }) { track ->
                    TrackRow(
                        track = track,
                        ui = ui,
                        actions = actions,
                        onClick = { vm.playFrom(ids, track.id, source) },
                        menu = TrackMenuOptions(
                            playlistId = playlist.id,
                            position = positions[track.id] ?: -1,
                            count = playlist.trackIds.size,
                        ),
                    )
                }
            }
            item(key = "add-more") {
                TextButton(
                    onClick = { actions.openAddSongs(playlist.id) },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                ) { Text(str(R.string.add_more_songs), color = WaveColors.Accent) }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Liked Songs
// ---------------------------------------------------------------------------------------------

@Composable
fun LikedSongsScreen(ui: PlayerUi, actions: AppActions) {
    val vm = actions.vm
    val byId = remember(ui.library) { ui.library.associateBy { it.id } }
    // Most recently liked first.
    val tracks = remember(ui.userData.liked, byId) {
        ui.userData.liked.sortedByDescending { it.at }.mapNotNull { byId[it.trackId] }
    }
    val ids = remember(tracks) { tracks.map { it.id } }
    val source = PlaySource(PlaySource.Kind.Liked)
    val likedTitle = str(R.string.liked_songs)
    val playlistLabel = str(R.string.playlist_label)

    LazyColumn(Modifier.fillMaxSize()) {
        collectionHeader(
            title = likedTitle,
            subtitle = if (tracks.isEmpty()) playlistLabel else "$playlistLabel \u00B7 ${songCount(tracks.size)}",
            description = "",
            canPlay = tracks.isNotEmpty(),
            onBack = actions.back,
            onPlay = { vm.playAll(ids, shuffle = false, source) },
            onShuffle = { vm.playAll(ids, shuffle = true, source) },
            cover = { m -> LikedCover(m, cornerDp = 10) },
        )
        if (tracks.isEmpty()) {
            item(key = "empty") {
                EmptyHint(str(R.string.empty_liked_songs))
            }
        } else {
            itemsIndexed(tracks, key = { _, t -> t.id }) { _, track ->
                TrackRow(
                    track = track,
                    ui = ui,
                    actions = actions,
                    onClick = { vm.playFrom(ids, track.id, source) },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Album
// ---------------------------------------------------------------------------------------------

@Composable
fun AlbumScreen(key: String, ui: PlayerUi, index: LibraryIndex, actions: AppActions) {
    val album = index.album(key)
    if (album == null) {
        GoBackIfMissing(ui, actions, key)
        return
    }
    val vm = actions.vm
    val ids = remember(album) { album.tracks.map { it.id } }
    val source = PlaySource(PlaySource.Kind.Album, album.key, album.name)
    val albumLabel = str(R.string.album_label)

    LazyColumn(Modifier.fillMaxSize()) {
        collectionHeader(
            title = album.name,
            subtitle = "$albumLabel \u00B7 ${album.artist} \u00B7 ${songCount(album.tracks.size)} \u00B7 ${formatTotal(album.durationMs)}",
            description = "",
            canPlay = true,
            onBack = actions.back,
            onPlay = { vm.playAll(ids, shuffle = false, source) },
            onShuffle = { vm.playAll(ids, shuffle = true, source) },
            cover = { m -> PlaylistCover(album.tracks, m, cornerDp = 10) },
            onSubtitleClick = { actions.navigate(Route.Artist(album.artistKey)) },
        )
        itemsIndexed(album.tracks, key = { _, t -> t.id }) { position, track ->
            TrackRow(
                track = track,
                ui = ui,
                actions = actions,
                onClick = { vm.playFrom(ids, track.id, source) },
                number = position + 1,
                menu = TrackMenuOptions(goToAlbum = false),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Artist
// ---------------------------------------------------------------------------------------------

@Composable
fun ArtistScreen(key: String, ui: PlayerUi, index: LibraryIndex, actions: AppActions) {
    val artist = index.artist(key)
    if (artist == null) {
        GoBackIfMissing(ui, actions, key)
        return
    }
    val vm = actions.vm
    val albums: List<AlbumEntry> = remember(index, artist.key) { index.albumsOf(artist.key) }
    val ungrouped: List<Track> = remember(artist) {
        artist.tracks.filter { LibraryIndex.albumKeyOf(it) == null }
    }
    val allIds = remember(artist) { artist.tracks.map { it.id } }
    val source = PlaySource(PlaySource.Kind.Artist, artist.key, artist.name)
    val artistLabel = str(R.string.artist_label)

    LazyColumn(Modifier.fillMaxSize()) {
        collectionHeader(
            title = artist.name,
            subtitle = "$artistLabel \u00B7 ${songCount(artist.tracks.size)} \u00B7 ${formatTotal(artist.durationMs)}",
            description = "",
            canPlay = true,
            onBack = actions.back,
            onPlay = { vm.playAll(allIds, shuffle = false, source) },
            onShuffle = { vm.playAll(allIds, shuffle = true, source) },
            cover = { m -> CoverArt(artist.coverPath, m, cornerDp = 100, targetPx = 500) },
        )
        if (albums.isNotEmpty()) {
            item(key = "albums") {
                Shelf(str(R.string.filter_albums)) {
                    items(albums, key = { it.key }) { album ->
                        ShelfCard(
                            title = album.name,
                            subtitle = songCount(album.tracks.size),
                            onClick = { actions.navigate(Route.Album(album.key)) },
                        ) { m -> PlaylistCover(album.tracks, m) }
                    }
                }
            }
            albums.forEach { album ->
                val albumIds = album.tracks.map { it.id }
                val albumSource = PlaySource(PlaySource.Kind.Album, album.key, album.name)
                item(key = "album-header/" + album.key) {
                    SectionTitle(album.name)
                }
                itemsIndexed(album.tracks, key = { _, t -> "album/${album.key}/${t.id}" }) { position, track ->
                    TrackRow(
                        track = track,
                        ui = ui,
                        actions = actions,
                        onClick = { vm.playFrom(albumIds, track.id, albumSource) },
                        number = position + 1,
                        menu = TrackMenuOptions(goToArtist = false),
                    )
                }
            }
        }
        if (ungrouped.isNotEmpty()) {
            val otherIds = ungrouped.map { it.id }
            item(key = "other-header") {
                SectionTitle(if (albums.isNotEmpty()) str(R.string.other_songs) else str(R.string.filter_songs))
            }
            itemsIndexed(ungrouped, key = { _, t -> "other/" + t.id }) { position, track ->
                TrackRow(
                    track = track,
                    ui = ui,
                    actions = actions,
                    onClick = { vm.playFrom(otherIds, track.id, source) },
                    number = position + 1,
                    menu = TrackMenuOptions(goToArtist = false),
                )
            }
        }
        item(key = "bottom-space") { Spacer(Modifier.height(16.dp)) }
    }
}
