@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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

internal val LocalTvRailFocused = staticCompositionLocalOf { false }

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
    val chrome by player.chromeState.collectAsStateWithLifecycle()
    val artwork: ArtworkViewModel = hiltViewModel()
    val cellular by artwork.isCellular.collectAsStateWithLifecycle()
    val ambientState = remember { TvAmbientState() }
    var addTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    var playbackNotice by remember { mutableStateOf<String?>(null) }
    var railFocused by remember { mutableStateOf(false) }
    var focusContentSignal by remember { mutableIntStateOf(0) }
    val contentFocus = remember { FocusRequester() }
    val railFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val bridge: AppRouteNavBridge = hiltViewModel()
    val pendingRoute by bridge.routeNavigator.pendingRoute.collectAsStateWithLifecycle()
    val artists: ArtistAlbumNavBridge = hiltViewModel()
    val genres: GenreExplorerNavBridge = hiltViewModel()
    val genre by genres.pendingGenre.collectAsStateWithLifecycle()
    val mixes: MixLauncherNavBridge = hiltViewModel()
    val seed by mixes.mixLauncher.pendingSeed.collectAsStateWithLifecycle()
    val navigate: (String) -> Unit = { target -> nav.navigate(target) { launchSingleTop = true } }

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

    val fullBleed = route == null || route == Screen.Splash.route || route == Screen.Login.route || route == "tv_player"
    LaunchedEffect(fullBleed) {
        if (fullBleed) railFocused = false
    }
    LaunchedEffect(focusContentSignal) {
        if (focusContentSignal > 0 && !fullBleed) {
            // Wait briefly for the new destination's first focusable item to lay out, then collapse the rail.
            delay(32L)
            runCatching { contentFocus.requestFocus() }
            withFrameNanos { }
            if (railFocused) {
                focusManager.moveFocus(FocusDirection.Right)
            }
        }
    }
    BackHandler(enabled = railFocused && !fullBleed) {
        runCatching { contentFocus.requestFocus() }
    }

    val railItems = remember {
        listOf(
            TvRailDestination("Search", Screen.Search.createRoute(), Icons.Rounded.Search) { it?.startsWith("search") == true },
            TvRailDestination("Home", Screen.MainShell.route, Icons.Rounded.Home) { it == Screen.MainShell.route },
            TvRailDestination("Library", Screen.Playlist.route, Icons.Rounded.LibraryMusic) { it == Screen.Playlist.route },
            TvRailDestination("SoundCloud", Screen.SoundCloud.route, Icons.Rounded.Cloud) { it == Screen.SoundCloud.route || it == Screen.SoundCloudLogin.route },
            TvRailDestination("Explore", "tv_explore", Icons.Rounded.Explore) { it == "tv_explore" },
            TvRailDestination("Settings", Screen.Settings.route, Icons.Rounded.Settings) { it == Screen.Settings.route },
        )
    }

    CompositionLocalProvider(
        LocalMusicPlayer provides player.player,
        LocalTvPlayerViewModel provides player,
        LocalAddToPlaylist provides { addTrack = it },
        LocalArtworkViewModel provides artwork,
        LocalArtworkCellular provides cellular,
        LocalLiquidGlass provides false,
        LocalTvAmbientState provides ambientState,
        LocalTvRailFocused provides railFocused,
    ) {
        TvTheme {
            TvAmbientArtworkEffect(ambientState.overrideArtworkUrl ?: chrome.current?.artworkUrl)
            TvAmbientBackdrop {
                val railExpandProgress by animateFloatAsState(
                    targetValue = if (!fullBleed && railFocused) 1f else 0f,
                    animationSpec = tween(durationMillis = 260, easing = TvRailEasing),
                    label = "tvRailExpandProgress",
                )
                val railWidth = lerp(TvRailCollapsedWidth, TvRailExpandedWidth, railExpandProgress)

                // Flex Row layout matching tv-redesign-mockup.html (.tv-app { display: flex }):
                // expanding the sidebar pushes and resizes the content area smoothly instead of covering it.
                Row(Modifier.fillMaxSize()) {
                    if (!fullBleed) {
                        TvCollapsibleRail(
                            items = railItems,
                            currentRoute = route,
                            currentTrack = chrome.current,
                            isPlaying = chrome.isPlaying,
                            expandProgress = railExpandProgress,
                            railWidth = railWidth,
                            railFocus = railFocus,
                            contentFocus = contentFocus,
                            onRailFocusChanged = { railFocused = it },
                            onSelectRoute = { target ->
                                // Always open the chosen top-level destination cleanly instead of restoring stale nested sub-screens.
                                nav.navigate(target) {
                                    popUpTo(Screen.MainShell.route) { inclusive = false }
                                    launchSingleTop = true
                                }
                                focusContentSignal++
                            },
                            onOpenPlayer = {
                                railFocused = false
                                navigate("tv_player")
                            },
                            modifier = Modifier.zIndex(2f),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (fullBleed) Modifier
                                    else Modifier.padding(
                                        start = TvRailContentGap,
                                        end = TvOverscanHorizontal,
                                        top = TvOverscanVertical,
                                        bottom = TvOverscanVertical,
                                    ),
                                )
                                .focusRequester(contentFocus)
                                .focusRestorer()
                                .focusGroup(),
                        ) {
                            TvNavHost(nav)
                        }

                        if (!fullBleed && railExpandProgress > 0.005f) {
                            // Subtle feathered shadow cast off the expanded rail's right edge onto the resized content.
                            Box(
                                Modifier
                                    .align(Alignment.CenterStart)
                                    .width(44.dp)
                                    .fillMaxHeight()
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Black.copy(alpha = 0.45f * railExpandProgress),
                                                Color.Transparent,
                                            ),
                                        ),
                                    ),
                            )
                        }
                    }
                }

                addTrack?.let { track -> TvAddToPlaylistDialog(track, { addTrack = null }, player) }
                playbackNotice?.let { message ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = TvOverscanHorizontal, vertical = TvOverscanVertical)
                            .zIndex(3f),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = TvColors.Cream,
                            contentColor = TvColors.Obsidian,
                            shadowElevation = 10.dp,
                        ) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private val TvRailEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

