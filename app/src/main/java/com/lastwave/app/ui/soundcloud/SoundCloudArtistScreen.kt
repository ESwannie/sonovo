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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.lastwave.app.data.soundcloud.SoundCloudUser
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance

@Composable
fun SoundCloudArtistScreen(
    userId: Long,
    initialName: String,
    onBack: () -> Unit,
    onOpenArtist: (userId: Long, name: String) -> Unit,
    viewModel: SoundCloudArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(userId) {
        viewModel.load(userId)
    }

    BackHandler(enabled = state.selectedPlaylist != null) {
        viewModel.closePlaylist()
    }

    val user = state.profile?.user
    val title = state.selectedPlaylist?.title ?: user?.username ?: initialName.ifBlank { "SoundCloud Artist" }
    val subtitle = when {
        state.selectedPlaylist != null -> "${state.selectedPlaylist?.creator.orEmpty()} • ${state.selectedPlaylist?.trackCount ?: 0} tracks"
        else -> "SoundCloud Artist"
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ExpressiveHeader(
                title = title,
                subtitle = subtitle,
                onBack = {
                    if (state.selectedPlaylist != null) viewModel.closePlaylist() else onBack()
                },
                actions = {
                    IconButton(onClick = { viewModel.load(userId, force = true) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh artist")
                    }
                },
            )

            when {
                state.loading && state.profile == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                state.error != null && state.profile == null -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Could not load artist", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            state.error.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        FilledTonalButton(onClick = { viewModel.load(userId, force = true) }) {
                            Text("Retry")
                        }
                    }
                }
                state.selectedPlaylist != null -> {
                    val playlist = state.selectedPlaylist!!
                    ArtistPlaylistDetail(
                        playlist = playlist,
                        loading = state.loadingPlaylist,
                        onPlayAll = { viewModel.playTracks(playlist.tracks, 0, playlist.title) },
                        onShuffle = { viewModel.shuffleTracks(playlist.tracks, playlist.title) },
                        onPlayTrack = { idx -> viewModel.playTracks(playlist.tracks, idx, playlist.title) },
                        onOpenArtist = onOpenArtist,
                    )
                }
                state.profile != null -> {
                    val profile = state.profile!!
                    val allPlayable = profile.topTracks.ifEmpty { profile.tracks }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = 8.dp,
                            bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                        ),
                    ) {
                        item(key = "artist_hero") {
                            ArtistHeroCard(
                                user = profile.user,
                                canPlay = allPlayable.isNotEmpty(),
                                onPlay = { viewModel.playTracks(allPlayable, 0, profile.user.username) },
                                onShuffle = { viewModel.shuffleTracks(allPlayable, profile.user.username) },
                            )
                        }

                        item(key = "artist_tabs") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SoundCloudArtistTab.entries.forEach { tab ->
                                    val label = when (tab) {
                                        SoundCloudArtistTab.TRACKS -> "Tracks"
                                        SoundCloudArtistTab.PLAYLISTS -> "Playlists"
                                        SoundCloudArtistTab.REPOSTS -> "Reposts"
                                    }
                                    FilterChip(
                                        selected = state.tab == tab,
                                        onClick = { viewModel.selectTab(tab) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }

                        when (state.tab) {
                            SoundCloudArtistTab.TRACKS -> {
                                if (profile.topTracks.isNotEmpty()) {
                                    item(key = "popular_header") {
                                        SectionHeading("Popular")
                                    }
                                    val topShown = profile.topTracks.take(5)
                                    itemsIndexed(
                                        items = topShown,
                                        key = { idx, t -> "top_${t.id}_$idx" },
                                    ) { index, track ->
                                        ArtistTrackRow(
                                            track = track,
                                            showArtistButton = false,
                                            onClick = { viewModel.playTracks(profile.topTracks, index, "${profile.user.username} • Popular") },
                                            onOpenArtist = onOpenArtist,
                                        )
                                    }
                                }

                                if (profile.tracks.isNotEmpty()) {
                                    val totalTracks = maxOf(profile.user.trackCount, profile.tracks.size)
                                    item(key = "all_tracks_header") {
                                        SectionHeading("All tracks ($totalTracks)")
                                    }
                                    itemsIndexed(
                                        items = profile.tracks,
                                        key = { idx, t -> "track_${t.id}_$idx" },
                                    ) { index, track ->
                                        if (index >= profile.tracks.lastIndex - 6 && !profile.tracksNextHref.isNullOrBlank()) {
                                            LaunchedEffect(profile.tracks.size) {
                                                viewModel.loadMoreTracks()
                                            }
                                        }
                                        ArtistTrackRow(
                                            track = track,
                                            showArtistButton = false,
                                            onClick = { viewModel.playTracks(profile.tracks, index, profile.user.username) },
                                            onOpenArtist = onOpenArtist,
                                        )
                                    }
                                    if (state.loadingMoreTracks || !profile.tracksNextHref.isNullOrBlank()) {
                                        item(key = "load_more_tracks") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 12.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (state.loadingMoreTracks) {
                                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                                } else {
                                                    FilledTonalButton(onClick = viewModel::loadMoreTracks) {
                                                        Text("Load more tracks")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else if (profile.topTracks.isEmpty()) {
                                    item(key = "empty_tracks") {
                                        EmptySectionText("No public tracks uploaded by this artist.")
                                    }
                                }
                            }

                            SoundCloudArtistTab.PLAYLISTS -> {
                                if (profile.playlists.isEmpty()) {
                                    item(key = "empty_playlists") {
                                        EmptySectionText("No public playlists or albums.")
                                    }
                                } else {
                                    itemsIndexed(
                                        items = profile.playlists,
                                        key = { idx, pl -> "pl_${pl.id}_$idx" },
                                    ) { _, playlist ->
                                        ArtistPlaylistRow(
                                            playlist = playlist,
                                            onClick = { viewModel.openPlaylist(playlist) },
                                        )
                                    }
                                }
                            }

                            SoundCloudArtistTab.REPOSTS -> {
                                if (profile.reposts.isEmpty()) {
                                    item(key = "empty_reposts") {
                                        EmptySectionText("No recent reposts.")
                                    }
                                } else {
                                    itemsIndexed(
                                        items = profile.reposts,
                                        key = { idx, t -> "repost_${t.id}_$idx" },
                                    ) { index, track ->
                                        if (index >= profile.reposts.lastIndex - 6 && !profile.repostsNextHref.isNullOrBlank()) {
                                            LaunchedEffect(profile.reposts.size) {
                                                viewModel.loadMoreReposts()
                                            }
                                        }
                                        ArtistTrackRow(
                                            track = track,
                                            showArtistButton = track.artistId > 0L && track.artistId != profile.user.id,
                                            onClick = { viewModel.playTracks(profile.reposts, index, "${profile.user.username} • Reposts") },
                                            onOpenArtist = onOpenArtist,
                                        )
                                    }
                                    if (state.loadingMoreReposts || !profile.repostsNextHref.isNullOrBlank()) {
                                        item(key = "load_more_reposts") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 12.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (state.loadingMoreReposts) {
                                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                                } else {
                                                    FilledTonalButton(onClick = viewModel::loadMoreReposts) {
                                                        Text("Load more reposts")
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
        }
    }
}

@Composable
private fun ArtistHeroCard(
    user: SoundCloudUser,
    canPlay: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ArtworkImage(
                name = user.username,
                artist = user.username,
                embeddedUrl = user.highResAvatarUrl,
                fallbackIcon = Icons.Rounded.Person,
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape),
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = user.username,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (user.verified) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = "Verified",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                val stats = listOfNotNull(
                    user.followersCount.takeIf { it > 0 }?.let { "${formatCompactCount(it)} followers" },
                    user.trackCount.takeIf { it > 0 }?.let { "$it tracks" },
                ).joinToString(" • ")
                if (stats.isNotBlank()) {
                    Text(
                        text = stats,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (!user.description.isNullOrBlank()) {
            Text(
                text = user.description.trim(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (canPlay) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onPlay) {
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
    }
}

@Composable
private fun ArtistPlaylistDetail(
    playlist: SoundCloudPlaylist,
    loading: Boolean,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onOpenArtist: (Long, String) -> Unit,
) {
    if (loading && playlist.tracks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = 8.dp,
            bottom = 24.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
        ),
    ) {
        item(key = "pl_actions") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onPlayAll, enabled = playlist.tracks.isNotEmpty()) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play")
                }
                FilledTonalButton(onClick = onShuffle, enabled = playlist.tracks.isNotEmpty()) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Shuffle")
                }
            }
        }
        itemsIndexed(
            items = playlist.tracks,
            key = { idx, t -> "pl_t_${t.id}_$idx" },
        ) { index, track ->
            ArtistTrackRow(
                track = track,
                showArtistButton = track.artistId > 0L,
                onClick = { onPlayTrack(index) },
                onOpenArtist = onOpenArtist,
            )
        }
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun EmptySectionText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
    )
}

@Composable
private fun ArtistTrackRow(
    track: SoundCloudTrack,
    showArtistButton: Boolean,
    onClick: () -> Unit,
    onOpenArtist: (Long, String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = if (showArtistButton) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val duration = formatArtistDurationMs(track.durationMs)
            val meta = listOfNotNull(
                track.artist.takeIf { it.isNotBlank() },
                duration,
                if (track.isPreview) "Preview" else null,
            ).joinToString(" • ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showArtistButton && track.artistId > 0L) {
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
private fun ArtistPlaylistRow(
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

internal fun formatCompactCount(count: Int): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000f).replace(".0M", "M")
    count >= 1_000 -> "%.1fK".format(count / 1_000f).replace(".0K", "K")
    else -> count.toString()
}

private fun formatArtistDurationMs(durationMs: Long): String? {
    if (durationMs <= 0L) return null
    val totalSeconds = durationMs / 1_000L
    return "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}
