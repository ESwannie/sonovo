package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.automix.api.DeckBlendTelemetry
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.PlayerViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private enum class TvPlayerStageMode(val label: String) {
    LYRICS("Lyrics"),
    QUEUE("Up Next"),
    CINEMA("Cinema"),
}

@Composable
fun TvNowPlayingScreen(
    onNavigate: (String) -> Unit,
    viewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel(),
) {
    val stableState = remember(viewModel) {
        viewModel.fullPlayerState.map { it.copy(deckBlendTelemetry = DeckBlendTelemetry.IDLE) }.distinctUntilChanged()
    }
    val state by stableState.collectAsStateWithLifecycle(initialValue = viewModel.fullPlayerState.value)
    val extras: TvPlayerViewModel = hiltViewModel()
    val preferences by viewModel.settings.collectAsStateWithLifecycle()
    val keys by extras.likedKeys.collectAsStateWithLifecycle()
    val autoEqEnabled by viewModel.player.isAutoEqEnabled.collectAsStateWithLifecycle()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val ambient = LocalTvAmbientState.current

    var modeName by rememberSaveable { mutableStateOf(TvPlayerStageMode.LYRICS.name) }
    val mode = remember(modeName) { TvPlayerStageMode.entries.firstOrNull { it.name == modeName } ?: TvPlayerStageMode.LYRICS }
    var drawerOpen by remember { mutableStateOf(false) }
    var playlist by remember { mutableStateOf<PlayableTrack?>(null) }
    var options by remember { mutableStateOf<PlayableTrack?>(null) }
    var output by remember { mutableStateOf<String?>(null) }
    var video by remember { mutableStateOf<PlayableTrack?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val playPauseFocus = remember { FocusRequester() }
    val message by extras.message.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) { viewModel.toastMessage.collect { notice = it } }
    LaunchedEffect(state.current?.artworkUrl) {
        ambient.overrideArtworkUrl = state.current?.artworkUrl
    }
    DisposableEffect(ambient) {
        onDispose { ambient.overrideArtworkUrl = null }
    }
    LaunchedEffect(state.current != null) {
        if (state.current != null) {
            withFrameNanos { }
            runCatching { playPauseFocus.requestFocus() }
        }
    }
    BackHandler(drawerOpen) { drawerOpen = false }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = TvOverscanHorizontal, vertical = TvOverscanVertical),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Top Cinema Bar: clean borderless stage tabs with subtle side actions (no pills-inside-a-pill clutter)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TvTopBarAction(
                label = "Back",
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                onClick = { backDispatcher?.onBackPressed() ?: onNavigate(Screen.MainShell.route) },
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvPlayerStageMode.entries.forEach { candidate ->
                    TvStageTab(
                        label = candidate.label,
                        selected = mode == candidate,
                        onClick = { modeName = candidate.name },
                    )
                }
            }

            TvTopBarAction(
                label = "Audio",
                icon = Icons.Rounded.Tune,
                onClick = { drawerOpen = true },
            )
        }

        val track = state.current
        if (track == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text("Nothing Playing", style = MaterialTheme.typography.headlineMedium, color = TvColors.Cream)
                    Text(
                        "Choose music from Home, Library, or Search to start listening.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TvColors.Soft,
                    )
                    TvPillButton("Browse Home", { onNavigate(Screen.MainShell.route) }, style = TvPillStyle.Primary)
                }
            }
        } else {
            val liked = extras.isLiked(track, keys)
            val codecLine = remember(state.audioCodec, state.bitrateKbps, state.samplingRateKHz) {
                listOfNotNull(
                    state.audioCodec?.uppercase(),
                    state.bitrateKbps?.let { "$it kbps" },
                    state.samplingRateKHz?.let { "$it kHz" },
                ).joinToString(" · ")
            }
            if (mode == TvPlayerStageMode.CINEMA) {
                // Widescreen Cinema stage keeps large artwork alongside controls centered inside the 16:9 frame.
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 780.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(42.dp),
                    ) {
                        TvPlayerArtFrame(track, size = 264.dp)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.displaySmall,
                                    color = TvColors.Cream,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = listOfNotNull(track.artist, track.album?.takeIf(String::isNotBlank)).joinToString(" · "),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TvColors.Soft,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TvPlayerBadgesRow(
                                isBuffering = state.isBuffering,
                                sourceLabel = state.sourceLabel,
                                codecLine = codecLine,
                                autoEqEnabled = autoEqEnabled,
                                centered = false,
                            )
                            TvPlayerProgress(viewModel.player)
                            TvPlayerTransportRow(
                                isPlaying = state.isPlaying,
                                liked = liked,
                                shuffleEnabled = state.shuffleEnabled,
                                repeatMode = state.repeatMode,
                                playPauseFocus = playPauseFocus,
                                onLike = { viewModel.toggleLiked(track) },
                                onShuffle = viewModel.player::toggleShuffle,
                                onPrevious = viewModel.player::previous,
                                onPlayPause = viewModel.player::togglePlayPause,
                                onNext = viewModel.player::next,
                                onRepeat = viewModel.player::cycleRepeatMode,
                            )
                        }
                    }
                }
            } else {
                // Center-balanced 2-column stage: generous inset from both TV edges with centered artwork & track info
                // so the left column sits comfortably inside the frame alongside synced lyrics / Up Next.
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 840.dp)
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Left Stage: centered artwork + info + controls sized within 448dp 1080p height.
                        Column(
                            modifier = Modifier.width(356.dp).fillMaxHeight(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TvPlayerArtFrame(track, size = 196.dp)
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = TvColors.Cream,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = listOfNotNull(track.artist, track.album?.takeIf(String::isNotBlank)).joinToString(" · "),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = TvColors.Soft,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TvPlayerBadgesRow(
                                    isBuffering = state.isBuffering,
                                    sourceLabel = state.sourceLabel,
                                    codecLine = codecLine,
                                    autoEqEnabled = autoEqEnabled,
                                    centered = true,
                                )
                                TvPlayerProgress(viewModel.player)
                                TvPlayerTransportRow(
                                    isPlaying = state.isPlaying,
                                    liked = liked,
                                    shuffleEnabled = state.shuffleEnabled,
                                    repeatMode = state.repeatMode,
                                    playPauseFocus = playPauseFocus,
                                    onLike = { viewModel.toggleLiked(track) },
                                    onShuffle = viewModel.player::toggleShuffle,
                                    onPrevious = viewModel.player::previous,
                                    onPlayPause = viewModel.player::togglePlayPause,
                                    onNext = viewModel.player::next,
                                    onRepeat = viewModel.player::cycleRepeatMode,
                                )
                            }
                        }

                        // Right Stage: Giant Synced Lyrics or Up Next Queue
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            when (mode) {
                                TvPlayerStageMode.LYRICS -> TvPlayerLyrics(viewModel, Modifier.fillMaxSize())
                                TvPlayerStageMode.QUEUE -> TvPlayerQueue(state, viewModel.player, Modifier.fillMaxSize())
                                TvPlayerStageMode.CINEMA -> Unit
                            }
                        }
                    }
                }
            }
        }

        val banner = state.error ?: notice ?: message
        if (!banner.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = TvColors.Surface1.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, TvColors.Hairline),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(banner, style = MaterialTheme.typography.bodyMedium, color = TvColors.Soft, modifier = Modifier.weight(1f))
                    if (state.error != null) {
                        TvPillButton("Retry", viewModel.player::resume, style = TvPillStyle.Primary)
                    }
                }
            }
        }
    }

    if (drawerOpen) {
        val track = state.current
        TvSlideOverDrawer(title = "Audio & More", onDismiss = { drawerOpen = false }) {
            item(key = "speed") {
                TvSettingRow(
                    title = "Playback speed",
                    subtitle = "Cycle speed preset",
                    value = "${state.speed}×",
                    onClick = {
                        val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
                        viewModel.player.setSpeed(speeds.firstOrNull { it > state.speed } ?: speeds.first())
                    },
                )
            }
            item(key = "pitch") {
                TvSettingRow(
                    title = "Playback pitch",
                    subtitle = "Adjust tonal pitch",
                    value = "${String.format(java.util.Locale.US, "%.1f", state.pitch)}×",
                    onClick = {
                        viewModel.player.setPitch(if (state.pitch >= 1.5f) 0.5f else (state.pitch + 0.1f).coerceAtMost(1.5f))
                    },
                )
            }
            item(key = "reset_params") {
                TvSettingRow(
                    title = "Reset speed & pitch",
                    subtitle = "Restore 1.0× playback",
                    onClick = viewModel.player::resetPlaybackParameters,
                )
            }
            item(key = "seek_step") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvPillButton("−10s", { seekRelative(viewModel.player, -10_000L) }, Modifier.weight(1f))
                    TvPillButton("+10s", { seekRelative(viewModel.player, 10_000L) }, Modifier.weight(1f))
                }
            }
            item(key = "sleep") {
                TvSettingRow(
                    title = "Sleep timer",
                    subtitle = "Cycle timer preset",
                    value = state.sleepTimerRemainingMs?.let { tvTime(it) } ?: "Off",
                    onClick = viewModel.player::cycleSleepTimer,
                )
            }
            if (state.sleepTimerRemainingMs != null) {
                item(key = "sleep_cancel") {
                    TvSettingRow(
                        title = "Cancel sleep timer",
                        onClick = { viewModel.player.setSleepTimerMinutes(0) },
                    )
                }
            }
            item(key = "volume") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvPillButton("Vol −", { viewModel.player.setAppVolume(state.appVolume - 0.1f) }, Modifier.weight(1f))
                    Text(
                        text = "${(state.appVolume * 100).toInt()}%",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = TvColors.Cream,
                    )
                    TvPillButton("Vol +", { viewModel.player.setAppVolume(state.appVolume + 0.1f) }, Modifier.weight(1f))
                }
            }
            item(key = "audio_settings") {
                TvSettingRow(
                    title = "AutoEQ & Audio Settings",
                    subtitle = "Parametric EQ, clarity, and headphone profiles",
                    value = if (autoEqEnabled) "AutoEQ On" else "Open",
                    onClick = { drawerOpen = false; onNavigate("tv_audio_settings") },
                )
            }
            item(key = "automix") {
                TvSettingRow(
                    title = "Automix",
                    subtitle = "Seamless DJ-style transitions",
                    value = "Open",
                    onClick = { drawerOpen = false; onNavigate("tv_automix") },
                )
            }
            item(key = "jam") {
                TvSettingRow(
                    title = "Listen Together (Jam)",
                    subtitle = "Sync playback with friends",
                    value = "Open",
                    onClick = { drawerOpen = false; onNavigate(Screen.Jam.createRoute()) },
                )
            }
            if (track != null) {
                item(key = "add_playlist") {
                    TvSettingRow(
                        title = "Add to playlist",
                        onClick = { drawerOpen = false; playlist = track },
                    )
                }
                item(key = "more_track_actions") {
                    TvSettingRow(
                        title = "More track actions",
                        subtitle = "Artist, album, download, metadata, share",
                        onClick = { drawerOpen = false; options = track },
                    )
                }
                if (preferences.musicVideoEnabled) {
                    item(key = "music_video") {
                        TvSettingRow(
                            title = "Music video",
                            onClick = { drawerOpen = false; video = track },
                        )
                    }
                }
            }
            item(key = "cast") {
                TvSettingRow(
                    title = "Cast & Output",
                    onClick = { drawerOpen = false; output = "cast" },
                )
            }
        }
    }

    playlist?.let { track -> TvAddToPlaylistDialog(track, { playlist = null }, viewModel) }
    options?.let { track -> TvTrackActions(track, { options = null }, viewModel) }
    if (output == "cast") TvPlayerCastDialog(viewModel.player, { output = null })
    video?.let { track -> TvPlayerVideoDialog(track, viewModel.player, { video = null }) }
}

