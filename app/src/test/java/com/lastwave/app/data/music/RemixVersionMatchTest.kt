package com.lastwave.app.data.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RemixVersionMatchTest {
    private val wanted = "All the Things She Said (Noiseflow & Triple X Remix)"

    private fun yt(title: String) = YouTubeMusicTrack(
        videoId = title.hashCode().toString(),
        title = title,
        artist = "DJ Gollum, Scarlet",
        album = "Single",
        artworkUrl = "https://lh3.googleusercontent.com/a",
    )

    @Test
    fun `the named remix beats another remix and the original on YouTube`() {
        val right = TextMatch.matchScore(yt(wanted), wanted, "DJ Gollum, Scarlet")
        val otherRemix = TextMatch.matchScore(yt("All the Things She Said (DJ Gollum Remix)"), wanted, "DJ Gollum, Scarlet")
        val original = TextMatch.matchScore(yt("All the Things She Said"), wanted, "DJ Gollum, Scarlet")
        assertThat(right).isGreaterThan(otherRemix)
        assertThat(right).isGreaterThan(original)
        assertThat(TextMatch.versionNames(wanted)).containsAtLeast("noiseflow", "triple")
        assertThat(TextMatch.versionNames("Song (Official Video)")).isEmpty()
    }
}
