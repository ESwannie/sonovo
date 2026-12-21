package com.lastwave.app.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.local.LyricsProvider
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.VocalRole
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsStyle
import com.lastwave.app.ui.player.LyricsThemeSpec
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.player.activeLineIndex
import com.lastwave.app.ui.player.lyricsshare.LyricsSnapshot
import com.lastwave.app.ui.player.lyricsshare.TrackInfo
import com.lastwave.app.ui.player.lyricsshare.buildLyricsSnapshot
import com.lastwave.app.ui.player.rememberPlayerLyricsUiState
import com.lastwave.app.ui.player.toThemeSpec
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun TvPlayerLyrics(viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val trackFlow = remember(viewModel) { viewModel.chromeState.map { it.current }.distinctUntilChanged() }
    val track by trackFlow.collectAsStateWithLifecycle(initialValue = viewModel.chromeState.value.current)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val offset by viewModel.liveLyricsOffsetMs.collectAsStateWithLifecycle()
    val providerStatuses by viewModel.lyricsProviderStatuses.collectAsStateWithLifecycle()
    val trackKey = track?.let { it.videoId ?: it.playbackUrl ?: "${it.artist}|${it.title}" }.orEmpty()
    val ui = rememberPlayerLyricsUiState(trackKey, lyrics, settings.translationLanguage, settings.lyricsFontScale)
    var options by remember { mutableStateOf(false) }
    var sources by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf<LyricsSnapshot?>(null) }
    val theme = remember(settings.lyricsStyle) { settings.lyricsStyle.toThemeSpec() }
    var follow by rememberSaveable(trackKey) { mutableStateOf(true) }
    val list = rememberLazyListState()

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val sourceLabel = (lyrics as? LyricsUiState.Success)?.source?.uppercase()
            Text(
                text = sourceLabel ?: "",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
                color = TvColors.Muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!follow) {
                    TvFilterChip(label = "Follow line", selected = true, onClick = { follow = true })
                }
                TvFilterChip(label = "Lyrics options", selected = false, onClick = { options = true })
            }
        }

        when (val target = lyrics) {
            LyricsUiState.Idle -> TvLyricsStatusState(
                title = "Ready for lyrics",
                subtitle = "Play a song to view synced lyrics here.",
                modifier = Modifier.weight(1f),
            )
            LyricsUiState.Loading -> TvLyricsStatusState(
                title = "Finding lyrics…",
                subtitle = "Checking synced lyric sources",
                modifier = Modifier.weight(1f),
            )
            LyricsUiState.Empty -> TvLyricsStatusState(
                title = "No lyrics found",
                subtitle = "Try another source or retry below.",
                onRetry = viewModel::retryLyrics,
                modifier = Modifier.weight(1f),
            )
            is LyricsUiState.Error -> TvLyricsStatusState(
                title = target.message,
                subtitle = "Retry or switch lyrics provider in Lyrics options.",
                onRetry = viewModel::retryLyrics,
                modifier = Modifier.weight(1f),
            )
            is LyricsUiState.Success -> {
                if (target.isInstrumental) {
                    TvLyricsStatusState(
                        title = "Instrumental",
                        subtitle = "No sung vocals detected for this track.",
                        onRetry = viewModel::retryLyrics,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    val lines = remember(target) {
                        target.lines.ifEmpty {
                            target.plainLyrics.orEmpty().lineSequence().map { LyricLine(0L, text = it) }.toList()
                        }
                    }
                    val activeFlow = remember(lines, offset, target.isSynced) {
                        viewModel.progressState.map {
                            if (target.isSynced) activeLineIndex(lines, it.positionMs + offset) else -1
                        }.distinctUntilChanged()
                    }
                    val active by activeFlow.collectAsStateWithLifecycle(initialValue = -1)
                    LaunchedEffect(active, follow, lines) {
                        if (follow && active in lines.indices && !list.isScrollInProgress) {
                            list.animateScrollToItem((active - 2).coerceAtLeast(0))
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        state = list,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 24.dp),
                    ) {
                        itemsIndexed(lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
                            TvLyricLine(
                                line = line,
                                active = index == active,
                                past = active >= 0 && index < active,
                                synced = target.isSynced,
                                player = viewModel.player,
                                offsetMs = offset,
                                fontScale = settings.lyricsFontScale,
                                centered = settings.lyricsCentered,
                                subLine = ui.subLines?.getOrNull(index),
                                theme = theme,
                                onFocus = { follow = false },
                            )
                        }
                    }
                }
            }
        }
    }

    if (options) TvPlayerDialog("Lyrics options", { options = false }) {
        val sharingTrack = track
        if (sharingTrack != null && lyrics is LyricsUiState.Success) item {
            TvButton("Share lyrics", {
                val lines = (lyrics as? LyricsUiState.Success)?.lines.orEmpty()
                share = buildLyricsSnapshot(
                    lyrics,
                    TrackInfo(sharingTrack.title, sharingTrack.artist, sharingTrack.artworkUrl),
                    activeLineIndex(lines, viewModel.progressState.value.positionMs + offset),
                )
            }, Modifier.fillMaxWidth())
        }
        LyricsStyle.entries.forEach { style ->
            item {
                TvButton("Lyrics style: ${style.displayName}", { viewModel.setLyricsStyle(style) }, Modifier.fillMaxWidth())
            }
        }
        item { TvButton("Try another source", { viewModel.tryAnotherLyricsSource(); options = false }, Modifier.fillMaxWidth()) }
        item { TvButton("Choose provider", { sources = true; viewModel.probeLyricsProviders() }, Modifier.fillMaxWidth()) }
        item { TvButton(if (ui.displayMode == LyricsDisplayMode.Romanized) "Original script" else "Romanize", { ui.toggle(LyricsDisplayMode.Romanized) }, Modifier.fillMaxWidth()) }
        item { TvButton(if (ui.displayMode == LyricsDisplayMode.Translated) "Original language" else "Translate", { ui.toggle(LyricsDisplayMode.Translated) }, Modifier.fillMaxWidth()) }
        item { Text("Timing offset: $offset ms", style = MaterialTheme.typography.titleMedium) }
        item { TvButton("Lyrics 100 ms earlier", { viewModel.setLyricsOffsetMs(offset + 100L) }, Modifier.fillMaxWidth()) }
        item { TvButton("Lyrics 100 ms later", { viewModel.setLyricsOffsetMs(offset - 100L) }, Modifier.fillMaxWidth()) }
        item { TvButton("Reset timing", { viewModel.setLyricsOffsetMs(0L) }, Modifier.fillMaxWidth()) }
        item { TvButton("Larger lyrics", { viewModel.setLyricsFontScale(settings.lyricsFontScale + 0.1f) }, Modifier.fillMaxWidth()) }
        item { TvButton("Smaller lyrics", { viewModel.setLyricsFontScale(settings.lyricsFontScale - 0.1f) }, Modifier.fillMaxWidth()) }
        item { TvButton(if (settings.lyricsCentered) "Singer alignment" else "Center lyrics", { viewModel.setLyricsCentered(!settings.lyricsCentered) }, Modifier.fillMaxWidth()) }
    }
    share?.let { TvPlayerShareLyricsDialog(it, { share = null }) }
    if (sources) TvPlayerDialog("Lyrics provider", { sources = false }) {
        items(LyricsProvider.entries, key = { it.id }) { provider ->
            TvButton("${provider.title}${providerStatuses[provider]?.label?.let { " · $it" }.orEmpty()}", {
                viewModel.selectLyricsProvider(provider)
                sources = false
                options = false
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TvLyricsStatusState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = TvColors.Cream.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TvColors.Muted,
                textAlign = TextAlign.Center,
            )
            if (onRetry != null) {
                Spacer(Modifier.height(4.dp))
                TvPillButton("Retry", onRetry, style = TvPillStyle.Ghost)
            }
        }
    }
}

