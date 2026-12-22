@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.lastwave.app.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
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
        if (isStateSwap || !railFocused.value) runCatching { requester.requestFocus() }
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
    LaunchedEffect(memory) { snapshotFlow { memory.lastFocused }.collect { lastFocused = it } }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!hasFocus && !railFocused.value) runCatching { fallback.requestFocus() }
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

/**
 * The one focusable building block: flat until focused, then a solid fill. Focus is a colour swap on
 * this node only (no scale layer, border or ripple), so a D-pad move costs a TV box a single frame.
 */
@Composable
internal fun TvFocusableSurface(
    identity: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = TvShape,
    containerColor: Color = Color.Transparent,
    focusedContainerColor: Color = TvColors.Cream,
    contentColor: Color = TvColors.Cream,
    focusedContentColor: Color = TvColors.Obsidian,
    onLongClickOrMenu: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val memory = LocalTvFocusMemory.current
    val inDialog = LocalView.current.parent is DialogWindowProvider
    val focusIdentity = "$currentCompositeKeyHash:$identity"
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focusIdentity) {
        if (!inDialog) {
            if (focused) memory.lastFocused = focusIdentity
            else if (memory.lastFocused == focusIdentity) runCatching { requester.requestFocus() }
        }
    }
    Box(
        modifier = modifier
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused && !inDialog) memory.lastFocused = focusIdentity
            }
            .tvMenuKey(onLongClickOrMenu)
            .background(if (focused) focusedContainerColor else containerColor, shape)
            .combinedClickable(
                interactionSource = null,
                indication = null,
                enabled = enabled,
                onLongClick = onLongClickOrMenu,
                onClick = onClick,
            ),
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (focused) focusedContentColor else contentColor) {
            content(focused)
        }
    }
}

private fun tvSecondary(focused: Boolean) = if (focused) TvColors.MutedOnCream else TvColors.Muted

/** Cream outline just outside the bounds, for focused artwork that must not be covered by a fill. */
private fun Modifier.tvFocusRing(focused: Boolean, radius: Dp): Modifier =
    if (!focused) this else drawBehind {
        val gap = 4.dp.toPx()
        val corner = radius.toPx().coerceAtMost(size.minDimension / 2) + gap
        drawRoundRect(
            color = TvColors.Cream,
            topLeft = Offset(-gap, -gap),
            size = Size(size.width + gap * 2, size.height + gap * 2),
            cornerRadius = CornerRadius(corner),
            style = Stroke(3.dp.toPx()),
        )
    }

