package com.plauto.waveline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.R
import com.plauto.waveline.data.LibraryIndex
import com.plauto.waveline.data.PlaySource
import com.plauto.waveline.data.SearchEngine
import com.plauto.waveline.data.SearchEntry
import com.plauto.waveline.data.SearchResults
import com.plauto.waveline.data.Track

private enum class SearchFilter(val label: String) {
    All("All"),
    Songs("Songs"),
    Artists("Artists"),
    Albums("Albums"),
    Playlists("Playlists"),
}

/** On the "All" tab each section is cut short; the other tabs show everything that matched. */
private const val ALL_TAB_SONGS = 5
private const val ALL_TAB_OTHER = 3

@Composable
fun SearchScreen(ui: PlayerUi, index: LibraryIndex, actions: AppActions) {
    val vm = actions.vm
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var filterOrdinal by rememberSaveable { mutableIntStateOf(0) }
    val filter = SearchFilter.entries[filterOrdinal.coerceIn(0, SearchFilter.entries.lastIndex)]
    var online by rememberSaveable { mutableStateOf(false) }

    fun searchYouTube() {
        online = true
        if (query.isNotBlank()) {
            focus.clearFocus()
            vm.searchOnline(query)
        }
    }

    val results = remember(query, ui.library, index, ui.userData.playlists) {
        SearchEngine.search(
            query = query,
            tracks = ui.library,
            index = index,
            playlists = ui.userData.playlists,
            labelsOf = vm::traitLabels,
        )
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.tab_search),
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        )
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill(stringResource(R.string.tab_library), selected = !online) { online = false }
            Pill(stringResource(R.string.search_youtube), selected = online) { searchYouTube() }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            placeholder = { Text(if (online) "YouTube\u2026" else stringResource(R.string.search_placeholder)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    if (online) {
                        vm.searchOnline(query)
                    } else if (query.isNotBlank()) {
                        vm.recordSearch(query)
                    }
                    focus.clearFocus()
                },
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = WaveColors.SurfaceHigh,
                unfocusedContainerColor = WaveColors.SurfaceHigh,
                focusedBorderColor = WaveColors.Accent,
                unfocusedBorderColor = Color.Transparent,
            ),
        )

        if (online) {
            OnlineSearchContent(query, ui, actions, focus)
        } else if (query.isBlank()) {
            IdleContent(
                ui = ui,
                actions = actions,
                onPickQuery = { text ->
                    query = text
                    vm.recordSearch(text)
                    focus.clearFocus()
                },
                onPickLabel = { label ->
                    query = label
                    focus.clearFocus()
                },
                focus = focus,
            )
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (option in SearchFilter.entries) {
                    Pill(option.label, selected = option == filter) { filterOrdinal = option.ordinal }
                }
            }
            ResultsContent(
                query = query,
                filter = filter,
                results = results,
                ui = ui,
                actions = actions,
                onFilter = { filterOrdinal = it.ordinal },
                focus = focus,
                onSearchYouTube = { searchYouTube() },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Nothing typed yet: recent searches and browse tiles
// ---------------------------------------------------------------------------------------------

@Composable
private fun ColumnScope.IdleContent(
    ui: PlayerUi,
    actions: AppActions,
    onPickQuery: (String) -> Unit,
    onPickLabel: (String) -> Unit,
    focus: FocusManager,
) {
    val vm = actions.vm
    val byId = remember(ui.library) { ui.library.associateBy { it.id } }
    val searches = ui.userData.searches
    val labels = remember(ui.library) { vm.browseLabels(12) }

    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        if (searches.isNotEmpty()) {
            item(key = "recent-header") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Recent searches",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                    )
                    TextButton(onClick = vm::clearSearchHistory) { Text("Clear all", color = WaveColors.Accent) }
                }
            }
            items(searches, key = { (it.trackId ?: "query") + "/" + it.query }) { entry ->
                RecentRow(
                    entry = entry,
                    track = entry.trackId?.let { byId[it] },
                    onOpenSong = { id ->
                        vm.recordSearch(entry.query, id)
                        vm.playTrack(id, PlaySource(PlaySource.Kind.Search))
                        focus.clearFocus()
                    },
                    onOpenQuery = { onPickQuery(entry.query) },
                    onRemove = { vm.removeSearch(entry) },
                )
            }
            item(key = "recent-note") {
                Text(
                    "Songs in your search history are left out of the queue Waveline builds for you, so autoplay keeps finding new music. Remove an entry to make that song eligible again.",
                    color = WaveColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        if (labels.isNotEmpty()) {
            item(key = "browse-title") { SectionTitle("Browse your library") }
            itemsIndexed(labels.chunked(2), key = { row, _ -> "tiles/$row" }) { row, pair ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    for ((column, label) in pair.withIndex()) {
                        val color = WaveColors.Tiles[(row * 2 + column) % WaveColors.Tiles.size]
                        Box(
                            Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                                .height(88.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(color)
                                .clickable { onPickLabel(label) }
                                .padding(12.dp),
                        ) {
                            Text(
                                label.replaceFirstChar { it.uppercase() },
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f).padding(horizontal = 4.dp))
                }
            }
        }
        if (searches.isEmpty() && labels.isEmpty()) {
            item(key = "empty") {
                EmptyHint("Search your downloaded songs, artists, albums and playlists. If it isn\u2019t in your library yet, you can download it from here.")
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun RecentRow(
    entry: SearchEntry,
    track: Track?,
    onOpenSong: (String) -> Unit,
    onOpenQuery: () -> Unit,
    onRemove: () -> Unit,
) {
    val remove: @Composable () -> Unit = {
        IconButton(onClick = onRemove) {
            Icon(Icons.Rounded.Close, contentDescription = "Remove from recent searches", tint = WaveColors.TextSecondary)
        }
    }
    if (track != null) {
        ListRow(
            title = track.title,
            subtitle = "Song \u00B7 ${track.artist}",
            onClick = { onOpenSong(track.id) },
            trailing = remove,
        ) { m -> CoverArt(track.coverPath, m, cornerDp = 6, targetPx = 160) }
    } else {
        ListRow(
            title = entry.query,
            subtitle = "Search",
            onClick = onOpenQuery,
            trailing = remove,
        ) { m -> IconCover(m) { Icon(Icons.Rounded.History, contentDescription = null, tint = Color.White) } }
    }
}

// ---------------------------------------------------------------------------------------------
// Results
// ---------------------------------------------------------------------------------------------

@Composable
private fun ColumnScope.ResultsContent(
    query: String,
    filter: SearchFilter,
    results: SearchResults,
    ui: PlayerUi,
    actions: AppActions,
    onFilter: (SearchFilter) -> Unit,
    focus: FocusManager,
    onSearchYouTube: () -> Unit,
) {
    val vm = actions.vm
    val all = filter == SearchFilter.All

    // Looking at a result (opening a song, an artist, ...) counts as part of your search history.
    fun noteSearch(trackId: String? = null) {
        vm.recordSearch(query, trackId)
        focus.clearFocus()
    }
    val byId = remember(ui.library) { ui.library.associateBy { it.id } }

    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        if (results.isEmpty) {
            item(key = "none") { EmptyHint("No matches in your library for \u201C${query.trim()}\u201D.") }
        }

        if ((all || filter == SearchFilter.Songs) && results.songs.isNotEmpty()) {
            val songs = if (all) results.songs.take(ALL_TAB_SONGS) else results.songs
            if (all) item(key = "songs-title") { SectionTitle("Songs") }
            items(songs, key = { "song/" + it.id }) { track ->
                TrackRow(
                    track = track,
                    ui = ui,
                    actions = actions,
                    onClick = {
                        noteSearch(track.id)
                        vm.playTrack(track.id, PlaySource(PlaySource.Kind.Search))
                    },
                )
            }
            if (all && results.songs.size > ALL_TAB_SONGS) {
                item(key = "songs-more") {
                    TextButton(onClick = { onFilter(SearchFilter.Songs) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text("Show all ${results.songs.size} songs", color = WaveColors.Accent)
                    }
                }
            }
        }

        if ((all || filter == SearchFilter.Artists) && results.artists.isNotEmpty()) {
            if (all) item(key = "artists-title") { SectionTitle("Artists") }
            val artists = if (all) results.artists.take(ALL_TAB_OTHER) else results.artists
            items(artists, key = { "artist/" + it.key }) { artist ->
                ListRow(
                    title = artist.name,
                    subtitle = "Artist \u00B7 ${songCount(artist.tracks.size)}",
                    onClick = {
                        noteSearch()
                        actions.navigate(Route.Artist(artist.key))
                    },
                ) { m -> CoverArt(artist.coverPath, m, cornerDp = 100, targetPx = 200) }
            }
        }

        if ((all || filter == SearchFilter.Albums) && results.albums.isNotEmpty()) {
            if (all) item(key = "albums-title") { SectionTitle("Albums") }
            val albums = if (all) results.albums.take(ALL_TAB_OTHER) else results.albums
            items(albums, key = { "album/" + it.key }) { album ->
                ListRow(
                    title = album.name,
                    subtitle = "Album \u00B7 ${album.artist}",
                    onClick = {
                        noteSearch()
                        actions.navigate(Route.Album(album.key))
                    },
                ) { m -> PlaylistCover(album.tracks, m, cornerDp = 6) }
            }
        }

        if ((all || filter == SearchFilter.Playlists) && results.playlists.isNotEmpty()) {
            if (all) item(key = "playlists-title") { SectionTitle("Playlists") }
            val playlists = if (all) results.playlists.take(ALL_TAB_OTHER) else results.playlists
            items(playlists, key = { "playlist/" + it.id }) { playlist ->
                ListRow(
                    title = playlist.name,
                    subtitle = "Playlist \u00B7 ${songCount(playlist.trackIds.count { it in byId })}",
                    onClick = {
                        noteSearch()
                        actions.navigate(Route.Playlist(playlist.id))
                    },
                ) { m -> PlaylistCover(playlist.trackIds.mapNotNull { byId[it] }, m, cornerDp = 6) }
            }
        }

        if (!results.isEmpty && when (filter) {
                SearchFilter.All -> false
                SearchFilter.Songs -> results.songs.isEmpty()
                SearchFilter.Artists -> results.artists.isEmpty()
                SearchFilter.Albums -> results.albums.isEmpty()
                SearchFilter.Playlists -> results.playlists.isEmpty()
            }
        ) {
            item(key = "none-in-filter") {
                EmptyHint("No ${filter.label.lowercase()} match \u201C${query.trim()}\u201D. Try the All tab.")
            }
        }

        item(key = "youtube") {
            ListRow(
                title = "Search YouTube for \u201C${query.trim()}\u201D",
                subtitle = "Listen without saving it",
                onClick = onSearchYouTube,
            ) { m -> IconCover(m) { Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White) } }
        }

        // Always offered: the song you want may not be downloaded yet.
        item(key = "download") {
            ListRow(
                title = "Download \u201C${query.trim()}\u201D from the web",
                subtitle = "Find it online and add it to your library",
                onClick = {
                    focus.clearFocus()
                    actions.openDownload(query.trim())
                },
            ) { m -> IconCover(m) { Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White) } }
        }
        item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
    }
}
