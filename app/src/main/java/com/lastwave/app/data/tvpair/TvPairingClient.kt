package com.lastwave.app.data.tvpair

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TvPairingClient @Inject constructor() {
    private val json = Json { encodeDefaults = true }

    suspend fun sendPairing(
        host: String,
        port: Int,
        code: String,
        token: String,
        payload: TvPairingPayload,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanHost = host.trim()
            val normalizedCode = TvPairingProtocol.normalizeCode(code)
            if (!TvPairingProtocol.isPrivateLanHost(cleanHost)) {
                throw IllegalArgumentException("TV address must be on your local Wi-Fi network.")
            }
            if (port !in 1024..65535) {
                throw IllegalArgumentException("Invalid TV port.")
            }
            if (normalizedCode.isEmpty()) {
                throw IllegalArgumentException("Enter the 6-digit code shown on your TV.")
            }
            if (payload.cookieHeader.isBlank()) {
                throw IllegalStateException("Connect YouTube Music on your phone first.")
            }

            val bodyBytes = json.encodeToString(
                TvPairingWireRequest.serializer(),
                TvPairingWireRequest(code = normalizedCode, token = token.trim(), payload = payload),
            ).toByteArray(Charsets.UTF_8)

            // Direct LAN socket avoids Android's cleartext-HTTP block on private Wi-Fi IPs without relaxing app-wide HTTPS policy.
            val headerBytes = buildString {
                append("POST /pair HTTP/1.1\r\n")
                append("Host: ").append(cleanHost).append(':').append(port).append("\r\n")
                append("Content-Type: application/json; charset=utf-8\r\n")
                append("Content-Length: ").append(bodyBytes.size).append("\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)

            val responseText = try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(cleanHost, port), 6_000)
                    socket.soTimeout = 8_000
                    val output = socket.getOutputStream()
                    output.write(headerBytes)
                    output.write(bodyBytes)
                    output.flush()

                    val input = socket.getInputStream()
                    val buf = ByteArrayOutputStream()
                    val chunk = ByteArray(1024)
                    while (buf.size() < 4096) {
                        val n = input.read(chunk)
                        if (n < 0) break
                        buf.write(chunk, 0, n)
                    }
                    buf.toString(Charsets.UTF_8.name())
                }
            } catch (_: SocketTimeoutException) {
                throw IOException("Timed out reaching your TV at $cleanHost:$port. Make sure both devices are on the same Wi-Fi.")
            } catch (e: IOException) {
                throw IOException("Couldn't reach your TV at $cleanHost:$port. Make sure the TV pairing screen is open on the same Wi-Fi.", e)
            }

            val statusLine = responseText.substringBefore("\r\n").trim()
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                ?: throw IOException("Unexpected response from TV.")
            if (statusCode !in 200..299) {
                val reason = responseText.substringAfter("\r\n\r\n", "").trim().ifBlank { "HTTP $statusCode" }
                throw IOException("TV refused pairing ($reason). Check the code and retry.")
            }
        }
    }
}
