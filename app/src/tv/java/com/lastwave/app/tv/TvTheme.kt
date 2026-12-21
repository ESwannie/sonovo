package com.lastwave.app.tv

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Collections
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object TvColors {
    val Obsidian = Color(0xFF09090B)
    val Surface1 = Color(0xFF121216)
    val Surface2 = Color(0xFF1B1B22)
    val SurfaceTranslucent = Color(0x14FFFFFF)
    val SurfaceCard = Color(0x0DFFFFFF)
    val SurfaceCardFocused = Color(0x21F4EFE8)
    val DrawerBg = Color(0xF5101016)
    val RailCollapsedBg = Color(0xE609090B)
    val RailExpandedBg = Color(0xF50D0D11)
    val Cream = Color(0xFFF4EFE8)
    val Soft = Color(0xB8F4EFE8)
    val Muted = Color(0xFFA8A29C)
    val Subtle = Color(0x75F4EFE8)
    val Hairline = Color(0x1CF4EFE8)
    val Wine = Color(0xFF8E2F45)
    val WineHi = Color(0xFFC94766)
    val WineSoft = Color(0x3DC94766)
    val WineBorder = Color(0x8CC94766)
    val WineText = Color(0xFFF6C2CE)
    val DeepPlum = Color(0xFF2D1642)
}

// Compact TV safe-zone inset so interactive elements stay clear of bezel crop without wide gutters.
internal val TvOverscanHorizontal = 24.dp
internal val TvOverscanVertical = 16.dp
internal val TvRailCollapsedWidth = 76.dp
internal val TvRailExpandedWidth = 224.dp
internal val TvRailContentGap = 20.dp

internal const val TV_DEFAULT_AMBIENT_ARGB: Int = 0xFF8E2F45.toInt()
internal const val TV_DEFAULT_SECONDARY_ARGB: Int = 0xFF2D1642.toInt()

/**
 * Clamps any extracted artwork ARGB color into a dark-safe, living-room ambient tint.
 * Pure Kotlin RGB/HSL math so it runs identically on JVM unit tests and Android TV boxes.
 * Near-black or transparent inputs fall back to Sonovo wine.
 */
internal fun clampTvAmbientColor(argb: Int): Int {
    val alpha = (argb ushr 24) and 0xFF
    if (alpha < 0x80) return TV_DEFAULT_AMBIENT_ARGB
    val r = ((argb ushr 16) and 0xFF) / 255f
    val g = ((argb ushr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    // Near-black artwork provides no usable ambient wash; fall back to Sonovo wine.
    if (maxC < 0.08f) return TV_DEFAULT_AMBIENT_ARGB
    val delta = maxC - minC
    val l = (maxC + minC) * 0.5f
    val s = if (delta < 1e-4f) 0f else delta / (1f - abs(2f * l - 1f))
    val h = when {
        delta < 1e-4f -> 346f // Sonovo wine hue when grayscale/white
        maxC == r -> 60f * (((g - b) / delta) % 6f)
        maxC == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }

    val clampedL = l.coerceIn(0.14f, 0.34f)
    val clampedS = if (delta < 0.04f) 0.24f else s.coerceIn(0.24f, 0.66f)
    return hslToArgb(h, clampedS, clampedL)
}

private fun hslToArgb(h: Float, s: Float, l: Float): Int {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c * 0.5f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((r1 + m).coerceIn(0f, 1f) * 255f).roundToInt()
    val g = ((g1 + m).coerceIn(0f, 1f) * 255f).roundToInt()
    val b = ((b1 + m).coerceIn(0f, 1f) * 255f).roundToInt()
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

internal class TvAmbientState {
    var primaryColor by mutableStateOf(TvColors.Wine)
    var secondaryColor by mutableStateOf(TvColors.DeepPlum)
    var overrideArtworkUrl by mutableStateOf<String?>(null)

    fun resetColors() {
        primaryColor = TvColors.Wine
        secondaryColor = TvColors.DeepPlum
    }
}

internal val LocalTvAmbientState = staticCompositionLocalOf { TvAmbientState() }

private val tvAmbientPaletteCache: MutableMap<String, Pair<Color, Color>> =
    Collections.synchronizedMap(
        object : LinkedHashMap<String, Pair<Color, Color>>(48, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Color, Color>>?): Boolean = size > 48
        },
    )

/**
 * Extracts a clamped dominant palette from [artworkUrl] off the main thread.
 * Debounced and cached so rapid D-pad scrolling never triggers bitmap GC storms on TV boxes.
 */
@Composable
internal fun TvAmbientArtworkEffect(artworkUrl: String?) {
    val ambient = LocalTvAmbientState.current
    val context = LocalContext.current
    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isNullOrBlank()) {
            ambient.resetColors()
            return@LaunchedEffect
        }
        tvAmbientPaletteCache[artworkUrl]?.let { (cachedPrimary, cachedSecondary) ->
            ambient.primaryColor = cachedPrimary
            ambient.secondaryColor = cachedSecondary
            return@LaunchedEffect
        }
        delay(380L)
        try {
            val request = ImageRequest.Builder(context)
                .data(artworkUrl)
                .size(64)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request) as? SuccessResult
            val bitmap = (result?.drawable as? BitmapDrawable)?.bitmap
            if (bitmap == null) {
                ambient.resetColors()
                return@LaunchedEffect
            }
            val colors = withContext(Dispatchers.Default) {
                val palette = Palette.from(bitmap).maximumColorCount(8).generate()
                val pRgb = palette.darkVibrantSwatch?.rgb
                    ?: palette.vibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: TV_DEFAULT_AMBIENT_ARGB
                val sRgb = palette.darkMutedSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                    ?: TV_DEFAULT_SECONDARY_ARGB
                Color(clampTvAmbientColor(pRgb)) to Color(clampTvAmbientColor(sRgb))
            }
            tvAmbientPaletteCache[artworkUrl] = colors
            ambient.primaryColor = colors.first
            ambient.secondaryColor = colors.second
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            ambient.resetColors()
        }
    }
}

