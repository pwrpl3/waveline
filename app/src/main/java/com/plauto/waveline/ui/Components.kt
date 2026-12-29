package com.plauto.waveline.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.R
import com.plauto.waveline.data.LibraryIndex
import com.plauto.waveline.data.Track
import kotlin.math.abs

// ---------------------------------------------------------------------------------------------
// Headings, chips, empty states
// ---------------------------------------------------------------------------------------------

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = str(R.string.back), tint = Color.White)
    }
}

/** A rounded filter chip, used on Search and Your Library. */
@Composable
fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) WaveColors.Accent else WaveColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** A compact icon+label quick-action pill used on Home and Library. */
@Composable
fun QuickActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    accent: Boolean = false,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (accent) WaveColors.Accent else WaveColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Compact inline filter/search input for Library and Playlists. */
@Composable
fun InlineFilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(placeholder, color = WaveColors.TextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = WaveColors.TextSecondary, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = str(R.string.clear), tint = WaveColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        },
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = WaveColors.SurfaceHigh,
            unfocusedContainerColor = WaveColors.Surface,
            focusedBorderColor = WaveColors.Accent,
            unfocusedBorderColor = Color.Transparent,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            cursorColor = WaveColors.Accent,
        ),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = WaveColors.TextSecondary,
        fontSize = 15.sp,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
    )
}

// ---------------------------------------------------------------------------------------------
// Covers
// ---------------------------------------------------------------------------------------------

/** 2x2 collage of the first four distinct covers, or a single cover when there are fewer than four. */
@Composable
fun PlaylistCover(tracks: List<Track>, modifier: Modifier = Modifier, cornerDp: Int = 8) {
    val covers = tracks.mapNotNull { it.coverPath }.distinct().take(4)
    if (covers.size < 4) {
        CoverArt(covers.firstOrNull(), modifier, cornerDp = cornerDp, targetPx = 300)
        return
    }
    Column(modifier.clip(RoundedCornerShape(cornerDp.dp))) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            CoverArt(covers[0], Modifier.weight(1f).fillMaxHeight(), cornerDp = 0, targetPx = 200)
            CoverArt(covers[1], Modifier.weight(1f).fillMaxHeight(), cornerDp = 0, targetPx = 200)
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            CoverArt(covers[2], Modifier.weight(1f).fillMaxHeight(), cornerDp = 0, targetPx = 200)
            CoverArt(covers[3], Modifier.weight(1f).fillMaxHeight(), cornerDp = 0, targetPx = 200)
        }
    }
}

@Composable
fun LikedCover(modifier: Modifier = Modifier, cornerDp: Int = 8) {
    Box(
        modifier
            .clip(RoundedCornerShape(cornerDp.dp))
            .background(Brush.linearGradient(listOf(WaveColors.LikedStart, WaveColors.LikedEnd))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color.White, modifier = Modifier.fillMaxSize(0.45f))
    }
}

