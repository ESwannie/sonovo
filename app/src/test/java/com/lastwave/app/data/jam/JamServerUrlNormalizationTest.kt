package com.lastwave.app.data.jam

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SettingsPreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.emptyFlow
import okhttp3.OkHttpClient
import org.junit.Test

class JamServerUrlNormalizationTest {
    @Test
    fun normalizeServerUrlHandlesBlankLegacySchemelessAndHttpInputs() {
        assertThat(JamRepository.normalizeServerUrl(null)).isEqualTo(JamRepository.DEFAULT_JAM_SERVER_WS)
        assertThat(JamRepository.normalizeServerUrl("   ")).isEqualTo(JamRepository.DEFAULT_JAM_SERVER_WS)
        assertThat(JamRepository.normalizeServerUrl("wss://jam.clashgram.org/ws"))
            .isEqualTo(JamRepository.DEFAULT_JAM_SERVER_WS)
        assertThat(JamRepository.normalizeServerUrl("jam.sonovo.co.za"))
            .isEqualTo("wss://jam.sonovo.co.za/ws")
        assertThat(JamRepository.normalizeServerUrl("jam.sonovo.co.za/ws"))
            .isEqualTo("wss://jam.sonovo.co.za/ws")
        assertThat(JamRepository.normalizeServerUrl("https://jam.sonovo.co.za"))
            .isEqualTo("wss://jam.sonovo.co.za/ws")
        assertThat(JamRepository.normalizeServerUrl("http://192.168.1.5:8080"))
            .isEqualTo("ws://192.168.1.5:8080/ws")
        assertThat(JamRepository.normalizeServerUrl("ws://localhost:8080/custom"))
            .isEqualTo("ws://localhost:8080/custom")
    }

    @Test
    fun createRoomWithMalformedUrlTransitionsToErrorInsteadOfCrashing() {
        val prefs = mockk<SettingsPreferences>()
        every { prefs.settings } returns emptyFlow()
        val repo = JamRepository(OkHttpClient(), prefs)
        repo.serverUrl = "ftp://not-a-valid-ws-scheme"

        repo.createRoom("Host")

        assertThat(repo.sessionState.value).isInstanceOf(JamSessionState.Error::class.java)
    }
}