@Composable
private fun TvLyricLine(
    line: LyricLine,
    active: Boolean,
    past: Boolean,
    synced: Boolean,
    player: MusicPlayer,
    offsetMs: Long,
    fontScale: Float,
    centered: Boolean,
    subLine: String?,
    theme: LyricsThemeSpec,
    onFocus: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val alignment = when {
        centered || line.role == VocalRole.UNISON_CENTER -> TextAlign.Center
        line.role == VocalRole.DUET_RIGHT -> TextAlign.End
        else -> TextAlign.Start
    }
    val baseSp = if (active) 28.sp else 23.sp
    val scaledSize = baseSp * (fontScale * theme.fontSizeMultiplier).coerceIn(0.75f, 1.5f)
    val textColor = when {
        focused -> TvColors.Cream
        active -> Color.White
        past -> TvColors.Cream.copy(alpha = 0.36f)
        else -> TvColors.Cream.copy(alpha = 0.24f)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clickable { if (synced) player.seekTo((line.timeMs - offsetMs).coerceAtLeast(0L)) }
            .semantics { contentDescription = if (synced) "Seek to lyric: ${line.text}" else line.text },
        shape = RoundedCornerShape(14.dp),
        color = if (focused) TvColors.SurfaceCardFocused else Color.Transparent,
        border = if (focused) BorderStroke(2.dp, TvColors.Cream) else null,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (active && line.hasSyllables) {
                TvWordSyncedLine(line, player, offsetMs, alignment, scaledSize, theme)
            } else {
                Text(
                    text = line.text,
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = scaledSize,
                    lineHeight = scaledSize * 1.24f,
                    fontFamily = theme.fontFamily,
                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    textAlign = alignment,
                    color = textColor,
                )
            }
            if (!subLine.isNullOrBlank()) {
                Text(
                    text = subLine,
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (active) TvColors.Soft else TvColors.Muted,
                    textAlign = alignment,
                )
            }
        }
    }
}

@Composable
private fun TvWordSyncedLine(
    line: LyricLine,
    player: MusicPlayer,
    offsetMs: Long,
    alignment: TextAlign,
    fontSize: androidx.compose.ui.unit.TextUnit,
    theme: LyricsThemeSpec,
) {
    val positionFlow = remember(player) { player.progressState.map { it.positionMs / 100L * 100L }.distinctUntilChanged() }
    val position by positionFlow.collectAsStateWithLifecycle(initialValue = player.progressState.value.positionMs)
    val text = buildAnnotatedString {
        line.syllables.forEachIndexed { index, syllable ->
            if (index > 0 && !syllable.appendToPrevious) append(' ')
            val sung = position + offsetMs >= syllable.timeMs
            withStyle(SpanStyle(color = if (sung) Color.White else TvColors.Cream.copy(alpha = 0.42f))) {
                append(syllable.text)
            }
        }
    }
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        textAlign = alignment,
        fontSize = fontSize,
        lineHeight = fontSize * 1.24f,
        fontWeight = FontWeight.ExtraBold,
        fontFamily = theme.fontFamily,
        letterSpacing = (-0.5).sp,
    )
}