@Composable
private fun TvCollapsibleRail(
    items: List<TvRailDestination>,
    currentRoute: String?,
    currentTrack: PlayableTrack?,
    isPlaying: Boolean,
    expandProgress: Float,
    railWidth: androidx.compose.ui.unit.Dp,
    railFocus: FocusRequester,
    contentFocus: FocusRequester,
    onRailFocusChanged: (Boolean) -> Unit,
    onSelectRoute: (String) -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Track focus directly from each rail child so expanding/collapsing never depends on focusGroup bubbling.
    val focusedChildren = remember { mutableStateMapOf<String, Boolean>() }
    val handleChildFocus: (String, Boolean) -> Unit = { key, focused ->
        if (focused) {
            focusedChildren[key] = true
        } else {
            focusedChildren.remove(key)
        }
        onRailFocusChanged(focusedChildren.isNotEmpty())
    }
    DisposableEffect(Unit) {
        onDispose {
            focusedChildren.clear()
            onRailFocusChanged(false)
        }
    }

    // Labels start fading in once the rail starts gliding open and fade cleanly out as it closes.
    val labelAlpha = ((expandProgress - 0.12f) / 0.88f).coerceIn(0f, 1f)
    val railBrush = remember(expandProgress) {
        val leftAlpha = 0.92f + 0.04f * expandProgress
        val rightAlpha = 0.64f + 0.31f * expandProgress
        val base = Color(0xFF0D0D11)
        Brush.horizontalGradient(
            colors = listOf(
                TvColors.Obsidian.copy(alpha = leftAlpha),
                base.copy(alpha = rightAlpha),
            ),
        )
    }
    val dividerColor = Color.White.copy(alpha = 0.06f + 0.06f * expandProgress)

    Box(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .background(railBrush)
            .drawBehind {
                drawLine(
                    color = dividerColor,
                    start = Offset(size.width - 0.5f, 0f),
                    end = Offset(size.width - 0.5f, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .clipToBounds()
            .focusRequester(railFocus)
            .focusProperties { right = contentFocus }
            .focusRestorer()
            .focusGroup(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 12.dp, top = 22.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top Sonovo clef mark + gliding wordmark (icon stays rock-steady while wordmark fades/slides in)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(TvColors.Wine),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_logo),
                        contentDescription = "Sonovo",
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box(Modifier.weight(1f).clipToBounds()) {
                    Text(
                        text = "sonovo",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp,
                        color = TvColors.Cream,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier
                            .wrapContentWidth(Alignment.Start, unbounded = true)
                            .graphicsLayer {
                                alpha = labelAlpha
                                translationX = (1f - labelAlpha) * (-6.dp.toPx())
                            },
                    )
                }
            }

            // Center navigation items
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items.forEach { destination ->
                    TvRailNavItem(
                        destination = destination,
                        active = destination.matches(currentRoute),
                        labelAlpha = labelAlpha,
                        onFocusChanged = { handleChildFocus(destination.route, it) },
                        onClick = { onSelectRoute(destination.route) },
                    )
                }
            }

            // Bottom pinned live Mini-Player Capsule
            TvRailMiniPlayerCapsule(
                track = currentTrack,
                isPlaying = isPlaying,
                labelAlpha = labelAlpha,
                onFocusChanged = { handleChildFocus("mini_player", it) },
                onClick = onOpenPlayer,
            )
        }
    }
}

