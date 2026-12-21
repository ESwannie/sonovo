@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    if (!connection.isConnected) {
        TvSoundCloudDisconnectedView(
            onConnect = { onNavigate(Screen.SoundCloudLogin.route) },
            onSearch = { onNavigate(Screen.Search.createRoute()) },
        )
        return
    }

    val selectedPlaylist = state.selectedPlaylist
    if (selectedPlaylist != null) {
        TvSoundCloudPlaylistDetail(
            playlist = selectedPlaylist,
            loading = state.loadingPlaylist,
            error = state.error,
            onBack = viewModel::closePlaylist,
            onRefresh = viewModel::refresh,
            onPlayTrack = { index ->
                viewModel.playTracks(selectedPlaylist.tracks, index, selectedPlaylist.title)
                onNavigate("tv_player")
            },
            onShuffle = {
                viewModel.shuffleTracks(selectedPlaylist.tracks, selectedPlaylist.title)
                onNavigate("tv_player")
            },
            onMenuTrack = { menuTrack = it },
        )
    } else {
        Column(
            modifier = Modifier.fillMaxSize().tvFocusContainer("sc_hub"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TvScreenHeader(
                title = "SoundCloud",
                subtitle = connection.username.takeIf(String::isNotBlank)?.let { "Signed in as $it" },
                actions = {
                    TvPillButton(
                        label = "Account",
                        onClick = { onNavigate(Screen.SoundCloudLogin.route) },
                        style = TvPillStyle.Ghost,
                        icon = Icons.Rounded.ManageAccounts,
                    )
                    TvIconCircleButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Refresh SoundCloud",
                        onClick = viewModel::refresh,
                        size = 42.dp,
                    )
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvFilterChip(
                        label = "Stream",
                        selected = state.tab == SoundCloudHubTab.STREAM,
                        onClick = { viewModel.selectTab(SoundCloudHubTab.STREAM) },
                    )
                    TvFilterChip(
                        label = "Likes",
                        selected = state.tab == SoundCloudHubTab.LIKES,
                        onClick = { viewModel.selectTab(SoundCloudHubTab.LIKES) },
                    )
                    TvFilterChip(
                        label = "Playlists",
                        selected = state.tab == SoundCloudHubTab.PLAYLISTS,
                        onClick = { viewModel.selectTab(SoundCloudHubTab.PLAYLISTS) },
                    )
                }
                val activeTracks: List<SoundCloudTrack> = when (state.tab) {
                    SoundCloudHubTab.STREAM -> state.streamItems.map { it.track }
                    SoundCloudHubTab.LIKES -> state.likedTracks
                    SoundCloudHubTab.PLAYLISTS -> emptyList()
                }
                val sourceLabel = when (state.tab) {
                    SoundCloudHubTab.STREAM -> "SoundCloud Stream"
                    SoundCloudHubTab.LIKES -> "SoundCloud Likes"
                    SoundCloudHubTab.PLAYLISTS -> "SoundCloud"
                }
                if (activeTracks.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvPillButton(
                            label = "Play all",
                            onClick = {
                                viewModel.playTracks(activeTracks, 0, sourceLabel)
                                onNavigate("tv_player")
                            },
                            style = TvPillStyle.Primary,
                            icon = Icons.Rounded.PlayArrow,
                        )
                        TvPillButton(
                            label = "Shuffle",
                            onClick = {
                                viewModel.shuffleTracks(activeTracks, sourceLabel)
                                onNavigate("tv_player")
                            },
                            style = TvPillStyle.Ghost,
                            icon = Icons.Rounded.Shuffle,
                        )
                    }
                } else {
                    Text(
                        text = "Hold OK for track options",
                        fontSize = 12.sp,
                        color = TvColors.Muted,
                    )
                }
            }

            if (state.authExpired) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TvColors.WineSoft,
                    border = BorderStroke(1.dp, TvColors.WineBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = state.error ?: "Your SoundCloud session expired. Reconnect to keep streaming.",
                            style = MaterialTheme.typography.titleMedium,
                            color = TvColors.WineText,
                            modifier = Modifier.weight(1f),
                        )
                        TvPillButton(
                            label = "Reconnect",
                            onClick = { onNavigate(Screen.SoundCloudLogin.route) },
                            style = TvPillStyle.Primary,
                        )
                    }
                }
            } else if (state.error != null) {
                TvMessage(state.error!!, onRetry = viewModel::refresh)
            }

            if (state.loading) {
                TvMessage("Loading SoundCloud…")
            } else {
                when (state.tab) {
                    SoundCloudHubTab.STREAM -> {
                        if (state.streamItems.isEmpty()) {
                            TvMessage("Your SoundCloud stream is empty.", onRetry = viewModel::refresh)
                        } else {
                            val tracks = remember(state.streamItems) { state.streamItems.map { it.track } }
                            LazyColumn(
                                modifier = Modifier.weight(1f).focusRestorer(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            ) {
                                itemsIndexed(
                                    state.streamItems,
                                    key = { index, item -> "sc_stream:$index:${item.track.id}" },
                                ) { index, item ->
                                    val track = item.track
                                    val subtitle = if (item.isRepost && !item.reposterName.isNullOrBlank()) {
                                        "${track.artist} · Reposted by ${item.reposterName}"
                                    } else {
                                        track.artist
                                    }
                                    val badge = when {
                                        track.isPreview -> "PREVIEW"
                                        track.durationMs > 0L -> tvTime(track.durationMs)
                                        else -> null
                                    }
                                    TvTrackRowInternal(
                                        title = track.title,
                                        subtitle = subtitle,
                                        artworkUrl = track.highResArtworkUrl,
                                        onClick = {
                                            viewModel.playTracks(tracks, index, "SoundCloud Stream")
                                            onNavigate("tv_player")
                                        },
                                        badge = badge,
                                        onLongClickOrMenu = { menuTrack = track.toPlayableTrack() },
                                    )
                                }
                            }
                        }
                    }

                    SoundCloudHubTab.LIKES -> {
                        if (state.likedTracks.isEmpty()) {
                            TvMessage("No liked SoundCloud tracks found.", onRetry = viewModel::refresh)
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f).focusRestorer(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            ) {
                                itemsIndexed(
                                    state.likedTracks,
                                    key = { index, track -> "sc_like:$index:${track.id}" },
                                ) { index, track ->
                                    val badge = when {
                                        track.isPreview -> "PREVIEW"
                                        track.durationMs > 0L -> tvTime(track.durationMs)
                                        else -> null
                                    }
                                    TvTrackRowInternal(
                                        title = track.title,
                                        subtitle = track.artist,
                                        artworkUrl = track.highResArtworkUrl,
                                        onClick = {
                                            viewModel.playTracks(state.likedTracks, index, "SoundCloud Likes")
                                            onNavigate("tv_player")
                                        },
                                        badge = badge,
                                        onLongClickOrMenu = { menuTrack = track.toPlayableTrack() },
                                    )
                                }
                            }
                        }
                    }

                    SoundCloudHubTab.PLAYLISTS -> {
                        if (state.playlists.isEmpty()) {
                            TvMessage("No SoundCloud playlists found.", onRetry = viewModel::refresh)
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(5),
                                modifier = Modifier.weight(1f).focusRestorer(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            ) {
                                items(state.playlists, key = { "sc_pl:${it.id}" }) { playlist ->
                                    val count = playlist.trackCount.takeIf { it > 0 } ?: playlist.tracks.size
                                    TvArtworkCard(
                                        title = playlist.title,
                                        subtitle = "${playlist.creator} · $count tracks",
                                        artworkUrl = playlist.highResArtworkUrl,
                                        badge = "SOUNDCLOUD",
                                        onClick = { viewModel.openPlaylist(playlist) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    menuTrack?.let { track ->
        TvTrackActions(track, { menuTrack = null })
    }
}

@Composable
private fun TvSoundCloudDisconnectedView(
    onConnect: () -> Unit,
    onSearch: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = TvColors.Surface1.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, TvColors.Hairline),
            shadowElevation = 18.dp,
            modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cloud,
                        contentDescription = null,
                        tint = TvColors.WineHi,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = "SOUNDCLOUD ON GOOGLE TV",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        letterSpacing = 1.6.sp,
                        color = TvColors.WineText,
                    )
                }
                Text(
                    text = "Connect SoundCloud",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TvColors.Cream,
                )
                Text(
                    text = "Sign in to browse and stream your SoundCloud feed, liked tracks, and playlists on the big screen. You can also search public SoundCloud tracks anytime from Search.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TvColors.Soft,
                )
                Row(
                    modifier = Modifier.padding(top = 6.dp).focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TvPillButton(
                        label = "Sign in to SoundCloud",
                        onClick = onConnect,
                        style = TvPillStyle.Primary,
                        icon = Icons.Rounded.Cloud,
                    )
                    TvPillButton(
                        label = "Search SoundCloud",
                        onClick = onSearch,
                        style = TvPillStyle.Ghost,
                        icon = Icons.Rounded.Search,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSoundCloudPlaylistDetail(
    playlist: SoundCloudPlaylist,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onShuffle: () -> Unit,
    onMenuTrack: (PlayableTrack) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().tvFocusContainer("sc_pl:${playlist.id}"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().focusRestorer(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TvArtwork(playlist.highResArtworkUrl, Modifier.size(88.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TvColors.Cream,
                    maxLines = 1,
                )
                val count = playlist.tracks.size.takeIf { it > 0 } ?: playlist.trackCount
                Text(
                    text = "${playlist.creator} · $count tracks",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TvColors.Soft,
                )
            }
            TvPillButton("Back", onBack, style = TvPillStyle.Ghost, icon = Icons.AutoMirrored.Rounded.ArrowBack)
            if (playlist.tracks.isNotEmpty()) {
                TvPillButton("Play all", { onPlayTrack(0) }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                TvPillButton("Shuffle", onShuffle, style = TvPillStyle.Ghost, icon = Icons.Rounded.Shuffle)
            }
            TvIconCircleButton(
                icon = Icons.Rounded.Refresh,
                contentDescription = "Refresh playlist",
                onClick = onRefresh,
                size = 44.dp,
            )
        }

        if (error != null) {
            TvMessage(error, onRetry = onRefresh)
        }

        if (loading && playlist.tracks.isEmpty()) {
            TvMessage("Loading playlist tracks…")
        } else if (playlist.tracks.isEmpty()) {
            TvMessage("No playable tracks in this playlist.", onRetry = onRefresh)
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                itemsIndexed(
                    playlist.tracks,
                    key = { index, track -> "sc_pl_track:$index:${track.id}" },
                ) { index, track ->
                    val badge = when {
                        track.isPreview -> "PREVIEW"
                        track.durationMs > 0L -> tvTime(track.durationMs)
                        else -> null
                    }
                    TvTrackRowInternal(
                        title = track.title,
                        subtitle = track.artist,
                        artworkUrl = track.highResArtworkUrl,
                        onClick = { onPlayTrack(index) },
                        badge = badge,
                        onLongClickOrMenu = { onMenuTrack(track.toPlayableTrack()) },
                    )
                }
            }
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
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    ) {
        item {
            TvScreenHeader(
                title = "SoundCloud Account",
                subtitle = if (connection.isConnected) "Connected as ${connection.username.ifBlank { "SoundCloud user" }}" else "Sign in to sync your SoundCloud feed, likes, and playlists",
            )
        }
        if (!uiState.verifying) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvPillButton(
                        label = "Open browser sign-in",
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
                label = "oauth_token cookie (optional keyboard fallback)",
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
