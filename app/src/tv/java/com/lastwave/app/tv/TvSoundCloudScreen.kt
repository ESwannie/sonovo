@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.soundcloud.SoundCloudPlaylist
import com.lastwave.app.data.soundcloud.SoundCloudTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SoundCloudLoginViewModel
import com.lastwave.app.ui.soundcloud.SoundCloudHubTab
import com.lastwave.app.ui.soundcloud.SoundCloudViewModel

@Composable
fun TvSoundCloudScreen(
    onNavigate: (String) -> Unit,
    viewModel: SoundCloudViewModel = hiltViewModel(),
) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }

    BackHandler(enabled = state.selectedPlaylist != null) {
        viewModel.closePlaylist()
    }

    val playlist = state.selectedPlaylist
    if (connection.isConnected && playlist != null) {
        TvSoundCloudPlaylistDetail(
            playlist = playlist,
            loading = state.loadingPlaylist,
            error = state.error,
            onRefresh = viewModel::refresh,
            onPlayTrack = { index ->
                viewModel.playTracks(playlist.tracks, index, playlist.title)
                onNavigate("tv_player")
            },
            onShuffle = {
                viewModel.shuffleTracks(playlist.tracks, playlist.title)
                onNavigate("tv_player")
            },
            onMenuTrack = { menuTrack = it },
        )
    } else {
        val (tracks, source) = remember(state.tab, state.streamItems, state.likedTracks) {
            when (state.tab) {
                SoundCloudHubTab.STREAM -> state.streamItems.map { it.track } to "SoundCloud Stream"
                SoundCloudHubTab.LIKES -> state.likedTracks to "SoundCloud Likes"
                SoundCloudHubTab.PLAYLISTS -> emptyList<SoundCloudTrack>() to "SoundCloud"
            }
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TvLibraryHeader(Screen.SoundCloud.route, onNavigate) {
                if (connection.isConnected) {
                    if (tracks.isNotEmpty()) {
                        TvPillButton("Play all", { viewModel.playTracks(tracks, 0, source); onNavigate("tv_player") }, icon = Icons.Rounded.PlayArrow)
                        TvPillButton("Shuffle", { viewModel.shuffleTracks(tracks, source); onNavigate("tv_player") }, icon = Icons.Rounded.Shuffle)
                    }
                    TvIconCircleButton(Icons.Rounded.Refresh, "Refresh SoundCloud", viewModel::refresh)
                    TvIconCircleButton(Icons.Rounded.ManageAccounts, "SoundCloud account", { onNavigate(Screen.SoundCloudLogin.route) })
                }
            }
            if (!connection.isConnected) {
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                ) {
                    Text("Connect SoundCloud", style = MaterialTheme.typography.headlineMedium, color = TvColors.Cream)
                    Text("Sign in to play your stream, likes and playlists here.", style = MaterialTheme.typography.bodyLarge, color = TvColors.Soft)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvPillButton("Sign in", { onNavigate(Screen.SoundCloudLogin.route) }, style = TvPillStyle.Primary)
                        TvPillButton("Search without signing in", { onNavigate(Screen.Search.createRoute()) })
                    }
                }
                return@Column
            }
            TvChipBar(SoundCloudHubTab.entries, state.tab, viewModel::selectTab, { it.name.lowercase().replaceFirstChar(Char::uppercase) })

            if (state.authExpired) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { TvMessage(state.error ?: "Your SoundCloud sign-in has expired.") }
                    TvPillButton("Sign in again", { onNavigate(Screen.SoundCloudLogin.route) }, style = TvPillStyle.Primary)
                }
            } else {
                state.error?.let { TvMessage(it, viewModel::refresh) }
            }

            val list = Modifier.weight(1f).focusRestorer()
            when {
                state.loading -> TvMessage("Loading SoundCloud…")
                state.tab == SoundCloudHubTab.PLAYLISTS && state.playlists.isEmpty() -> TvMessage("No SoundCloud playlists yet.", viewModel::refresh)
                state.tab == SoundCloudHubTab.PLAYLISTS -> LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = list,
                    horizontalArrangement = Arrangement.spacedBy(17.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = TvCardPadding,
                ) {
                    items(state.playlists, key = { "sc_pl:${it.id}" }) { item ->
                        TvArtworkCard(
                            title = item.title,
                            subtitle = "${item.creator} · ${item.trackCount.takeIf { it > 0 } ?: item.tracks.size} tracks",
                            artworkUrl = item.highResArtworkUrl,
                            onClick = { viewModel.openPlaylist(item) },
                        )
                    }
                }
                tracks.isEmpty() -> TvMessage("Nothing here yet.", viewModel::refresh)
                else -> LazyColumn(modifier = list, contentPadding = TvListPadding) {
                    itemsIndexed(tracks, key = { index, track -> "${state.tab}:$index:${track.id}" }) { index, track ->
                        val repost = state.streamItems.getOrNull(index)?.takeIf { state.tab == SoundCloudHubTab.STREAM && it.isRepost }?.reposterName
                        TvSoundCloudRow(
                            track = track,
                            subtitle = if (repost.isNullOrBlank()) track.artist else "${track.artist} · Reposted by $repost",
                            onClick = { viewModel.playTracks(tracks, index, source); onNavigate("tv_player") },
                            onMenu = { menuTrack = it },
                        )
                    }
                }
            }
        }
    }

    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}

