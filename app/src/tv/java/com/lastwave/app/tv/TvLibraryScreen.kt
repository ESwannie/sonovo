package com.lastwave.app.tv

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.playlist.ExportFormat
import com.lastwave.app.ui.playlist.PlaylistSortMode
import com.lastwave.app.ui.playlist.PlaylistViewModel

internal val TvLibraryTabs = listOf(
    Screen.Playlist.route to "Playlists",
    Screen.Downloads.route to "Downloads",
    Screen.SoundCloud.route to "SoundCloud",
    "tv_local_music" to "On this TV",
)

/** Everything the side menu marks as Library. */
internal val TvLibraryRoutes = TvLibraryTabs.map { it.first } + Screen.SoundCloudLogin.route

/** Title, actions and tabs shared by the four Library screens. */
@Composable
internal fun TvLibraryHeader(route: String, onNavigate: (String) -> Unit, actions: @Composable RowScope.() -> Unit) {
    val tabs = remember { FocusRequester() }
    var landed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!landed) {
            // After TvFocusScope has placed its default focus, so switching tabs keeps the remote on the tabs.
            repeat(3) { withFrameNanos { } }
            runCatching { tabs.requestFocus() }
            landed = true
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TvScreenHeader("Library", actions = actions)
        TvChipBar(
            options = TvLibraryTabs,
            selected = TvLibraryTabs.first { it.first == route },
            onSelect = { onNavigate(it.first) },
            label = { it.second },
            modifier = Modifier.focusRequester(tabs),
        )
    }
}

@Composable
fun TvLibraryScreen(onNavigate: (String) -> Unit, viewModel: PlaylistViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<SavedPlaylist?>(null) }
    var sorting by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose { }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TvLibraryHeader(Screen.Playlist.route, onNavigate) {
            TvPillButton("New playlist", viewModel::openCreateDialog, icon = Icons.Rounded.Add)
            TvPillButton("Import", { onNavigate(Screen.ExternalPlaylistImport.route) }, icon = Icons.Rounded.Download)
            TvIconCircleButton(Icons.Rounded.MoreHoriz, "Sort and refresh", { sorting = true })
        }
        if (state.isLoading) TvMessage("Loading library…")
        state.toastMessage?.let { TvMessage(it) }
        if (!state.isLoading && state.playlists.isEmpty() && state.spotifyPlaylists.isEmpty()) {
            TvMessage("Create or import a playlist to start your library.")
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            modifier = Modifier.weight(1f).focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(17.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = TvCardPadding,
        ) {
            items(state.playlists, key = { "playlist:${it.id}" }) { playlist ->
                val count = playlist.remoteTrackCount ?: playlist.tracks.size
                TvArtworkCard(
                    title = playlist.title,
                    subtitle = if (playlist.isPinned) "$count tracks · Pinned" else "$count tracks",
                    artworkUrl = playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
                    onClick = { onNavigate(Screen.PlaylistDetail.createRoute(playlist.id)) },
                    onLongClickOrMenu = { selected = playlist },
                )
            }
            if (state.isSpotifySyncEnabled) {
                items(state.spotifyPlaylists, key = { "spotify:${it.id}" }) { playlist ->
                    TvArtworkCard(
                        title = playlist.name,
                        subtitle = playlist.trackCount?.let { "$it tracks · Spotify" } ?: "Spotify",
                        artworkUrl = playlist.artworkUrl,
                        onClick = { onNavigate(Screen.FeedPlaylistDetail.createRoute("sp_${playlist.id}")) },
                    )
                }
            }
        }
    }
    selected?.let { playlist -> TvPlaylistActions(playlist, viewModel, { selected = null }, onNavigate) }
    if (sorting) TvSlideOverDrawer("Sort by", { sorting = false }) {
        items(PlaylistSortMode.entries) { mode ->
            TvSettingRow(
                title = when (mode) {
                    PlaylistSortMode.DATE_DESC -> "Newest first"
                    PlaylistSortMode.DATE_ASC -> "Oldest first"
                    PlaylistSortMode.NAME -> "Name"
                    PlaylistSortMode.TRACK_COUNT -> "Most tracks"
                },
                value = if (mode == state.sortMode) "In use" else null,
                onClick = { viewModel.setSortMode(mode); sorting = false },
            )
        }
        item { TvSettingRow("Refresh library", { viewModel.load(); sorting = false }, icon = Icons.Rounded.Refresh) }
    }
    TvPlaylistDialogs(viewModel)
}

