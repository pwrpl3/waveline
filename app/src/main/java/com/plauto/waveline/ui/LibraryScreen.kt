package com.plauto.waveline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.plauto.waveline.R
import com.plauto.waveline.data.DownloadState
import com.plauto.waveline.data.DuplicateFinder
import com.plauto.waveline.data.LibraryIndex
import com.plauto.waveline.data.PlaySource
import com.plauto.waveline.data.TextFold
import com.plauto.waveline.data.Track

private enum class LibraryFilter(val label: String) {
    All("All"),
    Playlists("Playlists"),
    Artists("Artists"),
    Albums("Albums"),
    Songs("Songs"),
}

@Composable
fun LibraryScreen(ui: PlayerUi, index: LibraryIndex, actions: AppActions) {
    val vm = actions.vm
    val data = ui.userData
    var filterOrdinal by rememberSaveable { mutableIntStateOf(0) }
    var alphabetical by rememberSaveable { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var selectMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var filterQuery by rememberSaveable { mutableStateOf("") }

    if (showImport) {
        ImportSheet(
            vm = vm,
            onQueued = {
                showImport = false
                actions.openDownload("") // where the imported songs show their progress
            },
            onDismiss = { showImport = false },
        )
    }
    val filter = LibraryFilter.entries[filterOrdinal.coerceIn(0, LibraryFilter.entries.lastIndex)]

    val byId = remember(ui.library) { ui.library.associateBy { it.id } }
    val likedCount = remember(data.liked, byId) { data.liked.count { it.trackId in byId } }
    val duplicateGroups = remember(ui.library) { DuplicateFinder.find(ui.library) }

    // Keep selectedIds pruned if tracks are deleted while selecting.
    val activeSelected = remember(selectedIds, byId) { selectedIds.filter { it in byId }.toSet() }
    if (activeSelected.size != selectedIds.size) selectedIds = activeSelected

    val foldedQuery = remember(filterQuery) { TextFold.fold(filterQuery.trim()) }

    // "Recents" means: most recently changed playlists, most recently downloaded artists, albums and songs.
    val playlists = remember(data.playlists, alphabetical, foldedQuery) {
        val base = if (alphabetical) data.playlists.sortedBy { TextFold.fold(it.name) }
        else data.playlists.sortedByDescending { it.updatedAt }
        if (foldedQuery.isEmpty()) base else base.filter { TextFold.fold(it.name).contains(foldedQuery) }
    }
    val artists = remember(index, alphabetical, foldedQuery) {
        val base = if (alphabetical) index.artists else index.artists.sortedByDescending { a -> a.tracks.maxOf { it.addedAt } }
        if (foldedQuery.isEmpty()) base else base.filter { TextFold.fold(it.name).contains(foldedQuery) }
    }
    val albums = remember(index, alphabetical, foldedQuery) {
        val base = if (alphabetical) index.albums else index.albums.sortedByDescending { a -> a.tracks.maxOf { it.addedAt } }
        if (foldedQuery.isEmpty()) base else base.filter {
            TextFold.fold(it.name).contains(foldedQuery) || TextFold.fold(it.artist).contains(foldedQuery)
        }
    }
    val songs: List<Track> = remember(ui.library, alphabetical, foldedQuery) {
        val base = if (alphabetical) ui.library.sortedBy { TextFold.fold(it.title) } else ui.library.sortedByDescending { it.addedAt }
        if (foldedQuery.isEmpty()) base else base.filter {
            TextFold.fold(it.title).contains(foldedQuery) ||
                TextFold.fold(it.artist).contains(foldedQuery) ||
                TextFold.fold(it.album).contains(foldedQuery)
        }
    }
    val songIds = remember(songs) { songs.map { it.id } }

    val playlistLabel = str(R.string.playlist_label)
    val artistLabel = str(R.string.artist_label)
    val albumLabel = str(R.string.album_label)
    val likedSongsLabel = str(R.string.liked_songs)

    Column(Modifier.fillMaxSize()) {
        if (selectMode) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(WaveColors.Surface)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { selectMode = false; selectedIds = emptySet() }) {
                    Icon(Icons.Rounded.Close, contentDescription = str(R.string.cancel), tint = Color.White)
                }
                Text(
                    str(R.string.selected_count, selectedIds.size),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        selectedIds = if (selectedIds.size == songs.size) emptySet() else songs.map { it.id }.toSet()
                    },
                ) {
                    Icon(Icons.Rounded.SelectAll, contentDescription = str(R.string.select_all), tint = Color.White)
                }
                IconButton(
                    enabled = selectedIds.isNotEmpty(),
                    onClick = {
                        val picked = songs.filter { it.id in selectedIds }.map { it.id }
                        picked.asReversed().forEach { vm.playNext(it) }
                        selectMode = false
                        selectedIds = emptySet()
                    },
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = str(R.string.menu_play_next),
                        tint = if (selectedIds.isNotEmpty()) Color.White else WaveColors.TextSecondary,
                    )
                }
                IconButton(
                    enabled = selectedIds.isNotEmpty(),
                    onClick = {
                        val picked = selectedIds.toList()
                        selectMode = false
                        selectedIds = emptySet()
                        actions.openAddToPlaylist(picked)
                    },
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = str(R.string.add_to_playlist),
                        tint = if (selectedIds.isNotEmpty()) Color.White else WaveColors.TextSecondary,
                    )
                }
                IconButton(
                    enabled = selectedIds.isNotEmpty(),
                    onClick = {
                        val picked = selectedIds.toList()
                        selectMode = false
                        selectedIds = emptySet()
                        actions.confirmDeleteTracks(picked)
                    },
                ) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = str(R.string.delete),
                        tint = if (selectedIds.isNotEmpty()) WaveColors.Accent else WaveColors.TextSecondary,
                    )
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    str(R.string.tab_library),
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { actions.navigate(Route.Settings) }) {
                    Icon(Icons.Rounded.Settings, contentDescription = str(R.string.settings_title), tint = Color.White)
                }
                Box {
                    IconButton(onClick = { addMenu = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = str(R.string.download_music), tint = Color.White)
                    }
                    DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(str(R.string.new_playlist)) },
                            onClick = {
                                addMenu = false
                                actions.openCreatePlaylist(emptyList(), true)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(str(R.string.import_playlist)) },
                            onClick = {
                                addMenu = false
                                showImport = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(str(R.string.download_music)) },
                            onClick = {
                                addMenu = false
                                actions.openDownload("")
                            },
                        )
                    }
                }
                Box {
                    IconButton(onClick = { moreMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.tab_library), tint = Color.White)
                    }
                    DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                        if (songs.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text(str(R.string.select_songs)) },
                                onClick = {
                                    moreMenu = false
                                    filterOrdinal = LibraryFilter.Songs.ordinal
                                    selectMode = true
                                    selectedIds = emptySet()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(str(R.string.find_duplicates)) },
                            onClick = {
                                moreMenu = false
                                actions.openDuplicates()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(str(R.string.export_backup)) },
                            onClick = {
                                moreMenu = false
                                actions.exportBackup()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(str(R.string.import_backup)) },
                            onClick = {
                                moreMenu = false
                                actions.importBackup()
                            },
                        )
                    }
                }
            }
        }

        if (!selectMode) {
            // Quick-action pill bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (ui.library.isNotEmpty()) {
                    QuickActionPill(
                        label = str(R.string.quick_shuffle_all),
                        icon = Icons.Rounded.Shuffle,
                        accent = true,
                        onClick = {
                            vm.playAll(ui.library.map { it.id }, shuffle = true, PlaySource(PlaySource.Kind.Songs))
                        },
                    )
                }
                QuickActionPill(
                    label = str(R.string.download_music),
                    icon = Icons.Rounded.Download,
                    onClick = { actions.openDownload("") },
                )
                QuickActionPill(
                    label = str(R.string.import_playlist),
                    icon = Icons.Rounded.FileDownload,
                    onClick = { showImport = true },
                )
            }

            if (ui.library.isNotEmpty()) {
                InlineFilterBar(
                    query = filterQuery,
                    onQueryChange = { filterQuery = it },
                    placeholder = str(R.string.filter_library_placeholder),
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (option in LibraryFilter.entries) {
                    val filterLabel = when (option) {
                        LibraryFilter.All -> str(R.string.filter_all)
                        LibraryFilter.Playlists -> str(R.string.filter_playlists)
                        LibraryFilter.Artists -> str(R.string.filter_artists)
                        LibraryFilter.Albums -> str(R.string.filter_albums)
                        LibraryFilter.Songs -> str(R.string.filter_songs)
                    }
                    Pill(filterLabel, selected = option == filter) { filterOrdinal = option.ordinal }
                }
            }

            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { alphabetical = !alphabetical }) {
                    Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (alphabetical) str(R.string.sort_az) else str(R.string.sort_recents),
                        color = Color.White,
                        fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (filter == LibraryFilter.Songs && songs.isNotEmpty()) {
                    TextButton(onClick = { selectMode = true; selectedIds = emptySet() }) {
                        Text(str(R.string.select_songs), color = WaveColors.Accent, fontSize = 13.sp)
                    }
                } else if (duplicateGroups.isNotEmpty()) {
                    TextButton(onClick = actions.openDuplicates) {
                        Text(
                            str(R.string.duplicates_banner, duplicateGroups.size),
                            color = WaveColors.Accent,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }

        if (ui.downloads.isNotEmpty()) {
            val left = ui.downloads.count { it.pending }
            val failed = ui.downloads.count { it.state == DownloadState.Failed }
            val summary = when {
                left > 0 -> str(R.string.downloads_left, left)
                failed > 0 -> str(R.string.downloads_failed, failed)
                else -> str(R.string.downloads_finished)
            }
            TextButton(onClick = { actions.openDownload("") }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(summary, color = WaveColors.Accent, fontSize = 13.sp)
            }
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            val showEverything = filter == LibraryFilter.All && !selectMode

            if (showEverything || (filter == LibraryFilter.Playlists && !selectMode)) {
                if (foldedQuery.isEmpty() || TextFold.fold(likedSongsLabel).contains(foldedQuery)) {
                    item(key = "liked") {
                        ListRow(
                            title = likedSongsLabel,
                            subtitle = "$playlistLabel \u00B7 ${songCount(likedCount)}",
                            onClick = { actions.navigate(Route.Liked) },
                        ) { m -> LikedCover(m, cornerDp = 6) }
                    }
                }
                items(playlists, key = { "playlist/" + it.id }) { playlist ->
                    val tracks = remember(playlist.trackIds, byId) { playlist.trackIds.mapNotNull { byId[it] } }
                    ListRow(
                        title = playlist.name,
                        subtitle = "$playlistLabel \u00B7 ${songCount(tracks.size)}",
                        onClick = { actions.navigate(Route.Playlist(playlist.id)) },
                    ) { m -> PlaylistCover(tracks, m, cornerDp = 6) }
                }
                if (playlists.isEmpty() && filter == LibraryFilter.Playlists && foldedQuery.isEmpty()) {
                    item(key = "no-playlists") {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            EmptyHint(str(R.string.empty_playlists))
                            Button(onClick = { actions.openCreatePlaylist(emptyList(), true) }) {
                                Text(str(R.string.new_playlist))
                            }
                        }
                    }
                }
            }

            if (showEverything || (filter == LibraryFilter.Artists && !selectMode)) {
                items(artists, key = { "artist/" + it.key }) { artist ->
                    ListRow(
                        title = artist.name,
                        subtitle = "$artistLabel \u00B7 ${songCount(artist.tracks.size)}",
                        onClick = { actions.navigate(Route.Artist(artist.key)) },
                    ) { m -> CoverArt(artist.coverPath, m, cornerDp = 100, targetPx = 200) }
                }
                if (artists.isEmpty() && filter == LibraryFilter.Artists && foldedQuery.isEmpty()) {
                    item(key = "no-artists") { EmptyHint(str(R.string.empty_artists)) }
                }
            }

            if (showEverything || (filter == LibraryFilter.Albums && !selectMode)) {
                items(albums, key = { "album/" + it.key }) { album ->
                    ListRow(
                        title = album.name,
                        subtitle = "$albumLabel \u00B7 ${album.artist}",
                        onClick = { actions.navigate(Route.Album(album.key)) },
                    ) { m -> PlaylistCover(album.tracks, m, cornerDp = 6) }
                }
                if (albums.isEmpty() && filter == LibraryFilter.Albums && foldedQuery.isEmpty()) {
                    item(key = "no-albums") { EmptyHint(str(R.string.empty_albums)) }
                }
            }

            if (showEverything && playlists.isEmpty() && artists.isEmpty() && albums.isEmpty() && ui.loaded && foldedQuery.isEmpty()) {
                item(key = "nothing-yet") { EmptyHint(str(R.string.empty_library)) }
            }

            if (filter == LibraryFilter.Songs || selectMode || (showEverything && foldedQuery.isNotEmpty())) {
                items(songs, key = { "song/" + it.id }) { track ->
                    if (selectMode) {
                        val isSelected = track.id in selectedIds
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedIds = if (isSelected) selectedIds - track.id else selectedIds + track.id
                                }
                                .background(if (isSelected) WaveColors.Accent.copy(alpha = 0.14f) else Color.Transparent)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isSelected) WaveColors.Accent else WaveColors.TextSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            CoverArt(track.coverPath, Modifier.size(48.dp), cornerDp = 6, targetPx = 160)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    track.title,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    track.artist,
                                    color = WaveColors.TextSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        TrackRow(
                            track = track,
                            ui = ui,
                            actions = actions,
                            onClick = { vm.playFrom(songIds, track.id, PlaySource(PlaySource.Kind.Songs)) },
                            onLongClick = {
                                selectMode = true
                                selectedIds = setOf(track.id)
                            },
                        )
                    }
                }
                if (songs.isEmpty() && ui.loaded && foldedQuery.isEmpty()) {
                    item(key = "no-songs") { EmptyHint(str(R.string.empty_songs)) }
                }
            }
            item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
        }
    }
}
