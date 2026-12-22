package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState

@Composable
internal fun TvPlayerQueue(state: MusicPlayerState, player: MusicPlayer, modifier: Modifier = Modifier) {
    var locked by rememberSaveable { mutableStateOf(false) }
    var actionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var restoreFocus by remember { mutableStateOf(false) }
    val controls = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex.coerceAtLeast(0))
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
        if (state.queue.isEmpty()) {
            TvMessage("Your queue is empty.")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                state = list,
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
                        badge = if (current) "Playing" else dur,
                        onLongClickOrMenu = if (locked) null else ({ actionKey = keys[index] }),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!locked && state.queue.size > 1) TvPillButton("Clear up next", player::clearUpcoming, icon = Icons.Rounded.Close)
            TvPillButton(
                label = if (locked) "Unlock order" else "Lock order",
                onClick = { locked = !locked },
                modifier = Modifier.focusRequester(controls),
                icon = if (locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
            )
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
