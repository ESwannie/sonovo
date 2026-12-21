@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.lastwave.app.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlin.math.abs

internal class TvFocusMemory {
    var lastFocused by mutableStateOf<String?>(null)
}

internal val LocalTvFocusMemory = staticCompositionLocalOf { TvFocusMemory() }

/**
 * Keeps D-pad focus anchored inside a screen subtree when its content swaps
 * (e.g., Loading -> Success or Grid -> Detail) so focus never escapes to the left nav rail.
 */
@Composable
internal fun Modifier.tvFocusContainer(resetKey: Any? = Unit): Modifier {
    val requester = remember { FocusRequester() }
    var initialized by remember { mutableStateOf(false) }
    val railFocused = LocalTvRailFocused.current
    LaunchedEffect(resetKey) {
        val isStateSwap = initialized
        initialized = true
        withFrameNanos { }
        withFrameNanos { }
        if (isStateSwap || !railFocused) runCatching { requester.requestFocus() }
    }
    return this.focusRequester(requester).focusRestorer().focusGroup()
}

/** Each destination owns its saved focus identity, independently of the navigation rail. */
@Composable
internal fun TvFocusScope(content: @Composable () -> Unit) {
    var lastFocused by rememberSaveable { mutableStateOf<String?>(null) }
    val memory = remember { TvFocusMemory().apply { this.lastFocused = lastFocused } }
    val fallback = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    val railFocused = LocalTvRailFocused.current
    LaunchedEffect(memory.lastFocused) { lastFocused = memory.lastFocused }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!hasFocus && !railFocused) runCatching { fallback.requestFocus() }
    }
    CompositionLocalProvider(LocalTvFocusMemory provides memory) {
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(fallback)
                .onFocusChanged { hasFocus = it.hasFocus }
                .focusRestorer()
                .focusGroup(),
        ) { content() }
    }
}

private fun Modifier.tvMenuKey(onMenu: (() -> Unit)?): Modifier =
    if (onMenu == null) this else onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyUp &&
            (event.key == Key.Menu || event.key == Key.Info || event.key == Key.ButtonY)
        ) {
            onMenu()
            true
        } else {
            false
        }
    }

@Composable
private fun TvFocusableSurface(
    identity: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    focusedScale: Float = 1.04f,
    containerColor: Color = TvColors.SurfaceTranslucent,
    focusedContainerColor: Color = TvColors.Cream,
    contentColor: Color = TvColors.Cream,
    focusedContentColor: Color = TvColors.Obsidian,
    borderColor: Color = TvColors.Hairline,
    focusedBorderColor: Color = Color.White,
    onLongClickOrMenu: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable (focused: Boolean) -> Unit,
) {
    val memory = LocalTvFocusMemory.current
    val inDialog = LocalView.current.parent is DialogWindowProvider
    val slot = currentCompositeKeyHash
    val focusIdentity = "$slot:$identity"
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) focusedScale else 1f,
        animationSpec = tween(durationMillis = 50),
        label = "tvFocusScale",
    )
    LaunchedEffect(focusIdentity) {
        if (!inDialog) {
            if (focused) memory.lastFocused = focusIdentity
            else if (memory.lastFocused == focusIdentity) runCatching { requester.requestFocus() }
        }
    }
    val clickModifier = if (onLongClickOrMenu != null) {
        Modifier.combinedClickable(
            enabled = enabled,
            onClick = onClick,
            onLongClick = onLongClickOrMenu,
        )
    } else {
        Modifier.clickable(enabled = enabled, onClick = onClick)
    }
    Surface(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
                    if (!inDialog) memory.lastFocused = focusIdentity
                    onFocused?.invoke()
                }
            }
            .tvMenuKey(onLongClickOrMenu)
            .clip(shape)
            .then(clickModifier),
        shape = shape,
        color = if (focused) focusedContainerColor else containerColor,
        contentColor = if (focused) focusedContentColor else contentColor,
        border = BorderStroke(2.dp, if (focused) focusedBorderColor else borderColor),
    ) { content(focused) }
}