@Composable
private fun TvLabel(text: String, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Title over an optional quieter line; the text half of every row. */
@Composable
private fun TvRowText(title: String, subtitle: String?, focused: Boolean, modifier: Modifier = Modifier, titleColor: Color = LocalContentColor.current) {
    Column(modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = tvSecondary(focused),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Plain left-aligned action row for drawers and pickers. */
@Composable
fun TvButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TvFocusableSurface(identity = label, onClick = onClick, modifier = modifier.height(48.dp)) {
        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
            Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun TvHeading(text: String) {
    Text(
        text = text,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold,
        color = TvColors.Cream,
        modifier = Modifier.padding(horizontal = TvGutter, vertical = 4.dp),
    )
}

@Composable
fun TvMessage(text: String, onRetry: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = TvGutter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = TvColors.Soft, modifier = Modifier.weight(1f, fill = false))
        if (onRetry != null) TvPillButton("Try again", onRetry, style = TvPillStyle.Primary)
    }
}

@Composable
fun TvArtwork(url: String?, modifier: Modifier = Modifier, decodeSizePx: Int = 256, shape: Shape = RoundedCornerShape(8.dp)) {
    if (url.isNullOrBlank()) {
        Box(modifier.background(TvColors.Surface2, shape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = TvColors.Muted, modifier = Modifier.size(24.dp))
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
internal fun TvTrackRowInternal(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    badge: String? = null,
    onLongClickOrMenu: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TvFocusableSurface(
            identity = "$title:$subtitle",
            onClick = onClick,
            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            onLongClickOrMenu = onLongClickOrMenu,
        ) { focused ->
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (artworkUrl != null) {
                    TvArtwork(artworkUrl, Modifier.size(38.dp), decodeSizePx = 96, shape = RoundedCornerShape(5.dp))
                }
                TvRowText(
                    title, subtitle, focused, Modifier.weight(1f),
                    titleColor = if (highlighted && !focused) TvColors.WineHi else LocalContentColor.current,
                )
                if (!badge.isNullOrBlank()) Text(badge, fontSize = 14.sp, color = tvSecondary(focused), maxLines = 1)
            }
        }
        trailing?.invoke()
    }
}

/** Primary keeps a quiet fill so the main action still reads before it is focused; the rest is plain text. */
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
    TvFocusableSurface(
        identity = "pill:$label",
        onClick = onClick,
        modifier = modifier.height(44.dp),
        containerColor = if (style == TvPillStyle.Primary) TvColors.Surface2 else Color.Transparent,
        contentColor = when (style) {
            TvPillStyle.Primary -> TvColors.Cream
            TvPillStyle.Ghost -> TvColors.Soft
            TvPillStyle.Wine -> TvColors.WineHi
        },
        enabled = enabled,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            TvLabel(label)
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
    TvFocusableSurface(
        identity = "icon:$contentDescription",
        onClick = onClick,
        modifier = modifier.size(size),
        containerColor = if (primary) TvColors.Surface2 else Color.Transparent,
        contentColor = when {
            active -> TvColors.WineHi
            primary -> TvColors.Cream
            else -> TvColors.Soft
        },
        focusedContentColor = if (active) TvColors.Wine else TvColors.Obsidian,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription, Modifier.size(if (primary) 28.dp else 22.dp))
        }
    }
}

/** Text tab: the selected one is underlined, only the focused one is filled. */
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
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(8.dp),
        contentColor = if (selected) TvColors.Cream else TvColors.Muted,
    ) { focused ->
        Row(
            Modifier
                .padding(horizontal = 12.dp)
                .drawBehind {
                    if (selected) drawRect(
                        color = if (focused) TvColors.Wine else TvColors.WineHi,
                        topLeft = Offset(0f, size.height - 4.dp.toPx()),
                        size = Size(size.width, 2.dp.toPx()),
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            TvLabel(label)
        }
    }
}

/** Small cover beside a title: Home shortcuts and quick picks. */
@Composable
internal fun TvQuickTile(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClickOrMenu: (() -> Unit)? = null,
) {
    TvFocusableSurface(
        identity = "quick:$title:$subtitle",
        onClick = onClick,
        modifier = modifier.height(54.dp),
        onLongClickOrMenu = onLongClickOrMenu,
    ) { focused ->
        Row(
            Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TvArtwork(artworkUrl, Modifier.size(38.dp), decodeSizePx = 96, shape = RoundedCornerShape(5.dp))
            TvRowText(title, subtitle, focused, Modifier.weight(1f))
        }
    }
}

/** Cover with its caption underneath. [round] is for people. */
@Composable
internal fun TvArtworkCard(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    round: Boolean = false,
    onLongClickOrMenu: (() -> Unit)? = null,
) {
    TvFocusableSurface(
        identity = "art:$title:$subtitle",
        onClick = onClick,
        modifier = modifier,
        focusedContainerColor = Color.Transparent,
        focusedContentColor = TvColors.Cream,
        onLongClickOrMenu = onLongClickOrMenu,
    ) { focused ->
        Column(horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
            TvArtwork(
                url = artworkUrl,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).tvFocusRing(focused, if (round) 999.dp else 8.dp),
                decodeSizePx = 304,
                shape = if (round) CircleShape else RoundedCornerShape(8.dp),
            )
            TvLabel(title, Modifier.padding(top = 10.dp))
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Every option list and picker: opens from the right with its first row already focused. */
@Composable
internal fun TvSlideOverDrawer(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    content: LazyListScope.() -> Unit,
) {
    val listFocus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
            CompositionLocalProvider(LocalContentColor provides TvColors.Cream) {
                Column(
                    Modifier
                        .width(384.dp)
                        .fillMaxHeight()
                        .background(TvColors.DrawerBg)
                        .padding(start = 14.dp, end = 14.dp, top = TvOverscanVertical + 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.padding(horizontal = 14.dp)) {
                        Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (!subtitle.isNullOrBlank()) {
                            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f).focusRequester(listFocus).focusGroup(),
                        contentPadding = PaddingValues(bottom = TvOverscanVertical),
                        content = content,
                    )
                }
            }
        }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { listFocus.requestFocus() }
        }
    }
}

/** Opens on Cancel, so a repeated OK press can never delete anything. */
@Composable
internal fun TvConfirmDrawer(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    TvSlideOverDrawer(title, onDismiss) {
        item { TvMessage(message) }
        item { TvSettingRow("Cancel", onDismiss) }
        item { TvSettingRow(confirmLabel, onConfirm) }
    }
}

@Composable
private fun TvToggle(checked: Boolean, focused: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (checked) "On" else "Off", fontSize = 13.sp, color = tvSecondary(focused))
        Box(
            Modifier
                .size(38.dp, 22.dp)
                .background(if (!checked) Color(0xFF55515A) else if (focused) TvColors.Wine else TvColors.WineHi, CircleShape)
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.size(16.dp).background(Color.White, CircleShape)) }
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
    icon: ImageVector? = null,
) {
    TvFocusableSurface(
        identity = "setting:$title",
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (checked == null) Modifier else Modifier.semantics { toggleableState = ToggleableState(checked) }),
    ) { focused ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            TvRowText(title, subtitle, focused, Modifier.weight(1f))
            if (checked != null) TvToggle(checked, focused)
            else if (!value.isNullOrBlank()) Text(value, fontSize = 14.sp, color = tvSecondary(focused), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal val TvMoodAccentPalette = listOf(
    Color(0xFF4A2530), // Mulberry
    Color(0xFF3A2A5E), // Plum
    Color(0xFF284B8C), // Cobalt
    Color(0xFF14423C), // Pine
    Color(0xFF1F3A5F), // Harbour
    Color(0xFF6B1F32), // Sonovo wine
)

internal fun tvMoodAccentFor(label: String): Color =
    TvMoodAccentPalette[abs(label.lowercase().hashCode()) % TvMoodAccentPalette.size]

/** Flat colour tile for destinations that have no artwork: moods, genres and Explore. */
@Composable
internal fun TvMoodTile(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = tvMoodAccentFor(title),
    height: Dp = 72.dp,
    icon: ImageVector? = null,
) {
    TvFocusableSurface(
        identity = "mood:$title:$subtitle",
        onClick = onClick,
        modifier = modifier.height(height),
        focusedContainerColor = Color.Transparent,
        focusedContentColor = TvColors.Cream,
    ) { focused ->
        Box(Modifier.tvFocusRing(focused, 10.dp).background(accent, TvShape).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Column {
                TvLabel(title)
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TvColors.Soft, maxLines = 1)
            }
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = TvColors.Cream.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.BottomEnd).size(40.dp))
            }
        }
    }
}

