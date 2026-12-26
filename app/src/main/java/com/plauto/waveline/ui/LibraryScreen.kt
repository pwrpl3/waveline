package com.plauto.waveline.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.R
import com.plauto.waveline.data.DownloadState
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

    // "Recents" means: most recently changed playlists, most recently downloaded artists, albums and songs.
    val playlists = remember(data.playlists, alphabetical) {
        if (alphabetical) data.playlists.sortedBy { TextFold.fold(it.name) }
        else data.playlists.sortedByDescending { it.updatedAt }
    }
    val artists = remember(index, alphabetical) {
        if (alphabetical) index.artists else index.artists.sortedByDescending { a -> a.tracks.maxOf { it.addedAt } }
    }
    val albums = remember(index, alphabetical) {
        if (alphabetical) index.albums else index.albums.sortedByDescending { a -> a.tracks.maxOf { it.addedAt } }
    }
    val songs: List<Track> = remember(ui.library, alphabetical) {
        if (alphabetical) ui.library.sortedBy { TextFold.fold(it.title) } else ui.library.sortedByDescending { it.addedAt }
    }
    val songIds = remember(songs) { songs.map { it.id } }

    val playlistLabel = stringResource(R.string.playlist_label)
    val artistLabel = stringResource(R.string.artist_label)
    val likedSongsLabel = stringResource(R.string.liked_songs)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.tab_library),
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { actions.navigate(Route.Settings) }) {
                Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings_title), tint = Color.White)
            }
            Box {
                IconButton(onClick = { addMenu = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.download_music), tint = Color.White)
                }
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.new_playlist)) },
                        onClick = {
                            addMenu = false
                            actions.openCreatePlaylist(emptyList(), true)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.import_playlist)) },
                        onClick = {
                            addMenu = false
                            showImport = true
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.download_music)) },
                        onClick = {
                            addMenu = false
                            actions.openDownload("")
                        },
                    )
                }
            }
            Box {
                IconButton(onClick = { moreMenu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.tab_library), tint = Color.White)
                }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.export_backup)) },
                        onClick = {
                            moreMenu = false
                            actions.exportBackup()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.import_backup)) },
                        onClick = {
                            moreMenu = false
                            actions.importBackup()
                        },
                    )
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (option in LibraryFilter.entries) {
                val filterLabel = when (option) {
                    LibraryFilter.All -> stringResource(R.string.filter_all)
                    LibraryFilter.Playlists -> stringResource(R.string.filter_playlists)
                    LibraryFilter.Artists -> stringResource(R.string.filter_artists)
                    LibraryFilter.Albums -> stringResource(R.string.filter_albums)
                    LibraryFilter.Songs -> stringResource(R.string.filter_songs)
                }
                Pill(filterLabel, selected = option == filter) { filterOrdinal = option.ordinal }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { alphabetical = !alphabetical }) {
                Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (alphabetical) stringResource(R.string.sort_az) else stringResource(R.string.sort_recents),
                    color = Color.White,
                    fontSize = 13.sp,
                )
            }
        }

        if (ui.downloads.isNotEmpty()) {
            val left = ui.downloads.count { it.pending }
            val failed = ui.downloads.count { it.state == DownloadState.Failed }
            val summary = when {
                left > 0 -> "Downloading \u00B7 ${songCount(left)} left"
                failed > 0 -> "Downloads \u00B7 $failed failed"
                else -> "Downloads finished"
            }
            TextButton(onClick = { actions.openDownload("") }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(summary, color = WaveColors.Accent, fontSize = 13.sp)
            }
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            val showEverything = filter == LibraryFilter.All

            if (showEverything || filter == LibraryFilter.Playlists) {
                item(key = "liked") {
                    ListRow(
                        title = likedSongsLabel,
                        subtitle = "$playlistLabel \u00B7 ${songCount(likedCount)}",
                        onClick = { actions.navigate(Route.Liked) },
                    ) { m -> LikedCover(m, cornerDp = 6) }
                }
                items(playlists, key = { "playlist/" + it.id }) { playlist ->
                    val tracks = remember(playlist.trackIds, byId) { playlist.trackIds.mapNotNull { byId[it] } }
                    ListRow(
                        title = playlist.name,
                        subtitle = "$playlistLabel \u00B7 ${songCount(tracks.size)}",
                        onClick = { actions.navigate(Route.Playlist(playlist.id)) },
                    ) { m -> PlaylistCover(tracks, m, cornerDp = 6) }
                }
                if (playlists.isEmpty() && filter == LibraryFilter.Playlists) {
                    item(key = "no-playlists") {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            EmptyHint(stringResource(R.string.empty_playlists))
                            Button(onClick = { actions.openCreatePlaylist(emptyList(), true) }) {
                                Text(stringResource(R.string.new_playlist))
                            }
                        }
                    }
                }
            }

            if (showEverything || filter == LibraryFilter.Artists) {
                items(artists, key = { "artist/" + it.key }) { artist ->
                    ListRow(
                        title = artist.name,
                        subtitle = "$artistLabel \u00B7 ${songCount(artist.tracks.size)}",
                        onClick = { actions.navigate(Route.Artist(artist.key)) },
                    ) { m -> CoverArt(artist.coverPath, m, cornerDp = 100, targetPx = 200) }
                }
                if (artists.isEmpty() && filter == LibraryFilter.Artists) {
                    item(key = "no-artists") { EmptyHint("Artists appear here once you have downloaded songs.") }
                }
            }

            if (showEverything || filter == LibraryFilter.Albums) {
                items(albums, key = { "album/" + it.key }) { album ->
                    ListRow(
                        title = album.name,
                        subtitle = "Album \u00B7 ${album.artist}",
                        onClick = { actions.navigate(Route.Album(album.key)) },
                    ) { m -> PlaylistCover(album.tracks, m, cornerDp = 6) }
                }
                if (albums.isEmpty() && filter == LibraryFilter.Albums) {
                    item(key = "no-albums") {
                        EmptyHint("Albums appear here for songs that carry album information.")
                    }
                }
            }

            if (showEverything && playlists.isEmpty() && artists.isEmpty() && albums.isEmpty() && ui.loaded) {
                item(key = "nothing-yet") {
                    EmptyHint("Download songs with + and they will show up here. Create playlists to organise them.")
                }
            }

            if (filter == LibraryFilter.Songs) {
                items(songs, key = { "song/" + it.id }) { track ->
                    TrackRow(
                        track = track,
                        ui = ui,
                        actions = actions,
                        onClick = { vm.playFrom(songIds, track.id, PlaySource(PlaySource.Kind.Songs)) },
                    )
                }
                if (songs.isEmpty() && ui.loaded) {
                    item(key = "no-songs") { EmptyHint("No songs yet. Use + to download some.") }
                }
            }
            item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
        }
    }
}
