package com.lastwave.app.ui.common

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.player.LocalMusicPlayer
import kotlinx.coroutines.launch

internal object SwipeToPlayNextMath {
    fun clampOffsetPx(rawOffsetPx: Float, maxOffsetPx: Float): Float =
        rawOffsetPx.coerceIn(0f, maxOffsetPx.coerceAtLeast(0f))

    fun progress(offsetPx: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f) return 0f
        return (offsetPx / thresholdPx).coerceIn(0f, 1f)
    }

    fun shouldTrigger(offsetPx: Float, thresholdPx: Float): Boolean =
        thresholdPx > 0f && offsetPx >= thresholdPx
}

/** Shared Play Next action with consistent brief confirmation toast. */
@Composable
fun rememberPlayNextAction(): (PlayableTrack) -> Unit {
    val player = LocalMusicPlayer.current
    val context = LocalContext.current
    return remember(player, context) {
        { track: PlayableTrack ->
            player.playNext(track)
            Toast.makeText(context, "Playing next: ${track.title}", Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Wraps a song row so a deliberate rightward swipe reveals a "Play next" rail,
 * triggers a haptic tick across the threshold, snaps back smoothly, and invokes
 * [onPlayNext]. Leftward drags are ignored so horizontal pagers keep working.
 */
@Composable
fun SwipeToPlayNextContainer(
    shape: Shape,
    onPlayNext: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier) { content() }
        return
    }
    val density = LocalDensity.current
    val thresholdPx = with(density) { 76.dp.toPx() }
    val maxOffsetPx = with(density) { 112.dp.toPx() }
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentOnPlayNext by rememberUpdatedState(onPlayNext)
    var thresholdReached by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth().clip(shape)) {
        val fraction = SwipeToPlayNextMath.progress(offsetX.value, thresholdPx)
        if (offsetX.value > 1f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        if (fraction >= 1f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primaryContainer,
                    )
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val fg = if (fraction >= 1f) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.graphicsLayer { alpha = (fraction * 1.4f).coerceIn(0.25f, 1f) },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "Play next",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
                .pointerInput(thresholdPx, maxOffsetPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { thresholdReached = false },
                        onDragCancel = {
                            thresholdReached = false
                            scope.launch {
                                offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                            }
                        },
                        onDragEnd = {
                            val triggered = SwipeToPlayNextMath.shouldTrigger(offsetX.value, thresholdPx)
                            thresholdReached = false
                            scope.launch {
                                offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                            }
                            if (triggered) currentOnPlayNext()
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            val next = SwipeToPlayNextMath.clampOffsetPx(offsetX.value + dragAmount, maxOffsetPx)
                            if (next > 0f || offsetX.value > 0f) {
                                change.consume()
                                scope.launch { offsetX.snapTo(next) }
                                val crossed = SwipeToPlayNextMath.shouldTrigger(next, thresholdPx)
                                if (crossed && !thresholdReached) {
                                    thresholdReached = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                } else if (!crossed) {
                                    thresholdReached = false
                                }
                            }
                        },
                    )
                },
        ) {
            content()
        }
    }
}
