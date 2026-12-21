@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.lastwave.app.tv

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val voiceFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { voiceFocus.requestFocus() }
    }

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

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Voice-first top search bar
        Row(
            modifier = Modifier.fillMaxWidth().focusRestorer(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvPillButton(
                label = "Voice Search",
                onClick = {
                    voiceError = null
                    try {
                        voiceSearch.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search Sonovo")
                        })
                    } catch (_: android.content.ActivityNotFoundException) {
                        voiceError = "Voice input is unavailable on this TV. Select the search field to use the keyboard."
                    }
                },
                style = TvPillStyle.Wine,
                icon = Icons.Rounded.Mic,
                modifier = Modifier.height(54.dp).focusRequester(voiceFocus),
            )

            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                placeholder = { Text("Songs, artists, albums, podcasts, and playlists", color = TvColors.Muted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TvColors.Soft) },
                modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TvColors.SurfaceTranslucent,
                    unfocusedContainerColor = TvColors.SurfaceCard,
                    focusedBorderColor = TvColors.Cream,
                    unfocusedBorderColor = TvColors.Hairline,
                    focusedTextColor = TvColors.Cream,
                    unfocusedTextColor = TvColors.Cream,
                    cursorColor = TvColors.Cream,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.searchNow() }),
            )

            if (state.query.isNotBlank()) {
                TvPillButton("Search", viewModel::searchNow, style = TvPillStyle.Primary, modifier = Modifier.height(50.dp))
                TvIconCircleButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    onClick = viewModel::clearQuery,
                    size = 50.dp,
                )
            }
        }

        voiceError?.let { TvMessage(it) }

        // Tab Filter Chips
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp).focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SearchTab.entries.forEach { tab ->
                val label = if (tab == SearchTab.SOUNDCLOUD) "SoundCloud" else tab.name.lowercase().replaceFirstChar(Char::uppercase)
                TvFilterChip(
                    label = label,
                    selected = state.tab == tab,
                    onClick = { viewModel.setTab(tab) },
                )
            }
        }

        val suggestions = if (state.query.isBlank()) state.recentSearches else state.suggestions
        val showingSuggestions = suggestions.isNotEmpty() && (state.isShowingSuggestions || state.query.isBlank())

        when {
            state.status == SearchStatus.LOADING -> {
                TvMessage("Searching…")
            }
            showingSuggestions -> {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TvHeading(if (state.query.isBlank()) "Recent searches" else "Suggestions")
                        if (state.query.isBlank()) {
                            TvFilterChip("Clear history", selected = false, onClick = viewModel::clearRecentSearches)
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f).focusRestorer(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        itemsIndexed(suggestions, key = { index, query -> "suggestion:$index:$query" }) { _, query ->
                            TvTrackRowInternal(
                                title = query,
                                subtitle = if (state.query.isBlank()) "Recent search" else "Suggestion",
                                artworkUrl = null,
                                onClick = { viewModel.executeSearch(query) },
                                trailing = if (state.query.isBlank()) {
                                    {
                                        TvIconCircleButton(
                                            icon = Icons.Rounded.Close,
                                            contentDescription = "Remove $query",
                                            onClick = { viewModel.removeRecentSearch(query) },
                                            size = 42.dp,
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
            state.status == SearchStatus.EMPTY -> {
                TvMessage("No results for \"${state.query}\". Try a different search or switch tabs.")
            }
            state.results.isNotEmpty() -> {
                val topResult = state.results.first()
                val rest = state.results.drop(1)
                val tabLabel = if (state.tab == SearchTab.SOUNDCLOUD) "SoundCloud" else state.tab.name.lowercase().replaceFirstChar(Char::uppercase)
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    // Left: Top Result Hero Card
                    Column(
                        modifier = Modifier.width(308.dp).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Top Result",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TvColors.Cream,
                        )
                        TvTopResultCard(
                            item = topResult,
                            typeLabel = tabLabel,
                            onClick = { openResult(topResult) },
                            onLongClickOrMenu = playableOrNull(topResult)?.let { track -> { menuTrack = track } },
                        )
                    }

                    // Right: Clean Track / Item Rows
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (rest.isEmpty()) "Match" else "More $tabLabel",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TvColors.Cream,
                            )
                            Text(
                                text = "Hold OK for options",
                                fontSize = 12.sp,
                                color = TvColors.Muted,
                            )
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f).focusRestorer(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        ) {
                            val listItems = if (rest.isNotEmpty()) rest else listOf(topResult)
                            itemsIndexed(
                                listItems,
                                key = { index, result -> "result:$index:${result.entityId ?: result.videoId ?: result.url}" },
                            ) { _, result ->
                                val playable = playableOrNull(result)
                                val duration = result.durationMs?.takeIf { it > 0L }?.let(::tvTime)
                                TvTrackRowInternal(
                                    title = result.name,
                                    subtitle = result.artist ?: result.subtitle,
                                    artworkUrl = result.artworkUrl,
                                    onClick = { openResult(result) },
                                    badge = duration,
                                    onLongClickOrMenu = playable?.let { track -> { menuTrack = track } },
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = TvColors.Muted, modifier = Modifier.size(36.dp))
                        Text(
                            text = "Press Voice Search or enter a song, artist, album, or podcast.",
                            style = MaterialTheme.typography.titleMedium,
                            color = TvColors.Soft,
                        )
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
private fun TvTopResultCard(
    item: SearchResultItem,
    typeLabel: String,
    onClick: () -> Unit,
    onLongClickOrMenu: (() -> Unit)?,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = TvColors.Surface1.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, TvColors.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TvArtworkCard(
                title = item.name,
                subtitle = item.artist ?: item.subtitle,
                artworkUrl = item.artworkUrl,
                onClick = onClick,
                badge = typeLabel.uppercase(),
                onLongClickOrMenu = onLongClickOrMenu,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = item.durationMs?.takeIf { it > 0L }?.let(::tvTime) ?: typeLabel,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = TvColors.Muted,
                )
                TvPillButton("Open", onClick, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
            }
        }
    }
}