@Composable
internal fun TvPlaylistActions(
    playlist: SavedPlaylist,
    viewModel: PlaylistViewModel,
    onDismiss: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(false) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            viewModel.setCustomCover(playlist.id, uri.toString())
        }
        onDismiss()
    }
    fun share(format: ExportFormat) {
        runCatching { viewModel.exportShare(playlist.id, format) }
            .onSuccess { onDismiss() }
            .onFailure { error = "No compatible sharing app is available. Export the playlist instead." }
    }
    val editable = !playlist.isYouTubeOnly
    val ownMix = editable && playlist.mode != LIKED_SONGS_MODE
    TvSlideOverDrawer(title = playlist.title, onDismiss = onDismiss) {
        error?.let { item { TvMessage(it) } }
        item {
            TvSettingRow(
                title = if (playlist.isPinned) "Unpin playlist" else "Pin to top",
                onClick = { viewModel.togglePinned(playlist.id); onDismiss() },
            )
        }
        if (ownMix) item { TvSettingRow("Rename playlist", onClick = { viewModel.requestRename(playlist.id); onDismiss() }) }
        item { TvSettingRow("Download playlist", onClick = { viewModel.downloadPlaylist(playlist.id); onDismiss() }) }
        item { TvSettingRow("Delete playlist", onClick = { viewModel.requestDelete(playlist.id); onDismiss() }) }
        item { TvSettingRow("More options", { more = !more }, icon = if (more) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore) }
        if (more) {
            if (ownMix && state.regeneratingId == null) item {
                TvSettingRow("Generate inspired mix", onClick = {
                    viewModel.regenerate(playlist.id) { onNavigate(Screen.PlaylistDetail.createRoute(it)) }
                    onDismiss()
                })
            }
            if (editable) {
                item {
                    TvSettingRow("Change cover artwork", onClick = {
                        try { coverPicker.launch(arrayOf("image/*")) }
                        catch (_: android.content.ActivityNotFoundException) {
                            error = "This TV has no file picker. Install a compatible document provider to select a cover."
                        }
                    })
                }
                if (!playlist.customCoverUri.isNullOrBlank()) item {
                    TvSettingRow("Use automatic cover", onClick = { viewModel.setCustomCover(playlist.id, null); onDismiss() })
                }
            }
            item { TvSettingRow("Cancel downloads", onClick = { viewModel.cancelPlaylistDownloads(playlist.id); onDismiss() }) }
            if (editable) item { TvSettingRow("Toggle YouTube sync", onClick = { viewModel.toggleYtSync(playlist.id); onDismiss() }) }
            else item { TvSettingRow("Make local copy", onClick = { viewModel.makeLocal(playlist.id); onDismiss() }) }
            item { TvSettingRow("Export CSV", onClick = { viewModel.exportSave(playlist.id, ExportFormat.CSV); onDismiss() }) }
            item { TvSettingRow("Export M3U", onClick = { viewModel.exportSave(playlist.id, ExportFormat.M3U); onDismiss() }) }
            item { TvSettingRow("Share CSV", onClick = { share(ExportFormat.CSV) }) }
            item { TvSettingRow("Share M3U", onClick = { share(ExportFormat.M3U) }) }
        }
    }
}

@Composable
internal fun TvPlaylistDialogs(viewModel: PlaylistViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (state.createDialogVisible || state.renamePlaylistId != null) {
        val renameId = state.renamePlaylistId
        val initialTitle = state.playlists.firstOrNull { it.id == renameId }?.title
            ?: state.detailPlaylist?.takeIf { it.id == renameId }?.title.orEmpty()
        var title by remember(state.createDialogVisible, renameId) { mutableStateOf(if (renameId == null) "" else initialTitle) }
        val dismiss = { if (renameId == null) viewModel.dismissCreateDialog() else viewModel.dismissRename() }
        TvSlideOverDrawer(if (renameId == null) "New playlist" else "Rename playlist", dismiss) {
            item { TvTextField(title, { title = it }, label = "Playlist name") }
            item {
                TvSettingRow("Save", {
                    if (title.isNotBlank()) {
                        if (renameId == null) viewModel.createCustomPlaylist(title) else viewModel.renamePlaylist(title)
                    }
                })
            }
        }
    }
    if (state.deleteConfirmForPlaylistId != null) {
        TvConfirmDrawer(
            title = "Delete playlist?",
            message = "This removes the playlist from your library.",
            confirmLabel = "Delete",
            onConfirm = viewModel::confirmDelete,
            onDismiss = viewModel::dismissDeleteConfirm,
        )
    }
}
