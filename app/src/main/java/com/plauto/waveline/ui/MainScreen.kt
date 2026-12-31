package com.plauto.waveline.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plauto.waveline.R
import com.plauto.waveline.data.LibraryIndex
import com.plauto.waveline.data.Links
import com.plauto.waveline.data.Track
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The one modal thing on screen at a time (a bottom sheet or a dialog). */
sealed interface AppSheet {
    data object None : AppSheet
    data object Queue : AppSheet
    data object Equalizer : AppSheet
    data object Duplicates : AppSheet
    data class Download(val prefill: String) : AppSheet
    data class Import(val prefill: String = "") : AppSheet
    data class AddToPlaylist(val trackIds: List<String>) : AppSheet
    data class CreatePlaylist(val trackIds: List<String>, val openAfter: Boolean) : AppSheet
    data class EditPlaylist(val id: String) : AppSheet
    data class AddSongs(val playlistId: String) : AppSheet
    data class DeleteTrack(val track: Track) : AppSheet
    data class DeleteTracks(val trackIds: List<String>) : AppSheet
    data class DeletePlaylist(val id: String) : AppSheet
    data class EditSong(val id: String) : AppSheet
}

/** Everything the screens can ask for, bundled so composable signatures stay short. */
class AppActions(
    val vm: PlayerViewModel,
    val navigate: (Route) -> Unit,
    val back: () -> Unit,
    val selectTab: (MainTab) -> Unit,
    val openDownload: (String) -> Unit,
    val openImport: () -> Unit,
    val openAddToPlaylist: (List<String>) -> Unit,
    /** The Boolean says whether to open the playlist once it exists. */
    val openCreatePlaylist: (List<String>, Boolean) -> Unit,
    val openEditPlaylist: (String) -> Unit,
    val openAddSongs: (String) -> Unit,
    val confirmDeleteTrack: (Track) -> Unit,
    val confirmDeleteTracks: (List<String>) -> Unit,
    val confirmDeletePlaylist: (String) -> Unit,
    val openPlayer: () -> Unit,
    val openQueue: () -> Unit,
    val openEqualizer: () -> Unit,
    val openDuplicates: () -> Unit,
    val openEditSong: (String) -> Unit,
    val exportBackup: () -> Unit,
    val importBackup: () -> Unit,
)

private val NavStateSaver: Saver<NavState, List<String>> = Saver(
    save = { it.encode() },
    restore = { NavState.decode(it) },
)

