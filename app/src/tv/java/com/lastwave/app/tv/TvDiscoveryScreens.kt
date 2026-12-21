@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.feed.FeedViewModel
import com.lastwave.app.ui.moods.MoodsCategoryViewModel
import com.lastwave.app.ui.moods.MoodsRoutes
import com.lastwave.app.ui.moods.MoodsViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.podcast.PodcastShowViewModel
import com.lastwave.app.ui.podcast.PodcastsViewModel

@Composable
internal fun TvMoodsScreen(onNavigate: (String) -> Unit, viewModel: MoodsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Moods & Genres",
            subtitle = "Choose a mood or genre to browse curated playlists",
            actions = {
                TvIconCircleButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh moods",
                    onClick = viewModel::refresh,
                    size = 42.dp,
                )
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        ) {
            if (state.isLoading) item(key = "loading") { TvMessage("Loading moods…") }
            if (state.failed) item(key = "error") { TvMessage("Couldn't load moods.", viewModel::refresh) }
            if (!state.isLoading && !state.failed && state.groups.isEmpty()) {
                item(key = "empty") { TvMessage("No moods available.", viewModel::refresh) }
            }
            state.groups.forEachIndexed { index, group ->
                tvBrowseRow(
                    title = group.title,
                    cards = group.tiles.map { tile ->
                        TvBrowseCard(tile.label) { onNavigate(MoodsRoutes.category(tile)) }
                    },
                    key = "mood:$index:${group.title}",
                )
            }
        }
    }
}

@Composable
internal fun TvMoodCategoryScreen(
    onNavigate: (String) -> Unit,
    viewModel: MoodsCategoryViewModel = hiltViewModel(),
    feedViewModel: FeedViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val heading = state.category?.title?.ifBlank { viewModel.fallbackTitle } ?: viewModel.fallbackTitle
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = heading,
            actions = {
                TvIconCircleButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh playlists",
                    onClick = viewModel::refresh,
                    size = 42.dp,
                )
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        ) {
            if (state.isLoading) item(key = "loading") { TvMessage("Loading playlists…") }
            if (state.failed) item(key = "error") { TvMessage("Couldn't load this mood.", viewModel::refresh) }
            if (!state.isLoading && !state.failed && state.category?.shelves.isNullOrEmpty()) {
                item(key = "empty") { TvMessage("No playlists available for this mood.", viewModel::refresh) }
            }
            state.category?.shelves?.forEachIndexed { index, shelf ->
                tvBrowseRow(shelf.title, tvHomeShelfCards(shelf, feedViewModel, onNavigate), "category:$index:${shelf.title}")
            }
        }
    }
}