@Composable
fun TvButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TvFocusableSurface(
        identity = label,
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 46.dp),
        shape = RoundedCornerShape(14.dp),
        focusedScale = 1.03f,
        containerColor = TvColors.SurfaceTranslucent,
        focusedContainerColor = TvColors.Cream,
        contentColor = TvColors.Cream,
        focusedContentColor = TvColors.Obsidian,
        borderColor = TvColors.Hairline,
        focusedBorderColor = Color.White,
    ) {
        Box(Modifier.padding(horizontal = 18.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun TvHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = TvColors.Cream,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
fun TvMessage(text: String, onRetry: (() -> Unit)? = null) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = TvColors.Surface1.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, TvColors.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(text, style = MaterialTheme.typography.titleMedium, color = TvColors.Soft)
            if (onRetry != null) TvPillButton("Retry", onRetry, style = TvPillStyle.Primary)
        }
    }
}

@Composable
fun TvArtwork(url: String?, modifier: Modifier = Modifier, decodeSizePx: Int = 256) {
    val shape = RoundedCornerShape(12.dp)
    if (url.isNullOrBlank()) {
        Box(
            modifier = modifier
                .clip(shape)
                .background(Brush.linearGradient(listOf(TvColors.Surface2, TvColors.Wine.copy(alpha = 0.28f)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = TvColors.Soft.copy(alpha = 0.7f),
                modifier = Modifier.size(26.dp),
            )
        }
    } else {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).size(decodeSizePx).crossfade(false).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape).background(TvColors.Surface2),
        )
    }
}

@Composable
fun TvCard(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvArtworkCard(
        title = title,
        subtitle = subtitle,
        artworkUrl = artworkUrl,
        onClick = onClick,
        modifier = modifier.width(180.dp),
    )
}

@Composable
fun TvTrackRow(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    TvTrackRowInternal(
        title = title,
        subtitle = subtitle,
        artworkUrl = artworkUrl,
        onClick = onClick,
        modifier = modifier,
        highlighted = false,
        onLongClickOrMenu = null,
        trailing = trailing,
    )
}

@Composable
internal fun TvTrackRowInternal(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    badge: String? = null,
    onLongClickOrMenu: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TvFocusableSurface(
            identity = "$title:$subtitle",
            onClick = onClick,
            modifier = Modifier.weight(1f).heightIn(min = 64.dp),
            shape = RoundedCornerShape(14.dp),
            focusedScale = 1.02f,
            containerColor = if (highlighted) TvColors.WineSoft else TvColors.SurfaceCard,
            focusedContainerColor = TvColors.SurfaceCardFocused,
            contentColor = TvColors.Cream,
            focusedContentColor = TvColors.Cream,
            borderColor = if (highlighted) TvColors.WineBorder else Color.Transparent,
            focusedBorderColor = TvColors.Cream,
            onLongClickOrMenu = onLongClickOrMenu,
            onFocused = onFocused,
        ) { focused ->
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (artworkUrl != null) {
                    TvArtwork(artworkUrl, Modifier.size(48.dp), decodeSizePx = 128)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (highlighted && !focused) TvColors.WineText else TvColors.Cream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TvColors.Soft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!badge.isNullOrBlank()) {
                    Text(
                        text = badge,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = if (highlighted) TvColors.WineText else TvColors.Muted,
                    )
                }
            }
        }
        trailing?.invoke()
    }
}

internal enum class TvPillStyle { Primary, Ghost, Wine }