@Composable
fun MainScreen(vm: PlayerViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val position = vm.position.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var nav by rememberSaveable(stateSaver = NavStateSaver) { mutableStateOf(NavState()) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<AppSheet>(AppSheet.None) }
    // A playlist that was just created from the Library tab opens once it is visible in the UI state.
    var pendingOpen by remember { mutableStateOf<String?>(null) }
    val index = remember(ui.library) { LibraryIndex.build(ui.library) }
    val stateHolder = rememberSaveableStateHolder()

    LaunchedEffect(ui.message) {
        ui.message?.let {
            val result = snackbar.showSnackbar(
                message = it.text,
                actionLabel = it.actionLabel,
                duration = if (it.actionLabel == null) SnackbarDuration.Short else SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                when (val action = it.action) {
                    is SnackAction.Play -> vm.playTrack(action.trackId)
                    is SnackAction.UndoDelay -> vm.undoSyncDelay(action.trackId, action.previousMs)
                    null -> Unit
                }
            }
            vm.consumeMessage()
        }
    }
    LaunchedEffect(ui.sharedText) {
        val shared = ui.sharedText
        if (shared != null) {
            sheet = if (Links.isImportLink(shared)) AppSheet.Import(shared) else AppSheet.Download(shared)
            // The sheet now holds the text. Consuming it here means sharing the same link again still reopens the sheet.
            vm.consumeSharedText()
        }
    }
    // The full player makes no sense without a song (e.g. the last one was just deleted).
    LaunchedEffect(ui.current == null) {
        if (ui.current == null) playerOpen = false
    }

    LaunchedEffect(pendingOpen, ui.userData) {
        val id = pendingOpen
        if (id != null && ui.userData.playlist(id) != null) {
            nav = nav.push(Route.Playlist(id))
            pendingOpen = null
        }
    }

    BackHandler(enabled = playerOpen) { playerOpen = false }
    BackHandler(enabled = !playerOpen && nav.canPop) { nav = nav.pop() }

    // Registered here, not on the Library tab, so the picker's answer arrives whatever is on screen.
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> if (uri != null) vm.exportBackup(uri) }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) vm.importBackup(uri) }

    val actions = remember(vm) {
        AppActions(
            vm = vm,
            navigate = { nav = nav.push(it) },
            back = { if (nav.canPop) nav = nav.pop() },
            selectTab = { nav = nav.select(it) },
            openDownload = { sheet = AppSheet.Download(it) },
            openImport = { sheet = AppSheet.Import("") },
            openAddToPlaylist = { sheet = AppSheet.AddToPlaylist(it) },
            openCreatePlaylist = { ids, openAfter -> sheet = AppSheet.CreatePlaylist(ids, openAfter) },
            openEditPlaylist = { sheet = AppSheet.EditPlaylist(it) },
            openAddSongs = { sheet = AppSheet.AddSongs(it) },
            confirmDeleteTrack = { sheet = AppSheet.DeleteTrack(it) },
            confirmDeleteTracks = { ids -> if (ids.isNotEmpty()) sheet = AppSheet.DeleteTracks(ids) },
            confirmDeletePlaylist = { sheet = AppSheet.DeletePlaylist(it) },
            openPlayer = { playerOpen = true },
            openQueue = { sheet = AppSheet.Queue },
            openEqualizer = { sheet = AppSheet.Equalizer },
            openDuplicates = { sheet = AppSheet.Duplicates },
            openEditSong = { sheet = AppSheet.EditSong(it) },
            exportBackup = {
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                exportPicker.launch("waveline-backup-$today.zip")
            },
            // Any type: some file apps don't label zip files as such. The contents are checked anyway.
            importBackup = { importPicker.launch(arrayOf("*/*")) },
        )
    }

    val playerActions = remember(vm) {
        PlayerActions(
            onPlayPause = vm::togglePlayPause,
            onNext = vm::next,
            onPrevious = vm::previous,
            onSeek = vm::seekTo,
            onShuffle = vm::toggleShuffle,
            onRepeat = vm::cycleRepeat,
            onRefreshLyrics = vm::refreshLyrics,
            onOpenQueue = { sheet = AppSheet.Queue },
            onToggleLike = { ui.current?.let { vm.toggleLike(it.id) } },
            onAddToPlaylist = { ui.current?.let { sheet = AppSheet.AddToPlaylist(listOf(it.id)) } },
            onCollapse = { playerOpen = false },
            onSyncDelayStep = vm::adjustSyncDelay,
            onSyncDelayReset = vm::resetSyncDelay,
            onDownload = { ui.current?.let { sheet = AppSheet.Download(it.sourceUrl) } },
            onChooseLyrics = vm::openLyricsPicker,
            onSyncLine = vm::syncLyricsToLine,
            onSleepAfter = vm::sleepAfter,
            onSleepAfterSong = vm::sleepAfterSong,
            onSleepOff = vm::cancelSleep,
            onToggleLyrics = vm::toggleShowLyrics,
            onOpenEqualizer = { sheet = AppSheet.Equalizer },
            onGoToArtist = {
                ui.current?.let { track ->
                    if (!track.isRemote) {
                        playerOpen = false
                        nav = nav.push(Route.Artist(LibraryIndex.artistKeyOf(track)))
                    }
                }
            },
        )
    }

    // derivedStateOf: this screen only needs to recompose when the keyboard opens or closes, not on every animation frame.
    val imeInsets = WindowInsets.ime
    val density = LocalDensity.current
    val keyboardOpen by remember { derivedStateOf { imeInsets.getBottom(density) > 0 } }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(WaveColors.BackgroundTop, WaveColors.Background))),
        ) {
            Column(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .imePadding(),
                ) {
                    val route = nav.top
                    stateHolder.SaveableStateProvider(nav.tab.name + "/" + (route?.encode() ?: "root")) {
                        ScreenFor(nav.tab, route, ui, index, actions)
                    }
                }
                // The keyboard covers the bottom chrome anyway; hiding it lets the results use the space.
                if (!keyboardOpen) {
                    MiniPlayer(
                        ui = ui,
                        position = position,
                        onOpen = { playerOpen = true },
                        onPlayPause = vm::togglePlayPause,
                        onToggleLike = { ui.current?.let { vm.toggleLike(it.id) } },
                        onNext = vm::swipeToNext,
                        onPrevious = vm::swipeToPrevious,
                    )
                    MainTabBar(selected = nav.tab, onSelect = { nav = nav.select(it) })
                }
            }

            AnimatedVisibility(
                visible = playerOpen,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it }),
            ) {
                // Swallow touches so nothing underneath reacts to taps on the player's empty areas.
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
                    NowPlayingScreen(ui, position, playerActions)
                }
            }

            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(bottom = if (playerOpen) 64.dp else 150.dp, start = 16.dp, end = 16.dp),
            )
        }

        ui.backup?.let { backup ->
            AlertDialog(
                onDismissRequest = {}, // only Cancel ends it
                title = { Text(str(R.string.backup_title)) },
                text = {
                    Column {
                        Text(backup.message)
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp))
                    }
                },
                confirmButton = {
                    if (backup.cancellable) TextButton(onClick = vm::cancelBackup) { Text(str(R.string.cancel)) }
                },
            )
        }

        ui.lyricsPicker?.let { picker ->
            LyricsPickerSheet(
                picker = picker,
                chosenId = ui.userData.lyricChoice(picker.track.id),
                onPick = vm::pickLyrics,
                onAutomatic = vm::useAutomaticLyrics,
                onDismiss = vm::closeLyricsPicker,
            )
        }

        AppUpdateDialog(
            update = ui.appUpdate,
            onDownload = vm::downloadAppUpdate,
            onCancelDownload = vm::cancelAppUpdateDownload,
            onConsumeInstallRequest = vm::consumeAppUpdateInstallRequest,
            onDismiss = vm::dismissAppUpdate,
        )

        Sheets(
            sheet = sheet,
            ui = ui,
            actions = actions,
            onSheetChange = { sheet = it },
            onOpenCreated = { id -> pendingOpen = id },
        )
    }
}