/** A square card for the horizontal shelves on Home and the artist page. */
@Composable
fun ShelfCard(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    cover: @Composable (Modifier) -> Unit,
) {
    Column(
        modifier
            .width(140.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        cover(Modifier.size(132.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        )
        if (subtitle != null) {
            Text(
                subtitle,
                color = WaveColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            )
        }
    }
}

@Composable
fun Shelf(title: String, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        SectionTitle(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Track rows + the per-song menu
// ---------------------------------------------------------------------------------------------

/** Which extra entries a song's menu shows, depending on where the row is displayed. */
class TrackMenuOptions(
    val goToArtist: Boolean = true,
    val goToAlbum: Boolean = true,
    /** Set when the row is inside a playlist: enables "Remove from this playlist" and reordering. */
    val playlistId: String? = null,
    val position: Int = -1,
    val count: Int = 0,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    ui: PlayerUi,
    actions: AppActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    number: Int? = null,
    subtitle: String = track.artist,
    menu: TrackMenuOptions = TrackMenuOptions(),
    /** Set on rows that can be dragged to another place. */
    dragHandle: Modifier? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val isCurrent = ui.current?.id == track.id
    val liked = ui.userData.isLiked(track.id)
    val vm = actions.vm
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val maxDrag = threshold * 1.4f
    var rawOffset by remember(track.id) { mutableFloatStateOf(0f) }
    var dragging by remember(track.id) { mutableStateOf(false) }
    val animatedOffset by animateFloatAsState(targetValue = rawOffset, label = "trackSwipe")
    val offsetX = if (dragging) rawOffset else animatedOffset

    Box(modifier.fillMaxWidth()) {
        if (abs(offsetX) > 4f) {
            val rightSwipe = offsetX > 0f
            val ready = abs(offsetX) >= threshold
            Row(
                Modifier
                    .matchParentSize()
                    .background(
                        if (ready) WaveColors.Accent.copy(alpha = 0.28f)
                        else WaveColors.SurfaceHigh.copy(alpha = 0.7f),
                    )
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (rightSwipe) Arrangement.Start else Arrangement.End,
            ) {
                Icon(
                    if (rightSwipe) Icons.AutoMirrored.Rounded.PlaylistPlay else Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = if (ready) WaveColors.Accent else Color.White,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (rightSwipe) str(R.string.menu_play_next) else str(R.string.menu_add_to_queue),
                    color = if (ready) WaveColors.Accent else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        rawOffset = (rawOffset + delta).coerceIn(-maxDrag, maxDrag)
                    },
                    onDragStarted = { dragging = true },
                    onDragStopped = {
                        dragging = false
                        if (rawOffset >= threshold) {
                            vm.playNext(track.id)
                        } else if (rawOffset <= -threshold) {
                            vm.addToQueue(track.id)
                        }
                        rawOffset = 0f
                    },
                )
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (number != null) {
                Text(
                    number.toString(),
                    color = WaveColors.TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.width(28.dp),
                )
            }
            CoverArt(track.coverPath, Modifier.size(48.dp), cornerDp = 6, targetPx = 160)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    track.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCurrent) WaveColors.Accent else Color.White,
                )
                Text(
                    subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    color = WaveColors.TextSecondary,
                )
            }
            if (liked) {
                Icon(
                    Icons.Rounded.Favorite,
                    contentDescription = str(R.string.liked_songs),
                    tint = WaveColors.Accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (dragHandle != null) DragHandleIcon(dragHandle)
            TrackMenu(track, ui, actions, menu)
        }
    }
}

/** [modifier] makes it draggable. The menu next to it offers the same moves without dragging. */
@Composable
fun DragHandleIcon(modifier: Modifier) {
    Icon(
        Icons.Rounded.DragHandle,
        contentDescription = str(R.string.cd_drag_reorder),
        tint = WaveColors.TextSecondary,
        modifier = modifier.padding(8.dp),
    )
}

@Composable
private fun MenuEntry(label: String, close: () -> Unit, action: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = { close(); action() })
}

@Composable
fun TrackMenu(track: Track, ui: PlayerUi, actions: AppActions, options: TrackMenuOptions) {
    var open by remember { mutableStateOf(false) }
    val vm = actions.vm
    val liked = ui.userData.isLiked(track.id)
    val albumKey = LibraryIndex.albumKeyOf(track)
    val close = { open = false }

    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.cd_more_options), tint = Color.White.copy(alpha = 0.8f))
        }
        DropdownMenu(expanded = open, onDismissRequest = close) {
            MenuEntry(str(R.string.menu_play_next), close) { vm.playNext(track.id) }
            MenuEntry(str(R.string.menu_add_to_queue), close) { vm.addToQueue(track.id) }
            MenuEntry(
                if (liked) str(R.string.menu_remove_liked) else str(R.string.menu_add_liked),
                close,
            ) { vm.toggleLike(track.id) }
            MenuEntry(str(R.string.menu_add_to_playlist), close) { actions.openAddToPlaylist(listOf(track.id)) }

            val playlistId = options.playlistId
            if (playlistId != null) {
                MenuEntry(str(R.string.menu_remove_from_playlist), close) { vm.removeFromPlaylist(playlistId, track.id) }
                if (options.position > 0) {
                    MenuEntry(str(R.string.menu_move_up), close) { vm.movePlaylistTrack(playlistId, options.position, options.position - 1) }
                }
                if (options.position in 0 until options.count - 1) {
                    MenuEntry(str(R.string.menu_move_down), close) { vm.movePlaylistTrack(playlistId, options.position, options.position + 1) }
                }
            }
            if (options.goToArtist) {
                MenuEntry(str(R.string.menu_go_to_artist), close) { actions.navigate(Route.Artist(LibraryIndex.artistKeyOf(track))) }
            }
            if (options.goToAlbum && albumKey != null) {
                MenuEntry(str(R.string.menu_go_to_album), close) { actions.navigate(Route.Album(albumKey)) }
            }
            MenuEntry(str(R.string.menu_edit_details), close) { actions.openEditSong(track.id) }
            MenuEntry(str(R.string.menu_save_to_music), close) { vm.exportTrack(track.id) }
            MenuEntry(str(R.string.menu_remove_from_library), close) { actions.confirmDeleteTrack(track) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Persistent player bar
// ---------------------------------------------------------------------------------------------

/** The bar above the tab bar. Tapping it opens the full Now Playing screen. */
@Composable
fun MiniPlayer(
    ui: PlayerUi,
    position: State<Long>,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onToggleLike: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // How far the finger has swiped: left for the next song, right for the previous one.
    var dragged by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val track = ui.current ?: return
    val liked = ui.userData.isLiked(track.id)
    val durationMs = ui.durationMs

    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(WaveColors.SurfaceHigh)
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { dragged += it },
                onDragStarted = { dragged = 0f },
                onDragStopped = { velocity ->
                    val far = abs(dragged) > threshold
                    val flicked = abs(velocity) > threshold * 10 && velocity * dragged > 0
                    if (far || flicked) {
                        if (dragged < 0) onNext() else onPrevious()
                    }
                    dragged = 0f
                },
            )
            .clickable(onClick = onOpen)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Next song") {
                        onNext()
                        true
                    },
                    CustomAccessibilityAction("Previous song") {
                        onPrevious()
                        true
                    },
                )
            },
    ) {
        Row(
            Modifier.graphicsLayer { translationX = dragged * 0.5f }.padding(start = 8.dp, top = 8.dp, bottom = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(track.coverPath, Modifier.size(40.dp), cornerDp = 6, targetPx = 120)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(
                    track.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track.artist,
                    color = WaveColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onToggleLike) {
                Icon(
                    if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (liked) "Unlike" else "Like",
                    tint = if (liked) WaveColors.Accent else Color.White.copy(alpha = 0.8f),
                )
            }
            IconButton(onClick = onPlayPause) {
                Icon(
                    if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (ui.isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        // Thin progress line. The position is read inside drawBehind, so only this line redraws as it moves.
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .drawBehind {
                    drawRect(Color.White.copy(alpha = 0.15f))
                    val fraction = if (durationMs > 0) (position.value.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                    drawRect(WaveColors.Accent, size = Size(size.width * fraction, size.height))
                },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Generic list row + small formatters
// ---------------------------------------------------------------------------------------------

/** A cover, two lines of text and an optional trailing control. Used for artists, albums, playlists and recents. */
@Composable
fun ListRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
    cover: @Composable (Modifier) -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover(Modifier.size(56.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                title,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                color = WaveColors.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

fun songCount(count: Int): String = if (count == 1) "1 song" else "$count songs"

/** "3 min", "1 hr 5 min". */
fun formatTotal(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) "${minutes / 60} hr ${minutes % 60} min" else "$minutes min"
}

/** A rounded square with an icon in it, for rows that have no artwork (recent searches, "download from the web"). */
@Composable
fun IconCover(modifier: Modifier = Modifier, icon: @Composable () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(8.dp)).background(WaveColors.SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) { icon() }
}
