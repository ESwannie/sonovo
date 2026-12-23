@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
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
            actions = {
                if (queue.isNotEmpty()) {
                    TvPillButton("Play all", { play(0) }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                    TvPillButton("Save as playlist", viewModel::saveAsPlaylist, icon = Icons.Rounded.BookmarkAdd)
                }
                TvPillButton("Surprise me", viewModel::surpriseMe, style = TvPillStyle.Wine, icon = Icons.Rounded.Casino)
                TvIconCircleButton(Icons.Rounded.Refresh, "Refresh discover", viewModel::refresh)
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            contentPadding = TvListPadding,
        ) {
            if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading recommendations…") }
            state.error?.let { error -> item("error") { TvMessage(error, viewModel::loadInitial) } }
            if (!state.isLoading && state.tracks.isEmpty() && state.error == null) {
                item("empty") { TvMessage("No recommendations yet.", viewModel::refresh) }
            }
            featureTracks(state.tracks, "discover", play) { menuTrack = it }
            if (state.isLoadingMore) item("paging") { TvMessage("Loading more recommendations…") }
            if (!state.endReached && !state.isLoading && !state.isLoadingMore && state.tracks.isNotEmpty()) {
                item("more") { TvPillButton("Load more", viewModel::loadMore) }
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
                title = "Your genres",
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
                    contentPadding = TvCardPadding,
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
                actions = {
                    if (!state.detailLoading) {
                        TvPillButton("Start a mix", { viewModel.startMix(genre) }, style = TvPillStyle.Primary, icon = Icons.Rounded.AutoAwesome)
                        TvPillButton("Save as playlist", { viewModel.exploreGenre(genre) }, icon = Icons.Rounded.BookmarkAdd)
                    }
                },
            )
            TvChipBar(
                options = listOf(false, true),
                selected = state.isDiscoverMode,
                onSelect = { discover -> if (discover) viewModel.discoverMore(genre) else viewModel.showYourTracks() },
                label = { if (it) "New to you" else "Your tracks" },
            )
            if (!state.isDiscoverMode) {
                TvChipBar(
                    options = GenreDetailSort.entries,
                    selected = state.detailSort,
                    onSelect = viewModel::setDetailSort,
                    label = { it.tvLabel() },
                )
            }
            state.error?.let { error -> TvMessage(error, viewModel::dismissError) }
            LazyColumn(
                modifier = Modifier.weight(1f).focusRestorer(),
                contentPadding = TvListPadding,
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
                    item("more") { TvPillButton("More tracks", { viewModel.loadDetailPage() }) }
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
            title = "New releases",
            actions = {
                if (state.tracks.isNotEmpty()) {
                    TvPillButton("Play all", { viewModel.playAll(); onNavigate("tv_player") }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                    TvPillButton("Shuffle", { viewModel.shuffle(); onNavigate("tv_player") }, icon = Icons.Rounded.Shuffle)
                }
                TvIconCircleButton(Icons.Rounded.Refresh, "Refresh new releases", viewModel::refresh)
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            contentPadding = TvListPadding,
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
                )
            }
            if (state.isLoadingMore) item("paging") { TvMessage("Loading more releases…") }
            if (!state.endReached && !state.isLoading && !state.isLoadingMore && state.tracks.isNotEmpty()) {
                item("more") { TvPillButton("More releases", viewModel::loadMore) }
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
        TvScreenHeader("Make a mix")
        if (state.isGenerating) {
            TvMessage(state.loadingMessage)
        } else Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            LazyColumn(Modifier.weight(0.9f).focusRestorer(), contentPadding = TvListPadding) {
                items(GenerateMode.entries, key = { it.name }) { mode ->
                    TvSettingRow(
                        title = stringResource(mode.labelRes),
                        subtitle = stringResource(mode.descriptionRes),
                        value = if (mode == state.selectedMode) "Chosen" else null,
                        onClick = { viewModel.selectMode(mode) },
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f).focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = TvListPadding,
            ) {
                if (state.selectedMode == null) item("choose") { TvMessage("Choose a kind of mix on the left.") }
                state.selectedMode?.let { mode ->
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
                                    TvPillButton("Your top songs", viewModel::loadTopTracksForSeed, icon = Icons.Rounded.Star)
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
                                    TvPillButton("Your top artists", viewModel::loadTopArtistsForSeed, icon = Icons.Rounded.Star)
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
                            TvMessage("$RECOMMENDATION_TRACK_COUNT songs")
                        } else {
                            TvStepperRow(
                                label = "Length",
                                valueText = "${state.trackCount} songs",
                                canDecrease = state.trackCount > 5,
                                canIncrease = state.trackCount < 35,
                                onDecrease = { viewModel.setTrackCount((state.trackCount - 1).coerceAtLeast(5)) },
                                onIncrease = { viewModel.setTrackCount((state.trackCount + 1).coerceAtMost(35)) },
                            )
                        }
                    }
                    item("generate_cta") {
                        TvPillButton("Make the mix", viewModel::generate, style = TvPillStyle.Primary, icon = Icons.Rounded.AutoAwesome)
                    }
                }
                state.error?.let { error ->
                    item("error") { TvMessage(error, viewModel::dismissError) }
                }
            }
        }
    }
}

private val TvStatsTabs = listOf("Overview", "Rankings", "Rhythm", "History")

