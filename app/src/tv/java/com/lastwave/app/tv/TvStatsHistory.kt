@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lastwave.app.data.repository.HomeSortMode
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.home.HomeRow
import com.lastwave.app.ui.home.HomeViewModel
import com.lastwave.app.ui.home.sortModeLabel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.settings.ExcludedSongsViewModel
import java.text.DateFormat
import java.util.Date

@Composable
internal fun TvHistoryPanel(onNavigate: (String) -> Unit, modifier: Modifier = Modifier, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.pollWhileActive() }
    }
    val keyedRows = remember(rows) {
        val occurrences = mutableMapOf<String, Int>()
        var nextQueueIndex = 0
        rows.map { row ->
            val base = when (row) {
                is HomeRow.DateHeader -> "date:${row.label}"
                is HomeRow.Track -> if (row.track.isNowPlaying) "now:${row.track.key}" else "track:${row.track.key}:${row.track.timestampMillis}"
                is HomeRow.Album -> "album:${row.album.artist}:${row.album.name}"
                is HomeRow.Artist -> "artist:${row.artist.name}"
            }
            val occurrence = occurrences[base] ?: 0
            occurrences[base] = occurrence + 1
            val queueIndex = if (row is HomeRow.Track) nextQueueIndex++ else -1
            HistoryRowItem(row = row, key = "$base:$occurrence", queueIndex = queueIndex)
        }
    }
    val queue = remember(rows) { rows.mapNotNull { (it as? HomeRow.Track)?.track?.historyPlayable() } }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvChipBar(
            options = HomeSortMode.entries,
            selected = state.sortMode,
            onSelect = viewModel::setSortMode,
            label = { sortModeLabel(it) },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            contentPadding = TvListPadding,
        ) {
            if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading listening history…") }
            state.error?.let { error -> item("error") { TvMessage(error, viewModel::refresh) } }
            if (!state.isLoading) {
                if (state.isLocalStatsMode) {
                    item("local") {
                        TvSettingRow(
                            title = if (state.isLastFmConnected) "Last.fm unavailable — showing local stats" else "Showing local listening stats",
                            subtitle = if (state.isLastFmConnected) "Retry Last.fm sync" else "Connect Last.fm in Settings to sync scrobbles",
                            value = if (state.isLastFmConnected) "Retry" else "Settings",
                            onClick = { if (state.isLastFmConnected) viewModel.refresh() else onNavigate(Screen.Settings.route) },
                        )
                    }
                }
                if (keyedRows.isEmpty()) item("empty") { TvMessage("No music in this list yet.") }
                items(keyedRows, key = { it.key }, contentType = { item ->
                    when (item.row) {
                        is HomeRow.DateHeader -> "date"
                        is HomeRow.Track -> "track"
                        is HomeRow.Album -> "album"
                        is HomeRow.Artist -> "artist"
                    }
                }) { item ->
                    when (val row = item.row) {
                        is HomeRow.DateHeader -> TvHeading(row.label)
                        is HomeRow.Track -> {
                            val playable = row.track.historyPlayable()
                            TvTrackRowInternal(
                                title = row.track.name,
                                subtitle = listOfNotNull(row.track.artist, row.badge).joinToString(" · "),
                                artworkUrl = row.track.artworkUrl,
                                highlighted = row.track.isNowPlaying,
                                badge = if (row.track.isNowPlaying) "Playing now" else null,
                                onClick = {
                                    if (item.queueIndex in queue.indices) {
                                        player.playQueue(queue, item.queueIndex, sourceLabel = "Home")
                                        onNavigate("tv_player")
                                    }
                                },
                                onLongClickOrMenu = { menuTrack = playable },
                            )
                        }
                        is HomeRow.Album -> TvTrackRowInternal(
                            title = row.album.name,
                            subtitle = row.album.artist,
                            artworkUrl = row.album.artworkUrl,
                            badge = "${row.album.playCount} plays",
                            onClick = { onNavigate(Screen.AlbumDetail.createRoute(row.album.name, row.album.artist)) },
                        )
                        is HomeRow.Artist -> TvTrackRowInternal(
                            title = row.artist.name,
                            subtitle = "Artist",
                            artworkUrl = row.artist.artworkUrl,
                            badge = "${row.artist.playCount} plays",
                            onClick = { onNavigate(Screen.ArtistDetail.createRoute(row.artist.name)) },
                        )
                    }
                }
                if (state.sortMode == HomeSortMode.RECENT && state.page < state.totalPages) {
                    item("more") { TvPillButton("Load older history", viewModel::loadNextPage) }
                }
            }
        }
    }
    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}

private data class HistoryRowItem(
    val row: HomeRow,
    val key: String,
    val queueIndex: Int,
)

private fun HomeTrack.historyPlayable() = PlayableTrack(name, artist, artworkUrl = artworkUrl, videoId = videoId)

@Composable
internal fun TvExcludedSongsScreen(viewModel: ExcludedSongsViewModel = hiltViewModel()) {
    val exclusions by viewModel.exclusions.collectAsStateWithLifecycle()
    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Hidden songs",
            subtitle = "These never appear in recommendations",
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            contentPadding = TvListPadding,
        ) {
            if (exclusions.isEmpty()) {
                item("empty") { TvMessage("Songs you mark \"Don't recommend again\" will appear here.") }
            }
            items(exclusions, key = { it.trackKey }) { exclusion ->
                val legacy = exclusion.trackKey.split('|', limit = 2)
                val title = exclusion.trackName.ifBlank { legacy.firstOrNull().orEmpty().historyDisplayName("Unknown song") }
                val artist = exclusion.artistName.ifBlank { legacy.getOrNull(1).orEmpty().historyDisplayName("Unknown artist") }
                TvSettingRow(
                    title = title,
                    subtitle = "$artist · Hidden ${dateFormat.format(Date(exclusion.excludedAtMillis))}",
                    value = "Restore",
                    onClick = {
                        // Move focus before Room deletes the focused row so D-pad doesn't drop.
                        if (!focus.moveFocus(FocusDirection.Down) && !focus.moveFocus(FocusDirection.Up) && !focus.moveFocus(FocusDirection.Left)) {
                            focus.moveFocus(FocusDirection.Right)
                        }
                        viewModel.allowAgain(exclusion.trackKey)
                    },
                )
            }
        }
    }
}

private fun String.historyDisplayName(fallback: String) = trim().takeIf { it.isNotEmpty() }
    ?.replaceFirstChar { if (it.isLowerCase()) it.uppercaseChar() else it } ?: fallback