/**
 * Smooth radial ambient wash over Sonovo obsidian.
 * Uses pure canvas radial gradients (no RenderEffect blur) for 32-bit armeabi-v7a TV boxes.
 */
@Composable
internal fun TvAmbientBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val ambient = LocalTvAmbientState.current
    val primary by animateColorAsState(
        targetValue = ambient.primaryColor,
        animationSpec = tween(durationMillis = 240),
        label = "tvAmbientPrimary",
    )
    val secondary by animateColorAsState(
        targetValue = ambient.secondaryColor,
        animationSpec = tween(durationMillis = 240),
        label = "tvAmbientSecondary",
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(TvColors.Obsidian)
                val maxDim = max(size.width, size.height).coerceAtLeast(1f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(primary.copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(size.width * 0.78f, size.height * 0.14f),
                        radius = maxDim * 0.78f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(secondary.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(size.width * 0.16f, size.height * 0.90f),
                        radius = maxDim * 0.65f,
                    ),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            TvColors.Obsidian.copy(alpha = 0.12f),
                            TvColors.Obsidian.copy(alpha = 0.50f),
                            TvColors.Obsidian.copy(alpha = 0.90f),
                        ),
                    ),
                )
            },
        content = content,
    )
}

private val TvDarkColorScheme = darkColorScheme(
    primary = TvColors.Cream,
    onPrimary = TvColors.Obsidian,
    primaryContainer = TvColors.Cream,
    onPrimaryContainer = TvColors.Obsidian,
    secondary = TvColors.WineHi,
    onSecondary = TvColors.Cream,
    secondaryContainer = TvColors.Wine,
    onSecondaryContainer = TvColors.Cream,
    tertiary = TvColors.WineText,
    onTertiary = TvColors.Obsidian,
    background = TvColors.Obsidian,
    onBackground = TvColors.Cream,
    surface = TvColors.Obsidian,
    onSurface = TvColors.Cream,
    surfaceVariant = TvColors.Surface2,
    onSurfaceVariant = TvColors.Muted,
    surfaceContainerLowest = TvColors.Obsidian,
    surfaceContainerLow = TvColors.Surface1,
    surfaceContainer = TvColors.Surface1,
    surfaceContainerHigh = TvColors.Surface2,
    surfaceContainerHighest = Color(0xFF24242D),
    outline = TvColors.Hairline,
    outlineVariant = TvColors.Hairline,
    inverseSurface = TvColors.Cream,
    inverseOnSurface = TvColors.Obsidian,
)

@Composable
internal fun TvTheme(content: @Composable () -> Unit) {
    val base = MaterialTheme.typography
    val tvTypography = remember(base) {
        base.copy(
            displaySmall = base.displaySmall.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
            headlineMedium = base.headlineMedium.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp),
            headlineSmall = base.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
            titleLarge = base.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
            titleMedium = base.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold),
            bodyLarge = base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
            bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
            labelLarge = base.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
            labelMedium = base.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
        )
    }
    MaterialTheme(
        colorScheme = TvDarkColorScheme,
        typography = tvTypography,
        shapes = MaterialTheme.shapes,
        content = content,
    )
}
