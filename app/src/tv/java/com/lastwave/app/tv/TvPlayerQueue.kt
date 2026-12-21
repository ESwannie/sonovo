package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState

@Composable
internal fun TvPlayerQueue(state: MusicPlayerState, player: MusicPlayer, modifier: Modifier = Modifier) {
    var locked by rememberSaveable { mutableStateOf(false) }
    var actionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var restoreFocus by remember { mutableStateOf(false) }
    val controls = remember { FocusRequester() }
    val list = rememberLazyListState()
    val keys = remember(state.queue) {
        val occurrences = mutableMapOf<String, Int>()
        state.queue.map { track ->
            val identity = track.videoId ?: track.playbackUrl ?: "${track.artist}|${track.title}|${track.album}"
            val occurrence = occurrences.getOrDefault(identity, 0)
            occurrences[identity] = occurrence + 1
            "$identity#$occurrence"
        }
    }
    LaunchedEffect(restoreFocus) {
        if (restoreFocus) {
            runCatching { controls.requestFocus() }
            restoreFocus = false
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvFilterChip(
                    label = if (locked) "Unlock queue" else "Lock queue",
                    selected = locked,
                    onClick = { locked = !locked },
                    modifier = Modifier.focusRequester(controls),
                )
                if (!locked && state.queue.size > 1) {
                    TvFilterChip("Clear upcoming", selected = false, onClick = player::clearUpcoming)
                    TvFilterChip("Keep current", selected = false, onClick = player::clearQueueKeepCurrent)
                }
            }
            if (!locked && state.queue.isNotEmpty()) {
                Text(
                    text = "Hold Select or Menu to reorder",
                    fontSize = 12.sp,
                    color = TvColors.Muted,
                )
            }
        }
        if (state.queue.isEmpty()) {
            TvMessage("Your queue is empty.")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                state = list,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            ) {
                itemsIndexed(state.queue, key = { index, _ -> keys[index] }) { index, track ->
                    val current = index == state.currentIndex
                    val dur = track.durationMs?.takeIf { it > 0L }?.let(::tvTime)
                    TvTrackRowInternal(
                        title = track.title,
                        subtitle = track.artist,
                        artworkUrl = track.artworkUrl,
                        onClick = { player.seekToQueueItem(index) },
                        highlighted = current,
                        badge = if (current) "PLAYING" else dur,
                        onLongClickOrMenu = if (locked) null else ({ actionKey = keys[index] }),
                    )
                }
            }
        }
    }
    val index = keys.indexOf(actionKey)
    if (index >= 0 && !locked) {
        val track = state.queue[index]
        fun finishEdit() { actionKey = null; restoreFocus = true }
        TvSlideOverDrawer(title = track.title, onDismiss = { actionKey = null }) {
            item { TvSettingRow("Play now", onClick = { player.seekToQueueItem(index); finishEdit() }) }
            if (index > 0) item { TvSettingRow("Move up", onClick = { player.moveQueueItem(index, index - 1); finishEdit() }) }
            if (index < state.queue.lastIndex) item { TvSettingRow("Move down", onClick = { player.moveQueueItem(index, index + 1); finishEdit() }) }
            if (index > state.currentIndex + 1 && state.currentIndex >= 0) {
                item { TvSettingRow("Play next", onClick = { player.moveQueueItem(index, state.currentIndex + 1); finishEdit() }) }
            }
            item { TvSettingRow("Remove from queue", onClick = { player.removeQueueItem(index); finishEdit() }) }
        }
    }
}
