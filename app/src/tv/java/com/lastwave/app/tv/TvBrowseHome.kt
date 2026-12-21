@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.lastwave.app.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.feed.FeedViewModel
import com.lastwave.app.ui.navigation.Screen

internal data class TvBrowseCard(
    val title: String,
    val subtitle: String? = null,
    val artwork: String? = null,
    val playable: PlayableTrack? = null,
    val action: () -> Unit,
)

internal fun LazyListScope.tvBrowseRow(
    title: String,
    cards: List<TvBrowseCard>,
    key: String,
    artistStyle: Boolean = false,
    onCardFocused: ((TvBrowseCard) -> Unit)? = null,
    onTrackMenu: ((PlayableTrack) -> Unit)? = null,
) {
    if (cards.isEmpty()) return
    val hasPlayable = cards.any { it.playable != null }
    val textOnly = !artistStyle && cards.all { it.artwork.isNullOrBlank() }
    if (textOnly) {
        // Render text-only rows (Moods, Genres, Queues) as a 4-column full-fit grid so tiles never clip off the right edge.
        item(key = "$key:header") {
            Text(
                text = title,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp,
                color = TvColors.Cream,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            )
        }
        val gridRows = cards.chunked(4)
        itemsIndexed(gridRows, key = { rowIndex, _ -> "$key:row:$rowIndex" }) { _, rowCards ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowCards.forEach { card ->
                    TvMoodTile(
                        title = card.title,
                        subtitle = card.subtitle,
                        onClick = card.action,
                        modifier = Modifier.weight(1f),
                        onFocused = onCardFocused?.let { cb -> { cb(card) } },
                    )
                }
                repeat(4 - rowCards.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        return
    }
    item(key = key) {
        var inlineMenuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                    color = TvColors.Cream,
                )
                if (hasPlayable) {
                    Text(
                        text = "Hold OK for options",
                        fontSize = 12.sp,
                        color = TvColors.Muted,
                    )
                }
            }
            LazyRow(
                modifier = Modifier.focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                itemsIndexed(cards, key = { index, card -> "$index:${card.title}" }) { _, card ->
                    val openMenu: (() -> Unit)? = card.playable?.let { track ->
                        {
                            if (onTrackMenu != null) onTrackMenu(track) else inlineMenuTrack = track
                        }
                    }
                    if (artistStyle) {
                        // 5 × 151dp + 4 × 14dp = 811dp fits cleanly inside the 812dp TV row viewport without slicing the 6th card.
                        TvArtistCircleCard(
                            name = card.title,
                            subtitle = card.subtitle,
                            artworkUrl = card.artwork,
                            onClick = card.action,
                            modifier = Modifier.width(151.dp),
                            onFocused = onCardFocused?.let { cb -> { cb(card) } },
                        )
                    } else {
                        // 4 × 192dp + 3 × 14dp = 810dp fits 4 full cards cleanly without a sliced 5th card on the right edge.
                        TvArtworkCard(
                            title = card.title,
                            subtitle = card.subtitle,
                            artworkUrl = card.artwork,
                            onClick = card.action,
                            modifier = Modifier.width(192.dp),
                            showPlayOnFocus = card.playable != null,
                            onLongClickOrMenu = openMenu,
                            onFocused = onCardFocused?.let { cb -> { cb(card) } },
                        )
                    }
                }
            }
        }
        inlineMenuTrack?.let { track ->
            TvTrackActions(track, { inlineMenuTrack = null })
        }
    }
}