@Composable
internal fun TvPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TvPillStyle = TvPillStyle.Ghost,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val container = when (style) {
        TvPillStyle.Primary -> TvColors.Cream
        TvPillStyle.Ghost -> TvColors.SurfaceTranslucent
        TvPillStyle.Wine -> TvColors.Wine
    }
    val focusedContainer = when (style) {
        TvPillStyle.Primary -> Color.White
        TvPillStyle.Ghost -> TvColors.Cream
        TvPillStyle.Wine -> TvColors.WineHi
    }
    val content = when (style) {
        TvPillStyle.Primary -> TvColors.Obsidian
        TvPillStyle.Ghost -> TvColors.Cream
        TvPillStyle.Wine -> TvColors.Cream
    }
    val focusedContent = when (style) {
        TvPillStyle.Primary -> TvColors.Obsidian
        TvPillStyle.Ghost -> TvColors.Obsidian
        TvPillStyle.Wine -> Color.White
    }
    val border = when (style) {
        TvPillStyle.Primary -> Color.Transparent
        TvPillStyle.Ghost -> TvColors.Hairline
        TvPillStyle.Wine -> TvColors.WineBorder
    }
    TvFocusableSurface(
        identity = "pill:$label",
        onClick = onClick,
        modifier = modifier.height(46.dp),
        shape = CircleShape,
        focusedScale = 1.045f,
        containerColor = container,
        focusedContainerColor = focusedContainer,
        contentColor = content,
        focusedContentColor = focusedContent,
        borderColor = border,
        focusedBorderColor = Color.White,
        enabled = enabled,
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun TvIconCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    primary: Boolean = false,
    active: Boolean = false,
) {
    val container = when {
        primary -> TvColors.Cream
        active -> TvColors.WineSoft
        else -> TvColors.SurfaceTranslucent
    }
    val focusedContainer = if (primary) Color.White else TvColors.Cream
    val content = when {
        primary -> TvColors.Obsidian
        active -> TvColors.WineText
        else -> TvColors.Cream
    }
    val border = when {
        active && !primary -> TvColors.WineBorder
        else -> Color.Transparent
    }
    TvFocusableSurface(
        identity = "icon:$contentDescription",
        onClick = onClick,
        modifier = modifier.size(size).semantics { this.contentDescription = contentDescription },
        shape = CircleShape,
        focusedScale = 1.08f,
        containerColor = container,
        focusedContainerColor = focusedContainer,
        contentColor = content,
        focusedContentColor = TvColors.Obsidian,
        borderColor = border,
        focusedBorderColor = Color.White,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(if (primary) 28.dp else 22.dp),
            )
        }
    }
}

