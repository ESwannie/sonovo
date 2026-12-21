package com.lastwave.app.data.tvpair

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Test

class TvPairingProtocolTest {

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
    fun normalizesPairingCodesConsistently() {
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

            val client = TvPairingClient(OkHttpClient())
            // Wrong code must be rejected.
            val bad = client.sendPairing(
                host = session!!.host,
                port = session.port,
                code = "ZZZ-999",
                token = session.token,
                payload = TvPairingPayload(cookieHeader = "SAPISID=test", accountName = "Test"),
            )
            assertThat(bad.isFailure).isTrue()

            // Correct code + token succeeds and delivers payload once.
            val ok = client.sendPairing(
                host = session.host,
                port = session.port,
                code = session.code,
                token = session.token,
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
