package com.lastwave.app.ui.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LoginUserAgentTest {
    @Test
    fun `removes the markers Google blocks and keeps the real browser version`() {
        val webView = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/UQ1A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.7499.40 Mobile Safari/537.36"
        assertThat(browserUserAgent(webView)).isEqualTo(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/UQ1A) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.7499.40 Mobile Safari/537.36",
        )
        assertThat(browserUserAgent(null)).contains("Chrome/")
    }
}
