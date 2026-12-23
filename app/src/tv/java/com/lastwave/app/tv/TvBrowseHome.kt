@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

/** One titled shelf: covers scroll sideways, text-only entries wrap into a grid of colour tiles. */
internal fun LazyListScope.tvBrowseRow(
    title: String,
    cards: List<TvBrowseCard>,
    key: String,
    artistStyle: Boolean = false,
) {
    if (cards.isEmpty()) return
    if (!artistStyle && cards.all { it.artwork.isNullOrBlank() }) {
        item(key = "$key:header") { TvHeading(title) }
        itemsIndexed(cards.chunked(4), key = { rowIndex, _ -> "$key:row:$rowIndex" }) { _, rowCards ->
            Row(Modifier.padding(horizontal = TvGutter), horizontalArrangement = Arrangement.spacedBy(17.dp)) {
                rowCards.forEach { card ->
                    TvMoodTile(card.title, card.action, Modifier.weight(1f), subtitle = card.subtitle)
                }
                repeat(4 - rowCards.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        return
    }
    item(key = key) {
        var menuTrack by remember { mutableStateOf<PlayableTrack?>(null) }
        val rowScroll = rememberTvScroll(TvGutter, TvGutter)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TvHeading(title)
            CompositionLocalProvider(LocalBringIntoViewSpec provides rowScroll) { LazyRow(
                modifier = Modifier.focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(if (artistStyle) 22.dp else 17.dp),
                contentPadding = PaddingValues(horizontal = TvGutter),
            ) {
                itemsIndexed(cards, key = { index, card -> "$index:${card.title}" }) { _, card ->
                    TvArtworkCard(
                        title = card.title,
                        subtitle = card.subtitle,
                        artworkUrl = card.artwork,
                        onClick = card.action,
                        // Exactly six artists or five covers across, so none is sliced at the right edge.
                        modifier = Modifier.fillParentMaxWidth(if (artistStyle) 0.145f else 0.1839f),
                        round = artistStyle,
                        onLongClickOrMenu = card.playable?.let { track -> { menuTrack = track } },
                    )
                }
            } }
        }
        menuTrack?.let { track -> TvTrackActions(track, { menuTrack = null }) }
    }
}

/**
 * Leaves what is already fully visible where it is; otherwise scrolls just enough. All values in pixels.
 *
 * [scrolled] is how far the list has moved while its header ([headerEnd] tall) is still showing, or null
 * once it is gone. The header is then shown whole or not at all: only its button has focus, so scrolling
 * just enough for that button sliced off the cover and song title above it.
 */
internal fun tvScrollDistance(offset: Float, size: Float, container: Float, start: Float, end: Float, scrolled: Float? = null, headerEnd: Float = 0f): Float {
    val distance = when {
        offset < start -> offset - start
        offset + size <= container - end -> 0f
        else -> offset + size - (container - end)
    }
    return when {
        scrolled == null || scrolled + distance !in 0.5f..headerEnd -> distance
        offset + scrolled + size <= container - end -> -scrolled
        else -> headerEnd - scrolled
    }
}

@Composable
private fun rememberTvScroll(start: Dp, end: Dp, list: LazyListState? = null): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density, list) {
        val startPx = with(density) { start.toPx() }
        val endPx = with(density) { end.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val header = list?.layoutInfo?.visibleItemsInfo?.firstOrNull()?.takeIf { it.index == 0 }
                return tvScrollDistance(
                    offset, size, containerSize, startPx, endPx,
                    scrolled = header?.let { -it.offset.toFloat() },
                    headerEnd = header?.let { (it.size + list.layoutInfo.beforeContentPadding).toFloat() } ?: 0f,
                )
            }
        }
    }
}

private data class TvHomeRow(val title: String, val cards: List<TvBrowseCard>, val id: String)

/** The four Home shortcuts, in this order; every other tile already lives in Explore or Library. */
private val TvShortcutOrder = listOf("yt_liked", "discover_mix", "my_mix", "new_releases")