@Composable
private fun TvRailNavItem(
    destination: TvRailDestination,
    active: Boolean,
    labelAlpha: Float,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, tween(140, easing = TvRailEasing), label = "railItemScale")
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { state ->
                focused = state.isFocused
                onFocusChanged(state.isFocused)
            }
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = when {
            focused -> TvColors.Cream
            active -> TvColors.SurfaceTranslucent
            else -> Color.Transparent
        },
        contentColor = when {
            focused -> TvColors.Obsidian
            active -> TvColors.Cream
            else -> TvColors.Soft
        },
        border = if (focused) BorderStroke(2.dp, Color.White) else null,
    ) {
        Box(Modifier.fillMaxSize().clipToBounds()) {
            if (active && !focused) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 2.dp)
                        .width(3.dp)
                        .height(22.dp)
                        .clip(CircleShape)
                        .background(TvColors.WineHi),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 13.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = destination.icon,
                    contentDescription = destination.label,
                    modifier = Modifier.size(22.dp),
                )
                Box(Modifier.weight(1f).clipToBounds()) {
                    Text(
                        text = destination.label,
                        fontSize = 14.5.sp,
                        fontWeight = if (active || focused) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier
                            .wrapContentWidth(Alignment.Start, unbounded = true)
                            .graphicsLayer {
                                alpha = labelAlpha
                                translationX = (1f - labelAlpha) * (-6.dp.toPx())
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvRailMiniPlayerCapsule(
    track: PlayableTrack?,
    isPlaying: Boolean,
    labelAlpha: Float,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, tween(140, easing = TvRailEasing), label = "miniScale")
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { state ->
                focused = state.isFocused
                onFocusChanged(state.isFocused)
            }
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (focused) TvColors.SurfaceCardFocused else TvColors.SurfaceCard,
        contentColor = TvColors.Cream,
        border = BorderStroke(2.dp, if (focused) TvColors.Cream else TvColors.Hairline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .padding(start = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                if (track != null) {
                    TvArtwork(track.artworkUrl, Modifier.fillMaxSize(), decodeSizePx = 128)
                    if (isPlaying) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(3.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(TvColors.WineHi),
                        )
                    }
                } else {
                    Box(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(TvColors.Surface2),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.MusicNote, contentDescription = "Now Playing", tint = TvColors.Soft, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Box(Modifier.weight(1f).clipToBounds()) {
                Column(
                    modifier = Modifier
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .width(TvRailExpandedWidth - 88.dp)
                        .graphicsLayer {
                            alpha = labelAlpha
                            translationX = (1f - labelAlpha) * (-6.dp.toPx())
                        },
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = track?.title ?: "Now Playing",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TvColors.Cream,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track?.artist ?: "Open full-screen stage",
                        fontSize = 11.sp,
                        color = TvColors.Soft,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
