package com.lastwave.app.data.tvpair

import kotlinx.serialization.Serializable
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

data class TvPairingSession(
    val host: String,
    val port: Int,
    val code: String,
    val token: String,
    val qrUri: String,
)

@Serializable
data class TvPairingPayload(
    val cookieHeader: String,
    val accountName: String,
    val channelHandle: String? = null,
    val photoUrl: String? = null,
    val soundCloudToken: String? = null,
    val spotifyCookie: String? = null,
) {
    val hasAccount: Boolean
        get() = cookieHeader.isNotBlank() || !soundCloudToken.isNullOrBlank() || !spotifyCookie.isNullOrBlank()
}

@Serializable
internal data class TvPairingWireRequest(
    val code: String,
    val token: String = "",
    val payload: TvPairingPayload,
)

data class TvPairingTarget(
    val host: String,
    val port: Int,
    val code: String,
    val token: String = "",
)

object TvPairingProtocol {
    const val SCHEME = "sonovo-tv"
    const val MAX_BODY_BYTES = 64 * 1024
    const val MAX_FAILED_ATTEMPTS = 5
    const val SESSION_TTL_MS = 5L * 60L * 1000L

    private const val CODE_ALPHABET = "0123456789"
    private val random = SecureRandom()

    fun generateCode(): String {
        val raw = buildString(6) {
            repeat(6) { append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]) }
        }
        return "${raw.substring(0, 3)}-${raw.substring(3, 6)}"
    }

    fun generateToken(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun normalizeCode(raw: String): String {
        val clean = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        if (clean.length != 6) return ""
        return "${clean.substring(0, 3)}-${clean.substring(3, 6)}"
    }

    fun buildQrUri(host: String, port: Int, code: String, token: String): String {
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        return "$SCHEME://pair?host=${enc(host)}&port=$port&code=${enc(code)}&token=${enc(token)}"
    }

    fun parseQrUri(uri: String): TvPairingTarget? {
        val trimmed = uri.trim()
        if (!trimmed.startsWith("$SCHEME://pair?")) return null
        val query = trimmed.substringAfter("?", "")
        val params = query.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val k = URLDecoder.decode(part.substring(0, idx), "UTF-8")
            val v = URLDecoder.decode(part.substring(idx + 1), "UTF-8")
            k to v
        }.toMap()

        val host = params["host"]?.trim().orEmpty()
        val port = params["port"]?.toIntOrNull() ?: return null
        val code = normalizeCode(params["code"].orEmpty())
        val token = params["token"]?.trim().orEmpty()
        if (!isPrivateLanHost(host) || port !in 1024..65535 || code.isEmpty()) return null
        return TvPairingTarget(host = host, port = port, code = code, token = token)
    }

    /** Enforces LAN-only pairing so session cookies are never posted to a public IP or external host. */
    fun isPrivateLanHost(host: String): Boolean {
        val parts = host.trim().split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val (a, b, _, _) = octets
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 127 && b == 0)
    }

    fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    /** Picks the device's active private IPv4 LAN address (Wi-Fi / Ethernet). */
    fun findLocalLanIpv4(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        interfaces
            .asSequence()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.inetAddresses.toList().asSequence() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .firstOrNull { isPrivateLanHost(it) && !it.startsWith("127.") }
    }.getOrNull()
}
