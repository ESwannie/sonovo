package com.lastwave.app.tv

import androidx.compose.ui.text.font.FontFamily
import com.lastwave.app.data.local.*
import com.lastwave.app.data.lyrics.TRANSLATION_LANGUAGES
import com.lastwave.app.data.lyrics.TranslationLanguage
import com.lastwave.app.playback.LoudnessMode
import com.lastwave.app.playback.LoudnessSettings
import com.lastwave.app.playback.haptics.*
import com.lastwave.app.ui.player.LyricsStyle
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.theme.appFontFamily

internal class TvOption(val label: String, val selected: Boolean, val font: FontFamily? = null, val select: () -> Unit)

/** One settings row: a switch when [checked] is set, a picker when it has [options], otherwise a link. */
internal class TvPreference(
    val title: String,
    val value: String? = null,
    val checked: Boolean? = null,
    val subtitle: String? = null,
    val options: List<TvOption> = emptyList(),
    val onClick: () -> Unit = {},
)

internal fun Enum<*>.tvLabel(): String = name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)
internal fun <T> nextEnum(value: T, values: List<T>): T = values[(values.indexOf(value) + 1).mod(values.size)]

private fun toggle(title: String, checked: Boolean, subtitle: String? = null, set: (Boolean) -> Unit) =
    TvPreference(title, checked = checked, subtitle = subtitle) { set(!checked) }

private fun <T> choice(
    title: String,
    current: T,
    entries: List<T>,
    label: (T) -> String,
    subtitle: String? = null,
    font: (T) -> FontFamily? = { null },
    set: (T) -> Unit,
) = TvPreference(title, label(current), subtitle = subtitle, options = entries.map { TvOption(label(it), it == current, font(it)) { set(it) } })

private fun quality(value: Int) = when (value) {
    -2 -> "Ask each time"
    28 -> "Dolby Atmos"
    27 -> "Hi-res lossless"
    6 -> "CD lossless"
    5 -> "Standard, 320 kbps"
    4 -> "Data saver"
    else -> "YouTube Music"
}

/** Less-used rows, folded under "More options" in their group. Settings search still finds them. */
internal val TvMoreOptions = setOf(
    "When a song starts", "Clearer sound", "Sound tuned for", "Leave spatial audio alone", "Loudness boost", "System sound effects",
    "Music haptics", "Haptics style", "Haptics strength", "Haptics engine",
    "Recommendations from", "Word by word lyrics", "Lyrics source", "Pause when the volume is zero", "Stop when the app is closed",
    "Font", "Bold text", "Centre lyrics",
)

internal fun tvSoundPreferences(misc: MiscSettings, loudness: LoudnessSettings, vm: SettingsViewModel) = listOf(
    choice("Streaming quality", misc.wifiStreamingQuality, listOf(28, 27, 6, 5, -1, 4), ::quality, set = vm::setWifiStreamingQuality),
    choice("When a song starts", misc.hiResStart, HiResStart.entries, { it.title }, set = vm::setHiResStart),
    toggle("Clearer sound", misc.isStudioMasterClarityEnabled, "Studio Master clarity", vm::setStudioMasterClarity),
    choice("Sound tuned for", misc.clarityPreset, (0..3).toList(), { listOf("Reference", "Speaker", "Headphones", "DAC")[it.coerceIn(0, 3)] }, set = vm::setClarityPreset),
    toggle("Leave spatial audio alone", misc.clarityAtmosBypass, set = vm::setClarityAtmosBypass),
    choice("Even out loudness", loudness.mode, LoudnessMode.entries, { it.tvLabel() }, set = vm::setLoudnessMode),
    choice("Loudness boost", loudness.preampDb, (-12..12).map(Int::toFloat), { if (it == 0f) "None" else "%+.0f dB".format(it) }, set = vm::setLoudnessPreamp),
    toggle("System sound effects", misc.systemEffectsMode, set = vm::setSystemEffectsMode),
)

