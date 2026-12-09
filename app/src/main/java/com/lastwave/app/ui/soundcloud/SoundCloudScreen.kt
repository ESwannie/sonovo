package com.lastwave.app.ui.soundcloud

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.soundcloud.SoundCloudPlaylist
import com.lastwave.app.data.soundcloud.SoundCloudTrack
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance

@Composable
fun SoundCloudScreen(
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenArtist: (userId: Long, name: String) -> Unit = { _, _ -> },
    viewModel: SoundCloudViewModel = hiltViewModel(),
) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    BackHandler(enabled = state.selectedPlaylist != null) {
        viewModel.closePlaylist()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            val headerTitle = state.selectedPlaylist?.title ?: "SoundCloud"
            val headerSubtitle = when {
                state.selectedPlaylist != null -> "${state.selectedPlaylist?.creator.orEmpty()} • ${state.selectedPlaylist?.trackCount ?: 0} tracks"
                connection.isConnected -> connection.username
                else -> "Stream, Likes & Playlists"
            }

            ExpressiveHeader(
                title = headerTitle,
                subtitle = headerSubtitle,
                onBack = {
                    if (state.selectedPlaylist != null) viewModel.closePlaylist() else onBack()
                },
                actions = {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search SoundCloud")
                    }
                    if (connection.isConnected) {
                        IconButton(onClick = viewModel::refresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh SoundCloud")
                        }
                    }
                },
            )

            if (!connection.isConnected) {
                DisconnectedSoundCloudView(
                    onOpenLogin = onOpenLogin,
                    onOpenSearch = onOpenSearch,
                )
            } else {
                if (state.authExpired) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "SoundCloud session expired.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onOpenLogin) {
                                Text("Reconnect")
                            }
                        }
                    }
                }

                val selectedPlaylist = state.selectedPlaylist
                if (selectedPlaylist != null) {
                    SoundCloudPlaylistDetailView(
                        playlist = selectedPlaylist,
                        loading = state.loadingPlaylist,
                        error = state.error,
                        onRetry = { viewModel.openPlaylist(selectedPlaylist) },
                        onPlayAll = { viewModel.playTracks(selectedPlaylist.tracks, 0, selectedPlaylist.title) },
                        onShuffle = { viewModel.shuffleTracks(selectedPlaylist.tracks, selectedPlaylist.title) },
                        onPlayTrack = { idx -> viewModel.playTracks(selectedPlaylist.tracks, idx, selectedPlaylist.title) },
                        onOpenArtist = onOpenArtist,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SoundCloudHubTab.entries.forEach { tab ->
                            val label = when (tab) {
                                SoundCloudHubTab.STREAM -> "Stream"
                                SoundCloudHubTab.LIKES -> "Likes"
                                SoundCloudHubTab.PLAYLISTS -> "Playlists"
                            }
                            FilterChip(
                                selected = state.tab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                label = { Text(label) },
                            )
                        }
                    }

                    when {
                        state.loading -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        state.error != null && !state.authExpired -> {
                            SoundCloudStatusView(
                                title = "Could not load SoundCloud",
                                subtitle = state.error.orEmpty(),
                                actionLabel = "Retry",
                                onAction = viewModel::refresh,
                            )
                        }
                        else -> when (state.tab) {
                            SoundCloudHubTab.STREAM -> {
                                if (state.streamItems.isEmpty()) {
                                    SoundCloudStatusView(
                                        title = "Your Stream is empty",
                                        subtitle = "Tracks and reposts from people you follow on SoundCloud will appear here.",
                                        actionLabel = "Refresh",
                                        onAction = viewModel::refresh,
                                    )
                                } else {
                                    val tracks = state.streamItems.map { it.track }
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            top = 4.dp,
                                            bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                                        ),
                                    ) {
                                        itemsIndexed(
                                            items = state.streamItems,
                                            key = { idx, item -> "stream_${item.track.id}_$idx" },
                                        ) { index, item ->
                                            val extra = buildList {
                                                if (item.isRepost && !item.reposterName.isNullOrBlank()) {
                                                    add("Reposted by ${item.reposterName}")
                                                }
                                                if (item.track.isPreview) add("Preview")
                                            }.joinToString(" • ").takeIf { it.isNotBlank() }
                                            SoundCloudTrackRow(
                                                track = item.track,
                                                extraMeta = extra,
                                                onClick = { viewModel.playTracks(tracks, index, "SoundCloud Stream") },
                                                onOpenArtist = onOpenArtist,
                                            )
                                        }
                                    }
                                }
                            }
                            SoundCloudHubTab.LIKES -> {
                                if (state.likedTracks.isEmpty()) {
                                    SoundCloudStatusView(
                                        title = "No liked tracks yet",
                                        subtitle = "Tracks you like on SoundCloud will show up here.",
                                        actionLabel = "Refresh",
                                        onAction = viewModel::refresh,
                                    )
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            top = 4.dp,
                                            bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                                        ),
                                    ) {
                                        item(key = "likes_actions") {
                                            PlayShuffleHeader(
                                                countLabel = "${state.likedTracks.size} liked tracks",
                                                onPlayAll = { viewModel.playTracks(state.likedTracks, 0, "SoundCloud Likes") },
                                                onShuffle = { viewModel.shuffleTracks(state.likedTracks, "SoundCloud Likes") },
                                            )
                                        }
                                        itemsIndexed(
                                            items = state.likedTracks,
                                            key = { idx, track -> "like_${track.id}_$idx" },
                                        ) { index, track ->
                                            SoundCloudTrackRow(
                                                track = track,
                                                extraMeta = if (track.isPreview) "Preview" else null,
                                                onClick = { viewModel.playTracks(state.likedTracks, index, "SoundCloud Likes") },
                                                onOpenArtist = onOpenArtist,
                                            )
                                        }
                                    }
                                }
                            }
                            SoundCloudHubTab.PLAYLISTS -> {
                                if (state.playlists.isEmpty()) {
                                    SoundCloudStatusView(
                                        title = "No SoundCloud playlists",
                                        subtitle = "Playlists you create or like on SoundCloud will appear here.",
                                        actionLabel = "Refresh",
                                        onAction = viewModel::refresh,
                                    )
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            top = 4.dp,
                                            bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                                        ),
                                    ) {
                                        itemsIndexed(
                                            items = state.playlists,
                                            key = { idx, pl -> "pl_${pl.id}_$idx" },
                                        ) { _, playlist ->
                                            SoundCloudPlaylistRow(
                                                playlist = playlist,
                                                onClick = { viewModel.openPlaylist(playlist) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DisconnectedSoundCloudView(
    onOpenLogin: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.Cloud,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Connect SoundCloud",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Sign in to browse your Following Stream, Likes, and Playlists. You can also search SoundCloud tracks without signing in.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onOpenLogin) {
                Text("Connect account")
            }
            FilledTonalButton(onClick = onOpenSearch) {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Search")
            }
        }
    }
}

@Composable
private fun SoundCloudPlaylistDetailView(
    playlist: SoundCloudPlaylist,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onOpenArtist: (Long, String) -> Unit,
) {
    when {
        loading && playlist.tracks.isEmpty() -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        error != null && playlist.tracks.isEmpty() -> {
            SoundCloudStatusView(
                title = "Could not load playlist",
                subtitle = error,
                actionLabel = "Retry",
                onAction = onRetry,
            )
        }
        playlist.tracks.isEmpty() -> {
            SoundCloudStatusView(
                title = "Empty playlist",
                subtitle = "No playable tracks found in this playlist.",
                actionLabel = "Refresh",
                onAction = onRetry,
            )
        }
        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = 4.dp,
                    bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                ),
            ) {
                item(key = "playlist_actions") {
                    PlayShuffleHeader(
                        countLabel = "${playlist.tracks.size} tracks",
                        onPlayAll = onPlayAll,
                        onShuffle = onShuffle,
                    )
                }
                itemsIndexed(
                    items = playlist.tracks,
                    key = { idx, track -> "pl_track_${track.id}_$idx" },
                ) { index, track ->
                    SoundCloudTrackRow(
                        track = track,
                        extraMeta = if (track.isPreview) "Preview" else null,
                        onClick = { onPlayTrack(index) },
                        onOpenArtist = onOpenArtist,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayShuffleHeader(
    countLabel: String,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = onPlayAll) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Play")
        }
        FilledTonalButton(onClick = onShuffle) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Shuffle")
        }
    }
}