@Composable
private fun ScreenFor(tab: MainTab, route: Route?, ui: PlayerUi, index: LibraryIndex, actions: AppActions) {
    when (route) {
        null -> when (tab) {
            MainTab.Home -> HomeScreen(ui, index, actions)
            MainTab.Search -> SearchScreen(ui, index, actions)
            MainTab.Library -> LibraryScreen(ui, index, actions)
        }
        is Route.Playlist -> PlaylistScreen(route.id, ui, actions)
        is Route.Liked -> LikedSongsScreen(ui, actions)
        is Route.Artist -> ArtistScreen(route.key, ui, index, actions)
        is Route.Album -> AlbumScreen(route.key, ui, index, actions)
        is Route.Settings -> SettingsScreen(ui, actions)
    }
}

@Composable
private fun MainTabBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    NavigationBar(containerColor = WaveColors.Surface, contentColor = Color.White) {
        for (tab in MainTab.entries) {
            val icon = when (tab) {
                MainTab.Home -> Icons.Rounded.Home
                MainTab.Search -> Icons.Rounded.Search
                MainTab.Library -> Icons.Rounded.LibraryMusic
            }
            val label = when (tab) {
                MainTab.Home -> str(R.string.tab_home)
                MainTab.Search -> str(R.string.tab_search)
                MainTab.Library -> str(R.string.tab_library)
            }
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Color.White,
                    selectedTextColor = Color.White,
                    indicatorColor = WaveColors.SurfaceHigh,
                    unselectedIconColor = WaveColors.TextSecondary,
                    unselectedTextColor = WaveColors.TextSecondary,
                ),
            )
        }
    }
}