@Composable
fun TvHomeScreen(onNavigate: (String) -> Unit, viewModel: FeedViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val discovery by viewModel.discoveryTracks.collectAsStateWithLifecycle()
    val previews by viewModel.previewQueues.collectAsStateWithLifecycle()
    val genres by viewModel.topGenres.collectAsStateWithLifecycle()
    val feed = state.feedData

    LaunchedEffect(Unit) { viewModel.onVisible() }

    fun play(action: () -> Unit) { action(); onNavigate("tv_player") }

    val hidden by viewModel.hiddenHomeSections.collectAsStateWithLifecycle()
    val hiddenYt by viewModel.ytMusicHiddenSections.collectAsStateWithLifecycle()
    val order by viewModel.homeSectionsOrder.collectAsStateWithLifecycle()
    val ytOrder by viewModel.ytMusicSectionsOrder.collectAsStateWithLifecycle()
    val pinned by viewModel.pinnedHomeSections.collectAsStateWithLifecycle()
    val podcastsEnabled by viewModel.podcastsEnabled.collectAsStateWithLifecycle()
    val orderedRows = remember(
        feed,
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
        addRow("Shortcuts", feed.quickTiles.sortedBy { tile ->
            TvShortcutOrder.indexOf(tile.collection).let { if (it < 0) Int.MAX_VALUE else it }
        }.take(4).map { tile ->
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
        (feed.nativeShelves + state.pagedShelves).forEach { shelf ->
            addRow(shelf.title, tvHomeShelfCards(shelf, viewModel, onNavigate), "yt:${shelf.title}")
        }
        val sectionOrder = (order + ytOrder.map { if (it.startsWith("yt:")) it else "yt:$it" }).distinct()
        rows.sortedWith(compareBy<TvHomeRow>(
            { if (it.id in pinned) 0 else 1 },
            { sectionOrder.indexOf(it.id).let { index -> if (index < 0) Int.MAX_VALUE else index } },
        ))
    }

    val shortcuts = orderedRows.firstOrNull { it.id == "quick_tiles" }?.cards.orEmpty()
    val shelves = orderedRows.filter { it.id != "quick_tiles" }

    val playFocus = remember { FocusRequester() }
    val focusMemory = LocalTvFocusMemory.current
    val hadFocus = remember { focusMemory.lastFocused != null }
    val railFocused = LocalTvRailFocused.current
    LaunchedEffect(Unit) {
        // Shortcuts can load before the song on top and would take the first focus, scrolling that song away.
        repeat(3) { withFrameNanos { } }
        if (!hadFocus && !railFocused.value) runCatching { playFocus.requestFocus() }
    }

    val listState = rememberLazyListState()
    // 60 dp keeps the heading above a focused cover in view; two whole rows fit when the lower one sits at the bottom.
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberTvScroll(60.dp, 14.dp, listState)) { LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(vertical = TvOverscanVertical),
    ) {
        item(key = "feature") {
            TvContinueListening(
                fallback = shelves.firstNotNullOfOrNull { row -> row.cards.firstOrNull { it.playable != null } },
                playFocus = playFocus,
                onOpenPlayer = { onNavigate("tv_player") },
                onEndlessRadio = { play { viewModel.playInfiniteRadio() } },
            )
        }
        if (shortcuts.isNotEmpty()) {
            item(key = "shortcuts") {
                Row(Modifier.padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    shortcuts.forEach { card ->
                        TvQuickTile(card.title, null, card.artwork, card.action, Modifier.weight(1f))
                    }
                    repeat(4 - shortcuts.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        if (state.isLoading) item(key = "loading") { TvMessage("Loading music…") }
        state.error?.let { error -> item(key = "error") { TvMessage(error, viewModel::refresh) } }

        // YouTube can repeat a shelf title, so the id alone is not a unique key.
        shelves.forEachIndexed { index, row ->
            tvBrowseRow(row.title, row.cards, "${row.id}:$index", artistStyle = row.id == "top_artists")
        }

        if (!state.isLoading && !feed.hasContent && orderedRows.isEmpty()) {
            item(key = "empty") {
                TvMessage("No music yet. Search for a song or connect your account in Settings.", viewModel::refresh)
            }
        }
        if (state.isLoadingMore) item(key = "paging") { TvMessage("Loading more…") }
        if (state.defaultContinuationToken != null) {
            item(key = "more") { TvPillButton("Show more", viewModel::loadMoreHomeShelves) }
        }
    } }
}

/** The song you left off on, or the first song on Home before anything has played. */
@Composable
private fun TvContinueListening(fallback: TvBrowseCard?, playFocus: FocusRequester, onOpenPlayer: () -> Unit, onEndlessRadio: () -> Unit) {
    val player = LocalTvPlayerViewModel.current ?: return
    val playback by player.player.listPlaybackState.collectAsStateWithLifecycle()
    val current = playback.current
    TvDetailHeroHeader(
        title = current?.title ?: fallback?.title ?: "Endless radio",
        artworkUrl = if (current != null) current.artworkUrl else fallback?.artwork,
        kicker = when {
            playback.isPlaying -> "Playing now"
            current != null -> "Continue listening"
            else -> "Start listening"
        },
        subtitle = if (current != null) current.artist else fallback?.subtitle,
    ) {
        TvPillButton(
            label = if (playback.isPlaying) "Open player" else "Play",
            onClick = {
                when {
                    current != null -> {
                        if (!playback.isPlaying) player.player.togglePlayPause()
                        onOpenPlayer()
                    }
                    fallback != null -> fallback.action()
                    else -> onEndlessRadio()
                }
            },
            modifier = Modifier.focusRequester(playFocus),
            style = TvPillStyle.Primary,
            icon = Icons.Rounded.PlayArrow,
        )
        TvPillButton("Endless radio", onEndlessRadio, icon = Icons.Rounded.Radio)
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