@Composable
internal fun TvFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    TvFocusableSurface(
        identity = "chip:$label",
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = CircleShape,
        focusedScale = 1.05f,
        containerColor = if (selected) TvColors.WineSoft else TvColors.SurfaceTranslucent,
        focusedContainerColor = TvColors.Cream,
        contentColor = if (selected) TvColors.Cream else TvColors.Soft,
        focusedContentColor = TvColors.Obsidian,
        borderColor = if (selected) TvColors.WineBorder else TvColors.Hairline,
        focusedBorderColor = TvColors.Cream,
    ) {
        Row(
            Modifier.padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun TvQuickTile(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClickOrMenu: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
) {
    TvFocusableSurface(
        identity = "quick:$title:$subtitle",
        onClick = onClick,
        modifier = modifier.height(64.dp),
        shape = RoundedCornerShape(14.dp),
        focusedScale = 1.035f,
        containerColor = TvColors.SurfaceCard,
        focusedContainerColor = TvColors.SurfaceCardFocused,
        contentColor = TvColors.Cream,
        focusedContentColor = TvColors.Cream,
        borderColor = TvColors.Hairline,
        focusedBorderColor = TvColors.Cream,
        onLongClickOrMenu = onLongClickOrMenu,
        onFocused = onFocused,
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!artworkUrl.isNullOrBlank()) {
                TvArtwork(artworkUrl, Modifier.size(48.dp), decodeSizePx = 128)
            } else {
                val badgeIcon = when {
                    title.contains("liked", ignoreCase = true) -> Icons.Rounded.Favorite
                    title.contains("discover", ignoreCase = true) || title.contains("mix", ignoreCase = true) -> Icons.Rounded.AutoAwesome
                    else -> Icons.Rounded.MusicNote
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(TvColors.Wine, TvColors.DeepPlum))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(badgeIcon, contentDescription = null, tint = TvColors.Cream, modifier = Modifier.size(22.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TvColors.Cream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = TvColors.Soft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TvArtworkCard(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    showPlayOnFocus: Boolean = true,
    onLongClickOrMenu: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
) {
    TvFocusableSurface(
        identity = "art:$title:$subtitle",
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        focusedScale = 1.045f,
        containerColor = TvColors.SurfaceCard,
        focusedContainerColor = TvColors.SurfaceCardFocused,
        contentColor = TvColors.Cream,
        focusedContentColor = TvColors.Cream,
        borderColor = Color.Transparent,
        focusedBorderColor = TvColors.Cream,
        onLongClickOrMenu = onLongClickOrMenu,
        onFocused = onFocused,
    ) { focused ->
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                TvArtwork(artworkUrl, Modifier.fillMaxSize(), decodeSizePx = 256)
                if (!badge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = TvColors.Obsidian.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, TvColors.Hairline),
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                    ) {
                        Text(
                            text = badge,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = TvColors.Cream,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
                if (focused && showPlayOnFocus) {
                    Surface(
                        shape = CircleShape,
                        color = TvColors.Cream,
                        contentColor = TvColors.Obsidian,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = TvColors.Cream,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = TvColors.Soft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun TvArtistCircleCard(
    name: String,
    subtitle: String? = null,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
) {
    TvFocusableSurface(
        identity = "artist:$name",
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        focusedScale = 1.045f,
        containerColor = TvColors.SurfaceCard,
        focusedContainerColor = TvColors.SurfaceCardFocused,
        contentColor = TvColors.Cream,
        focusedContentColor = TvColors.Cream,
        borderColor = Color.Transparent,
        focusedBorderColor = TvColors.Cream,
        onFocused = onFocused,
    ) {
        Column(
            Modifier.padding(12.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(artworkUrl).size(256).crossfade(false).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .background(TvColors.Surface2),
            )
            Text(
                text = name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = TvColors.Cream,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = TvColors.Soft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun TvSlideOverDrawer(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    val closeFocus = remember { FocusRequester() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f)),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Surface(
                modifier = modifier.width(404.dp).fillMaxHeight(),
                color = TvColors.DrawerBg,
                contentColor = TvColors.Cream,
                border = BorderStroke(1.dp, TvColors.Hairline),
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
            ) {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = TvOverscanVertical + 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = TvColors.Cream,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TvIconCircleButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "Close",
                            onClick = onDismiss,
                            size = 40.dp,
                            modifier = Modifier.focusRequester(closeFocus),
                        )
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        content = content,
                    )
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { closeFocus.requestFocus() } }
    }
}

@Composable
internal fun TvSettingRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    checked: Boolean? = null,
) {
    TvFocusableSurface(
        identity = "setting:$title",
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 58.dp),
        shape = RoundedCornerShape(15.dp),
        focusedScale = 1.02f,
        containerColor = TvColors.SurfaceCard,
        focusedContainerColor = TvColors.SurfaceCardFocused,
        contentColor = TvColors.Cream,
        focusedContentColor = TvColors.Cream,
        borderColor = Color.Transparent,
        focusedBorderColor = TvColors.Cream,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TvColors.Cream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.5.sp,
                        color = TvColors.Soft,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (checked != null) {
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    modifier = Modifier.focusProperties { canFocus = false },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = TvColors.WineHi,
                        uncheckedThumbColor = TvColors.Cream,
                        uncheckedTrackColor = TvColors.Surface2,
                        uncheckedBorderColor = TvColors.Hairline,
                    ),
                )
            } else if (!value.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = TvColors.Obsidian.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, TvColors.Hairline),
                ) {
                    Text(
                        text = value,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = TvColors.WineText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

internal val TvMoodAccentPalette = listOf(
    Color(0xFF9E334D), // Sonovo wine
    Color(0xFF5B3B8C), // Deep plum
    Color(0xFF285F8A), // Ocean indigo
    Color(0xFF27725E), // Emerald teal
    Color(0xFF9B5B2A), // Warm amber
    Color(0xFF7B3B6B), // Velvet magenta
)

internal fun tvMoodAccentFor(label: String): Color =
    TvMoodAccentPalette[abs(label.lowercase().hashCode()) % TvMoodAccentPalette.size]

/**
 * Rich horizontal gradient card for text-only Genres, Moods, and Queues.
 * Replaces empty square artwork placeholders with a readable, living-room tile.
 */
@Composable
internal fun TvMoodTile(
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
) {
    val accent = remember(title) { tvMoodAccentFor(title) }
    TvFocusableSurface(
        identity = "mood:$title:$subtitle",
        onClick = onClick,
        modifier = modifier.height(76.dp),
        shape = RoundedCornerShape(16.dp),
        focusedScale = 1.04f,
        containerColor = TvColors.Surface1.copy(alpha = 0.92f),
        focusedContainerColor = TvColors.Cream,
        contentColor = TvColors.Cream,
        focusedContentColor = TvColors.Obsidian,
        borderColor = accent.copy(alpha = 0.5f),
        focusedBorderColor = Color.White,
        onFocused = onFocused,
    ) { focused ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (focused) Modifier
                    else Modifier.background(
                        Brush.horizontalGradient(
                            0.0f to accent.copy(alpha = 0.42f),
                            0.65f to accent.copy(alpha = 0.14f),
                            1.0f to Color.Transparent,
                        ),
                    ),
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(if (focused) TvColors.Wine else accent),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (focused) TvColors.Obsidian else TvColors.Cream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            fontSize = 12.sp,
                            color = if (focused) TvColors.Obsidian.copy(alpha = 0.72f) else TvColors.Soft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Rich icon + title + subtitle tile for 3-column hub grids such as Explore Sonovo. */
@Composable
internal fun TvFeatureTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = TvColors.Wine,
) {
    TvFocusableSurface(
        identity = "feature:$title",
        onClick = onClick,
        modifier = modifier.height(92.dp),
        shape = RoundedCornerShape(18.dp),
        focusedScale = 1.035f,
        containerColor = TvColors.Surface1.copy(alpha = 0.88f),
        focusedContainerColor = TvColors.Cream,
        contentColor = TvColors.Cream,
        focusedContentColor = TvColors.Obsidian,
        borderColor = TvColors.Hairline,
        focusedBorderColor = Color.White,
    ) { focused ->
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (focused) TvColors.Wine else accent.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (focused) Color.White else TvColors.Cream,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (focused) TvColors.Obsidian else TvColors.Cream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = if (focused) TvColors.Obsidian.copy(alpha = 0.72f) else TvColors.Soft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 10-foot metric card for Stats and Storage dashboards. */
@Composable
internal fun TvStatCard(
    label: String,
    value: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val body: @Composable (Boolean) -> Unit = { focused ->
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label.uppercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
                color = if (focused) TvColors.Obsidian.copy(alpha = 0.7f) else TvColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (focused) TvColors.Obsidian else TvColors.Cream,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = if (focused) TvColors.Obsidian.copy(alpha = 0.74f) else TvColors.Soft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (onClick != null) {
        TvFocusableSurface(
            identity = "stat:$label:$value",
            onClick = onClick,
            modifier = modifier.heightIn(min = 96.dp),
            shape = RoundedCornerShape(18.dp),
            focusedScale = 1.03f,
            containerColor = TvColors.Surface1.copy(alpha = 0.88f),
            focusedContainerColor = TvColors.Cream,
            contentColor = TvColors.Cream,
            focusedContentColor = TvColors.Obsidian,
            borderColor = TvColors.Hairline,
            focusedBorderColor = Color.White,
            content = body,
        )
    } else {
        Surface(
            modifier = modifier.heightIn(min = 96.dp),
            shape = RoundedCornerShape(18.dp),
            color = TvColors.Surface1.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, TvColors.Hairline),
        ) { body(false) }
    }
}

/** Single-line left-to-right numeric stepper replacing multi-line Decrease/Increase button stacks. */
@Composable
internal fun TvStepperRow(
    label: String,
    valueText: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    canDecrease: Boolean = true,
    canIncrease: Boolean = true,
) {
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = 58.dp),
        shape = RoundedCornerShape(15.dp),
        color = TvColors.SurfaceCard,
        border = BorderStroke(1.dp, TvColors.Hairline),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TvColors.Cream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = TvColors.Soft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TvIconCircleButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "Decrease $label",
                onClick = { if (canDecrease) onDecrease() },
                size = 38.dp,
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = TvColors.Obsidian.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, TvColors.Hairline),
                modifier = Modifier.widthIn(min = 84.dp),
            ) {
                Text(
                    text = valueText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TvColors.Cream,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            TvIconCircleButton(
                icon = Icons.Rounded.Add,
                contentDescription = "Increase $label",
                onClick = { if (canIncrease) onIncrease() },
                size = 38.dp,
            )
        }
    }
}

/** Consistent dark rounded TV text input styled to match TvTheme. */
@Composable
internal fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    searchIcon: Boolean = false,
    singleLine: Boolean = true,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = if (searchIcon) ({ Text(label, color = TvColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
        label = if (!searchIcon) ({ Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
        leadingIcon = if (searchIcon) ({ Icon(Icons.Rounded.Search, contentDescription = null, tint = TvColors.Soft) }) else null,
        singleLine = singleLine,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        shape = if (searchIcon) CircleShape else RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = TvColors.SurfaceTranslucent,
            unfocusedContainerColor = TvColors.SurfaceCard,
            focusedBorderColor = TvColors.Cream,
            unfocusedBorderColor = TvColors.Hairline,
            focusedTextColor = TvColors.Cream,
            unfocusedTextColor = TvColors.Cream,
            focusedLabelColor = TvColors.Cream,
            unfocusedLabelColor = TvColors.Muted,
            cursorColor = TvColors.Cream,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Shared horizontal header row for top-level and sub-screens so titles and actions stay aligned left-to-right. */
@Composable
internal fun TvScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().focusRestorer(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (onBack != null) {
            TvIconCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 42.dp,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = TvColors.Cream,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TvColors.Soft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actions != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/** Shared Cinema detail banner for Artists, Albums, Playlists, and Podcast Shows. */
@Composable
internal fun TvDetailHeroHeader(
    kicker: String,
    title: String,
    artworkUrl: String?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    description: String? = null,
    circularArtwork: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = TvColors.Surface1.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, TvColors.Hairline),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (circularArtwork) {
                Box(
                    modifier = Modifier
                        .size(118.dp)
                        .clip(CircleShape)
                        .background(TvColors.Surface2),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!artworkUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(artworkUrl).size(256).crossfade(false).build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                    } else {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = TvColors.Soft, modifier = Modifier.size(40.dp))
                    }
                }
            } else {
                TvArtwork(artworkUrl, Modifier.size(118.dp), decodeSizePx = 256)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = kicker.uppercase(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    color = TvColors.WineText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TvColors.Cream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TvColors.Soft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TvColors.Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.padding(top = 6.dp).focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
}

/** Wrapping chip selector bar so chips never clip off the right edge of the TV viewport. */
@Composable
internal fun <T> TvChipBar(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp).focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            TvFilterChip(
                label = label(option),
                selected = option == selected,
                onClick = { if (option != selected) onSelect(option) },
            )
        }
    }
}