@Composable
private fun TvStageTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = CircleShape
    Surface(
        modifier = Modifier
            .height(40.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (focused) TvColors.Cream else Color.Transparent,
        contentColor = when {
            focused -> TvColors.Obsidian
            selected -> TvColors.Cream
            else -> TvColors.Soft
        },
        border = if (focused) BorderStroke(2.dp, Color.White) else null,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = if (selected || focused) FontWeight.ExtraBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(2.5.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            selected && !focused -> TvColors.WineHi
                            selected && focused -> TvColors.Wine
                            else -> Color.Transparent
                        },
                    ),
            )
        }
    }
}

@Composable
private fun TvTopBarAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = CircleShape
    Surface(
        modifier = Modifier
            .height(40.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (focused) TvColors.Cream else Color.White.copy(alpha = 0.06f),
        contentColor = if (focused) TvColors.Obsidian else TvColors.Cream,
        border = if (focused) BorderStroke(2.dp, Color.White) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun TvPlayerArtFrame(track: PlayableTrack, size: androidx.compose.ui.unit.Dp) {
    Surface(
        modifier = Modifier.size(size),
        shape = RoundedCornerShape(20.dp),
        color = TvColors.Surface2,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
    ) {
        ArtworkImage(
            name = track.title,
            artist = track.artist,
            embeddedUrl = track.artworkUrl,
            fallbackIcon = Icons.Rounded.MusicNote,
            decodeSizePx = 420,
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)),
        )
    }
}

