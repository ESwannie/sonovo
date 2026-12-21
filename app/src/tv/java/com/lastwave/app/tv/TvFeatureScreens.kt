@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.RECOMMENDATION_TRACK_COUNT
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.discover.DiscoverViewModel
import com.lastwave.app.ui.generate.GENERATE_PERIODS
import com.lastwave.app.ui.generate.GENRE_QUICK_CHIPS
import com.lastwave.app.ui.generate.GenerateMode
import com.lastwave.app.ui.generate.GenerateNavEvent
import com.lastwave.app.ui.generate.GenerateViewModel
import com.lastwave.app.ui.genres.GENRE_PERIODS
import com.lastwave.app.ui.genres.GenreDetailSort
import com.lastwave.app.ui.genres.GenresViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.newreleases.NewReleasesViewModel
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.stats.*

@Composable
internal fun TvDiscoverScreen(onNavigate: (String) -> Unit, viewModel: DiscoverViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    val queue = remember(state.tracks) { state.tracks.map { it.toPlayableTrack() } }
    val play: (Int) -> Unit = { index ->
        player.playDiscoverQueue(queue, index)
        onNavigate("tv_player")
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Discover",
            subtitle = "Personalized tracks picked from your taste",
            actions = {
                if (queue.isNotEmpty()) {
                    TvPillButton("Play all", { play(0) }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                    TvPillButton("Save playlist", viewModel::saveAsPlaylist, style = TvPillStyle.Ghost, icon = Icons.Rounded.BookmarkAdd)
                }
                TvPillButton("Surprise me", viewModel::surpriseMe, style = TvPillStyle.Wine, icon = Icons.Rounded.Casino)
                TvIconCircleButton(Icons.Rounded.Refresh, "Refresh discover", viewModel::refresh, size = 42.dp)
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        ) {
            if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading recommendations…") }
            state.error?.let { error -> item("error") { TvMessage(error, viewModel::loadInitial) } }
            if (!state.isLoading && state.tracks.isEmpty() && state.error == null) {
                item("empty") { TvMessage("No recommendations yet.", viewModel::refresh) }
            }
            featureTracks(state.tracks, "discover", play) { menuTrack = it }
            if (state.isLoadingMore) item("paging") { TvMessage("Loading more recommendations…") }
            if (!state.endReached && !state.isLoading && !state.isLoadingMore && state.tracks.isNotEmpty()) {
                item("more") { TvPillButton("Load more", viewModel::loadMore, style = TvPillStyle.Ghost) }
            }
        }
    }
    state.saveResultMessage?.let { TvNoticeDialog(it, viewModel::dismissSaveResult) }
    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}

@Composable
internal fun TvGenresScreen(onNavigate: (String) -> Unit, viewModel: GenresViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    val genre = state.detailGenre
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    BackHandler(genre != null) { viewModel.closeDetail() }
    LaunchedEffect(state.navigateToPlaylist) {
        if (state.navigateToPlaylist) {
            viewModel.consumeNavigateToPlaylist()
            onNavigate(Screen.Playlist.route)
        }
    }
    Column(Modifier.fillMaxSize().tvFocusContainer(genre), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (genre == null) {
            TvScreenHeader(
                title = "Genre Explorer",
                subtitle = "Your top listening genres ranked by plays",
            )
            TvChipBar(
                options = GENRE_PERIODS.map { it.first },
                selected = state.period,
                onSelect = viewModel::setPeriod,
                label = { period -> GENRE_PERIODS.first { it.first == period }.second },
            )
            state.error?.let { error -> TvMessage(error, viewModel::dismissError) }
            when {
                state.isLoading -> TvMessage("Loading your genre profile…")
                state.stats.isEmpty() -> TvMessage("No genres for this period. Try another period or listen to more music.")
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.weight(1f).fillMaxWidth().focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                ) {
                    gridItemsIndexed(state.stats, key = { index, stat -> "$index:${stat.name}" }) { _, stat ->
                        TvMoodTile(
                            title = stat.name,
                            subtitle = "${stat.count} plays",
                            onClick = { viewModel.openDetail(stat.name) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else {
            TvScreenHeader(
                title = genre,
                subtitle = if (state.isDiscoverMode) "Discovering new $genre tracks" else "Your $genre tracks",
                onBack = viewModel::closeDetail,
                actions = {
                    if (!state.detailLoading) {
                        TvPillButton("Start mix", { viewModel.startMix(genre) }, style = TvPillStyle.Primary, icon = Icons.Rounded.AutoAwesome)
                        TvPillButton(
                            label = if (state.isDiscoverMode) "Your tracks" else "Discover more",
                            onClick = { if (state.isDiscoverMode) viewModel.showYourTracks() else viewModel.discoverMore(genre) },
                            style = TvPillStyle.Ghost,
                            icon = Icons.Rounded.Explore,
                        )
                        TvPillButton("Save playlist", { viewModel.exploreGenre(genre) }, style = TvPillStyle.Ghost, icon = Icons.Rounded.BookmarkAdd)
                    }
                },
            )
            TvChipBar(
                options = GenreDetailSort.entries,
                selected = state.detailSort,
                onSelect = viewModel::setDetailSort,
                label = { it.name.lowercase().replaceFirstChar(Char::uppercase) },
            )
            state.error?.let { error -> TvMessage(error, viewModel::dismissError) }
            LazyColumn(
                modifier = Modifier.weight(1f).focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            ) {
                if (state.detailLoading) item("loading") { TvMessage("Loading $genre tracks…") }
                if (!state.detailLoading && state.detailTracks.isEmpty()) {
                    item("empty") { TvMessage("No tracks found.") { viewModel.loadDetailPage(reset = true) } }
                }
                featureTracks(state.detailTracks, "genre", { index ->
                    player.playQueue(state.detailTracks.map { it.toPlayableTrack() }, startIndex = index, sourceLabel = genre)
                    onNavigate("tv_player")
                }) { menuTrack = it }
                if (state.detailHasMore && !state.detailLoading && !state.isDiscoverMode && state.detailTracks.isNotEmpty()) {
                    item("more") { TvPillButton("More tracks", { viewModel.loadDetailPage() }, style = TvPillStyle.Ghost) }
                }
            }
        }
    }
    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}

@Composable
internal fun TvNewReleasesScreen(onNavigate: (String) -> Unit, viewModel: NewReleasesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "New Releases",
            subtitle = "Latest releases from artists you follow and beyond",
            actions = {
                if (state.tracks.isNotEmpty()) {
                    TvPillButton("Play all", { viewModel.playAll(); onNavigate("tv_player") }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                    TvPillButton("Shuffle", { viewModel.shuffle(); onNavigate("tv_player") }, style = TvPillStyle.Ghost, icon = Icons.Rounded.Shuffle)
                }
                TvIconCircleButton(Icons.Rounded.Refresh, "Refresh new releases", viewModel::refresh, size = 42.dp)
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        ) {
            if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading new releases…") }
            state.error?.let { error -> item("error") { TvMessage(error, viewModel::refresh) } }
            if (!state.isLoading && state.tracks.isEmpty() && state.error == null) {
                item("empty") { TvMessage("No new releases available.", viewModel::refresh) }
            }
            itemsIndexed(state.tracks, key = { index, track -> "$index:${track.videoId}" }) { index, track ->
                val playable = PlayableTrack(
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    artworkUrl = track.artworkUrl,
                    videoId = track.videoId.takeIf(String::isNotBlank),
                    durationMs = track.durationSeconds?.takeIf { it > 0 }?.times(1_000L),
                )
                TvTrackRowInternal(
                    title = track.title,
                    subtitle = track.artist,
                    artworkUrl = track.artworkUrl,
                    badge = playable.durationMs?.let(::tvTime),
                    onClick = {
                        viewModel.playTrack(index)
                        onNavigate("tv_player")
                    },
                    onLongClickOrMenu = { menuTrack = playable },
                    trailing = { TvTrackActionsButton(playable) },
                )
            }
            if (state.isLoadingMore) item("paging") { TvMessage("Loading more releases…") }
            if (!state.endReached && !state.isLoading && !state.isLoadingMore && state.tracks.isNotEmpty()) {
                item("more") { TvPillButton("More releases", viewModel::loadMore, style = TvPillStyle.Ghost) }
            }
        }
    }
    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}

@Composable
internal fun TvGenerateScreen(onNavigate: (String) -> Unit, viewModel: GenerateViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.navEvents.collect { event ->
            when (event) {
                is GenerateNavEvent.NavigateToPlaylistLoading -> onNavigate(
                    event.playlistId?.let(Screen.PlaylistDetail::createRoute) ?: Screen.Playlist.route,
                )
            }
        }
    }
    Column(Modifier.fillMaxSize().tvFocusContainer(state.isGenerating), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Generate Mix",
            subtitle = "Build a fresh playlist from your library, seeds, or mood tags",
            actions = {
                if (!state.isGenerating && state.selectedMode != null) {
                    TvPillButton("Generate Playlist", viewModel::generate, style = TvPillStyle.Primary, icon = Icons.Rounded.AutoAwesome)
                }
            },
        )
        if (state.isGenerating) {
            TvMessage(state.loadingMessage)
        } else {
            TvChipBar(
                options = GenerateMode.entries,
                selected = state.selectedMode,
                onSelect = { it?.let(viewModel::selectMode) },
                label = { mode -> mode?.let { stringResource(it.labelRes) }.orEmpty() },
            )
            LazyColumn(
                modifier = Modifier.weight(1f).focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            ) {
                state.selectedMode?.let { mode ->
                    item("description") {
                        Text(
                            text = stringResource(mode.descriptionRes),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TvColors.Soft,
                        )
                    }
                    when (mode) {
                        GenerateMode.TOP, GenerateMode.LIBRARY -> item("periods") {
                            TvChipBar(
                                options = GENERATE_PERIODS.map { it.first },
                                selected = state.period,
                                onSelect = viewModel::setPeriod,
                                label = { period -> stringResource(GENERATE_PERIODS.first { it.first == period }.second) },
                            )
                        }
                        GenerateMode.SIMILAR_TRACKS -> {
                            item("seed_fields") {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    TvTextField(state.seedTrackName, viewModel::setSeedTrackName, label = "Seed song", modifier = Modifier.weight(1f))
                                    TvTextField(state.seedArtistName, viewModel::setSeedArtistName, label = "Seed artist", modifier = Modifier.weight(1f))
                                }
                            }
                            item("seed_search") {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    TvPillButton("Search songs", viewModel::searchSeedTrack, style = TvPillStyle.Primary, icon = Icons.Rounded.Search)
                                    TvPillButton("Your top songs", viewModel::loadTopTracksForSeed, style = TvPillStyle.Ghost, icon = Icons.Rounded.Star)
                                }
                            }
                            itemsIndexed(state.seedTrackResults, key = { index, track -> "seed:$index:${track.key}" }) { _, track ->
                                TvTrackRowInternal(track.name, track.artist, track.artworkUrl, { viewModel.pickSeedTrack(track) })
                            }
                        }
                        GenerateMode.SIMILAR_ARTISTS -> {
                            item("artist") {
                                TvTextField(state.seedArtistQuery, viewModel::setSeedArtistQuery, label = "Seed artist")
                            }
                            item("seed_search") {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    TvPillButton("Search artists", viewModel::searchSeedArtist, style = TvPillStyle.Primary, icon = Icons.Rounded.Search)
                                    TvPillButton("Your top artists", viewModel::loadTopArtistsForSeed, style = TvPillStyle.Ghost, icon = Icons.Rounded.Star)
                                }
                            }
                            itemsIndexed(state.seedArtistResults, key = { index, name -> "artist:$index:$name" }) { _, name ->
                                TvSettingRow(title = name, value = "Select", onClick = { viewModel.pickSeedArtist(name) })
                            }
                        }
                        GenerateMode.TAG -> {
                            item("tag") {
                                TvTextField(state.tagInput, viewModel::setTagInput, label = "Genre or tag")
                            }
                            item("suggested_tags") {
                                TvChipBar(
                                    options = GENRE_QUICK_CHIPS,
                                    selected = state.tagInput,
                                    onSelect = viewModel::setGenreChip,
                                    label = { it },
                                )
                            }
                        }
                        else -> Unit
                    }
                    if (state.isSearchingSeed) item("seed_loading") { TvMessage("Finding seeds…") }
                    item("count") {
                        if (mode == GenerateMode.RECOMMENDATIONS) {
                            TvStatCard(label = "Playlist Size", value = "$RECOMMENDATION_TRACK_COUNT tracks")
                        } else {
                            TvStepperRow(
                                label = "Playlist length",
                                subtitle = "Adjust between 5 and 35 tracks",
                                valueText = "${state.trackCount} tracks",
                                canDecrease = state.trackCount > 5,
                                canIncrease = state.trackCount < 35,
                                onDecrease = { viewModel.setTrackCount((state.trackCount - 1).coerceAtLeast(5)) },
                                onIncrease = { viewModel.setTrackCount((state.trackCount + 1).coerceAtMost(35)) },
                            )
                        }
                    }
                    item("generate_cta") {
                        TvPillButton("Generate Playlist", viewModel::generate, style = TvPillStyle.Primary, icon = Icons.Rounded.AutoAwesome)
                    }
                }
                state.error?.let { error ->
                    item("error") { TvMessage(error, viewModel::dismissError) }
                }
            }
        }
    }
}

private data class TvMetricEntry(val label: String, val value: String, val subtitle: String? = null)

@Composable
internal fun TvStatsScreen(onNavigate: (String) -> Unit, viewModel: ListeningStatsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    var section by rememberSaveable { mutableStateOf("Overview") }
    var metricDetail by remember { mutableStateOf<String?>(null) }
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    val inspect: (TvMetricEntry) -> Unit = { m ->
        metricDetail = buildString {
            append(m.label)
            append("\n")
            append(m.value)
            m.subtitle?.takeIf(String::isNotBlank)?.let { append("\n").append(it) }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader(
            title = "Listening Stats",
            subtitle = "${state.totalListeningLabel} · ${state.totalPlays} plays",
            actions = {
                TvIconCircleButton(Icons.Rounded.Refresh, "Refresh stats", viewModel::refresh, size = 42.dp)
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvChipBar(
                options = listOf("Overview", "Rankings", "Timeline", "Habits", "Activity"),
                selected = section,
                onSelect = { section = it },
                label = { it },
                modifier = Modifier.weight(1.1f),
            )
            TvChipBar(
                options = StatsTimeRange.entries,
                selected = state.selectedRange,
                onSelect = viewModel::setTimeRange,
                label = { it.label },
                modifier = Modifier.weight(0.9f),
            )
        }

        if (state.isLoading || state.isRefreshing) {
            TvMessage("Loading listening stats…")
        }

        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        ) {
            when (section) {
                "Overview" -> {
                    val cards = buildList {
                        add(TvMetricEntry("Listening Time", state.totalListeningLabel))
                        add(TvMetricEntry("Total Plays", state.totalPlays.toString()))
                        state.consistency?.let { c ->
                            add(TvMetricEntry("Consistency", "${c.score}/100", "${c.rating} · ${c.subtitle}"))
                            add(TvMetricEntry("Avg Session", "${c.avgSessionMinutes} min"))
                            add(TvMetricEntry("Active This Week", "${c.activeDaysThisWeek} days"))
                            add(TvMetricEntry("Current Streak", "${c.streakDays} days"))
                        }
                        state.stages?.let { s ->
                            listOf(s.deepFocus, s.flowState, s.discovery).forEach { stage ->
                                add(TvMetricEntry(stage.name, "${stage.percent}%", "${stage.durationLabel} · ${stage.description}"))
                            }
                        }
                        state.weeklyRhythm?.let { r ->
                            add(TvMetricEntry("Weekday Avg", r.weekdayAvgLabel))
                            add(TvMetricEntry("Weekend Avg", r.weekendAvgLabel))
                        }
                        state.monthComparison?.let { m ->
                            add(TvMetricEntry("This Month", m.thisMonthLabel))
                            add(TvMetricEntry("Last Month", m.lastMonthLabel))
                        }
                        state.records?.let { rec ->
                            add(TvMetricEntry("Best Day", "${rec.bestDayPlays} plays", "${rec.bestDayDate} · ${rec.bestDayDurationLabel}"))
                            add(TvMetricEntry("Best Week", "${rec.bestWeekPlays} plays", rec.bestWeekDurationLabel))
                            add(TvMetricEntry("Best Month", "${rec.bestMonthPlays} plays", rec.bestMonthDurationLabel))
                            add(TvMetricEntry("Longest Streak", "${rec.longestStreakDays} days"))
                        }
                    }
                    statCardGridRows(cards, "overview", inspect)
                }
                "Timeline" -> {
                    item("metrics") {
                        TvChipBar(
                            options = TimelineMetric.entries,
                            selected = state.selectedTimelineMetric,
                            onSelect = viewModel::setTimelineMetric,
                            label = { it.label },
                        )
                    }
                    item("peak") {
                        TvStatCard(
                            label = "Peak Segment",
                            value = state.peakSegmentName.ifBlank { "—" },
                            subtitle = state.peakSegmentDuration,
                        )
                    }
                    val bars = state.timelineBars.map { TvMetricEntry(it.label, it.valueLabel) }
                    statCardGridRows(bars, "timeline", inspect)
                }
                "Rankings" -> {
                    item("categories") {
                        TvChipBar(
                            options = CategoryFilter.entries,
                            selected = state.selectedCategory,
                            onSelect = viewModel::setCategory,
                            label = { it.label },
                        )
                    }
                    itemsIndexed(state.categoryItems, key = { index, ranked -> "cat:$index:${ranked.title}" }) { _, ranked ->
                        TvSettingRow(
                            title = "${ranked.rank}. ${ranked.title}",
                            subtitle = ranked.subtitle,
                            value = ranked.durationLabel,
                            onClick = { inspect(TvMetricEntry("${ranked.rank}. ${ranked.title}", ranked.durationLabel, ranked.subtitle)) },
                        )
                    }
                    if (state.tracksInRange.isNotEmpty()) {
                        item("tracks_title") { TvHeading("Tracks in this period") }
                        itemsIndexed(state.tracksInRange, key = { index, track -> "rank:$index:${track.title}:${track.artist}" }) { _, track ->
                            val playable = PlayableTrack(track.title, track.artist, artworkUrl = track.artworkUrl)
                            TvTrackRowInternal(
                                title = track.title,
                                subtitle = "${track.artist} · ${track.playCount} plays",
                                artworkUrl = track.artworkUrl,
                                badge = track.durationLabel,
                                onClick = {
                                    player.play(playable)
                                    onNavigate("tv_player")
                                },
                                onLongClickOrMenu = { menuTrack = playable },
                                trailing = { TvTrackActionsButton(playable) },
                            )
                        }
                    }
                }
                "Habits" -> {
                    val cards = buildList {
                        state.habits?.let { h ->
                            add(TvMetricEntry("Sessions", h.totalSessions.toString()))
                            add(TvMetricEntry("Avg Session", h.avgSessionLabel))
                            add(TvMetricEntry("Longest Session", h.longestSessionLabel))
                            add(TvMetricEntry("Sessions / Day", h.sessionsPerDay))
                            add(TvMetricEntry("Most Active Day", h.mostActiveDay))
                            add(TvMetricEntry("Peak Period", h.peakTimelineSlot))
                        }
                        state.concentration?.let { c ->
                            add(TvMetricEntry("Top 3 Share", "${c.top3SharePercent}%"))
                            add(TvMetricEntry("Avg Plays / Track", c.avgPlaysPerTrack))
                            add(TvMetricEntry("Unique Tracks", c.uniqueTracksCount.toString()))
                            add(TvMetricEntry("Top Track", "${c.top1Percent}%", c.top1DurationLabel))
                            add(TvMetricEntry("Tracks #2–#3", "${c.top2To3Percent}%", c.top2To3DurationLabel))
                            add(TvMetricEntry("Other Tracks", "${c.othersPercent}%", c.othersDurationLabel))
                        }
                    }
                    statCardGridRows(cards, "habits", inspect)
                }
                "Activity" -> {
                    item("hourly_title") { TvHeading("Hourly rhythm") }
                    val hours = state.hourlyRhythm.map { h ->
                        TvMetricEntry("${h.label}:00", "${h.count} plays", if (h.isPeak) "Peak hour" else null)
                    }
                    statCardGridRows(hours, "hours", inspect)
                    item("daily_title") { TvHeading("Daily activity") }
                    val days = state.activityHeatmap.map { d -> TvMetricEntry(d.dateString, d.durationLabel) }
                    statCardGridRows(days, "days", inspect)
                }
            }
        }
    }
    metricDetail?.let { TvNoticeDialog(it) { metricDetail = null } }
    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}

private fun LazyListScope.statCardGridRows(
    cards: List<TvMetricEntry>,
    prefix: String,
    inspect: (TvMetricEntry) -> Unit,
) {
    val rows = cards.chunked(3)
    itemsIndexed(rows, key = { idx, _ -> "$prefix:row:$idx" }) { _, rowItems ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            rowItems.forEach { card ->
                TvStatCard(
                    label = card.label,
                    value = card.value,
                    subtitle = card.subtitle,
                    onClick = { inspect(card) },
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(3 - rowItems.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun LazyListScope.featureTracks(
    tracks: List<GeneratedTrack>,
    prefix: String,
    play: (Int) -> Unit,
    onMenu: (PlayableTrack) -> Unit,
) {
    itemsIndexed(tracks, key = { index, track -> "$prefix:$index:${track.key}" }) { index, track ->
        val playable = track.toPlayableTrack()
        TvTrackRowInternal(
            title = track.name,
            subtitle = track.artist,
            artworkUrl = track.artworkUrl,
            badge = track.durationMs?.takeIf { it > 0L }?.let(::tvTime),
            onClick = { play(index) },
            onLongClickOrMenu = { onMenu(playable) },
            trailing = { TvTrackActionsButton(playable) },
        )
    }
}
