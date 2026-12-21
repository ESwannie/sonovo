package com.lastwave.app.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GuessetteBridgeTest {

    @Test
    fun parseSearchDeepLinkQuery_returnsSanitizedQueryForSonovoSearch() {
        val result = GuessetteBridge.parseSearchDeepLinkQuery(
            scheme = "sonovo",
            host = "search",
            rawQuery = "  Daft   Punk \n\t Get Lucky  ",
        )
        assertThat(result).isEqualTo("Daft Punk Get Lucky")
    }

    @Test
    fun parseSearchDeepLinkQuery_ignoresBlankOrWrongSchemeHost() {
        assertThat(GuessetteBridge.parseSearchDeepLinkQuery("sonovo", "search", "   ")).isNull()
        assertThat(GuessetteBridge.parseSearchDeepLinkQuery("sonovo", "search", null)).isNull()
        assertThat(GuessetteBridge.parseSearchDeepLinkQuery("sonovo", "jam", "Daft Punk")).isNull()
        assertThat(GuessetteBridge.parseSearchDeepLinkQuery("lastwave", "search", "Daft Punk")).isNull()
    }

    @Test
    fun parseSearchDeepLinkQuery_stripsControlCharsAndCapsLength() {
        val raw = "\u0000" + "a".repeat(200)
        val result = GuessetteBridge.parseSearchDeepLinkQuery("SONOVO", "SEARCH", raw)
        assertThat(result).hasLength(GuessetteBridge.MAX_QUERY_LENGTH)
    }

    @Test
    fun buildLauncherUrl_fallsBackToBaseUrlWhenNoUsableArtists() {
        assertThat(GuessetteBridge.buildLauncherUrl(emptyList()))
            .isEqualTo(GuessetteBridge.BASE_URL)
        assertThat(GuessetteBridge.buildLauncherUrl(listOf("", "   ", "Unknown Artist", "Various Artists")))
            .isEqualTo(GuessetteBridge.BASE_URL)
    }

    @Test
    fun buildLauncherUrl_deduplicatesSanitizesAndCapsAtTwelveArtists() {
        val input = listOf(
            "Daft Punk",
            "daft punk",
            "Tyler, The Creator",
            "AC/DC",
            "Simon & Garfunkel",
            "Artist 5",
            "Artist 6",
            "Artist 7",
            "Artist 8",
            "Artist 9",
            "Artist 10",
            "Artist 11",
            "Artist 12",
            "Artist 13",
            "Artist 14",
        )
        val artists = GuessetteBridge.extractTopArtists(input)
        assertThat(artists).hasSize(12)
        assertThat(artists.take(4)).containsExactly(
            "Daft Punk",
            "Tyler The Creator",
            "AC/DC",
            "Simon & Garfunkel",
        ).inOrder()

        val url = GuessetteBridge.buildLauncherUrl(listOf("Daft Punk", "Simon & Garfunkel"))
        assertThat(url).isEqualTo(
            "https://guess.sonovo.co.za/sonovo?artists=Daft%20Punk%2CSimon%20%26%20Garfunkel",
        )
    }
}
