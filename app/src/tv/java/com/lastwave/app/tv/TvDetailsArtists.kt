@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shuffle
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
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.album.AlbumUiState
import com.lastwave.app.ui.album.AlbumViewModel
import com.lastwave.app.ui.artist.ArtistUiState
import com.lastwave.app.ui.artist.ArtistViewModel
import com.lastwave.app.ui.navigation.Screen

@Composable
fun TvArtistDetailScreen(
    artistName: String,
    browseId: String?,
    onNavigate: (String) -> Unit,
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    LaunchedEffect(artistName, browseId) { viewModel.loadArtist(artistName, browseId) }
    when (val current = state) {
        ArtistUiState.Loading -> TvMessage("Loading $artistName…")
        is ArtistUiState.Error -> TvMessage(current.message) { viewModel.loadArtist(artistName, browseId) }
        is ArtistUiState.Success -> {
            val artist = current.data
            LazyColumn(
                modifier = Modifier.fillMaxSize().tvFocusContainer("artist:${artist.name}"),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            ) {
                item(key = "hero") {
                    val subtitle = listOfNotNull(
                        artist.monthlyListeners?.takeIf(String::isNotBlank),
                        artist.subscribers?.takeIf(String::isNotBlank),
                    ).joinToString(" · ").ifBlank { null }
                    TvDetailHeroHeader(
                        kicker = "Artist",
                        title = artist.name,
                        artworkUrl = artist.artworkUrl ?: artist.bannerUrl ?: artist.fallbackArtworkUrl ?: artist.topSongs.firstOrNull()?.artworkUrl,
                        subtitle = subtitle,
                        description = artist.bio,
                        circularArtwork = true,
                    ) {
                        TvPillButton("Play", { viewModel.playAll(); onNavigate("tv_player") }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                        TvPillButton("Shuffle", { viewModel.playShuffle(); onNavigate("tv_player") }, style = TvPillStyle.Ghost, icon = Icons.Rounded.Shuffle)
                        TvPillButton("Artist Radio", { viewModel.startArtistMix(); onNavigate("tv_player") }, style = TvPillStyle.Wine, icon = Icons.Rounded.Radio)
                    }
                }
                if (artist.topSongs.isNotEmpty()) item(key = "songs") { TvHeading("Top songs") }
                itemsIndexed(artist.topSongs, key = { index, song -> "song:$index:${song.videoId ?: song.title}" }) { index, song ->
                    TvTrackRowInternal(
                        title = song.title,
                        subtitle = song.artist,
                        artworkUrl = song.artworkUrl,
                        badge = song.durationMs?.takeIf { it > 0L }?.let(::tvTime),
                        onClick = {
                            viewModel.playAll(index)
                            onNavigate("tv_player")
                        },
                        onLongClickOrMenu = { menuTrack = song },
                        trailing = { TvTrackActionsButton(song) },
                    )
                }
                tvBrowseRow("Albums", artist.albums.map { album ->
                    TvBrowseCard(album.title, album.year, album.artworkUrl) {
                        onNavigate(Screen.AlbumDetail.createRoute(album.title, artist.name, album.browseId))
                    }
                }, "albums")
                tvBrowseRow("Singles & EPs", artist.singles.map { album ->
                    TvBrowseCard(album.title, album.year, album.artworkUrl) {
                        onNavigate(Screen.AlbumDetail.createRoute(album.title, artist.name, album.browseId))
                    }
                }, "singles")
                tvBrowseRow(
                    title = "Similar artists",
                    cards = artist.similarArtists.map { related ->
                        TvBrowseCard(related.name, related.subtitle, related.artworkUrl) {
                            onNavigate(Screen.ArtistDetail.createRoute(related.name, related.browseId))
                        }
                    },
                    key = "similar_artists",
                    artistStyle = true,
                )
                if (artist.topSongs.isEmpty() && artist.albums.isEmpty() && artist.singles.isEmpty()) {
                    item(key = "empty") { TvMessage("No songs or albums are available for this artist.") }
                }
            }
        }
    }
    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}

@Composable
fun TvAlbumDetailScreen(
    albumTitle: String,
    artistName: String,
    browseId: String?,
    onNavigate: (String) -> Unit,
    viewModel: AlbumViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveState by viewModel.saveUiState.collectAsStateWithLifecycle()
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    LaunchedEffect(albumTitle, artistName, browseId) { viewModel.loadAlbum(albumTitle, artistName, browseId) }
    when (val current = state) {
        AlbumUiState.Loading -> TvMessage("Loading $albumTitle…")
        is AlbumUiState.Error -> TvMessage(current.message) { viewModel.loadAlbum(albumTitle, artistName, browseId) }
        is AlbumUiState.Success -> {
            val album = current.data
            LazyColumn(
                modifier = Modifier.fillMaxSize().tvFocusContainer("album:${album.title}"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            ) {
                item(key = "hero") {
                    val subtitle = listOfNotNull(
                        album.artist.takeIf(String::isNotBlank),
                        album.releaseYear?.takeIf(String::isNotBlank),
                        album.trackCountText?.takeIf(String::isNotBlank) ?: "${album.tracks.size} tracks".takeIf { album.tracks.isNotEmpty() },
                        album.durationText?.takeIf(String::isNotBlank),
                    ).joinToString(" · ")
                    TvDetailHeroHeader(
                        kicker = album.releaseType?.takeIf(String::isNotBlank) ?: "Album",
                        title = album.title,
                        artworkUrl = album.artworkUrl ?: album.tracks.firstOrNull()?.artworkUrl,
                        subtitle = subtitle.ifBlank { null },
                        description = album.description,
                    ) {
                        TvPillButton("Play", { viewModel.playAll(); onNavigate("tv_player") }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                        TvPillButton("Shuffle", { viewModel.playShuffle(); onNavigate("tv_player") }, style = TvPillStyle.Ghost, icon = Icons.Rounded.Shuffle)
                        if (album.artist.isNotBlank()) {
                            TvPillButton(
                                label = "Artist",
                                onClick = { onNavigate(Screen.ArtistDetail.createRoute(album.artist, album.artistBrowseId)) },
                                style = TvPillStyle.Ghost,
                                icon = Icons.Rounded.Person,
                            )
                        }
                        if (saveState.savedToLibrary) {
                            TvPillButton("Saved", {}, style = TvPillStyle.Wine, icon = Icons.Rounded.Check, enabled = false)
                        } else {
                            TvPillButton(
                                label = if (saveState.isSaving) "Saving…" else "Save",
                                onClick = viewModel::saveToLibrary,
                                style = TvPillStyle.Ghost,
                                icon = Icons.Rounded.BookmarkAdd,
                            )
                        }
                    }
                }
                saveState.saveError?.let { error -> item(key = "save_error") { TvMessage(error, viewModel::saveToLibrary) } }
                if (album.tracks.isEmpty()) item(key = "empty") { TvMessage("No playable tracks available.") }
                itemsIndexed(album.tracks, key = { index, track -> "track:$index:${track.videoId ?: track.title}" }) { index, track ->
                    TvTrackRowInternal(
                        title = "${index + 1}. ${track.title}",
                        subtitle = track.artist,
                        artworkUrl = track.artworkUrl ?: album.artworkUrl,
                        badge = track.durationMs?.takeIf { it > 0L }?.let(::tvTime),
                        onClick = {
                            viewModel.playAll(index)
                            onNavigate("tv_player")
                        },
                        onLongClickOrMenu = { menuTrack = track },
                        trailing = { TvTrackActionsButton(track) },
                    )
                }
                tvBrowseRow("More albums", album.otherAlbums.map { other ->
                    TvBrowseCard(other.title, other.year, other.artworkUrl) {
                        onNavigate(Screen.AlbumDetail.createRoute(other.title, album.artist, other.browseId))
                    }
                }, "other_albums")
            }
        }
    }
    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}
