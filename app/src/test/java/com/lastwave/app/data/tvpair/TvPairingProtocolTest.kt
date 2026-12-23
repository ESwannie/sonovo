package com.lastwave.app.data.tvpair

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class TvPairingProtocolTest {

    @Test
    fun sendsSoundCloudWithoutYouTubeAndClosesAfterwards() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = TvPairingServer(hostProvider = { "127.0.0.1" })
        val received = CompletableDeferred<TvPairingPayload>()
        try {
            val session = server.start(scope) { received.complete(it) }!!
            suspend fun send(payload: TvPairingPayload) =
                TvPairingClient().sendPairing(session.host, session.port, session.code, session.token, payload)

            assertThat(send(TvPairingPayload(cookieHeader = "", accountName = "")).isFailure).isTrue()
            assertThat(send(TvPairingPayload(cookieHeader = "", accountName = "", soundCloudToken = "2-test")).isSuccess).isTrue()
            assertThat(withTimeout(3_000) { received.await() }.soundCloudToken).isEqualTo("2-test")
            // The TV screen waits for this before it shows a new code.
            withTimeout(3_000) { server.awaitClosed() }
            assertThat(server.start(scope) {}!!.token).isNotEqualTo(session.token)
        } finally {
            server.stop()
            scope.cancel()
        }
    }

    @Test
    fun roundTripsQrUriAndRejectsNonLanHosts() {
        val uri = TvPairingProtocol.buildQrUri(
            host = "192.168.1.42",
            port = 45123,
            code = "SNV-482",
            token = "abcdef0123456789",
        )
        val parsed = TvPairingProtocol.parseQrUri(uri)
        assertThat(parsed).isNotNull()
        assertThat(parsed!!.host).isEqualTo("192.168.1.42")
        assertThat(parsed.port).isEqualTo(45123)
        assertThat(parsed.code).isEqualTo("SNV-482")
        assertThat(parsed.token).isEqualTo("abcdef0123456789")

        // Security trust boundary: reject public IPs and external domains so cookies never leave LAN.
        assertThat(TvPairingProtocol.isPrivateLanHost("10.0.0.12")).isTrue()
        assertThat(TvPairingProtocol.isPrivateLanHost("172.16.0.5")).isTrue()
        assertThat(TvPairingProtocol.isPrivateLanHost("172.31.255.1")).isTrue()
        assertThat(TvPairingProtocol.isPrivateLanHost("192.168.0.10")).isTrue()
        assertThat(TvPairingProtocol.isPrivateLanHost("127.0.0.1")).isTrue()
        assertThat(TvPairingProtocol.isPrivateLanHost("8.8.8.8")).isFalse()
        assertThat(TvPairingProtocol.isPrivateLanHost("172.32.0.1")).isFalse()
        assertThat(TvPairingProtocol.isPrivateLanHost("evil.example.com")).isFalse()
        assertThat(TvPairingProtocol.parseQrUri("sonovo-tv://pair?host=8.8.8.8&port=8080&code=SNV-482&token=abc")).isNull()
        assertThat(TvPairingProtocol.parseQrUri("https://sonovo.co.za/pair?host=10.0.0.12&port=8080")).isNull()
    }

    @Test
    fun generatesNumericSixDigitCodesAndNormalizesLegacyAlphanumeric() {
        repeat(25) {
            val generated = TvPairingProtocol.generateCode()
            assertThat(generated).matches("^\\d{3}-\\d{3}$")
            assertThat(TvPairingProtocol.normalizeCode(generated)).isEqualTo(generated)
        }
        assertThat(TvPairingProtocol.normalizeCode("482910")).isEqualTo("482-910")
        assertThat(TvPairingProtocol.normalizeCode("snv482")).isEqualTo("SNV-482")
        assertThat(TvPairingProtocol.normalizeCode("  SNV - 482 ")).isEqualTo("SNV-482")
        assertThat(TvPairingProtocol.normalizeCode("AB3K9P")).isEqualTo("AB3-K9P")
        assertThat(TvPairingProtocol.normalizeCode("12")).isEqualTo("")
    }

    @Test
    fun localServerAcceptsValidPairRequestAndRejectsWrongCode() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = TvPairingServer(hostProvider = { "127.0.0.1" })
        val received = CompletableDeferred<TvPairingPayload>()
        try {
            val session = server.start(scope) { payload -> received.complete(payload) }
            assertThat(session).isNotNull()

            val client = TvPairingClient()
            // Wrong code must be rejected.
            val bad = client.sendPairing(
                host = session!!.host,
                port = session.port,
                code = "000-000".takeIf { it != session.code } ?: "999-999",
                token = session.token,
                payload = TvPairingPayload(cookieHeader = "SAPISID=test", accountName = "Test"),
            )
            assertThat(bad.isFailure).isTrue()

            // Manual entry (empty token) with correct numeric code succeeds and delivers payload once.
            val ok = client.sendPairing(
                host = session.host,
                port = session.port,
                code = session.code.replace("-", ""),
                token = "",
                payload = TvPairingPayload(
                    cookieHeader = "SAPISID=abc; __Secure-3PAPISID=def",
                    accountName = "Sonovo Listener",
                    channelHandle = "@listener",
                ),
            )
            assertThat(ok.isSuccess).isTrue()
            val got = withTimeout(3_000) { received.await() }
            assertThat(got.cookieHeader).isEqualTo("SAPISID=abc; __Secure-3PAPISID=def")
            assertThat(got.accountName).isEqualTo("Sonovo Listener")
            assertThat(got.channelHandle).isEqualTo("@listener")
        } finally {
            server.stop()
            scope.cancel()
        }
    }
}
