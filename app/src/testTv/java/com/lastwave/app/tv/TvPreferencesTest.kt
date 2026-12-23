package com.lastwave.app.tv

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.playback.LoudnessSettings
import com.lastwave.app.ui.settings.SettingsViewModel
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class TvPreferencesTest {
    private val vm = mockk<SettingsViewModel>(relaxed = true)

    private fun playbackRow(title: String, misc: MiscSettings = MiscSettings()) =
        tvPlaybackPreferences(misc, vm).first { it.title == title }

    @Test
    fun `keep shuffle on flips the saved setting`() {
        playbackRow("Keep shuffle on").onClick()
        verify { vm.setPersistentShuffle(true) }

        playbackRow("Keep shuffle on", MiscSettings(persistentShuffle = true)).onClick()
        verify { vm.setPersistentShuffle(false) }
    }

    @Test
    fun `lyrics translation follows the app until a language is picked`() {
        val row = playbackRow("Translate lyrics into")
        assertThat(row.value).isEqualTo("Same as the app")

        row.options.first { it.label == "Afrikaans" }.select()
        verify { vm.setTranslationLanguage("af") }

        val picked = playbackRow("Translate lyrics into", MiscSettings(translationLanguage = "af"))
        assertThat(picked.value).isEqualTo("Afrikaans")
        picked.options.first { it.label == "Same as the app" }.select()
        verify { vm.setTranslationLanguage("") }
    }

    /** The picker uses labels as list keys, and a repeated key crashes the list. */
    @Test
    fun `translation languages have unique names`() {
        assertThat(playbackRow("Translate lyrics into").options.map { it.label }).containsNoDuplicates()
    }

    /** Rows are matched by title, so renaming one would silently move it back to the main list. */
    @Test
    fun `every title under More options is a real setting`() {
        val misc = MiscSettings()
        val rows = tvSoundPreferences(misc, LoudnessSettings(), vm) + tvHapticPreferences(misc, vm) +
            tvPlaybackPreferences(misc, vm) + tvLookPreferences(misc, vm)
        assertThat(rows.map { it.title }).containsAtLeastElementsIn(TvMoreOptions)
        assertThat(TvMoreOptions).containsNoneOf(
            "Streaming quality", "Even out loudness", "Keep shuffle on", "Translate lyrics into", "Lyrics style", "Language",
        )
    }

    @Test
    fun `moving album covers can be switched off`() {
        tvLookPreferences(MiscSettings(canvasEnabled = true), vm).first { it.title == "Moving album covers" }.onClick()
        verify { vm.setCanvasEnabled(false) }
    }
}
