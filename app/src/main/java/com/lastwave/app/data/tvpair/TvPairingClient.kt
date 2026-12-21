package com.lastwave.app.data.tvpair

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TvPairingClient @Inject constructor(
    private val httpClient: OkHttpClient,
) {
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
                throw IllegalArgumentException("Enter the 6-character code shown on your TV.")
            }
            if (payload.cookieHeader.isBlank()) {
                throw IllegalStateException("Connect YouTube Music on your phone first.")
            }

            val bodyJson = json.encodeToString(
                TvPairingWireRequest.serializer(),
                TvPairingWireRequest(code = normalizedCode, token = token.trim(), payload = payload),
            )
            val client = httpClient.newBuilder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .build()
            val request = Request.Builder()
                .url("http://$cleanHost:$port/pair")
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val reason = resp.body?.string()?.trim().orEmpty().ifBlank { "HTTP ${resp.code}" }
                    throw IOException("TV refused pairing ($reason). Check the code and retry.")
                }
            }
        }
    }
}
