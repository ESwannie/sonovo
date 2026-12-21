@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.lastwave.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.data.local.AppFont

/**
 * Google Sans Flex, bundled as a real variable font (res/font/google_sans_flex.ttf)
 * rather than looked up by device font name — every device gets the same
 * look now, not just ones that happen to ship it as a system font.
 *
 * The file exposes 6 axes (checked via fonttools): wght 1-1000 (default
 * 400), wdth 25-151 (default 100), opsz 6-144 (default 18), ROND 0-100,
 * GRAD 0-100, slnt -10-0. Each text style below dials in its own
 * wght/wdth/ROND/opsz combination instead of reusing one instance for the
 * whole type scale - headlines lean heavier, a touch wider, and rounder
 * (a confident, friendly "premium app" mark), body text stays close to the
 * font's own default (readable, unobtrusive), and labels/buttons pick up
 * extra roundness so pill-shaped chips and the text inside them read as
 * one continuous shape language instead of a sharp glyph inside a soft
 * container. Optical size is set per style to that style's own
 * approximate font size, exactly what opsz exists for.
 */
private fun gsFlex(
    weight: Float,
    width: Float = 100f,
    round: Float = 0f,
    opticalSize: Float,
    grade: Float = 0f,
): FontFamily = FontFamily(
    Font(
        R.font.google_sans_flex,
        weight = when {
            weight >= 700f -> FontWeight.Bold
            weight >= 600f -> FontWeight.SemiBold
            weight >= 500f -> FontWeight.Medium
            else -> FontWeight.Normal
        },
        variationSettings = FontVariation.Settings(
            FontVariation.weight(weight.toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", round),
            FontVariation.Setting("opsz", opticalSize),
            FontVariation.Setting("GRAD", grade),
        ),
    ),
)

/**
 * Lyrics type. Asking a single-weight family for Bold only made Android fake
 * the weight from the 440 body cut, which rendered thin and soft. These are
 * real instances of the variable font: a heavy display cut with square
 * terminals (ROND 0) and a large optical size for the lead lines, close to
 * the bold lyric type Apple Music uses, plus matching backing / sub-line cuts.
 */
/**
 * Settings "Use Bold Font": how much heavier (on the 1-1000 wght axis) every
 * app-font cut is drawn. The axis value, not the requested FontWeight, is what
 * sets the stroke here, so this is the knob that actually thickens the text.
 */
const val BOLD_FONT_BOOST = 120f

private fun lyricsFamilyWithWeights(
    boldWeight: Float,
    extraBoldWeight: Float,
    width: Float = 100f,
    opticalSize: Float,
): FontFamily = FontFamily(
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight((boldWeight - 200f).toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight((boldWeight - 80f).toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(boldWeight.toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(extraBoldWeight.toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Black,
        variationSettings = FontVariation.Settings(
            FontVariation.weight((extraBoldWeight + 50f).toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
)

private val LyricsLeadFontFamily: FontFamily = lyricsFamilyWithWeights(boldWeight = 760f, extraBoldWeight = 850f, width = 100f, opticalSize = 40f)
private val LyricsBackingFontFamily: FontFamily = lyricsFamilyWithWeights(boldWeight = 700f, extraBoldWeight = 780f, width = 100f, opticalSize = 24f)
private val LyricsSubLineFontFamily: FontFamily = gsFlex(weight = 560f, width = 100f, round = 0f, opticalSize = 16f)
private val LyricsLeadBoldFontFamily: FontFamily = lyricsFamilyWithWeights(
    boldWeight = (760f + BOLD_FONT_BOOST).coerceAtMost(1000f),
    extraBoldWeight = (850f + BOLD_FONT_BOOST).coerceAtMost(1000f),
    width = 100f,
    opticalSize = 40f,
)
private val LyricsBackingBoldFontFamily: FontFamily = lyricsFamilyWithWeights(
    boldWeight = (700f + BOLD_FONT_BOOST).coerceAtMost(1000f),
    extraBoldWeight = (780f + BOLD_FONT_BOOST).coerceAtMost(1000f),
    width = 100f,
    opticalSize = 24f,
)
private val LyricsSubLineBoldFontFamily: FontFamily = gsFlex(weight = (560f + BOLD_FONT_BOOST).coerceAtMost(1000f), width = 100f, round = 0f, opticalSize = 16f)

fun lyricsLeadFontFamily(bold: Boolean): FontFamily = if (bold) LyricsLeadBoldFontFamily else LyricsLeadFontFamily
fun lyricsBackingFontFamily(bold: Boolean): FontFamily = if (bold) LyricsBackingBoldFontFamily else LyricsBackingFontFamily
fun lyricsSubLineFontFamily(bold: Boolean): FontFamily = if (bold) LyricsSubLineBoldFontFamily else LyricsSubLineFontFamily

private val BaseM3Typography = Typography()

/**
 * Every bundled font is a variable file; each weight is a real wght instance, never a faked bold.
 * The ~470 hard-coded Bold/ExtraBold/Black call sites inherited from LastWave render a notch
 * lighter here, so the whole app reads light without touching each one.
 */
private fun variableFamily(res: Int): FontFamily = FontFamily(
    mapOf(300 to 300, 400 to 400, 500 to 500, 600 to 600, 700 to 580, 800 to 600, 900 to 620).map { (asked, drawn) ->
        Font(res, FontWeight(asked), variationSettings = FontVariation.Settings(FontVariation.weight(drawn)))
    },
)

private val fontFamilies = mutableMapOf<AppFont, FontFamily>()

/** The typeface for [font]; also used by the font picker to draw each name in its own face. */
fun appFontFamily(font: AppFont): FontFamily = fontFamilies.getOrPut(font) {
    when (font) {
        AppFont.SYSTEM -> FontFamily.Default
        AppFont.MANROPE -> variableFamily(R.font.manrope)
        AppFont.GOOGLE_SANS_FLEX -> variableFamily(R.font.google_sans_flex)
        AppFont.BRICOLAGE -> variableFamily(R.font.bricolage_grotesque)
        AppFont.FRAUNCES -> variableFamily(R.font.fraunces_soft)
        AppFont.RALEWAY -> FontFamily(
            Font(R.font.raleway_400_normal, FontWeight.Normal),
            Font(R.font.raleway_500_normal, FontWeight.Medium),
            Font(R.font.raleway_600_normal, FontWeight.SemiBold),
            Font(R.font.raleway_700_normal, FontWeight.Bold),
            Font(R.font.raleway_700_normal, FontWeight.ExtraBold),
        )
        AppFont.PLAYFAIR -> FontFamily(
            Font(R.font.playfair_display_400_normal, FontWeight.Normal),
            Font(R.font.playfair_display_400_normal, FontWeight.Medium),
            Font(R.font.playfair_display_600_normal, FontWeight.SemiBold),
            Font(R.font.playfair_display_700_normal, FontWeight.Bold),
            Font(R.font.playfair_display_700_normal, FontWeight.ExtraBold),
        )
        AppFont.SPLINE_MONO -> FontFamily(
            Font(R.font.spline_sans_mono_400_normal, FontWeight.Normal),
            Font(R.font.spline_sans_mono_500_normal, FontWeight.Medium),
            Font(R.font.spline_sans_mono_600_normal, FontWeight.SemiBold),
            Font(R.font.spline_sans_mono_700_normal, FontWeight.Bold),
            Font(R.font.spline_sans_mono_700_normal, FontWeight.ExtraBold),
        )
        AppFont.SPACE_MONO -> FontFamily(
            Font(R.font.space_mono_400_normal, FontWeight.Normal),
            Font(R.font.space_mono_400_normal, FontWeight.Medium),
            Font(R.font.space_mono_700_normal, FontWeight.SemiBold),
            Font(R.font.space_mono_700_normal, FontWeight.Bold),
            Font(R.font.space_mono_700_normal, FontWeight.ExtraBold),
        )
    }
}

/**
 * Sonovo type scale: M3 sizes with light weights (display/headline 500, titles 600, body 400,
 * labels 500) instead of LastWave's heavy 700 display cuts. "Use Bold Font"
 * lifts every weight one step.
 */
fun appTypography(font: AppFont, bold: Boolean): Typography {
    if (font == AppFont.SYSTEM) return if (bold) SystemBoldTypography else SystemTypography
    val family = appFontFamily(font)
    val boost = if (bold) 100 else 0
    fun TextStyle.set(weight: Int, tracking: Double? = null) = copy(
        fontFamily = family,
        fontWeight = FontWeight(weight + boost),
        letterSpacing = tracking?.sp ?: letterSpacing,
    )
    return with(BaseM3Typography) {
        Typography(
            displayLarge = displayLarge.set(500, -1.0),
            displayMedium = displayMedium.set(500, -0.75),
            displaySmall = displaySmall.set(500, -0.5),
            headlineLarge = headlineLarge.set(500, -0.5),
            headlineMedium = headlineMedium.set(500, -0.25),
            headlineSmall = headlineSmall.set(500, -0.2),
            titleLarge = titleLarge.set(600, -0.2),
            titleMedium = titleMedium.set(600),
            titleSmall = titleSmall.set(500),
            bodyLarge = bodyLarge.set(400),
            bodyMedium = bodyMedium.set(400),
            bodySmall = bodySmall.set(400),
            labelLarge = labelLarge.set(500),
            labelMedium = labelMedium.set(500),
            labelSmall = labelSmall.set(500),
        )
    }
}


/**
 * The "Use Application Font" toggle's off-state: plain platform default
 * (FontFamily.Default), same sizes as [appTypography] so
 * turning the toggle off changes ONLY the typeface, not the whole scale.
 */
val SystemTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 57.sp, lineHeight = 64.sp),
    displayMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 45.sp, lineHeight = 52.sp),
    displaySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp),
)

/**
 * The "Use Application Font" off-state when "Use Bold Font" is enabled:
 * thickens the platform default font family across all Material 3 tiers.
 */
val SystemBoldTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 57.sp, lineHeight = 64.sp),
    displayMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 45.sp, lineHeight = 52.sp),
    displaySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 16.sp),
)