@Composable
private fun TvPlayerBadgesRow(
    isBuffering: Boolean,
    sourceLabel: String,
    codecLine: String,
    autoEqEnabled: Boolean,
    centered: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (centered) Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val primaryBadge = when {
            isBuffering -> "BUFFERING…"
            codecLine.isNotBlank() -> codecLine
            sourceLabel.isNotBlank() -> sourceLabel.uppercase()
            else -> null
        }
        if (!primaryBadge.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = TvColors.SurfaceTranslucent,
                border = BorderStroke(1.dp, TvColors.Hairline),
            ) {
                Text(
                    text = primaryBadge,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = TvColors.Cream,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
        if (autoEqEnabled) {
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = TvColors.WineSoft,
                border = BorderStroke(1.dp, TvColors.WineBorder),
            ) {
                Text(
                    text = "AUTOEQ",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = TvColors.WineText,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun TvPlayerTransportRow(
    isPlaying: Boolean,
    liked: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    playPauseFocus: FocusRequester,
    onLike: () -> Unit,
    onShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onRepeat: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TvIconCircleButton(
            icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = if (liked) "Unlike" else "Like",
            onClick = onLike,
            size = 42.dp,
            active = liked,
        )
        TvIconCircleButton(
            icon = Icons.Rounded.Shuffle,
            contentDescription = "Shuffle",
            onClick = onShuffle,
            size = 42.dp,
            active = shuffleEnabled,
        )
        TvIconCircleButton(
            icon = Icons.Rounded.SkipPrevious,
            contentDescription = "Previous",
            onClick = onPrevious,
            size = 44.dp,
        )
        TvIconCircleButton(
            icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            onClick = onPlayPause,
            size = 54.dp,
            primary = true,
            modifier = Modifier.focusRequester(playPauseFocus),
        )
        TvIconCircleButton(
            icon = Icons.Rounded.SkipNext,
            contentDescription = "Next",
            onClick = onNext,
            size = 44.dp,
        )
        TvIconCircleButton(
            icon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            contentDescription = "Repeat: ${repeatLabel(repeatMode)}",
            onClick = onRepeat,
            size = 42.dp,
            active = repeatMode != Player.REPEAT_MODE_OFF,
        )
    }
}

@Composable
private fun TvPlayerProgress(player: MusicPlayer) {
    val progress by player.progressState.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<Float?>(null) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        if (progress.durationMs > 0L) {
            Slider(
                value = pending ?: (progress.positionMs.toFloat() / progress.durationMs).coerceIn(0f, 1f),
                onValueChange = { pending = it },
                onValueChangeFinished = {
                    pending?.let { player.seekTo((it * progress.durationMs).toLong()) }
                    pending = null
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = TvColors.Cream,
                    inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .onPreviewKeyEvent { event ->
                        // Sliders otherwise consume every arrow, trapping remote focus on the seekbar.
                        val direction = when (event.key) {
                            Key.DirectionUp -> FocusDirection.Up
                            Key.DirectionDown -> FocusDirection.Down
                            else -> null
                        }
                        if (direction == null) false else {
                            if (event.type == KeyEventType.KeyDown) focus.moveFocus(direction)
                            true
                        }
                    }
                    .onFocusChanged { focused = it.hasFocus }
                    .border(2.dp, if (focused) TvColors.Cream else Color.Transparent, RoundedCornerShape(12.dp))
                    .padding(horizontal = 6.dp)
                    .semantics { contentDescription = "Seek playback" },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tvTime(progress.positionMs),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = TvColors.Soft,
            )
            Text(
                text = tvTime(progress.durationMs),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = TvColors.Soft,
            )
        }
    }
}

internal fun seekRelative(player: MusicPlayer, offsetMs: Long) {
    val progress = player.progressState.value
    val position = (progress.positionMs + offsetMs).coerceAtLeast(0L)
    player.seekTo(if (progress.durationMs > 0) position.coerceAtMost(progress.durationMs) else position)
}

internal fun tvTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1_000L
    return if (seconds >= 3_600L) "%d:%02d:%02d".format(seconds / 3_600L, seconds / 60L % 60L, seconds % 60L)
    else "%d:%02d".format(seconds / 60L, seconds % 60L)
}

private fun repeatLabel(mode: Int) = when (mode) {
    Player.REPEAT_MODE_ONE -> "One"
    Player.REPEAT_MODE_ALL -> "All"
    else -> "Off"
}
