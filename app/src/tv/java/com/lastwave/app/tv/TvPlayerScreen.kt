package com.lastwave.app.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.lastwave.app.data.canvas.CanvasArtwork
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.automix.api.DeckBlendTelemetry
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.CanvasArtworkPlayer
import com.lastwave.app.ui.player.PlayerViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private enum class TvPlayerStageMode(val label: String) {
    LYRICS("Lyrics"),
    QUEUE("Up next"),
    ARTWORK("Artwork"),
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

    var modeName by rememberSaveable { mutableStateOf(TvPlayerStageMode.LYRICS.name) }
    val mode = remember(modeName) { TvPlayerStageMode.entries.firstOrNull { it.name == modeName } ?: TvPlayerStageMode.LYRICS }
    var drawerOpen by remember { mutableStateOf(false) }
    var castOpen by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf<PlayableTrack?>(null) }
    var video by remember { mutableStateOf<PlayableTrack?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val playPauseFocus = remember { FocusRequester() }
    val message by extras.message.collectAsStateWithLifecycle()
    val track = state.current
    val canvas by viewModel.canvasState.collectAsStateWithLifecycle()
    // A TV box has few video decoders, so the cover gives its one up while a music video plays.
    val movingCover = canvas.takeIf { video == null }

    LaunchedEffect(viewModel) { viewModel.toastMessage.collect { notice = it } }
    LaunchedEffect(track != null) {
        if (track != null) {
            withFrameNanos { }
            runCatching { playPauseFocus.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(rememberTvArtworkTint(track?.artworkUrl))
            .padding(horizontal = 48.dp, vertical = TvOverscanVertical + 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TvChipBar(TvPlayerStageMode.entries, mode, { modeName = it.name }, { it.label }, Modifier.offset(x = (-14).dp).weight(1f))
            TvIconCircleButton(Icons.Rounded.Cast, "Cast audio", { castOpen = true })
            TvIconCircleButton(Icons.Rounded.MoreHoriz, "Audio and more", { drawerOpen = true })
        }

        if (track == null) {
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            ) {
                Text("Nothing playing", style = MaterialTheme.typography.headlineMedium, color = TvColors.Cream)
                Text("Pick something from Home, Library or Search.", style = MaterialTheme.typography.bodyLarge, color = TvColors.Soft)
                TvPillButton("Go to Home", { onNavigate(Screen.MainShell.route) }, style = TvPillStyle.Primary)
            }
        } else {
            val controls: @Composable () -> Unit = {
                TvPlayerControls(track, state, extras.isLiked(track, keys), viewModel, playPauseFocus)
            }
            if (mode == TvPlayerStageMode.ARTWORK) {
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(56.dp),
                ) {
                    TvPlayerArt(track, 380.dp, movingCover, state.isPlaying)
                    Box(Modifier.weight(1f)) { controls() }
                }
            } else {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                    Column(Modifier.width(318.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        TvPlayerArt(track, 236.dp, movingCover, state.isPlaying)
                        controls()
                    }
                    if (mode == TvPlayerStageMode.LYRICS) TvPlayerLyrics(viewModel, Modifier.weight(1f).fillMaxHeight())
                    else TvPlayerQueue(state, viewModel.player, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        val banner = state.error ?: notice ?: message
        if (!banner.isNullOrBlank()) TvMessage(banner, if (state.error != null) viewModel.player::resume else null)
    }

    if (drawerOpen) TvSlideOverDrawer("Audio and more", { drawerOpen = false }) {
        item(key = "speed") {
            TvStepperRow(
                label = "Speed",
                valueText = "${state.speed}×",
                onDecrease = { viewModel.player.setSpeed(state.speed - 0.25f) },
                onIncrease = { viewModel.player.setSpeed(state.speed + 0.25f) },
                canDecrease = state.speed > 0.5f,
                canIncrease = state.speed < 2f,
            )
        }
        item(key = "pitch") {
            TvStepperRow(
                label = "Pitch",
                valueText = String.format(java.util.Locale.US, "%.1f×", state.pitch),
                onDecrease = { viewModel.player.setPitch(state.pitch - 0.1f) },
                onIncrease = { viewModel.player.setPitch(state.pitch + 0.1f) },
                canDecrease = state.pitch > 0.55f,
                canIncrease = state.pitch < 1.45f,
            )
        }
        item(key = "volume") {
            TvStepperRow(
                label = "Volume",
                valueText = "${(state.appVolume * 100).roundToInt()}%",
                onDecrease = { viewModel.player.setAppVolume(state.appVolume - 0.1f) },
                onIncrease = { viewModel.player.setAppVolume(state.appVolume + 0.1f) },
            )
        }
        item(key = "sleep") {
            TvSettingRow("Sleep timer", viewModel.player::cycleSleepTimer, value = state.sleepTimerRemainingMs?.let(::tvTime) ?: "Off")
        }
        item(key = "equaliser") {
            TvSettingRow("Equaliser", { drawerOpen = false; onNavigate("tv_audio_settings") }, value = if (autoEqEnabled) "AutoEQ on" else null)
        }
        item(key = "automix") { TvSettingRow("Automix", { drawerOpen = false; onNavigate("tv_automix") }) }
        item(key = "jam") { TvSettingRow("Listen together", { drawerOpen = false; onNavigate(Screen.Jam.createRoute()) }) }
        if (track != null) {
            if (preferences.musicVideoEnabled) item(key = "video") {
                TvSettingRow("Music video", { drawerOpen = false; video = track })
            }
            item(key = "options") { TvSettingRow("Song options", { drawerOpen = false; options = track }) }
        }
    }
    options?.let { TvTrackActions(it, { options = null }, viewModel) }
    if (castOpen) TvPlayerCastDialog(viewModel.player, { castOpen = false })
    video?.let { TvPlayerVideoDialog(it, viewModel.player, { video = null }) }
}

@Composable
private fun TvPlayerArt(track: PlayableTrack, size: Dp, canvas: CanvasArtwork?, playing: Boolean) {
    Box(Modifier.size(size).clip(TvShape)) {
        ArtworkImage(
            name = track.title,
            artist = track.artist,
            embeddedUrl = track.artworkUrl,
            fallbackIcon = Icons.Rounded.MusicNote,
            decodeSizePx = 544,
            modifier = Modifier.fillMaxSize(),
        )
        // The still cover stays underneath, so a slow or broken video never leaves a gap.
        if (canvas != null) CanvasArtworkPlayer(canvas, playing, Modifier.fillMaxSize(), maxVideoEdge = 720)
    }
}

/** Title, artist, progress and transport: the same block in every player view. */
@Composable
private fun TvPlayerControls(track: PlayableTrack, state: MusicPlayerState, liked: Boolean, viewModel: PlayerViewModel, playPauseFocus: FocusRequester) {
    val player = viewModel.player
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(track.title, style = MaterialTheme.typography.headlineSmall, color = TvColors.Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = MaterialTheme.typography.bodyLarge, color = TvColors.Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TvPlayerProgress(player, state.isBuffering)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            TvIconCircleButton(
                icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (liked) "Unlike" else "Like",
                onClick = { viewModel.toggleLiked(track) },
                active = liked,
            )
            TvIconCircleButton(Icons.Rounded.Shuffle, "Shuffle", player::toggleShuffle, active = state.shuffleEnabled)
            TvIconCircleButton(Icons.Rounded.SkipPrevious, "Previous", player::previous)
            TvIconCircleButton(
                icon = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                onClick = player::togglePlayPause,
                modifier = Modifier.focusRequester(playPauseFocus),
                size = 54.dp,
                primary = true,
            )
            TvIconCircleButton(Icons.Rounded.SkipNext, "Next", player::next)
            TvIconCircleButton(
                icon = if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = "Repeat: ${repeatLabel(state.repeatMode)}",
                onClick = player::cycleRepeatMode,
                active = state.repeatMode != Player.REPEAT_MODE_OFF,
            )
        }
    }
}

/** Left and right move ten seconds at a time; the jump lands when the key is released, so holding it scrubs. */
@Composable
private fun TvPlayerProgress(player: MusicPlayer, buffering: Boolean) {
    // The player ticks every 60 ms; once a second is all a TV clock and a 4 dp bar can show.
    val perSecond = remember(player) { player.progressState.map { it.copy(positionMs = it.positionMs / 1_000L * 1_000L) }.distinctUntilChanged() }
    val progress by perSecond.collectAsStateWithLifecycle(initialValue = player.progressState.value)
    var pending by remember { mutableStateOf<Long?>(null) }
    var focused by remember { mutableStateOf(false) }
    val position = pending ?: progress.positionMs
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(20.dp)
                .onFocusChanged { focused = it.isFocused; if (!it.isFocused) pending = null }
                .onKeyEvent { event ->
                    val step = when (event.key) {
                        Key.DirectionLeft -> -10_000L
                        Key.DirectionRight -> 10_000L
                        else -> return@onKeyEvent false
                    }
                    if (progress.durationMs <= 0L) return@onKeyEvent false
                    if (event.type == KeyEventType.KeyDown) pending = (position + step).coerceIn(0L, progress.durationMs)
                    else pending?.let { player.seekTo(it); pending = null }
                    true
                }
                .focusable()
                .semantics { contentDescription = "Seek playback" }
                .drawBehind {
                    val thickness = (if (focused) 8.dp else 4.dp).toPx()
                    val top = (size.height - thickness) / 2
                    val played = if (progress.durationMs > 0L) size.width * (position.toFloat() / progress.durationMs).coerceIn(0f, 1f) else 0f
                    val corner = CornerRadius(thickness / 2)
                    drawRoundRect(TvColors.Cream.copy(alpha = 0.22f), Offset(0f, top), Size(size.width, thickness), corner)
                    drawRoundRect(TvColors.Cream, Offset(0f, top), Size(played, thickness), corner)
                    if (focused) drawCircle(TvColors.Cream, 9.dp.toPx(), Offset(played, size.height / 2))
                },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(tvTime(position), style = MaterialTheme.typography.bodyMedium, color = TvColors.Soft)
            if (buffering) Text("Loading…", style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted)
            Text(tvTime(progress.durationMs), style = MaterialTheme.typography.bodyMedium, color = TvColors.Soft)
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