@Composable
fun TvPodcastsScreen(onNavigate: (String) -> Unit, viewModel: PodcastsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Podcasts",
            subtitle = if (state.enabled) "Browse shows or search episodes" else "Podcasts are currently disabled",
            actions = {
                if (state.enabled) {
                    TvTextField(
                        value = state.query,
                        onValueChange = viewModel::onQueryChange,
                        label = "Search podcasts…",
                        searchIcon = true,
                        modifier = Modifier.width(300.dp),
                    )
                    TvIconCircleButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Refresh podcasts",
                        onClick = viewModel::refresh,
                        size = 42.dp,
                    )
                }
            },
        )
        if (!state.enabled) {
            TvMessage("Podcasts are disabled. Enable podcasts in Settings to browse shows and episodes.")
            TvPillButton("Open Settings", { onNavigate(Screen.Settings.route) }, style = TvPillStyle.Primary, icon = Icons.Rounded.Settings)
            return@Column
        }
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        ) {
            if (state.isLoading || state.isSearching) item(key = "loading") { TvMessage("Loading podcasts…") }
            state.error?.let { error -> item(key = "error") { TvMessage(error, viewModel::refresh) } }
            if (state.query.isNotBlank()) {
                if (!state.isSearching && state.searchResults.isEmpty()) {
                    item(key = "no_results") { TvMessage("No episodes found for \"${state.query}\".") }
                }
                itemsIndexed(state.searchResults, key = { index, episode -> "search:$index:${episode.videoId}" }) { _, episode ->
                    TvTrackRowInternal(
                        title = episode.title,
                        subtitle = episode.showTitle,
                        artworkUrl = episode.artworkUrl,
                        badge = episode.durationMs?.takeIf { it > 0L }?.let(::tvTime),
                        onClick = {
                            viewModel.playEpisode(episode, state.searchResults)
                            onNavigate("tv_player")
                        },
                        trailing = episode.showId?.let { id ->
                            { TvPillButton("Show", { onNavigate(Screen.PodcastShow.createRoute(id)) }, style = TvPillStyle.Ghost) }
                        },
                    )
                }
            } else {
                state.shelves.forEachIndexed { index, shelf ->
                    tvBrowseRow(
                        title = shelf.title,
                        cards = shelf.shows.map { show ->
                            TvBrowseCard(show.title, show.publisher, show.artworkUrl) {
                                onNavigate(Screen.PodcastShow.createRoute(show.showId))
                            }
                        } + shelf.episodes.map { episode ->
                            TvBrowseCard(episode.title, episode.showTitle, episode.artworkUrl) {
                                viewModel.playEpisode(episode, shelf.episodes)
                                onNavigate("tv_player")
                            }
                        },
                        key = "podcasts:$index:${shelf.title}",
                    )
                }
            }
        }
    }
}

@Composable
fun TvPodcastShowScreen(showId: String, onNavigate: (String) -> Unit, viewModel: PodcastShowViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(showId) { viewModel.load(showId) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    ) {
        item(key = "hero") {
            val show = state.show
            TvDetailHeroHeader(
                kicker = "Podcast",
                title = show?.title ?: "Podcast",
                artworkUrl = show?.artworkUrl ?: state.episodes.firstOrNull()?.artworkUrl,
                subtitle = listOfNotNull(
                    show?.publisher,
                    state.episodes.size.takeIf { it > 0 }?.let { "$it episodes" },
                ).joinToString(" · ").ifBlank { null },
                description = show?.description,
            ) {
                state.episodes.firstOrNull()?.let { latest ->
                    TvPillButton(
                        label = "Play Latest",
                        onClick = { viewModel.playEpisode(latest); onNavigate("tv_player") },
                        style = TvPillStyle.Primary,
                        icon = Icons.Rounded.PlayArrow,
                    )
                }
                TvIconCircleButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh show",
                    onClick = { viewModel.load(showId, true) },
                    size = 42.dp,
                )
            }
        }
        if (state.isLoading) item(key = "loading") { TvMessage("Loading episodes…") }
        state.error?.let { error -> item(key = "error") { TvMessage(error) { viewModel.load(showId, true) } } }
        if (!state.isLoading && state.episodes.isEmpty()) item(key = "empty") { TvMessage("No episodes available.") }
        itemsIndexed(state.episodes, key = { index, episode -> "$index:${episode.videoId}" }) { _, episode ->
            val progress = state.progress[episode.videoId]
            val subtitle = when {
                progress?.completed == true -> "Played"
                progress != null && progress.positionMs > 0L -> "Resume at ${progress.positionMs / 60_000} min"
                else -> episode.publishedLabel ?: episode.showTitle
            }
            TvTrackRowInternal(
                title = episode.title,
                subtitle = subtitle,
                artworkUrl = episode.artworkUrl,
                badge = episode.durationMs?.takeIf { it > 0L }?.let(::tvTime),
                onClick = {
                    viewModel.playEpisode(episode)
                    onNavigate("tv_player")
                },
            )
        }
        if (state.isLoadingMore) item(key = "paging") { TvMessage("Loading more episodes…") }
        if (state.hasMore) {
            item(key = "more") { TvPillButton("More episodes", viewModel::loadMore, style = TvPillStyle.Ghost) }
        }
    }
}