internal fun tvHapticPreferences(misc: MiscSettings, vm: SettingsViewModel) = listOf(
    toggle("Music haptics", misc.musicHapticsEnabled, set = vm::setMusicHapticsEnabled),
    choice("Haptics style", misc.musicHapticsMode, MusicHapticsMode.entries, { it.tvLabel() }, set = vm::setMusicHapticsMode),
    choice("Haptics strength", misc.musicHapticsIntensity, MusicHapticsIntensity.entries, { it.tvLabel() }, set = vm::setMusicHapticsIntensity),
    choice("Haptics engine", misc.musicHapticsEngineMode, MusicHapticsEngineMode.entries, { it.tvLabel() }, set = vm::setMusicHapticsEngineMode),
)

internal fun tvPlaybackPreferences(misc: MiscSettings, vm: SettingsViewModel) = listOf(
    toggle("Keep playing similar songs", misc.autoplaySimilarEnabled, set = vm::setAutoplaySimilarEnabled),
    toggle("Keep shuffle on", misc.persistentShuffle, "Keeps shuffling instead of stopping after the last song", vm::setPersistentShuffle),
    choice(
        "Translate lyrics into",
        TRANSLATION_LANGUAGES.firstOrNull { it.code.equals(misc.translationLanguage, ignoreCase = true) },
        listOf<TranslationLanguage?>(null) + TRANSLATION_LANGUAGES,
        { it?.fallbackName ?: "Same as the app" },
        set = { vm.setTranslationLanguage(it?.code.orEmpty()) },
    ),
    choice(
        "Recommendations from",
        misc.recommendationSource,
        RecommendationSource.entries,
        { if (it == RecommendationSource.SPOTIFY) "Spotify" else "YouTube Music" },
        set = vm::setRecommendationSource,
    ),
    toggle("Word by word lyrics", misc.wordByWordLyrics, set = vm::setWordByWordLyrics),
    choice("Lyrics source", misc.lyricsProvider, LyricsProvider.entries, { it.title }, set = vm::setLyricsProvider),
    toggle("Music videos", misc.musicVideoEnabled, set = vm::setMusicVideoEnabled),
    toggle("Podcasts", misc.podcastsEnabled, set = vm::setPodcastsEnabled),
    toggle("Pause when the volume is zero", misc.pauseOnZeroVolume, set = vm::setPauseOnZeroVolume),
    toggle("Stop when the app is closed", misc.stopPlaybackOnTaskRemoved, set = vm::setStopPlaybackOnTaskRemoved),
)

internal fun tvLookPreferences(misc: MiscSettings, vm: SettingsViewModel) = listOf(
    choice("Font", misc.appFont, AppFont.entries, { it.title }, font = ::appFontFamily, set = vm::setAppFont),
    toggle("Bold text", misc.useBoldFont, set = vm::setUseBoldFont),
    choice("Lyrics style", misc.lyricsStyle, LyricsStyle.entries, { it.displayName }, set = vm::setLyricsStyle),
    toggle("Moving album covers", misc.canvasEnabled, "Short looping videos, for songs that have one", vm::setCanvasEnabled),
    toggle("Centre lyrics", misc.lyricsCentered, set = vm::setLyricsCentered),
    choice(
        "Language",
        AppLanguage.fromTag(misc.appLanguageTag),
        AppLanguage.SELECTABLE,
        { it.nativeDisplayName() },
        set = vm::setAppLanguage,
    ),
)

internal fun tvDownloadPreferences(misc: MiscSettings, vm: SettingsViewModel) = listOf(
    choice("Download quality", misc.downloadQuality, listOf(-2, 28, 27, 7, 6, 5, -1, 4), ::quality, set = vm::setDownloadQuality),
    toggle("Download lyrics too", misc.downloadLyrics, set = vm::setDownloadLyrics),
)
