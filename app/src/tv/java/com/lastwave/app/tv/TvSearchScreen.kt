package com.lastwave.app.tv

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.search.SearchResultItem
import com.lastwave.app.data.search.SearchTab
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.search.SearchStatus
import com.lastwave.app.ui.search.SearchViewModel
import com.lastwave.app.ui.search.toPlayableTrack

@Composable
fun TvSearchScreen(onNavigate: (String) -> Unit, viewModel: SearchViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var voiceError by remember { mutableStateOf<String?>(null) }
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }

    val voiceSearch = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(viewModel::executeSearch)
        }
    }

    fun openResult(result: SearchResultItem) {
        when (state.tab) {
            SearchTab.ARTISTS -> onNavigate(Screen.ArtistDetail.createRoute(result.name, result.entityId))
            SearchTab.ALBUMS -> onNavigate(Screen.AlbumDetail.createRoute(result.name, result.artist.orEmpty(), result.entityId))
            SearchTab.PLAYLISTS -> result.entityId?.let { onNavigate(Screen.FeedPlaylistDetail.createRoute(it)) }
            else -> {
                viewModel.playResult(result)
                onNavigate("tv_player")
            }
        }
    }

    fun playableOrNull(result: SearchResultItem): PlayableTrack? {
        val playableTab = state.tab == SearchTab.TRACKS ||
            state.tab == SearchTab.SOUNDCLOUD ||
            state.tab == SearchTab.LOCAL ||
            state.tab == SearchTab.PODCASTS
        return if (playableTab && result.entityId?.startsWith("offline_playlist:") != true) {
            result.toPlayableTrack(podcast = state.tab == SearchTab.PODCASTS)
        } else {
            null
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                label = "Songs, artists, albums or podcasts",
                modifier = Modifier.weight(1f),
                searchIcon = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.searchNow() }),
            )
            if (state.query.isNotEmpty()) TvIconCircleButton(Icons.Rounded.Close, "Clear search", viewModel::clearQuery)
            TvIconCircleButton(Icons.Rounded.Mic, "Search by voice", {
                voiceError = null
                try {
                    voiceSearch.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Search Sonovo")
                    })
                } catch (_: android.content.ActivityNotFoundException) {
                    voiceError = "Voice search isn't available on this TV. Press OK on the search box to type."
                }
            })
        }
        voiceError?.let { TvMessage(it) }
        TvChipBar(SearchTab.entries, state.tab, viewModel::setTab, { it.tvLabel })

        val suggestions = if (state.query.isBlank()) state.recentSearches else state.suggestions
        val list = Modifier.weight(1f).focusRestorer()
        when {
            state.status == SearchStatus.LOADING -> TvMessage("Searching…")
            suggestions.isNotEmpty() && (state.isShowingSuggestions || state.query.isBlank()) -> {
                val recent = state.query.isBlank()
                LazyColumn(modifier = list, contentPadding = TvListPadding) {
                    if (recent) item(key = "recent") { TvHeading("Recent searches") }
                    itemsIndexed(suggestions, key = { index, query -> "suggestion:$index:$query" }) { _, query ->
                        TvTrackRowInternal(
                            title = query,
                            subtitle = null,
                            artworkUrl = null,
                            onClick = { viewModel.executeSearch(query) },
                            trailing = if (!recent) null else ({
                                TvIconCircleButton(Icons.Rounded.Close, "Remove $query", { viewModel.removeRecentSearch(query) })
                            }),
                        )
                    }
                    if (recent) item(key = "clear") { TvPillButton("Clear history", viewModel::clearRecentSearches) }
                }
            }
            state.status == SearchStatus.EMPTY -> TvMessage("No results for \"${state.query}\". Try another tab or a different search.")
            state.results.isNotEmpty() -> LazyColumn(modifier = list, contentPadding = TvListPadding) {
                itemsIndexed(
                    state.results,
                    key = { index, result -> "result:$index:${result.entityId ?: result.videoId ?: result.url}" },
                ) { _, result ->
                    TvTrackRowInternal(
                        title = result.name,
                        subtitle = result.artist ?: result.subtitle,
                        artworkUrl = result.artworkUrl,
                        onClick = { openResult(result) },
                        badge = result.durationMs?.takeIf { it > 0L }?.let(::tvTime),
                        onLongClickOrMenu = playableOrNull(result)?.let { track -> { menuTrack = track } },
                    )
                }
            }
            else -> TvMessage("Press OK on the search box to type, or use the microphone.")
        }
    }

    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}

private val SearchTab.tvLabel: String
    get() = when (this) {
        SearchTab.TRACKS -> "Songs"
        SearchTab.SOUNDCLOUD -> "SoundCloud"
        SearchTab.LOCAL -> "On this TV"
        else -> name.lowercase().replaceFirstChar(Char::uppercase)
    }
