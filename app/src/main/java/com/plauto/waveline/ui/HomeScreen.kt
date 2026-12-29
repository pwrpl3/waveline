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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.R
import com.plauto.waveline.data.ArtistEntry
import com.plauto.waveline.data.LibraryIndex
import com.plauto.waveline.data.PlaySource
import com.plauto.waveline.data.Playlist
import com.plauto.waveline.data.Track
import java.util.Calendar

private const val SHELF_SIZE = 12

private fun timeGreetingRes(): Int = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> R.string.greeting_morning
    in 12..17 -> R.string.greeting_afternoon
    else -> R.string.greeting_evening
}

@Composable
fun HomeScreen(ui: PlayerUi, index: LibraryIndex, actions: AppActions) {
    val vm = actions.vm
    val data = ui.userData
    val byId = remember(ui.library) { ui.library.associateBy { it.id } }
    val greetingRes = remember { timeGreetingRes() }

    val recent: List<Track> = remember(data.plays, byId) {
        data.recentTrackIds(SHELF_SIZE).mapNotNull { byId[it] }
    }
    val recentlyAdded: List<Track> = remember(ui.library) {
        ui.library.sortedByDescending { it.addedAt }.take(SHELF_SIZE)
    }
    val topArtists = remember(index, data.plays) {
        val counts = data.playCounts
        index.artists
            .sortedWith(
                compareByDescending<ArtistEntry> { a -> a.tracks.sumOf { counts[it.id] ?: 0 } }
                    .thenByDescending { it.tracks.size },
            )
            .take(SHELF_SIZE)
    }
    val playlists: List<Playlist> = remember(data.playlists) { data.playlists.sortedByDescending { it.updatedAt } }

    // "More like <song>": based on what you played last, or failing that, what you liked last.
    // Remembered so the shelf doesn't reshuffle on every recomposition. It uses the same rules as the
    // queue, so songs from your search history never show up here either.
    val seed: Track? = recent.firstOrNull() ?: data.liked.firstOrNull()?.let { byId[it.trackId] }
    val similar: List<Track> = remember(seed?.id, ui.library, data.searches) {
        if (seed == null) emptyList() else vm.similarTo(seed, SHELF_SIZE)
    }

    if (!ui.loaded) {
        Box(Modifier.fillMaxSize())
        return
    }

    val greeting = str(greetingRes)
    val recentlyPlayedLabel = str(R.string.recently_played)
    val yourArtistsLabel = str(R.string.your_artists)
    val recentlyAddedLabel = str(R.string.recently_added)
    val yourPlaylistsLabel = str(R.string.your_playlists)
    val moreLikeLabel = seed?.let { str(R.string.more_like, it.title) }

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "greeting") {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    greeting,
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { actions.openDownload("") }) {
                    Icon(Icons.Rounded.Add, contentDescription = str(R.string.download_music), tint = Color.White)
                }
                IconButton(onClick = { actions.navigate(Route.Settings) }) {
                    Icon(Icons.Rounded.Settings, contentDescription = str(R.string.settings_title), tint = Color.White)
                }
            }
        }

        item(key = "quick-actions") {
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
                    onClick = actions.openImport,
                )
            }
        }

        if (ui.library.isEmpty()) {
            item(key = "empty") {
                Column(
                    Modifier.fillMaxWidth().padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EmptyHint(str(R.string.home_empty_hint))
                    Button(onClick = { actions.openDownload("") }) { Text(str(R.string.download_music)) }
                }
            }
            return@LazyColumn
        }

        item(key = "quick") {
            QuickAccess(playlists.take(5), byId, actions)
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") { TrackShelf(recentlyPlayedLabel, recent, actions) }
        }
        if (seed != null && similar.isNotEmpty() && moreLikeLabel != null) {
            item(key = "similar") { TrackShelf(moreLikeLabel, similar, actions) }
        }
        if (topArtists.isNotEmpty()) {
            item(key = "artists") {
                Shelf(yourArtistsLabel) {
                    items(topArtists, key = { it.key }) { artist ->
                        ShelfCard(
                            title = artist.name,
                            subtitle = songCount(artist.tracks.size),
                            onClick = { actions.navigate(Route.Artist(artist.key)) },
                            centered = true,
                        ) { m -> CoverArt(artist.coverPath, m, cornerDp = 100, targetPx = 300) }
                    }
                }
            }
        }
        if (recentlyAdded.isNotEmpty()) {
            item(key = "added") { TrackShelf(recentlyAddedLabel, recentlyAdded, actions) }
        }
        if (playlists.isNotEmpty()) {
            item(key = "playlists") {
                Shelf(yourPlaylistsLabel) {
                    items(playlists.take(SHELF_SIZE), key = { it.id }) { playlist ->
                        val resolved = remember(playlist.trackIds, byId) { playlist.trackIds.mapNotNull { byId[it] } }
                        ShelfCard(
                            title = playlist.name,
                            subtitle = songCount(resolved.size),
                            onClick = { actions.navigate(Route.Playlist(playlist.id)) },
                        ) { m -> PlaylistCover(resolved, m) }
                    }
                }
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun TrackShelf(title: String, tracks: List<Track>, actions: AppActions) {
    Shelf(title) {
        items(tracks, key = { it.id }) { track ->
            ShelfCard(
                title = track.title,
                subtitle = track.artist,
                onClick = { actions.vm.playTrack(track.id) },
            ) { m -> CoverArt(track.coverPath, m, cornerDp = 8, targetPx = 300) }
        }
    }
}

/** Liked Songs plus the most recently changed playlists, as a two-column grid of compact tiles. */
@Composable
private fun QuickAccess(
    playlists: List<Playlist>,
    byId: Map<String, Track>,
    actions: AppActions,
) {
    val likedLabel = str(R.string.liked_songs)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
        val tiles = buildList<QuickTile> {
            add(
                QuickTile(likedLabel, { actions.navigate(Route.Liked) }) { m -> LikedCover(m, cornerDp = 0) },
            )
            for (playlist in playlists) {
                val resolved = remember(playlist.trackIds, byId) { playlist.trackIds.mapNotNull { byId[it] } }
                add(
                    QuickTile(playlist.name, { actions.navigate(Route.Playlist(playlist.id)) }) { m ->
                        PlaylistCover(resolved, m, cornerDp = 0)
                    },
                )
            }
        }
        for (pair in tiles.chunked(2)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                for ((i, tile) in pair.withIndex()) {
                    Box(Modifier.weight(1f).padding(horizontal = 4.dp)) { QuickTileView(tile) }
                    if (i == 0 && pair.size == 1) Spacer(Modifier.weight(1f).padding(horizontal = 4.dp))
                }
            }
        }
    }
}

private class QuickTile(
    val title: String,
    val onClick: () -> Unit,
    val cover: @Composable (Modifier) -> Unit,
)

@Composable
private fun QuickTileView(tile: QuickTile) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(WaveColors.SurfaceHigh)
            .clickable(onClick = tile.onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tile.cover(Modifier.size(56.dp))
        Text(
            tile.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
    }
}