@Composable
private fun SoundCloudTrackRow(
    track: SoundCloudTrack,
    extraMeta: String?,
    onClick: () -> Unit,
    onOpenArtist: (Long, String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = if (track.artistId > 0L) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(
            name = track.title,
            artist = track.artist,
            embeddedUrl = track.highResArtworkUrl,
            fallbackIcon = Icons.Rounded.MusicNote,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = listOfNotNull(
                track.artist.takeIf { it.isNotBlank() },
                formatDurationMs(track.durationMs),
                extraMeta,
            ).joinToString(" • ")
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (track.artistId > 0L) {
            IconButton(onClick = { onOpenArtist(track.artistId, track.artist) }) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = "Open ${track.artist} profile",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SoundCloudPlaylistRow(
    playlist: SoundCloudPlaylist,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(
            name = playlist.title,
            artist = playlist.creator,
            embeddedUrl = playlist.highResArtworkUrl,
            fallbackIcon = Icons.AutoMirrored.Rounded.QueueMusic,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(10.dp)),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            Text(
                text = playlist.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${playlist.creator} • ${playlist.trackCount} tracks",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SoundCloudStatusView(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = onAction) {
            Text(actionLabel)
        }
    }
}

private fun formatDurationMs(durationMs: Long): String? {
    if (durationMs <= 0L) return null
    val totalSeconds = durationMs / 1_000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
