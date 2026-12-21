@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.feed.FeedPlaylistDetailUiState
import com.lastwave.app.ui.feed.FeedPlaylistDetailViewModel
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.playlist.LocalSongsViewModel
import com.lastwave.app.ui.playlist.PlaylistViewModel

@Composable
fun TvPlaylistDetailScreen(playlistId: Long, onNavigate: (String) -> Unit, viewModel: PlaylistViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    var actions by remember { mutableStateOf(false) }
    var trackDrawer by remember { mutableStateOf<Pair<Int, GeneratedTrack>?>(null) }
    var fullTrackActions by remember { mutableStateOf<PlayableTrack?>(null) }
    LaunchedEffect(playlistId) { viewModel.loadDetail(playlistId) }
    val playlist = state.detailPlaylist?.takeIf { it.id == playlistId } ?: state.playlists.firstOrNull { it.id == playlistId }
    if (playlist == null) {
        TvMessage(if (state.isDetailLoading) "Loading playlist…" else "Playlist unavailable.") { viewModel.loadDetail(playlistId) }
        return
    }
    if (playlist.mode == LOCAL_SONGS_MODE) {
        TvLocalMusicScreen(onNavigate, library = viewModel)
        return
    }
    fun play(index: Int, shuffled: Boolean = false) {
        if (playlist.tracks.isEmpty()) return
        player.playQueue(
            playlist.tracks.map(GeneratedTrack::toPlayableTrack),
            index,
            sourceLabel = playlist.title,
            startShuffled = shuffled,
        )
        onNavigate("tv_player")
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    ) {
        item(key = "hero") {
            val count = playlist.remoteTrackCount ?: playlist.tracks.size
            TvDetailHeroHeader(
                kicker = if (playlist.isYouTubeOnly) "YouTube Playlist" else "Playlist",
                title = playlist.title,
                artworkUrl = playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
                subtitle = "$count tracks · Hold OK or select Options on any track",
            ) {
                TvPillButton("Play", { play(0) }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                TvPillButton("Shuffle", { play(0, true) }, style = TvPillStyle.Ghost, icon = Icons.Rounded.Shuffle)
                TvPillButton("Options", { actions = true }, style = TvPillStyle.Ghost, icon = Icons.Rounded.Tune)
                TvIconCircleButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh playlist",
                    onClick = { viewModel.loadDetail(playlistId) },
                    size = 42.dp,
                )
            }
        }
        state.toastMessage?.let { message -> item(key = "message") { TvMessage(message) } }
        if (state.isDetailLoading) item(key = "loading") { TvMessage("Loading tracks…") }
        if (!state.isDetailLoading && playlist.tracks.isEmpty()) {
            item(key = "empty") { TvMessage("This playlist has no tracks yet.") }
        }
        itemsIndexed(playlist.tracks, key = { index, track -> "$index:${track.key}" }) { index, track ->
            TvTrackRowInternal(
                title = track.name,
                subtitle = track.artist,
                artworkUrl = track.artworkUrl,
                badge = track.durationMs?.takeIf { it > 0L }?.let(::tvTime),
                onClick = { play(index) },
                onLongClickOrMenu = { trackDrawer = index to track },
                trailing = {
                    TvIconCircleButton(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = "Track options",
                        onClick = { trackDrawer = index to track },
                        size = 40.dp,
                    )
                },
            )
        }
    }
    if (actions) TvPlaylistActions(playlist, viewModel, { actions = false }, onNavigate)
    TvPlaylistDialogs(viewModel)
    trackDrawer?.let { (index, track) ->
        val dismiss = { trackDrawer = null }
        TvSlideOverDrawer(title = track.name, onDismiss = dismiss) {
            item {
                TvSettingRow("Play from here", onClick = { dismiss(); play(index) })
            }
            item {
                TvSettingRow("More track actions", subtitle = "Queue, like, download, artist, album", onClick = {
                    dismiss()
                    fullTrackActions = track.toPlayableTrack()
                })
            }
            if (!playlist.isYouTubeOnly) {
                if (index > 0) {
                    item {
                        TvSettingRow("Move up in playlist", onClick = { viewModel.moveTrack(playlistId, index, index - 1); dismiss() })
                    }
                }
                if (index < playlist.tracks.lastIndex) {
                    item {
                        TvSettingRow("Move down in playlist", onClick = { viewModel.moveTrack(playlistId, index, index + 1); dismiss() })
                    }
                }
            }
            item {
                TvSettingRow("Remove from playlist", onClick = { viewModel.removeTrack(playlistId, index); dismiss() })
            }
        }
    }
    fullTrackActions?.let { playable -> TvTrackActions(playable, { fullTrackActions = null }) }
}

