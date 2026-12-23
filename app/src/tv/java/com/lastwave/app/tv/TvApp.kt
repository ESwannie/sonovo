@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lastwave.app.R
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.common.LocalArtworkCellular
import com.lastwave.app.ui.common.LocalArtworkViewModel
import com.lastwave.app.ui.navigation.*
import com.lastwave.app.ui.player.LocalAddToPlaylist
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.theme.LocalLiquidGlass
import kotlinx.coroutines.delay

/** Holds the state itself, so a rail focus change recomposes nothing that merely needs to check it. */
internal val LocalTvRailFocus = staticCompositionLocalOf { FocusRequester() }
internal val LocalTvRailFocused = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }

private data class TvRailDestination(
    val label: String,
    val route: String,
    val icon: ImageVector,
    val matches: (String?) -> Boolean,
)

@Composable
fun TvApp() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val player: PlayerViewModel = hiltViewModel()
    val artwork: ArtworkViewModel = hiltViewModel()
    val cellular by artwork.isCellular.collectAsStateWithLifecycle()
    var addTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    var playbackNotice by remember { mutableStateOf<String?>(null) }
    val railFocused = remember { mutableStateOf(false) }
    val railProgress = animateFloatAsState(if (railFocused.value) 1f else 0f, tween(140), label = "tvRail")
    val contentFocus = remember { FocusRequester() }
    val railFocus = remember { FocusRequester() }
    val bridge: AppRouteNavBridge = hiltViewModel()
    val pendingRoute by bridge.routeNavigator.pendingRoute.collectAsStateWithLifecycle()
    val artists: ArtistAlbumNavBridge = hiltViewModel()
    val genres: GenreExplorerNavBridge = hiltViewModel()
    val genre by genres.pendingGenre.collectAsStateWithLifecycle()
    val mixes: MixLauncherNavBridge = hiltViewModel()
    val seed by mixes.mixLauncher.pendingSeed.collectAsStateWithLifecycle()
    val navigate: (String) -> Unit = { target -> nav.navigate(target) { launchSingleTop = true } }

    // Android hands focus to the first thing it finds while a page is swapped out, which is the menu.
    val pageChanging = remember(entry?.id) { mutableStateOf(true) }
    LaunchedEffect(entry?.id) {
        repeat(6) { withFrameNanos { } }
        pageChanging.value = false
        if (railFocused.value) runCatching { contentFocus.requestFocus() }
    }
    LaunchedEffect(pendingRoute, route) {
        val target = pendingRoute
        if (target != null && route != null && route != Screen.Splash.route && route != Screen.Login.route) {
            if (route == Screen.Search.route && target.startsWith("search?q=")) {
                nav.navigate(target) {
                    popUpTo(Screen.Search.route) { inclusive = true }
                }
            } else {
                navigate(target)
            }
            bridge.routeNavigator.consumeRoute()
        }
    }
    LaunchedEffect(Unit) {
        artists.navigator.events.collect { target ->
            when (target) {
                is ArtistAlbumNavTarget.Artist -> nav.navigate(Screen.ArtistDetail.createRoute(target.name, target.browseId))
                is ArtistAlbumNavTarget.Album -> nav.navigate(Screen.AlbumDetail.createRoute(target.title, target.artist, target.browseId))
            }
        }
    }
    LaunchedEffect(player) { player.toastMessage.collect { playbackNotice = it } }
    LaunchedEffect(playbackNotice) {
        if (playbackNotice != null) { delay(4_000); playbackNotice = null }
    }
    LaunchedEffect(genre) { if (genre != null) navigate(Screen.Genres.route) }
    LaunchedEffect(seed) { if (seed != null) navigate(Screen.Create.route) }

    val fullBleed = route == null || route == Screen.Splash.route || route == Screen.Login.route || route == "tv_player" || route == Screen.Wrapped.route
    val railItems = remember {
        listOf(
            TvRailDestination("Search", Screen.Search.createRoute(), Icons.Rounded.Search) { it?.startsWith("search") == true },
            TvRailDestination("Home", Screen.MainShell.route, Icons.Rounded.Home) { it == Screen.MainShell.route },
            TvRailDestination("Library", Screen.Playlist.route, Icons.Rounded.LibraryMusic) { it in TvLibraryRoutes },
            TvRailDestination("Explore", "tv_explore", Icons.Rounded.Explore) { it == "tv_explore" },
            TvRailDestination("Settings", Screen.Settings.route, Icons.Rounded.Tune) { it == Screen.Settings.route },
        )
    }

    CompositionLocalProvider(
        LocalMusicPlayer provides player.player,
        LocalTvPlayerViewModel provides player,
        LocalAddToPlaylist provides { addTrack = it },
        LocalArtworkViewModel provides artwork,
        LocalArtworkCellular provides cellular,
        LocalLiquidGlass provides false,
        LocalTvRailFocused provides railFocused,
        LocalTvRailFocus provides railFocus,
    ) {
        TvTheme {
            Box(Modifier.fillMaxSize().background(TvColors.Obsidian)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (fullBleed) Modifier
                            else Modifier.padding(
                                start = TvRailCollapsedWidth + TvRailContentGap,
                                end = TvOverscanHorizontal - TvGutter,
                                // Home scrolls right up to the screen edge and brings its own top margin.
                                top = if (route == Screen.MainShell.route) 0.dp else TvOverscanVertical,
                            ),
                        )
                        .graphicsLayer {
                            // The page shrinks to sit beside the open menu, so nothing is covered and nothing re-measures.
                            val scale = 1f - railProgress.value * (TvRailExpandedWidth - TvRailCollapsedWidth).toPx() / size.width
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(1f, 0.5f)
                        }
                        .focusRequester(contentFocus)
                        .focusRestorer()
                        .focusGroup(),
                ) {
                    TvNavHost(nav)
                }
                if (!fullBleed) {
                    TvRail(
                        items = railItems,
                        currentRoute = route,
                        player = player,
                        railFocused = railFocused,
                        progress = railProgress,
                        pageChanging = pageChanging,
                        contentFocus = contentFocus,
                        onSelect = { destination ->
                            if (destination.matches(route)) {
                                runCatching { contentFocus.requestFocus() }
                            } else {
                                // Lets the new screen claim focus as soon as it is laid out.
                                railFocused.value = false
                                nav.navigate(destination.route) {
                                    popUpTo(Screen.MainShell.route) { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        },
                        onOpenPlayer = { navigate("tv_player") },
                    )
                }

                addTrack?.let { track -> TvAddToPlaylistDialog(track, { addTrack = null }, player) }
                playbackNotice?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelLarge,
                        color = TvColors.Cream,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = TvOverscanHorizontal, vertical = TvOverscanVertical)
                            .background(TvColors.Surface2, TvShape)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

/**
 * Layout is fixed: opening only moves a clip edge, scales the page and fades labels, all read in the draw phase, so no frame of the animation recomposes or re-measures anything.
 */
@Composable
private fun TvRail(
    items: List<TvRailDestination>,
    currentRoute: String?,
    player: PlayerViewModel,
    railFocused: MutableState<Boolean>,
    progress: State<Float>,
    pageChanging: State<Boolean>,
    contentFocus: FocusRequester,
    onSelect: (TvRailDestination) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val chrome by player.chromeState.collectAsStateWithLifecycle()
    val currentItem = remember { FocusRequester() }
    val current = items.firstOrNull { it.matches(currentRoute) } ?: items.first { it.route == Screen.MainShell.route }
    DisposableEffect(Unit) { onDispose { railFocused.value = false } }
    BackHandler(enabled = railFocused.value) { runCatching { contentFocus.requestFocus() } }

    Column(
        modifier = Modifier
            .width(TvRailCollapsedWidth)
            .fillMaxHeight()
            .drawWithContent {
                val edge = lerp(TvRailCollapsedWidth, TvRailExpandedWidth, progress.value).toPx()
                drawRect(TvColors.Surface1, size = Size(edge, size.height), alpha = progress.value)
                clipRect(right = edge) { this@drawWithContent.drawContent() }
            }
            .onFocusChanged { railFocused.value = it.hasFocus }
            .focusRequester(LocalTvRailFocus.current)
            .focusProperties {
                right = contentFocus
                onEnter = { if (pageChanging.value) cancelFocusChange() else currentItem.requestFocus() }
            }
            .focusGroup()
            .padding(start = TvRailInset + 8.dp, end = 8.dp, top = TvOverscanVertical + 6.dp, bottom = TvOverscanVertical + 6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp).wrapContentWidth(Alignment.Start, unbounded = true),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(32.dp).background(TvColors.Wine, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_logo), contentDescription = "Sonovo", modifier = Modifier.size(20.dp))
            }
            Text(
                text = "sonovo",
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
                color = TvColors.Cream,
                maxLines = 1,
                modifier = Modifier.graphicsLayer { alpha = progress.value },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items.forEach { destination ->
                val active = destination.matches(currentRoute)
                TvRailItem(
                    active = active,
                    onClick = { onSelect(destination) },
                    modifier = if (destination == current) Modifier.focusRequester(currentItem) else Modifier,
                ) {
                    Icon(destination.icon, contentDescription = destination.label, modifier = Modifier.padding(start = 13.dp).size(22.dp))
                    Text(
                        text = destination.label,
                        fontSize = 15.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer { alpha = progress.value },
                    )
                }
            }
        }
        TvRailItem(active = false, onClick = onOpenPlayer, height = 50.dp) {
            val track = chrome.current
            TvArtwork(track?.artworkUrl, Modifier.padding(start = 5.dp).size(38.dp), decodeSizePx = 96, shape = RoundedCornerShape(6.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp).graphicsLayer { alpha = progress.value }) {
                Text(track?.title ?: "Now playing", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track?.artist ?: "Nothing yet", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Focus bounds stay icon-wide while the row draws at full width: overlapping the page with a wide
 * focus target would make D-pad Left skip the rail from narrow controls near the page's left edge.
 */
@Composable
private fun TvRailItem(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val rowWidth = TvRailExpandedWidth - TvRailInset - 16.dp
    Box(
        modifier
            .size(TvRailCollapsedWidth - TvRailInset - 16.dp, height)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .drawBehind {
                if (focused) {
                    drawRoundRect(TvColors.Cream, size = Size(rowWidth.toPx(), size.height), cornerRadius = CornerRadius(10.dp.toPx()))
                } else if (active) {
                    drawRect(TvColors.WineHi, topLeft = Offset(-8.dp.toPx(), 13.dp.toPx()), size = Size(3.dp.toPx(), size.height - 26.dp.toPx()))
                }
            },
    ) {
        CompositionLocalProvider(
            LocalContentColor provides when {
                focused -> TvColors.Obsidian
                active -> TvColors.Cream
                else -> TvColors.Muted
            },
        ) {
            Row(
                Modifier.fillMaxHeight().wrapContentWidth(Alignment.Start, unbounded = true).width(rowWidth),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                content = content,
            )
        }
    }
}
