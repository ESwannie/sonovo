@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

@Composable
fun TvLibraryScreen(onNavigate: (String) -> Unit, viewModel: PlaylistViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<SavedPlaylist?>(null) }
    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose { }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Header row: Title + Primary actions
        Row(
            modifier = Modifier.fillMaxWidth().focusRestorer(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Library",
                style = MaterialTheme.typography.headlineMedium,
                color = TvColors.Cream,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvPillButton("New Playlist", viewModel::openCreateDialog, style = TvPillStyle.Primary, icon = Icons.Rounded.Add)
                TvPillButton("Generate Mix", { onNavigate(Screen.Create.route) }, style = TvPillStyle.Ghost, icon = Icons.Rounded.AutoAwesome)
                TvIconCircleButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh library",
                    onClick = { viewModel.load() },
                    size = 44.dp,
                )
            }
        }

        // Filter chip bar + sort cycle chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).focusRestorer(),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                item(key = "tab_playlists") {
                    TvFilterChip("Playlists", selected = true, onClick = { viewModel.load() })
                }
                item(key = "tab_downloads") {
                    TvFilterChip("Downloads", selected = false, onClick = { onNavigate(Screen.Downloads.route) })
                }
                item(key = "tab_local") {
                    TvFilterChip("Device Music", selected = false, onClick = { onNavigate("tv_local_music") })
                }
                item(key = "tab_import") {
                    TvFilterChip("Import", selected = false, onClick = { onNavigate(Screen.ExternalPlaylistImport.route) })
                }
                item(key = "tab_sort") {
                    val sortLabel = state.sortMode.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)
                    TvFilterChip(
                        label = "Sort: $sortLabel",
                        selected = false,
                        icon = Icons.AutoMirrored.Rounded.Sort,
                        onClick = { viewModel.setSortMode(nextEnum(state.sortMode, PlaylistSortMode.entries)) },
                    )
                }
            }
            Text(
                text = "Hold Select or Menu for playlist options",
                fontSize = 12.sp,
                color = TvColors.Muted,
                modifier = Modifier.padding(start = 12.dp),
            )
        }

        if (state.isLoading) TvMessage("Loading library…")
        state.toastMessage?.let { TvMessage(it) }
        if (!state.isLoading && state.playlists.isEmpty() && state.spotifyPlaylists.isEmpty()) {
            TvMessage("Create or import a playlist to start your library.")
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            modifier = Modifier.weight(1f).focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(4.dp),
        ) {
            items(state.playlists, key = { "playlist:${it.id}" }) { playlist ->
                val count = playlist.remoteTrackCount ?: playlist.tracks.size
                TvArtworkCard(
                    title = playlist.title,
                    subtitle = "$count tracks",
                    artworkUrl = playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
                    onClick = { onNavigate(Screen.PlaylistDetail.createRoute(playlist.id)) },
                    badge = if (playlist.isPinned) "PINNED" else null,
                    onLongClickOrMenu = { selected = playlist },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (state.isSpotifySyncEnabled) {
                items(state.spotifyPlaylists, key = { "spotify:${it.id}" }) { playlist ->
                    TvArtworkCard(
                        title = playlist.name,
                        subtitle = playlist.trackCount?.let { "$it tracks · Spotify" } ?: "Spotify",
                        artworkUrl = playlist.artworkUrl,
                        badge = "SPOTIFY",
                        onClick = { onNavigate(Screen.FeedPlaylistDetail.createRoute("sp_${playlist.id}")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
    selected?.let { playlist -> TvPlaylistActions(playlist, viewModel, { selected = null }, onNavigate) }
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
    TvSlideOverDrawer(title = playlist.title, onDismiss = onDismiss) {
        error?.let { item { TvMessage(it) } }
        item {
            TvSettingRow(
                title = if (playlist.isPinned) "Unpin playlist" else "Pin to top",
                onClick = { viewModel.togglePinned(playlist.id); onDismiss() },
            )
        }
        if (!playlist.isYouTubeOnly) {
            if (playlist.mode != LIKED_SONGS_MODE) {
                item {
                    TvSettingRow("Rename playlist", onClick = { viewModel.requestRename(playlist.id); onDismiss() })
                }
                if (state.regeneratingId == null) {
                    item {
                        TvSettingRow("Generate inspired mix", onClick = {
                            viewModel.regenerate(playlist.id) { onNavigate(Screen.PlaylistDetail.createRoute(it)) }
                            onDismiss()
                        })
                    }
                }
            }
            item {
                TvSettingRow("Change cover artwork", onClick = {
                    try { coverPicker.launch(arrayOf("image/*")) }
                    catch (_: android.content.ActivityNotFoundException) {
                        error = "This TV has no file picker. Install a compatible document provider to select a cover."
                    }
                })
            }
            if (!playlist.customCoverUri.isNullOrBlank()) {
                item {
                    TvSettingRow("Use automatic cover", onClick = { viewModel.setCustomCover(playlist.id, null); onDismiss() })
                }
            }
        }
        item { TvSettingRow("Download playlist", onClick = { viewModel.downloadPlaylist(playlist.id); onDismiss() }) }
        item { TvSettingRow("Cancel downloads", onClick = { viewModel.cancelPlaylistDownloads(playlist.id); onDismiss() }) }
        if (playlist.isYouTubeOnly) {
            item { TvSettingRow("Make local copy", onClick = { viewModel.makeLocal(playlist.id); onDismiss() }) }
        } else {
            item { TvSettingRow("Toggle YouTube sync", onClick = { viewModel.toggleYtSync(playlist.id); onDismiss() }) }
        }
        item { TvSettingRow("Export CSV", onClick = { viewModel.exportSave(playlist.id, ExportFormat.CSV); onDismiss() }) }
        item { TvSettingRow("Export M3U", onClick = { viewModel.exportSave(playlist.id, ExportFormat.M3U); onDismiss() }) }
        item { TvSettingRow("Share CSV", onClick = { share(ExportFormat.CSV) }) }
        item { TvSettingRow("Share M3U", onClick = { share(ExportFormat.M3U) }) }
        item { TvSettingRow("Delete playlist", onClick = { viewModel.requestDelete(playlist.id); onDismiss() }) }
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
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = TvColors.Surface1,
            titleContentColor = TvColors.Cream,
            textContentColor = TvColors.Soft,
            title = { TvHeading(if (renameId == null) "New playlist" else "Rename playlist") },
            text = { OutlinedTextField(title, { title = it }, label = { Text("Playlist name") }, singleLine = true) },
            confirmButton = {
                TvPillButton(
                    label = "Save",
                    onClick = {
                        if (title.isNotBlank()) {
                            if (renameId == null) viewModel.createCustomPlaylist(title) else viewModel.renamePlaylist(title)
                        }
                    },
                    style = TvPillStyle.Primary,
                )
            },
            dismissButton = { TvPillButton("Cancel", dismiss, style = TvPillStyle.Ghost) },
        )
    }
    if (state.deleteConfirmForPlaylistId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteConfirm,
            containerColor = TvColors.Surface1,
            titleContentColor = TvColors.Cream,
            textContentColor = TvColors.Soft,
            title = { TvHeading("Delete playlist?") },
            text = { Text("This removes the playlist from your library.") },
            confirmButton = { TvPillButton("Delete", viewModel::confirmDelete, style = TvPillStyle.Wine) },
            dismissButton = { TvPillButton("Cancel", viewModel::dismissDeleteConfirm, style = TvPillStyle.Ghost) },
        )
    }
}
