package com.lastwave.app.data.tvpair

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/**
 * Ephemeral LAN-only HTTP receiver run on Google TV while the pairing screen is visible.
 * Shuts down automatically after one valid handoff, 5 failed attempts, or 5 minutes.
 */
class TvPairingServer(
    private val hostProvider: () -> String?,
) {
    @Inject
    constructor() : this(hostProvider = TvPairingProtocol::findLocalLanIpv4)

    private val json = Json { ignoreUnknownKeys = true }
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var acceptJob: Job? = null

    fun start(
        scope: CoroutineScope,
        onPaired: suspend (TvPairingPayload) -> Unit,
    ): TvPairingSession? {
        stop()
        val host = hostProvider() ?: return null
        val socket = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(0))
                soTimeout = 1_500
            }
        }.getOrNull() ?: return null

        val code = TvPairingProtocol.generateCode()
        val token = TvPairingProtocol.generateToken()
        val port = socket.localPort
        val session = TvPairingSession(
            host = host,
            port = port,
            code = code,
            token = token,
            qrUri = TvPairingProtocol.buildQrUri(host, port, code, token),
        )
        serverSocket = socket

        val deadlineMs = System.currentTimeMillis() + TvPairingProtocol.SESSION_TTL_MS
        val failures = AtomicInteger(0)

        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive && !socket.isClosed && System.currentTimeMillis() < deadlineMs) {
                    val client = try {
                        socket.accept()
                    } catch (_: java.net.SocketTimeoutException) {
                        continue
                    } catch (_: Exception) {
                        break
                    }
                    val paired = handleClient(client, code, token, failures, onPaired)
                    if (paired || failures.get() >= TvPairingProtocol.MAX_FAILED_ATTEMPTS) {
                        break
                    }
                }
            } finally {
                runCatching { socket.close() }
                if (serverSocket === socket) serverSocket = null
            }
        }
        return session
    }

    /** Returns once the current code is used, locked out or expired, so the screen can show a new one. */
    suspend fun awaitClosed() {
        acceptJob?.join()
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        val s = serverSocket
        serverSocket = null
        runCatching { s?.close() }
    }

    private suspend fun handleClient(
        client: Socket,
        expectedCode: String,
        expectedToken: String,
        failures: AtomicInteger,
        onPaired: suspend (TvPairingPayload) -> Unit,
    ): Boolean = client.use { sock ->
        sock.soTimeout = 5_000
        val input = BufferedInputStream(sock.getInputStream())
        val output = sock.getOutputStream()

        val headerBytes = readUntilHeadersEnd(input) ?: run {
            writeResponse(output, 400, "Bad Request")
            return false
        }
        val headerText = headerBytes.toString(Charsets.UTF_8)
        val lines = headerText.split("\r\n")
        val requestLine = lines.firstOrNull().orEmpty()
        if (!requestLine.startsWith("POST /pair ")) {
            writeResponse(output, 404, "Not Found")
            return false
        }
        val contentLength = lines.drop(1)
            .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0
        if (contentLength <= 0 || contentLength > TvPairingProtocol.MAX_BODY_BYTES) {
            writeResponse(output, 413, "Invalid payload size")
            return false
        }

        val bodyBytes = ByteArray(contentLength)
        var read = 0
        while (read < contentLength) {
            val n = input.read(bodyBytes, read, contentLength - read)
            if (n < 0) break
            read += n
        }
        if (read < contentLength) {
            writeResponse(output, 400, "Incomplete body")
            return false
        }

        val req = runCatching {
            json.decodeFromString(TvPairingWireRequest.serializer(), bodyBytes.toString(Charsets.UTF_8))
        }.getOrNull()
        if (req == null) {
            failures.incrementAndGet()
            writeResponse(output, 400, "Malformed JSON")
            return false
        }

        val normalized = TvPairingProtocol.normalizeCode(req.code)
        val codeMatches = normalized.isNotEmpty() && TvPairingProtocol.constantTimeEquals(normalized, expectedCode)
        // QR scans supply a 128-bit token which must match; manual IP+code entry omits token (guarded by 5-try lockout).
        val tokenMatches = req.token.isBlank() || TvPairingProtocol.constantTimeEquals(req.token.trim(), expectedToken)
        if (!codeMatches || !tokenMatches || !req.payload.hasAccount) {
            failures.incrementAndGet()
            writeResponse(output, 403, "Invalid pairing code")
            return false
        }

        writeResponse(output, 200, "OK")
        onPaired(req.payload)
        true
    }

    private fun readUntilHeadersEnd(input: BufferedInputStream): ByteArray? {
        val buf = java.io.ByteArrayOutputStream()
        var matched = 0
        val marker = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (buf.size() < 8192) {
            val b = input.read()
            if (b < 0) return null
            buf.write(b)
            matched = if (b.toByte() == marker[matched]) matched + 1 else if (b.toByte() == marker[0]) 1 else 0
            if (matched == marker.size) return buf.toByteArray()
        }
        return null
    }

    private fun writeResponse(output: OutputStream, status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val resp = "HTTP/1.1 $status $body\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        runCatching {
            output.write(resp.toByteArray(Charsets.UTF_8))
            output.write(bytes)
            output.flush()
        }
    }
}
