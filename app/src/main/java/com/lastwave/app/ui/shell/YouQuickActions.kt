package com.lastwave.app.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lastwave.app.R
import com.lastwave.app.ui.player.LocalMusicPlayer

/** The You tab's one-tap destinations: what LastWave hid behind the profile sheet. */
@Composable
fun YouQuickActions(
    onOpenSettings: () -> Unit,
    onOpenJam: () -> Unit,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val musicPlayer = LocalMusicPlayer.current
    val castAvailable = remember(musicPlayer) { musicPlayer.initializeCast() }
    // The Cast picker belongs to the system MediaRouteButton; the tile just presses it.
    var routeButton by remember { mutableStateOf<androidx.mediarouter.app.MediaRouteButton?>(null) }
    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(Icons.Rounded.Settings, "Settings", "Sound, lyrics, downloads", onOpenSettings, Modifier.weight(1f))
            QuickTile(Icons.Rounded.Group, "Jam", "Listen with friends", onOpenJam, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(Icons.Rounded.Leaderboard, "Stats", "Top artists and recaps", onOpenStats, Modifier.weight(1f))
            QuickTile(
                icon = Icons.Rounded.Cast,
                title = "Cast",
                subtitle = "TV or speaker",
                onClick = {
                    if (castAvailable) routeButton?.performClick()
                    else android.widget.Toast.makeText(context, context.getString(R.string.cast_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f),
                behindIcon = if (castAvailable) { { HiddenCastButton { routeButton = it } } } else null,
            )
        }
    }
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    behindIcon: (@Composable () -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(22.dp)) {
                behindIcon?.invoke()
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * The system Cast button, invisible: it only exists to open the route picker on performClick.
 * Shown as-is it paints its own white glyph, so every Cast spot looked off-palette.
 */
@Composable
internal fun HiddenCastButton(onButton: (androidx.mediarouter.app.MediaRouteButton) -> Unit) {
    AndroidView(
        modifier = Modifier.size(1.dp),
        factory = { viewContext ->
            androidx.mediarouter.app.MediaRouteButton(viewContext).apply {
                alpha = 0f
                com.google.android.gms.cast.framework.CastButtonFactory.setUpMediaRouteButton(viewContext, this)
                onButton(this)
            }
        },
    )
}
