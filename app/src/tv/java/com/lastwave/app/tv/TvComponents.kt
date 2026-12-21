@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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

internal class TvFocusMemory {
    var lastFocused by mutableStateOf<String?>(null)
}

internal val LocalTvFocusMemory = staticCompositionLocalOf { TvFocusMemory() }

/** Each destination owns its saved focus identity, independently of the navigation rail. */
@Composable
internal fun TvFocusScope(content: @Composable () -> Unit) {
    var lastFocused by rememberSaveable { mutableStateOf<String?>(null) }
    val memory = remember { TvFocusMemory().apply { this.lastFocused = lastFocused } }
    val fallback = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(memory.lastFocused) { lastFocused = memory.lastFocused }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!hasFocus) runCatching { fallback.requestFocus() }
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
        animationSpec = tween(durationMillis = 140),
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
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(14.dp),
        containerColor = TvColors.SurfaceTranslucent,
        focusedContainerColor = TvColors.Cream,
        contentColor = TvColors.Cream,
        focusedContentColor = TvColors.Obsidian,
        borderColor = TvColors.Hairline,
        focusedBorderColor = Color.White,
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
fun TvArtwork(url: String?, modifier: Modifier = Modifier) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(url).size(512).crossfade(false).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(TvColors.Surface2),
    )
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
                    TvArtwork(artworkUrl, Modifier.size(48.dp))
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
            Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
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
            TvArtwork(artworkUrl, Modifier.size(48.dp))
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
                TvArtwork(artworkUrl, Modifier.fillMaxSize())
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
                        shadowElevation = 6.dp,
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
                model = ImageRequest.Builder(LocalContext.current).data(artworkUrl).size(400).crossfade(false).build(),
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
                modifier = modifier.width(380.dp).fillMaxHeight(),
                color = TvColors.DrawerBg,
                contentColor = TvColors.Cream,
                border = BorderStroke(1.dp, TvColors.Hairline),
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
            ) {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp),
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
                        contentPadding = PaddingValues(vertical = 4.dp),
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