/** A plain figure with its label; no card around it. */
@Composable
internal fun TvStatCard(label: String, value: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = TvColors.Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, fontSize = 14.sp, lineHeight = 19.sp, color = TvColors.Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Label with minus, value and plus on one line. */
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
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TvRowText(label, subtitle, focused = false, modifier = Modifier.weight(1f), titleColor = TvColors.Cream)
        TvIconCircleButton(Icons.Rounded.Remove, "Decrease $label", { if (canDecrease) onDecrease() }, size = 44.dp)
        Text(
            text = valueText,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = TvColors.Cream,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.widthIn(min = 76.dp).padding(horizontal = 4.dp),
        )
        TvIconCircleButton(Icons.Rounded.Add, "Increase $label", { if (canIncrease) onIncrease() }, size = 44.dp)
    }
}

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
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(label, color = TvColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = if (searchIcon) ({ Icon(Icons.Rounded.Search, contentDescription = null, tint = TvColors.Muted) }) else null,
        singleLine = singleLine,
        isError = isError,
        visualTransformation = visualTransformation,
        // Moving past a field must not cover the screen with the keyboard; OK opens it.
        keyboardOptions = keyboardOptions.copy(showKeyboardOnFocus = false),
        keyboardActions = keyboardActions,
        shape = TvShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = TvColors.Surface1,
            unfocusedContainerColor = TvColors.Surface1,
            focusedBorderColor = TvColors.Cream,
            unfocusedBorderColor = Color.Transparent,
            focusedTextColor = TvColors.Cream,
            unfocusedTextColor = TvColors.Cream,
            cursorColor = TvColors.Cream,
        ),
        modifier = modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                val action: () -> Unit = when (event.key) {
                    Key.DirectionCenter -> ({ keyboard?.show() })
                    Key.DirectionUp -> ({ focusManager.moveFocus(FocusDirection.Up) })
                    Key.DirectionDown -> ({ focusManager.moveFocus(FocusDirection.Down) })
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) action()
                true
            },
    )
}

/** Shared header so titles and actions stay aligned on every screen. The remote's Back key goes back. */
@Composable
internal fun TvScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = TvGutter).focusRestorer().focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = TvColors.Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, fontSize = 14.sp, lineHeight = 19.sp, color = TvColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions?.invoke(this)
    }
}

/** Cover, title and actions at the top of Artist, Album, Playlist and Podcast pages. */
@Composable
internal fun TvDetailHeroHeader(
    title: String,
    artworkUrl: String?,
    modifier: Modifier = Modifier,
    kicker: String? = null,
    subtitle: String? = null,
    description: String? = null,
    circularArtwork: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = TvGutter, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        TvArtwork(
            url = artworkUrl,
            modifier = Modifier.size(148.dp),
            decodeSizePx = 304,
            shape = if (circularArtwork) CircleShape else RoundedCornerShape(10.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (kicker != null) Text(kicker, fontSize = 14.sp, lineHeight = 19.sp, color = TvColors.Muted)
            Text(title, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp, color = TvColors.Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, fontSize = 15.sp, lineHeight = 20.sp, color = TvColors.Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!description.isNullOrBlank()) {
                Text(description, style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val railFocus = LocalTvRailFocus.current
            Row(
                // The list below starts further left, so plain Left would drop into it instead of opening the menu.
                modifier = Modifier
                    .padding(top = 8.dp)
                    .focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Left) railFocus.requestFocus() } }
                    .focusRestorer()
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/** Text tabs that wrap instead of clipping off the right edge. */
@Composable
internal fun <T> TvChipBar(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
) {
    val selectedFocus = remember { FocusRequester() }
    FlowRow(
        // Entering the row lands on the open tab, not on whichever one is nearest.
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 2.dp)
            .then(if (selected in options) Modifier.focusRestorer(selectedFocus) else Modifier.focusRestorer())
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            TvFilterChip(
                label = label(option),
                selected = option == selected,
                onClick = { if (option != selected) onSelect(option) },
                modifier = if (option == selected) Modifier.focusRequester(selectedFocus) else Modifier,
            )
        }
    }
}