@Composable
private fun TvSoundCloudRow(track: SoundCloudTrack, subtitle: String, onClick: () -> Unit, onMenu: (PlayableTrack) -> Unit) {
    TvTrackRowInternal(
        title = track.title,
        subtitle = subtitle,
        artworkUrl = track.highResArtworkUrl,
        onClick = onClick,
        badge = when {
            track.isPreview -> "Preview"
            track.durationMs > 0L -> tvTime(track.durationMs)
            else -> null
        },
        onLongClickOrMenu = { onMenu(track.toPlayableTrack()) },
    )
}

@Composable
private fun TvSoundCloudPlaylistDetail(
    playlist: SoundCloudPlaylist,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onShuffle: () -> Unit,
    onMenuTrack: (PlayableTrack) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().tvFocusContainer("sc_pl:${playlist.id}"), contentPadding = TvListPadding) {
        item(key = "header") {
            TvDetailHeroHeader(
                title = playlist.title,
                artworkUrl = playlist.highResArtworkUrl,
                subtitle = "${playlist.creator} · ${playlist.tracks.size.takeIf { it > 0 } ?: playlist.trackCount} tracks",
            ) {
                if (playlist.tracks.isNotEmpty()) {
                    TvPillButton("Play", { onPlayTrack(0) }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                    TvPillButton("Shuffle", onShuffle, icon = Icons.Rounded.Shuffle)
                }
                TvIconCircleButton(Icons.Rounded.Refresh, "Refresh playlist", onRefresh)
            }
        }
        if (error != null) item(key = "error") { TvMessage(error, onRefresh) }
        else if (playlist.tracks.isEmpty()) item(key = "empty") {
            if (loading) TvMessage("Loading playlist…") else TvMessage("No playable tracks in this playlist.", onRefresh)
        }
        itemsIndexed(playlist.tracks, key = { index, track -> "sc_pl_track:$index:${track.id}" }) { index, track ->
            TvSoundCloudRow(track, track.artist, { onPlayTrack(index) }, onMenuTrack)
        }
    }
}

@Composable
internal fun TvSoundCloudAccountScreen(
    viewModel: SoundCloudLoginViewModel = hiltViewModel(LocalContext.current.tvAuthOwner()),
) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var rawToken by remember { mutableStateOf("") }
    var browser by remember { mutableStateOf(false) }

    val connect: (String) -> Unit = { input ->
        viewModel.connectWithRawInput(input) { outcome ->
            if (outcome == SoundCloudLoginViewModel.Outcome.CONNECTED) {
                rawToken = ""
                browser = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = TvListPadding,
    ) {
        item {
            TvScreenHeader(
                title = "SoundCloud",
                subtitle = if (connection.isConnected) "Connected as ${connection.username.ifBlank { "SoundCloud user" }}" else "Your stream, likes and playlists",
            )
        }
        if (!uiState.verifying) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvPillButton(
                        label = "Sign in with the TV browser",
                        onClick = { viewModel.clearError(); browser = true },
                        style = TvPillStyle.Primary,
                    )
                    if (connection.isConnected) {
                        TvPillButton("Disconnect", viewModel::signOut, style = TvPillStyle.Ghost)
                    }
                }
            }
        }
        item {
            TvTextField(
                value = rawToken,
                onValueChange = { rawToken = it },
                label = "Or paste your oauth_token cookie",
                visualTransformation = PasswordVisualTransformation(),
            )
        }
        if (!uiState.verifying && rawToken.isNotBlank()) {
            item { TvPillButton("Connect", { connect(rawToken) }, style = TvPillStyle.Wine) }
        }
        if (uiState.verifying) item { TvMessage("Verifying SoundCloud session…") }
        uiState.error?.let { message -> item { TvMessage(message, viewModel::clearError) } }
    }

    if (browser) {
        TvBrowserLoginDialog(
            provider = TvLoginProvider.SOUNDCLOUD,
            busy = uiState.verifying,
            status = uiState.error ?: if (connection.isConnected) "Connected as ${connection.username}" else null,
            onCookie = connect,
            onDismiss = { browser = false },
        )
    }
}
