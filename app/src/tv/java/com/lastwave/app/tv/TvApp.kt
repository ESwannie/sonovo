package com.lastwave.app.tv

import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    val bridge: AppRouteNavBridge = hiltViewModel()
    val pendingRoute by bridge.routeNavigator.pendingRoute.collectAsStateWithLifecycle()
    val artists: ArtistAlbumNavBridge = hiltViewModel()
    val genres: GenreExplorerNavBridge = hiltViewModel()
    val genre by genres.pendingGenre.collectAsStateWithLifecycle()
    val mixes: MixLauncherNavBridge = hiltViewModel()
    val seed by mixes.mixLauncher.pendingSeed.collectAsStateWithLifecycle()
    val navigate: (String) -> Unit = { target -> nav.navigate(target) { launchSingleTop = true } }

    LaunchedEffect(pendingRoute, route) {
        if (pendingRoute != null && route != null && route != Screen.Splash.route && route != Screen.Login.route) {
            navigate(pendingRoute!!)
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
    val railItems = remember {
        listOf(
            TvRailDestination("Search", Screen.Search.createRoute(), Icons.Rounded.Search) { it?.startsWith("search") == true },
            TvRailDestination("Home", Screen.MainShell.route, Icons.Rounded.Home) { it == Screen.MainShell.route },
            TvRailDestination("Library", Screen.Playlist.route, Icons.Rounded.LibraryMusic) { it == Screen.Playlist.route },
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
    ) {
        TvTheme {
            TvAmbientArtworkEffect(ambientState.overrideArtworkUrl ?: chrome.current?.artworkUrl)
            TvAmbientBackdrop {
                Row(Modifier.fillMaxSize()) {
                    if (!fullBleed) {
                        TvCollapsibleRail(
                            items = railItems,
                            currentRoute = route,
                            currentTrack = chrome.current,
                            isPlaying = chrome.isPlaying,
                            onSelectRoute = { target ->
                                nav.navigate(target) {
                                    popUpTo(Screen.MainShell.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onOpenPlayer = { navigate("tv_player") },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(
                                if (fullBleed) Modifier
                                else Modifier.padding(start = 20.dp, end = 36.dp, top = 20.dp, bottom = 20.dp),
                            ),
                    ) {
                        TvNavHost(nav)
                    }
                }
                addTrack?.let { track -> TvAddToPlaylistDialog(track, { addTrack = null }, player) }
                playbackNotice?.let { message ->
                    Box(Modifier.fillMaxSize().padding(36.dp), contentAlignment = Alignment.BottomCenter) {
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

@Composable
private fun TvCollapsibleRail(
    items: List<TvRailDestination>,
    currentRoute: String?,
    currentTrack: PlayableTrack?,
    isPlaying: Boolean,
    onSelectRoute: (String) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    var railFocused by remember { mutableStateOf(false) }
    val railWidth by animateDpAsState(
        targetValue = if (railFocused) 224.dp else 72.dp,
        animationSpec = tween(durationMillis = 220),
        label = "tvRailWidth",
    )
    val railFocus = remember { FocusRequester() }
    Surface(
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
            .onFocusChanged { railFocused = it.hasFocus }
            .focusRequester(railFocus)
            .focusRestorer()
            .focusGroup(),
        color = if (railFocused) TvColors.RailExpandedBg else TvColors.RailCollapsedBg,
        border = BorderStroke(1.dp, TvColors.Hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top Sonovo clef mark + wordmark
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TvColors.Wine),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_logo),
                        contentDescription = "Sonovo",
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (railFocused) {
                    Text(
                        text = "sonovo",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp,
                        color = TvColors.Cream,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }
            }

            // Center navigation icons
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items.forEach { destination ->
                    TvRailNavItem(
                        destination = destination,
                        active = destination.matches(currentRoute),
                        expanded = railFocused,
                        onClick = { onSelectRoute(destination.route) },
                    )
                }
            }

            // Bottom pinned live Mini-Player Capsule
            TvRailMiniPlayerCapsule(
                track = currentTrack,
                isPlaying = isPlaying,
                expanded = railFocused,
                onClick = onOpenPlayer,
            )
        }
    }
}

@Composable
private fun TvRailNavItem(
    destination: TvRailDestination,
    active: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, tween(130), label = "railItemScale")
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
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
        Box(Modifier.fillMaxSize()) {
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
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = destination.icon,
                    contentDescription = destination.label,
                    modifier = Modifier.size(22.dp),
                )
                if (expanded) {
                    Text(
                        text = destination.label,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
    expanded: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, tween(130), label = "miniScale")
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (focused) TvColors.SurfaceCardFocused else TvColors.SurfaceCard,
        contentColor = TvColors.Cream,
        border = BorderStroke(2.dp, if (focused) TvColors.Cream else TvColors.Hairline),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                if (track != null) {
                    TvArtwork(track.artworkUrl, Modifier.fillMaxSize())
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
            if (expanded) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = track?.title ?: "Now Playing",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = TvColors.Cream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track?.artist ?: "Open full-screen stage",
                        fontSize = 11.5.sp,
                        color = TvColors.Soft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
