package com.lastwave.app.playback.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import com.lastwave.app.playback.MusicPlayer
import fi.iki.elonen.NanoHTTPD
import java.net.Inet4Address
import java.util.UUID

private const val TAG = "SonovoCast"

/**
 * Shares only the selected stream, through an unguessable URL on the local network.
 * Reads through the player's own data source: a single open-ended googlevideo request
 * gets a 403 mid-song, so casting needs the same 512 KB chunks, URL refresh and headers.
 */
@OptIn(UnstableApi::class)
internal class CastStreamServer(
    context: Context,
    private val address: String,
    private val dataSourceFactory: DataSource.Factory,
    private val headersFor: (MusicPlayer.ResolvedStream) -> Map<String, String>,
) : NanoHTTPD(address, 0) {
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Sonovo:CastStream")
    private val wifiLock = context.getSystemService(WifiManager::class.java)
        .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Sonovo:CastStream")
    private data class Stream(val path: String, val source: MusicPlayer.ResolvedStream)
    @Volatile private var stream: Stream? = null

    fun publish(source: MusicPlayer.ResolvedStream): String {
        val path = "/${UUID.randomUUID()}"
        stream = Stream(path, source)
        return "http://$address:$listeningPort$path"
    }

    override fun stop() {
        stream = null
        try {
            super.stop()
        } finally {
            if (wakeLock.isHeld) wakeLock.release()
            if (wifiLock.isHeld) wifiLock.release()
        }
    }

    override fun serve(session: IHTTPSession): Response {
        val selected = stream
        if (selected == null || session.uri != selected.path) {
            Log.w(TAG, "unknown path ${session.uri} from ${session.remoteIpAddress}")
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        }
        if (session.method == Method.OPTIONS) return cors(newFixedLengthResponse(""))
        if (session.method != Method.GET && session.method != Method.HEAD) {
            return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "Method not allowed")
        }
        val source = selected.source
        Log.i(TAG, "${session.method} from ${session.remoteIpAddress} range=${session.headers["range"]}")
        val dataSource = dataSourceFactory.createDataSource()
        var input: DataSourceInputStream? = null
        try {
            val spec = DataSpec.Builder().setUri(source.url).setKey(source.cacheKey)
                .setHttpRequestHeaders(headersFor(source)).build()
            val total = dataSource.open(spec)
            dataSource.close()
            if (total == 0L) return cors(newFixedLengthResponse(Response.Status.OK, source.mimeType, ""))
            val range = session.headers["range"]
            val match = range?.let { Regex("bytes=(\\d*)-(\\d*)").matchEntire(it) }
            var start = 0L
            var end = if (total != C.LENGTH_UNSET.toLong()) total - 1 else Long.MAX_VALUE
            if (range != null) {
                if (match == null || total <= 0) return rangeError(total)
                val first = match.groupValues[1]
                val last = match.groupValues[2]
                if (first.isEmpty()) {
                    val suffix = last.toLongOrNull()?.takeIf { it > 0 } ?: return rangeError(total)
                    start = (total - suffix).coerceAtLeast(0)
                } else {
                    start = first.toLongOrNull() ?: return rangeError(total)
                    if (last.isNotEmpty()) end = minOf(last.toLongOrNull() ?: return rangeError(total), end)
                }
                if (start >= total || end < start) return rangeError(total)
            }
            val length = if (total >= 0) end - start + 1 else C.LENGTH_UNSET.toLong()
            val status = if (range == null) Response.Status.OK else Response.Status.PARTIAL_CONTENT
            if (session.method == Method.HEAD) {
                // HEAD must not open a DataSourceInputStream: NanoHTTPD never reads or closes it.
                val head = newFixedLengthResponse(status, source.mimeType, "")
                if (length >= 0) head.addHeader("Content-Length", length.toString())
                head.addHeader("Accept-Ranges", "bytes")
                if (range != null) head.addHeader("Content-Range", "bytes $start-$end/$total")
                return cors(head)
            }
            input = DataSourceInputStream(dataSourceFactory.createDataSource(), spec.buildUpon()
                .setPosition(start).setLength(length).build())
            val response = if (length >= 0) {
                newFixedLengthResponse(status, source.mimeType, input, length)
            } else {
                newChunkedResponse(status, source.mimeType, input)
            }
            response.addHeader("Accept-Ranges", "bytes")
            if (range != null) response.addHeader("Content-Range", "bytes $start-$end/$total")
            return cors(response)
        } catch (error: Exception) {
            Log.w(TAG, "serving the stream failed", error)
            input?.close()
            return cors(newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Stream unavailable"))
        } finally {
            dataSource.close()
        }
    }

    private fun rangeError(total: Long): Response = cors(newFixedLengthResponse(
        Response.Status.RANGE_NOT_SATISFIABLE, MIME_PLAINTEXT, "Invalid range",
    )).apply { if (total >= 0) addHeader("Content-Range", "bytes */$total") }

    private fun cors(response: Response): Response = response.apply {
        addHeader("Access-Control-Allow-Origin", "*")
        addHeader("Access-Control-Allow-Headers", "Range")
        addHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        addHeader("Access-Control-Expose-Headers", "Content-Range, Accept-Ranges, Content-Length")
    }

    companion object {
        fun create(
            context: Context,
            dataSourceFactory: DataSource.Factory,
            headersFor: (MusicPlayer.ResolvedStream) -> Map<String, String>,
        ): CastStreamServer {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            // A VPN also reports its underlying Wi-Fi transport: picking it handed the receiver
            // a 100.64.x.x tunnel address it could never reach, so nothing played.
            val address = manager.allNetworks.asSequence().filter { network ->
                val caps = manager.getNetworkCapabilities(network) ?: return@filter false
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            }.flatMap { manager.getLinkProperties(it)?.linkAddresses.orEmpty().asSequence() }
                .map { it.address }.filterIsInstance<Inet4Address>().firstOrNull { !it.isLoopbackAddress }
                ?.hostAddress ?: error("Connect your phone and Chromecast to the same Wi-Fi network")
            val server = CastStreamServer(context, address, dataSourceFactory, headersFor)
            try {
                server.start(SOCKET_READ_TIMEOUT, true)
                server.wakeLock.acquire()
                server.wifiLock.acquire()
                return server
            } catch (error: Exception) {
                server.stop()
                throw error
            }
        }
    }
}