/** Renders whichever sheet or dialog is open. */
@Composable
private fun Sheets(
    sheet: AppSheet,
    ui: PlayerUi,
    actions: AppActions,
    onSheetChange: (AppSheet) -> Unit,
    onOpenCreated: (String) -> Unit,
) {
    val vm = actions.vm
    val close = { onSheetChange(AppSheet.None) }

    when (sheet) {
        AppSheet.None -> Unit

        AppSheet.Queue -> QueueSheet(
            ui = ui,
            onJump = vm::jumpToQueueItem,
            onRemove = vm::removeFromQueue,
            onMoveToNext = vm::moveQueueItemToNext,
            onDrag = vm::moveInQueue,
            onClear = vm::clearUpcoming,
            onDismiss = close,
        )

        AppSheet.Equalizer -> EqualizerSheet(
            eq = ui.settings.equalizer,
            onToggleEnabled = vm::setEqEnabled,
            onSelectPreset = vm::setEqPreset,
            onChangeBand = vm::setEqBand,
            onChangeBassBoost = vm::setEqBassBoost,
            onReset = vm::resetEq,
            onDismiss = close,
        )

        AppSheet.Duplicates -> DuplicatesSheet(
            library = ui.library,
            onDeleteSelected = { ids ->
                vm.deleteTracks(ids)
                close()
            },
            onDismiss = close,
        )

        is AppSheet.Download -> DownloadSheet(
            downloads = ui.downloads,
            search = ui.downloadSearch,
            ytdlp = ui.ytdlp,
            initialText = sheet.prefill,
            onSearch = vm::searchForDownload,
            onStart = { query ->
                if (Links.isImportLink(query)) {
                    vm.clearDownloadSearch()
                    onSheetChange(AppSheet.Import(query))
                } else {
                    vm.startDownload(query)
                }
            },
            onCancel = vm::cancelDownload,
            onRetry = vm::retryDownload,
            onCancelAll = vm::cancelAllDownloads,
            onClearFinished = vm::clearFinishedDownloads,
            onUpdate = vm::updateYtDlp,
            onDismiss = {
                close()
                vm.consumeSharedText()
                vm.clearDownloadSearch()
            },
        )

        is AppSheet.Import -> ImportSheet(
            vm = vm,
            initialText = sheet.prefill,
            onQueued = { onSheetChange(AppSheet.Download("")) },
            onDismiss = {
                close()
                vm.cancelImport()
            },
        )

        is AppSheet.AddToPlaylist -> AddToPlaylistSheet(
            playlists = ui.userData.playlists,
            trackIds = sheet.trackIds,
            onPick = { playlistId ->
                vm.addToPlaylist(playlistId, sheet.trackIds)
                close()
            },
            onNewPlaylist = { onSheetChange(AppSheet.CreatePlaylist(sheet.trackIds, openAfter = false)) },
            onDismiss = close,
        )

        is AppSheet.CreatePlaylist -> PlaylistNameDialog(
            title = str(R.string.new_playlist),
            initialName = "",
            initialDescription = "",
            showDescription = false,
            confirmLabel = str(R.string.create),
            onConfirm = { name, _ ->
                val id = vm.createPlaylist(name, sheet.trackIds)
                close()
                if (sheet.openAfter) onOpenCreated(id)
            },
            onDismiss = close,
        )

        is AppSheet.EditPlaylist -> {
            val playlist = ui.userData.playlist(sheet.id)
            if (playlist == null) {
                LaunchedEffect(Unit) { close() }
            } else {
                PlaylistNameDialog(
                    title = str(R.string.edit_playlist),
                    initialName = playlist.name,
                    initialDescription = playlist.description,
                    showDescription = true,
                    confirmLabel = str(R.string.save),
                    onConfirm = { name, description ->
                        vm.renamePlaylist(playlist.id, name, description)
                        close()
                    },
                    onDismiss = close,
                )
            }
        }

        is AppSheet.AddSongs -> {
            val playlist = ui.userData.playlist(sheet.playlistId)
            if (playlist == null) {
                LaunchedEffect(Unit) { close() }
            } else {
                SongPickerSheet(
                    library = ui.library,
                    alreadyIn = playlist.trackIds.toSet(),
                    onAdd = { ids ->
                        vm.addToPlaylist(playlist.id, ids)
                        close()
                    },
                    onDismiss = close,
                )
            }
        }

        is AppSheet.DeleteTrack -> AlertDialog(
            onDismissRequest = close,
            title = { Text(str(R.string.remove_song_title)) },
            text = {
                Text(str(R.string.remove_song_body, sheet.track.title))
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteTrack(sheet.track.id); close() }) { Text(str(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(str(R.string.cancel)) } },
        )

        is AppSheet.DeleteTracks -> AlertDialog(
            onDismissRequest = close,
            title = { Text(str(R.string.remove_songs_title, sheet.trackIds.size)) },
            text = {
                Text(str(R.string.remove_songs_body, sheet.trackIds.size))
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteTracks(sheet.trackIds); close() }) { Text(str(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(str(R.string.cancel)) } },
        )

        is AppSheet.EditSong -> {
            val track = ui.library.firstOrNull { it.id == sheet.id }
            if (track == null) {
                LaunchedEffect(Unit) { close() }
            } else {
                EditSongDialog(
                    track = track,
                    onSave = { title, artist, album, cover ->
                        vm.editSong(track.id, title, artist, album, cover)
                        close()
                    },
                    onDismiss = close,
                )
            }
        }

        is AppSheet.DeletePlaylist -> {
            val name = ui.userData.playlist(sheet.id)?.name
            if (name == null) {
                LaunchedEffect(Unit) { close() }
            } else {
                AlertDialog(
                    onDismissRequest = close,
                    title = { Text(str(R.string.delete_playlist_title)) },
                    text = { Text(str(R.string.delete_playlist_body, name)) },
                    confirmButton = {
                        TextButton(onClick = { vm.deletePlaylist(sheet.id); close() }) { Text(str(R.string.delete)) }
                    },
                    dismissButton = { TextButton(onClick = close) { Text(str(R.string.cancel)) } },
                )
            }
        }
    }
}
