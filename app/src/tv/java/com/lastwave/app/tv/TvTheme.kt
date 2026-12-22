package com.lastwave.app.tv

import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object TvColors {
    val Obsidian = Color(0xFF0C0C0E)
    val Surface1 = Color(0xFF16161A)
    val Surface2 = Color(0xFF2B2B32)
    val DrawerBg = Surface1
    val Cream = Color(0xFFF4EFE8)
    val Soft = Color(0xFFC9C4BE)
    val Muted = Color(0xFFA09A94)
    /** Secondary text on the cream fill of the focused item. */
    val MutedOnCream = Color(0xFF4A4550)
    val Hairline = Color(0xFF2A2A30)
    val Wine = Color(0xFF8E2F45)
    val WineHi = Color(0xFFC94766)
    val WineText = Color(0xFFF6C2CE)
}

/** One corner radius for every control; artwork uses its own smaller one. */
internal val TvShape = RoundedCornerShape(10.dp)

// Compact TV safe-zone inset so interactive elements stay clear of bezel crop without wide gutters.
internal val TvOverscanHorizontal = 28.dp
internal val TvOverscanVertical = 20.dp
/** TVs crop the picture edge, so nothing in the menu is drawn inside this strip. */
internal val TvRailInset = 24.dp
internal val TvRailCollapsedWidth = TvRailInset + 64.dp
internal val TvRailExpandedWidth = TvRailInset + 208.dp
internal val TvRailContentGap = 8.dp

/** Rows bleed this far past the text column, so their focus fill sits around the text instead of indenting it. */
internal val TvGutter = 14.dp
internal val TvListPadding = PaddingValues(bottom = TvOverscanVertical)
internal val TvCardPadding = PaddingValues(start = TvGutter, end = TvGutter, top = 6.dp, bottom = TvOverscanVertical)

internal const val TV_DEFAULT_AMBIENT_ARGB: Int = 0xFF8E2F45.toInt()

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

private val tvTintCache = LruCache<String, Color>(48)

/** One flat, near-black tint taken from [artworkUrl]; a single fill is all a TV box has to draw. */
@Composable
internal fun rememberTvArtworkTint(artworkUrl: String?): Color {
    val context = LocalContext.current
    var tint by remember { mutableStateOf(artworkUrl?.let(tvTintCache::get) ?: TvColors.Obsidian) }
    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isNullOrBlank()) {
            tint = TvColors.Obsidian
            return@LaunchedEffect
        }
        tint = tvTintCache[artworkUrl] ?: try {
            val request = ImageRequest.Builder(context).data(artworkUrl).size(64).allowHardware(false).build()
            val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            if (bitmap == null) TvColors.Obsidian else withContext(Dispatchers.Default) {
                val palette = Palette.from(bitmap).maximumColorCount(8).generate()
                val rgb = palette.darkVibrantSwatch?.rgb ?: palette.vibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb ?: TV_DEFAULT_AMBIENT_ARGB
                lerp(TvColors.Obsidian, Color(clampTvAmbientColor(rgb)), 0.18f)
            }.also { tvTintCache.put(artworkUrl, it) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            TvColors.Obsidian
        }
    }
    return tint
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
    surfaceContainerHighest = TvColors.Surface2,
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
            headlineMedium = base.headlineMedium.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
            headlineSmall = base.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
            titleLarge = base.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
            titleMedium = base.titleMedium.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
            bodyLarge = base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
            bodyMedium = base.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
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