private fun LazyListScope.tvQuickPicksRow(
    title: String,
    cards: List<TvBrowseCard>,
    key: String,
    onCardFocused: (TvBrowseCard) -> Unit,
    onTrackMenu: (PlayableTrack) -> Unit,
) {
    if (cards.isEmpty()) return
    val columns = cards.chunked(2)
    item(key = key) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                    color = TvColors.Cream,
                )
                if (cards.any { it.playable != null }) {
                    Text(
                        text = "Hold OK for options",
                        fontSize = 12.sp,
                        color = TvColors.Muted,
                    )
                }
            }
            LazyRow(
                modifier = Modifier.focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            ) {
                itemsIndexed(columns, key = { index, col -> "$key:col:$index:${col.first().title}" }) { _, pair ->
                    // 3 × 262dp + 2 × 12dp = 810dp fits 3 full columns cleanly inside the 812dp row viewport.
                    Column(
                        modifier = Modifier.width(262.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { card ->
                            TvQuickTile(
                                title = card.title,
                                subtitle = card.subtitle,
                                artworkUrl = card.artwork,
                                onClick = card.action,
                                modifier = Modifier.fillMaxWidth(),
                                onLongClickOrMenu = card.playable?.let { track -> { onTrackMenu(track) } },
                                onFocused = { onCardFocused(card) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class TvHomeRow(val title: String, val cards: List<TvBrowseCard>, val id: String)

private data class TvHeroPreview(
    val kicker: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val onPlay: () -> Unit,
)

@Composable
fun TvHomeScreen(onNavigate: (String) -> Unit, viewModel: FeedViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val discovery by viewModel.discoveryTracks.collectAsStateWithLifecycle()
    val previews by viewModel.previewQueues.collectAsStateWithLifecycle()
    val genres by viewModel.topGenres.collectAsStateWithLifecycle()
    val feed = state.feedData
    val ambient = LocalTvAmbientState.current
    var focusedHero by remember { mutableStateOf<TvHeroPreview?>(null) }
    var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }

    LaunchedEffect(Unit) { viewModel.onVisible() }
    DisposableEffect(ambient) {
        onDispose { ambient.overrideArtworkUrl = null }
    }

    fun play(action: () -> Unit) { action(); onNavigate("tv_player") }

    val hidden by viewModel.hiddenHomeSections.collectAsStateWithLifecycle()
    val hiddenYt by viewModel.ytMusicHiddenSections.collectAsStateWithLifecycle()
    val order by viewModel.homeSectionsOrder.collectAsStateWithLifecycle()
    val ytOrder by viewModel.ytMusicSectionsOrder.collectAsStateWithLifecycle()
    val pinned by viewModel.pinnedHomeSections.collectAsStateWithLifecycle()
    val podcastsEnabled by viewModel.podcastsEnabled.collectAsStateWithLifecycle()
    val orderedRows = remember(
        state.isChipActive,
        feed,
        state.chipShelves,
        state.pagedShelves,
        discovery,
        previews,
        genres,
        hidden,
        hiddenYt,
        order,
        ytOrder,
        pinned,
        podcastsEnabled,
    ) {
        val rows = mutableListOf<TvHomeRow>()
        fun addRow(title: String, cards: List<TvBrowseCard>, id: String) {
            val hiddenNative = id.startsWith("yt:") && hiddenYt.any { it.removePrefix("yt:").equals(title, true) }
            if (cards.isNotEmpty() && id !in hidden && !hiddenNative &&
                (podcastsEnabled || (id != "podcast_shelf" && !title.contains("podcast", true)))) {
                rows += TvHomeRow(title, cards, id)
            }
        }
        if (!state.isChipActive) {
            addRow("Speed Dial", feed.quickTiles.map { tile ->
                TvBrowseCard(tile.title, tile.subtitle, tile.artworkUrl) {
                    when {
                        tile.collection == "radio" -> onNavigate(Screen.Discover.route)
                        tile.collection == "mix" -> onNavigate(Screen.Create.route)
                        tile.collection == "my_mix" -> play {
                            if (tile.playlistId != null) viewModel.playPlaylistById(tile.playlistId, tile.title)
                            else viewModel.playInfiniteRadio()
                        }
                        tile.collection == "discover_mix" -> viewModel.openDiscoverMixPlaylist(tile) {
                            onNavigate(Screen.FeedPlaylistDetail.createRoute(it))
                        }
                        tile.collection == "yt_liked" -> onNavigate(Screen.FeedPlaylistDetail.createRoute("yt_liked"))
                        tile.collection == "yt_recent" -> onNavigate(Screen.FeedPlaylistDetail.createRoute("yt_recent"))
                        tile.collection == "new_releases" -> onNavigate(Screen.NewReleases.route)
                        tile.localPlaylistId != null -> onNavigate(Screen.PlaylistDetail.createRoute(tile.localPlaylistId))
                        tile.playlistId != null -> onNavigate(Screen.FeedPlaylistDetail.createRoute(tile.playlistId))
                        tile.title.equals("My Mix", true) -> play { viewModel.playMyMix(tile) }
                        tile.title.equals("Discover Mix", true) -> viewModel.openDiscoverMixPlaylist(tile) {
                            onNavigate(Screen.FeedPlaylistDetail.createRoute(it))
                        }
                        else -> play { viewModel.handleQuickTileClick(tile) }
                    }
                }
            }, "quick_tiles")
            addRow("Your queues", previews.map { queue ->
                TvBrowseCard(queue.title) { play { viewModel.playPreviewQueue(queue) } }
            }, "preview_queues")
            addRow("Discover", discovery.mapIndexed { index, track ->
                TvBrowseCard(track.name, track.artist, track.artworkUrl, track.toPlayableTrack()) {
                    play { viewModel.playGeneratedQueue(discovery, index, "Discover") }
                }
            }, "discover_new_music")
            addRow("Your mixes", feed.mixes.map { mix ->
                TvBrowseCard(mix.title, mix.seed.artist, mix.seed.artworkUrl) { play { viewModel.playMix(mix) } }
            }, "mixed_for_you")
            addRow("Jump back in", feed.jumpBackIn.mapIndexed { index, track ->
                TvBrowseCard(track.name, track.artist.displayName, track.artworkUrl) {
                    play { viewModel.playRecentQueue(feed.jumpBackIn, index) }
                }
            }, "jump_back_in")
            addRow("Heavy rotation", feed.heavyRotation.mapIndexed { index, track ->
                TvBrowseCard(track.name, track.artist, track.artworkUrl, track.toPlayableTrack()) {
                    play { viewModel.playGeneratedQueue(feed.heavyRotation, index) }
                }
            }, "heavy_rotation")
            listOf(
                "Quick picks" to feed.quickPicks,
                "Charts" to feed.charts,
                "Fresh finds" to feed.freshFinds,
                "Liked on YouTube" to feed.ytLikedSongs,
                "Recently played" to feed.ytRecentSongs,
            ).forEach { (title, tracks) ->
                addRow(
                    title,
                    tvTrackCards(tracks) { index ->
                        play { viewModel.playTracksQueue(tracks, index, title) }
                    },
                    when (title) {
                        "Quick picks" -> "quick_picks"
                        "Charts" -> "trending_charts"
                        "Fresh finds" -> "fresh_finds"
                        else -> "songs:$title"
                    },
                )
            }
            feed.becauseYouListenTo?.let { section ->
                addRow(section.title, tvTrackCards(section.items) { index ->
                    play { viewModel.playTracksQueue(section.items, index, section.title) }
                }, "because_you_listen_to")
            }
            addRow("New releases", feed.newReleases.map { album ->
                TvBrowseCard(album.title, album.author, album.artworkUrl) {
                    onNavigate(Screen.FeedPlaylistDetail.createRoute(album.id))
                }
            }, "new_releases")
            addRow("For you", feed.ytSuggestedPlaylists.map { playlist ->
                TvBrowseCard(playlist.title, playlist.author, playlist.artworkUrl) {
                    onNavigate(Screen.FeedPlaylistDetail.createRoute(playlist.id))
                }
            }, "suggested_playlists")
            addRow("Recent albums", feed.recentAlbums.map { album ->
                TvBrowseCard(album.title, album.artist, album.artworkUrl) {
                    onNavigate(Screen.AlbumDetail.createRoute(album.title, album.artist, album.browseId))
                }
            }, "albums_in_rotation")
            addRow("Top artists", feed.topArtists.map { artist ->
                TvBrowseCard(artist.name, artwork = artist.artworkUrl) {
                    onNavigate(Screen.ArtistDetail.createRoute(artist.name, artist.browseId))
                }
            }, "top_artists")
            feed.spotlight?.let { spotlight ->
                addRow("Artist spotlight", (listOf(spotlight) + spotlight.more).map { artist ->
                    TvBrowseCard(artist.artistName, artist.description, artist.artworkUrl) {
                        onNavigate(Screen.ArtistDetail.createRoute(artist.artistName, artist.browseId))
                    }
                }, "spotlight_hero")
            }
            addRow("Genres", genres.map { genre ->
                TvBrowseCard(genre) { play { viewModel.playDiscoveryQuery(genre, genre) } }
            }, "genres")
            addRow(feed.podcastShelfTitle ?: "Podcasts", feed.podcastShows.map { show ->
                TvBrowseCard(show.title, show.publisher, show.artworkUrl) {
                    onNavigate(Screen.PodcastShow.createRoute(show.showId))
                }
            }, "podcast_shelf")
        }
        val shelves = if (state.isChipActive) state.chipShelves else feed.nativeShelves + state.pagedShelves
        shelves.forEach { shelf ->
            addRow(shelf.title, tvHomeShelfCards(shelf, viewModel, onNavigate), "yt:${shelf.title}")
        }
        val sectionOrder = (order + ytOrder.map { if (it.startsWith("yt:")) it else "yt:$it" }).distinct()
        rows.sortedWith(compareBy<TvHomeRow>(
            { if (it.id in pinned) 0 else 1 },
            { sectionOrder.indexOf(it.id).let { index -> if (index < 0) Int.MAX_VALUE else index } },
        ))
    }

    val defaultHero = remember(orderedRows) {
        val candidateRow = orderedRows.firstOrNull { r -> r.cards.any { !it.artwork.isNullOrBlank() } }
        val candidateCard = candidateRow?.cards?.firstOrNull { !it.artwork.isNullOrBlank() }
        if (candidateCard != null) {
            TvHeroPreview(
                kicker = candidateRow.title.uppercase(),
                title = candidateCard.title,
                subtitle = candidateCard.subtitle ?: "Ready to play on the big screen",
                artworkUrl = candidateCard.artwork,
                onPlay = candidateCard.action,
            )
        } else {
            TvHeroPreview(
                kicker = "LIVING ROOM RADIO",
                title = "Infinite Radio",
                subtitle = "Non-stop personalized music tuned for your living room.",
                artworkUrl = null,
                onPlay = { play { viewModel.playInfiniteRadio() } },
            )
        }
    }
    val activeHero = focusedHero ?: defaultHero
    LaunchedEffect(activeHero.artworkUrl) {
        ambient.overrideArtworkUrl = activeHero.artworkUrl
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
    ) {
        item(key = "hero_billboard") {
            TvHeroBillboard(
                hero = activeHero,
                onInfiniteRadio = { play { viewModel.playInfiniteRadio() } },
                onOpenPlayer = { onNavigate("tv_player") },
            )
        }

        item(key = "home_chips") {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp).focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TvFilterChip(
                    label = "All",
                    selected = state.selectedChip == null,
                    onClick = { viewModel.onHomeChipSelected(null) },
                )
                TvFilterChip(
                    label = "Moods & Genres",
                    selected = false,
                    icon = Icons.Rounded.AutoAwesome,
                    onClick = { onNavigate(com.lastwave.app.ui.moods.MoodsRoutes.GROUPS) },
                )
                state.homeChips.forEach { chip ->
                    TvFilterChip(
                        label = chip.title,
                        selected = state.selectedChip == chip,
                        onClick = { viewModel.onHomeChipSelected(chip) },
                    )
                }
                TvIconCircleButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh home",
                    onClick = viewModel::refresh,
                    size = 36.dp,
                )
            }
        }

        if (state.isLoading || state.isChipLoading) item(key = "loading") { TvMessage("Loading music…") }
        state.error?.let { error -> item(key = "error") { TvMessage(error, viewModel::refresh) } }

        orderedRows.forEachIndexed { index, row ->
            val onCardFocus: (TvBrowseCard) -> Unit = { card ->
                focusedHero = TvHeroPreview(
                    kicker = row.title.uppercase(),
                    title = card.title,
                    subtitle = card.subtitle ?: "Press Select to open",
                    artworkUrl = card.artwork,
                    onPlay = card.action,
                )
            }
            if (row.id == "quick_tiles" || row.id == "quick_picks") {
                tvQuickPicksRow(
                    title = row.title,
                    cards = row.cards,
                    key = "${row.id}:$index",
                    onCardFocused = onCardFocus,
                    onTrackMenu = { menuTrack = it },
                )
            } else {
                tvBrowseRow(
                    title = row.title,
                    cards = row.cards,
                    key = "${row.id}:$index",
                    artistStyle = row.id == "top_artists",
                    onCardFocused = onCardFocus,
                    onTrackMenu = { menuTrack = it },
                )
            }
        }

        if (!state.isLoading && !state.isChipLoading && !feed.hasContent && orderedRows.isEmpty()) {
            item(key = "empty") {
                TvMessage("No music yet. Search for a song or connect your account in Settings.", viewModel::refresh)
            }
        }
        if (state.isLoadingMore) item(key = "paging") { TvMessage("Loading more…") }
        if (state.defaultContinuationToken != null || state.chipContinuationToken != null) {
            item(key = "more") {
                TvPillButton("Load more shelves", viewModel::loadMoreHomeShelves, style = TvPillStyle.Ghost)
            }
        }
    }

    menuTrack?.let { track ->
        TvTrackActions(track, { menuTrack = null })
    }
}

@Composable
private fun TvHeroBillboard(
    hero: TvHeroPreview,
    onInfiniteRadio: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(206.dp),
        shape = RoundedCornerShape(22.dp),
        color = TvColors.Surface1,
        border = BorderStroke(1.dp, TvColors.Hairline),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (!hero.artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(hero.artworkUrl)
                        .size(480)
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(TvColors.DeepPlum, TvColors.Wine.copy(alpha = 0.72f), TvColors.Obsidian),
                            ),
                        ),
                )
            }
            // Cinema horizontal + bottom scrim
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to TvColors.Obsidian.copy(alpha = 0.94f),
                            0.55f to TvColors.Obsidian.copy(alpha = 0.74f),
                            1.0f to TvColors.Obsidian.copy(alpha = 0.28f),
                        ),
                    ),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.65f to TvColors.Obsidian.copy(alpha = 0.35f),
                            1.0f to TvColors.Obsidian.copy(alpha = 0.88f),
                        ),
                    ),
            )

            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 22.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(TvColors.WineHi))
                        Text(
                            text = hero.kicker,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            letterSpacing = 1.4.sp,
                            color = TvColors.WineText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = hero.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = TvColors.Cream,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = hero.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TvColors.Soft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvPillButton("Play Now", hero.onPlay, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                        TvPillButton("Infinite Radio", onInfiniteRadio, style = TvPillStyle.Ghost, icon = Icons.Rounded.Radio)
                        TvPillButton("Player", onOpenPlayer, style = TvPillStyle.Ghost, icon = Icons.Rounded.GraphicEq)
                    }
                }

                if (!hero.artworkUrl.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.size(144.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = TvColors.Surface2,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    ) {
                        TvArtwork(hero.artworkUrl, Modifier.fillMaxSize(), decodeSizePx = 256)
                    }
                }
            }
        }
    }
}