@Composable
internal fun TvLocalFoldersPanel(viewModel: LocalSongsViewModel = hiltViewModel()) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addFolder(uri)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvPillButton(
                label = "Add folder",
                onClick = {
                    try { folderPicker.launch(null) } catch (_: android.content.ActivityNotFoundException) {
                        error = "This TV has no file picker. Install a compatible document provider to select USB or device music."
                    }
                },
                style = TvPillStyle.Primary,
                icon = Icons.Rounded.CreateNewFolder,
            )
            TvPillButton("Rescan folders", viewModel::rescan, style = TvPillStyle.Ghost, icon = Icons.Rounded.Refresh)
        }
        folders.forEach { folder ->
            TvSettingRow(
                title = viewModel.label(folder),
                subtitle = "Imported music folder",
                value = "Forget",
                onClick = { viewModel.forget(folder) },
            )
        }
        if (importState is com.lastwave.app.data.localmusic.LocalMusicLibrary.ImportState.Scanning ||
            importState is com.lastwave.app.data.localmusic.LocalMusicLibrary.ImportState.Copying
        ) {
            TvMessage("Importing device music…")
        }
        error?.let { TvMessage(it) }
    }
}

@Composable
fun TvFeedPlaylistScreen(playlistId: String, onNavigate: (String) -> Unit, viewModel: FeedPlaylistDetailViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    LaunchedEffect(playlistId) { viewModel.load(playlistId) }
    when (val current = state) {
        FeedPlaylistDetailUiState.Loading -> TvMessage("Loading playlist…")
        is FeedPlaylistDetailUiState.Error -> TvMessage(current.message) { viewModel.load(playlistId, true) }
        is FeedPlaylistDetailUiState.Success -> {
            val playlist = current.playlist
            LazyColumn(
                modifier = Modifier.fillMaxSize().tvFocusContainer("feed_pl:${playlist.id}"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            ) {
                item(key = "hero") {
                    val count = playlist.tracks.size.takeIf { it > 0 } ?: playlist.trackCount
                    val subtitle = listOfNotNull(
                        playlist.author?.takeIf(String::isNotBlank),
                        count.takeIf { it > 0 }?.let { "$it tracks" },
                    ).joinToString(" · ").ifBlank { null }
                    TvDetailHeroHeader(
                        kicker = "Playlist",
                        title = playlist.title,
                        artworkUrl = playlist.artworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
                        subtitle = subtitle,
                    ) {
                        TvPillButton("Play", { viewModel.playFrom(0); onNavigate("tv_player") }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                        TvPillButton("Shuffle", { viewModel.shuffle(); onNavigate("tv_player") }, style = TvPillStyle.Ghost, icon = Icons.Rounded.Shuffle)
                        if (current.savedToLibrary) {
                            TvPillButton("Saved", {}, style = TvPillStyle.Wine, icon = Icons.Rounded.Check, enabled = false)
                        } else {
                            TvPillButton(
                                label = if (current.isSaving) "Saving…" else "Save",
                                onClick = viewModel::saveToLibrary,
                                style = TvPillStyle.Ghost,
                                icon = Icons.Rounded.BookmarkAdd,
                            )
                        }
                        TvIconCircleButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "Refresh playlist",
                            onClick = { viewModel.load(playlistId, true) },
                            size = 42.dp,
                        )
                    }
                }
                current.saveError?.let { error -> item(key = "save_error") { TvMessage(error, viewModel::saveToLibrary) } }
                current.loadError?.let { error -> item(key = "load_error") { TvMessage(error) { viewModel.load(playlistId, true) } } }
                if (current.isLoadingMore) item(key = "loading_more") { TvMessage("Loading remaining tracks…") }
                if (playlist.tracks.isEmpty()) item(key = "empty") { TvMessage("No playable tracks available.") }
                itemsIndexed(playlist.tracks, key = { index, track -> "$index:${track.videoId}" }) { index, track ->
                    val playable = track.toPlayableTrack()
                    TvTrackRowInternal(
                        title = track.title,
                        subtitle = track.artist,
                        artworkUrl = track.artworkUrl,
                        badge = track.durationSeconds?.takeIf { it > 0 }?.let { tvTime(it * 1_000L) },
                        onClick = {
                            viewModel.playFrom(index)
                            onNavigate("tv_player")
                        },
                        onLongClickOrMenu = { menuTrack = playable },
                        trailing = { TvTrackActionsButton(playable) },
                    )
                }
            }
        }
    }
    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}
