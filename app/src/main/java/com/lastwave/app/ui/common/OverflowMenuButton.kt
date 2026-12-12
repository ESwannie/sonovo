package com.lastwave.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lastwave.app.R


/**
 * The one overflow ("more options") trigger used across every song list in
 * the app — Home, Discover, Playlist, Search, and Genre Detail all use this
 * same composable instead of each screen styling its own IconButton, so
 * the container looks and behaves identically everywhere.
 *
 * The visible button is 26dp x 32dp, but it sits in a 48dp box so the touch
 * target meets the minimum. The box's own margin also keeps the gap to the
 * chip/badge before it, so call sites need no Spacer.
 */
@Composable
fun OverflowMenuButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val darkThemeTone = lerp(
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.primaryContainer,
        0.55f,
    )
    Box(modifier.size(48.dp), contentAlignment = Alignment.Center) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(
            shape = RoundedCornerShape(12.dp),
            pressedShape = RoundedCornerShape(8.dp),
        ),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = darkThemeTone,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier.width(26.dp).height(32.dp),
    ) {
        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.common_more_options), modifier = Modifier.size(18.dp))
    }
    }
}
