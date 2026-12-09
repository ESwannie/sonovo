package com.lastwave.app.data.soundcloud

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Discovers and caches SoundCloud's public web `client_id` from SoundCloud's
 * frontend JS bundles. Refreshes under a [Mutex] when stale or rejected.
 */
@Singleton
class SoundCloudClientIdProvider @Inject constructor(
    private val http: OkHttpClient,
    private val preferences: SoundCloudPreferences,
) {
    private val mutex = Mutex()

    @Volatile
    private var memoryClientId: String? = null

    @Volatile
    private var memoryFetchedAtMs: Long = 0L

    suspend fun getClientId(forceRefresh: Boolean = false): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = memoryClientId
            if (!cached.isNullOrBlank() && now - memoryFetchedAtMs < CLIENT_ID_TTL_MS) {
                return@withContext cached
            }
        }

        mutex.withLock {
            val lockNow = System.currentTimeMillis()
            if (!forceRefresh) {
                val cached = memoryClientId
                if (!cached.isNullOrBlank() && lockNow - memoryFetchedAtMs < CLIENT_ID_TTL_MS) {
                    return@withLock cached
                }
                val persisted = preferences.cachedClientId()
                if (persisted != null && persisted.first.isNotBlank() && lockNow - persisted.second < CLIENT_ID_TTL_MS) {
                    memoryClientId = persisted.first
                    memoryFetchedAtMs = persisted.second
                    return@withLock persisted.first
                }
            }

            val fresh = scrapeClientId()
            memoryClientId = fresh
            memoryFetchedAtMs = System.currentTimeMillis()
            preferences.saveClientId(fresh, memoryFetchedAtMs)
            Log.i(TAG, "Refreshed SoundCloud client_id")
            fresh
        }
    }

    private suspend fun scrapeClientId(): String {
        val pageHtml = fetchText(SOUNDCLOUD_HOME_URL)
            ?: throw IOException("Could not load SoundCloud homepage for client_id discovery")
        val assetUrls = extractSoundCloudAssetUrls(pageHtml)
        if (assetUrls.isEmpty()) {
            throw IOException("No SoundCloud asset scripts found on homepage")
        }
        for (assetUrl in assetUrls) {
            currentCoroutineContext().ensureActive()
            val script = fetchText(assetUrl) ?: continue
            val candidate = extractSoundCloudClientId(script)
            if (!candidate.isNullOrBlank()) return candidate
        }
        throw IOException("Could not extract SoundCloud client_id from web bundles")
    }

    private suspend fun fetchText(url: String): String? = try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", SOUNDCLOUD_USER_AGENT)
            .header("Accept", "*/*")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.string()
        }
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        null
    } catch (e: IOException) {
        Log.w(TAG, "SoundCloud fetch failed for $url: ${e.message}")
        null
    }

    companion object {
        private const val TAG = "SoundCloudClientId"
        private const val SOUNDCLOUD_HOME_URL = "https://soundcloud.com/"
        private const val CLIENT_ID_TTL_MS = 24L * 60L * 60L * 1000L
        internal const val SOUNDCLOUD_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}

private val ASSET_SCRIPT_REGEX =
    Regex("""<script[^>]+src="(https://a-v2\.sndcdn\.com/assets/[^"]+\.js)"""")
private val CLIENT_ID_ASSIGN_REGEX =
    Regex("""client_id\s*[:=]\s*["']([a-zA-Z0-9]{20,40})["']""")
private val CLIENT_ID_QUERY_REGEX =
    Regex("""client_id=([a-zA-Z0-9]{20,40})""")

/** Returns SoundCloud JS asset URLs in reverse order (config bundle sits near the end). */
internal fun extractSoundCloudAssetUrls(html: String): List<String> =
    ASSET_SCRIPT_REGEX.findAll(html)
        .map { it.groupValues[1] }
        .toList()
        .asReversed()

internal fun extractSoundCloudClientId(scriptBody: String): String? =
    CLIENT_ID_ASSIGN_REGEX.find(scriptBody)?.groupValues?.get(1)
        ?: CLIENT_ID_QUERY_REGEX.find(scriptBody)?.groupValues?.get(1)