@Composable
internal fun TvStatsScreen(onNavigate: (String) -> Unit, viewModel: ListeningStatsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    var section by rememberSaveable { mutableStateOf(TvStatsTabs.first()) }
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader("Your stats", actions = if (section == "History") null else ({
            TvPillButton(
                label = state.selectedRange.label,
                onClick = { viewModel.setTimeRange(nextEnum(state.selectedRange, StatsTimeRange.entries)) },
                icon = Icons.Rounded.Schedule,
            )
            TvIconCircleButton(Icons.Rounded.Refresh, "Refresh stats", viewModel::refresh)
        }))
        TvChipBar(TvStatsTabs, section, { section = it }, { it })
        if (section == "History") {
            TvHistoryPanel(onNavigate, Modifier.weight(1f))
            return@Column
        }
        if (state.isLoading) TvMessage("Loading your stats…")
        LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = TvListPadding) {
            when (section) {
                "Overview" -> {
                    item("wrapped") {
                        TvSettingRow("Your Wrapped", { onNavigate(Screen.Wrapped.route) }, subtitle = "Your year in music", icon = Icons.Rounded.AutoAwesome)
                    }
                    item("numbers") {
                        TvStatGrid(buildList {
                            add(Triple("Listening time", state.totalListeningLabel, null))
                            add(Triple("Plays", state.totalPlays.toString(), null))
                            state.consistency?.let {
                                add(Triple("Current streak", "${it.streakDays} days", state.records?.let { best -> "longest ${best.longestStreakDays}" }))
                                add(Triple("Consistency", it.score.toString(), "out of 100"))
                                add(Triple("Average session", "${it.avgSessionMinutes} min", null))
                            }
                            state.weeklyRhythm?.let {
                                add(Triple("Weekday average", it.weekdayAvgLabel, null))
                                add(Triple("Weekend average", it.weekendAvgLabel, null))
                            }
                            state.records?.let { add(Triple("Best day", "${it.bestDayPlays} plays", it.bestDayDate)) }
                            state.monthComparison?.let {
                                add(Triple("This month", it.thisMonthLabel, null))
                                add(Triple("Last month", it.lastMonthLabel, null))
                            }
                        })
                    }
                    item("genres") { TvSettingRow("Your genres", { onNavigate(Screen.Genres.route) }) }
                }
                "Rankings" -> {
                    item("categories") {
                        TvChipBar(CategoryFilter.entries, state.selectedCategory, viewModel::setCategory, { "${it.label}s" })
                    }
                    itemsIndexed(state.categoryItems, key = { index, ranked -> "rank:$index:${ranked.title}" }) { _, ranked ->
                        val song = if (state.selectedCategory != CategoryFilter.SONG) null
                        else PlayableTrack(ranked.title, ranked.artworkArtist, artworkUrl = ranked.artworkUrl)
                        TvTrackRowInternal(
                            title = "${ranked.rank}. ${ranked.title}",
                            subtitle = ranked.subtitle,
                            artworkUrl = ranked.artworkUrl,
                            badge = ranked.durationLabel,
                            onClick = {
                                if (song != null) player.play(song)
                                onNavigate(
                                    when (state.selectedCategory) {
                                        CategoryFilter.ALBUM -> Screen.AlbumDetail.createRoute(ranked.title, ranked.artworkArtist)
                                        CategoryFilter.ARTIST -> Screen.ArtistDetail.createRoute(ranked.title)
                                        CategoryFilter.GENRE -> Screen.Genres.route
                                        CategoryFilter.SONG -> "tv_player"
                                    },
                                )
                            },
                            onLongClickOrMenu = song?.let { { menuTrack = it } },
                        )
                    }
                }
                else -> {
                    val peak = state.hourlyRhythm.firstOrNull { it.isPeak }
                    item("hours_title") { TvHeading(peak?.let { "Plays by hour, busiest at ${it.label}:00" } ?: "Plays by hour") }
                    item("hours") { TvHourChart(state.hourlyRhythm) }
                    item("habits") {
                        TvStatGrid(buildList {
                            state.habits?.let {
                                add(Triple("Sessions", it.totalSessions.toString(), null))
                                add(Triple("Longest session", it.longestSessionLabel, null))
                                add(Triple("Most active day", it.mostActiveDay, null))
                            }
                            state.concentration?.let { add(Triple("Top 3 songs share", "${it.top3SharePercent}%", null)) }
                        })
                    }
                }
            }
        }
    }
    menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
}

/** Label, value and note in rows of four. */
@Composable
private fun TvStatGrid(stats: List<Triple<String, String, String?>>) {
    Column(Modifier.padding(horizontal = TvGutter, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        stats.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { (label, value, note) -> TvStatCard(label, value, Modifier.weight(1f), note) }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TvHourChart(hours: List<HourlyRhythmBar>) {
    Column(Modifier.padding(horizontal = TvGutter, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
            hours.forEach { hour ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(hour.fraction.coerceIn(0.015f, 1f))
                        .background(if (hour.isPeak) TvColors.WineHi else TvColors.Surface2, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            hours.filterIndexed { index, _ -> index % 6 == 0 || index == hours.lastIndex }.forEach {
                Text("${it.label}:00", style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted)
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
        )
    }
}