internal fun tvTrackCards(tracks: List<YouTubeMusicTrack>, onPlay: (Int) -> Unit): List<TvBrowseCard> =
    tracks.mapIndexed { index, track -> TvBrowseCard(track.title, track.artist, track.artworkUrl, track.toPlayableTrack()) { onPlay(index) } }

internal fun tvHomeShelfCards(shelf: HomeShelf, viewModel: FeedViewModel, onNavigate: (String) -> Unit): List<TvBrowseCard> {
    val songs = shelf.items.filterIsInstance<HomeShelfItem.Track>().map { it.track }
    val episodes = shelf.items.filterIsInstance<HomeShelfItem.PodcastEpisode>()
    return shelf.items.map { item ->
        when (item) {
            is HomeShelfItem.Track -> TvBrowseCard(item.track.title, item.track.artist, item.track.artworkUrl, item.track.toPlayableTrack()) {
                viewModel.playTracksQueue(songs, songs.indexOf(item.track).coerceAtLeast(0), shelf.title)
                onNavigate("tv_player")
            }
            is HomeShelfItem.Playlist -> TvBrowseCard(item.playlist.title, item.playlist.author, item.playlist.artworkUrl) {
                onNavigate(Screen.FeedPlaylistDetail.createRoute(item.playlist.id))
            }
            is HomeShelfItem.PodcastEpisode -> TvBrowseCard(item.title, item.showName, item.artworkUrl) {
                viewModel.playPodcastEpisode(item, episodes, shelf.title)
                onNavigate("tv_player")
            }
            is HomeShelfItem.PodcastShow -> TvBrowseCard(item.title, item.author, item.artworkUrl) {
                onNavigate(Screen.PodcastShow.createRoute(item.browseId))
            }
        }
    }
}
