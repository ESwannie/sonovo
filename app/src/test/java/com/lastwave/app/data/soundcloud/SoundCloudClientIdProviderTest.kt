package com.lastwave.app.data.soundcloud

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SoundCloudClientIdProviderTest {

    @Test
    fun `extractSoundCloudAssetUrls returns asset scripts in reverse order`() {
        val html = """
            <html><head>
            <script crossorigin src="https://a-v2.sndcdn.com/assets/0-first.js"></script>
            <script src="https://example.com/other.js"></script>
            <script crossorigin src="https://a-v2.sndcdn.com/assets/48-config.js"></script>
            </head></html>
        """.trimIndent()

        val urls = extractSoundCloudAssetUrls(html)
        assertThat(urls).containsExactly(
            "https://a-v2.sndcdn.com/assets/48-config.js",
            "https://a-v2.sndcdn.com/assets/0-first.js",
        ).inOrder()
    }

    @Test
    fun `extractSoundCloudClientId parses json property and query formats`() {
        val jsObject = """var cfg = {client_id:"aBcDeFgHiJkLmNoPqRsTuVwXyZ012345", env:"prod"};"""
        assertThat(extractSoundCloudClientId(jsObject)).isEqualTo("aBcDeFgHiJkLmNoPqRsTuVwXyZ012345")

        val jsQuery = """const url = "https://api-v2.soundcloud.com/me?client_id=ZyXwVuTsRqPoNmLkJiHgFeDcBa987654";"""
        assertThat(extractSoundCloudClientId(jsQuery)).isEqualTo("ZyXwVuTsRqPoNmLkJiHgFeDcBa987654")
    }

    @Test
    fun `extractSoundCloudClientId returns null when absent or too short`() {
        assertThat(extractSoundCloudClientId("""var x = {client_id:"short"};""")).isNull()
        assertThat(extractSoundCloudClientId("""console.log("hello");""")).isNull()
    }
}
