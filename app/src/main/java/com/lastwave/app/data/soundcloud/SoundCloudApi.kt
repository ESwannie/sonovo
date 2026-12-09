package com.lastwave.app.data.soundcloud

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val soundCloudJson = Json { ignoreUnknownKeys = true }

/**
 * SoundCloud `api-v2` client supporting both anonymous (`client_id`) and
 * signed-in (`Authorization: OAuth <token>`) requests.
 */
@Singleton
class SoundCloudApi @Inject constructor(
    private val http: OkHttpClient,
    private val clientIdProvider: SoundCloudClientIdProvider,
    private val authManager: SoundCloudAuthManager,
) {
    suspend fun verifyToken(oauthToken: String): SoundCloudConnection = withContext(Dispatchers.IO) {
        val cleanToken = oauthToken.trim()
        if (cleanToken.isBlank()) throw IllegalArgumentException("SoundCloud OAuth token cannot be empty")
        val body = executeJsonRequest(
            path = "/me",
            explicitOAuthToken = cleanToken,
            requireAuth = true,
        )
        val obj = soundCloudJson.parseToJsonElement(body).jsonObject
        val userId = obj.long("id") ?: throw IOException("SoundCloud /me response missing user id")
        val username = obj.str("username").orEmpty().ifBlank { obj.str("full_name").orEmpty().ifBlank { "SoundCloud" } }
        SoundCloudConnection(
            oauthToken = cleanToken,
            userId = userId,
            username = username,
            permalinkUrl = obj.str("permalink_url"),
            avatarUrl = upgradeSoundCloudArtwork(obj.str("avatar_url")),
            connectedAtMillis = System.currentTimeMillis(),
        )
    }

    suspend fun searchTracks(query: String, limit: Int = 25): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val body = executeJsonRequest(
            path = "/search/tracks",
            queryParams = mapOf("q" to trimmed, "limit" to limit.coerceIn(1, 50).toString()),
        )
        val collection = soundCloudJson.parseToJsonElement(body).jsonObject["collection"] as? JsonArray
            ?: return@withContext emptyList()
        collection.mapNotNull { elem -> (elem as? JsonObject)?.let(::parseTrackObject) }
    }

    suspend fun getTrack(trackId: Long): SoundCloudTrack = withContext(Dispatchers.IO) {
        val body = executeJsonRequest(path = "/tracks/$trackId")
        parseSoundCloudTrackJson(body) ?: throw IOException("Could not parse SoundCloud track $trackId")
    }

    suspend fun getTracksByIds(ids: List<Long>): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        val out = mutableListOf<SoundCloudTrack>()
        for (chunk in ids.distinct().chunked(50)) {
            currentCoroutineContext().ensureActive()
            val body = executeJsonRequest(
                path = "/tracks",
                queryParams = mapOf("ids" to chunk.joinToString(",")),
            )
            val arr = runCatching { soundCloudJson.parseToJsonElement(body).jsonArray }.getOrNull() ?: continue
            arr.mapNotNullTo(out) { (it as? JsonObject)?.let(::parseTrackObject) }
        }
        out
    }

    suspend fun resolveStream(trackId: Long): SoundCloudResolvedStream = withContext(Dispatchers.IO) {
        val track = getTrack(trackId)
        val candidates = rankSoundCloudTranscodings(track.transcodings)
        if (candidates.isEmpty()) {
            throw IOException("Track is not streamable on SoundCloud")
        }
        var lastError: Exception? = null
        for (chosen in candidates) {
            currentCoroutineContext().ensureActive()
            val signedUrl = try {
                fetchSignedTranscodingUrl(chosen.url, track.trackAuthorization)
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "SoundCloud transcoding preset=${chosen.preset} proto=${chosen.protocol} failed: ${e.message}")
                lastError = e
                continue
            }
            val lowerMime = chosen.mimeType.lowercase()
            val lowerPreset = chosen.preset.lowercase()
            val isHls = chosen.protocol.equals("hls", ignoreCase = true) ||
                signedUrl.substringBefore('?').endsWith(".m3u8", ignoreCase = true) ||
                lowerMime.contains("mpegurl")
            val isOpus = lowerMime.contains("opus") || lowerPreset.contains("opus")
            val isAac = lowerMime.contains("mp4") || lowerMime.contains("aac") || lowerPreset.contains("aac")
            val mimeType = when {
                isHls -> "application/x-mpegURL"
                isOpus -> "audio/ogg"
                isAac -> "audio/mp4"
                else -> "audio/mpeg"
            }
            val codec = when {
                isAac -> "AAC"
                isOpus -> "OPUS"
                else -> "MP3"
            }
            val bitrateKbps = when {
                lowerPreset.contains("256") || chosen.quality.equals("hq", ignoreCase = true) -> 256
                lowerPreset.contains("160") -> 160
                lowerPreset.contains("96") -> 96
                isOpus -> 64
                else -> 128
            }
            return@withContext SoundCloudResolvedStream(
                url = signedUrl,
                mimeType = mimeType,
                bitrateKbps = bitrateKbps,
                audioCodec = codec,
                isPreview = track.isPreview || chosen.snipped,
            )
        }
        throw lastError ?: IOException("All SoundCloud transcodings failed for track $trackId")
    }

    suspend fun resolveUrl(rawUrl: String): SoundCloudResolvedEntity? = withContext(Dispatchers.IO) {
        val canonicalUrl = expandShortLinkIfNeeded(rawUrl.trim())
        val body = executeJsonRequest(
            path = "/resolve",
            queryParams = mapOf("url" to canonicalUrl),
        )
        val obj = soundCloudJson.parseToJsonElement(body).jsonObject
        when (obj.str("kind")?.lowercase()) {
            "track" -> parseTrackObject(obj)?.let { SoundCloudResolvedEntity.Track(it) }
            "playlist" -> parsePlaylistObject(obj)?.let { parsed ->
                SoundCloudResolvedEntity.Playlist(hydratePlaylist(parsed, obj))
            }
            "user" -> {
                val userId = obj.long("id") ?: return@withContext null
                val username = obj.str("username").orEmpty().ifBlank { "SoundCloud" }
                val tracks = getUserTracks(userId, limit = 30)
                SoundCloudResolvedEntity.User(id = userId, username = username, tracks = tracks)
            }
            else -> null
        }
    }

    suspend fun searchUsers(query: String, limit: Int = 10): List<SoundCloudUser> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val body = executeJsonRequest(
            path = "/search/users",
            queryParams = mapOf("q" to trimmed, "limit" to limit.coerceIn(1, 30).toString()),
        )
        val collection = soundCloudJson.parseToJsonElement(body).jsonObject["collection"] as? JsonArray
            ?: return@withContext emptyList()
        collection.mapNotNull { (it as? JsonObject)?.let(::parseUserObject) }
    }

    suspend fun getUser(userId: Long): SoundCloudUser = withContext(Dispatchers.IO) {
        val body = executeJsonRequest(path = "/users/$userId")
        parseSoundCloudUserJson(body) ?: throw IOException("Could not parse SoundCloud user $userId")
    }

    suspend fun getUserTopTracks(userId: Long, limit: Int = 20): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        val body = executeJsonRequest(
            path = "/users/$userId/toptracks",
            queryParams = mapOf("limit" to limit.coerceIn(1, 50).toString()),
        )
        val collection = soundCloudJson.parseToJsonElement(body).jsonObject["collection"] as? JsonArray
            ?: return@withContext emptyList()
        collection.mapNotNull { (it as? JsonObject)?.let(::parseTrackObject) }
    }

    suspend fun getUserPublicPlaylists(userId: Long, limit: Int = 30): List<SoundCloudPlaylist> = withContext(Dispatchers.IO) {
        val byId = LinkedHashMap<Long, SoundCloudPlaylist>()
        for (suffix in listOf("playlists_without_albums", "albums")) {
            runCatching {
                val body = executeJsonRequest(
                    path = "/users/$userId/$suffix",
                    queryParams = mapOf("limit" to limit.coerceIn(1, 50).toString()),
                )
                val arr = soundCloudJson.parseToJsonElement(body).jsonObject["collection"] as? JsonArray
                arr?.forEach { elem ->
                    (elem as? JsonObject)?.let(::parsePlaylistObject)?.let { byId.putIfAbsent(it.id, it) }
                }
            }.onFailure { err ->
                if (err is CancellationException) currentCoroutineContext().ensureActive()
            }
        }
        byId.values.toList()
    }

    suspend fun getUserRepostsPage(
        userId: Long,
        limit: Int = 50,
        nextHref: String? = null,
    ): SoundCloudTrackPage = withContext(Dispatchers.IO) {
        val body = if (!nextHref.isNullOrBlank()) {
            executeJsonUrl(nextHref)
        } else {
            executeJsonRequest(
                path = "/stream/users/$userId/reposts",
                queryParams = mapOf(
                    "limit" to limit.coerceIn(1, 50).toString(),
                    "linked_partitioning" to "1",
                ),
            )
        }
        val root = soundCloudJson.parseToJsonElement(body).jsonObject
        val collection = root["collection"] as? JsonArray
        val tracks = collection?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val trackObj = obj["track"] as? JsonObject ?: return@mapNotNull null
            parseTrackObject(trackObj)
        }.orEmpty()
        SoundCloudTrackPage(tracks = tracks, nextHref = root.str("next_href"))
    }

    suspend fun getUserReposts(userId: Long, limit: Int = 30): List<SoundCloudTrack> =
        getUserRepostsPage(userId, limit).tracks

    suspend fun getArtistProfile(userId: Long): SoundCloudArtistProfile = coroutineScope {
        val userDef = async { getUser(userId) }
        val topDef = async { runCatching { getUserTopTracks(userId, 15) }.getOrDefault(emptyList()) }
        val tracksDef = async { runCatching { getUserTracksPage(userId, 50) }.getOrDefault(SoundCloudTrackPage()) }
        val playlistsDef = async { runCatching { getUserPublicPlaylists(userId, 50) }.getOrDefault(emptyList()) }
        val repostsDef = async { runCatching { getUserRepostsPage(userId, 50) }.getOrDefault(SoundCloudTrackPage()) }
        val tracksPage = tracksDef.await()
        val repostsPage = repostsDef.await()
        SoundCloudArtistProfile(
            user = userDef.await(),
            topTracks = topDef.await(),
            tracks = tracksPage.tracks,
            tracksNextHref = tracksPage.nextHref,
            playlists = playlistsDef.await(),
            reposts = repostsPage.tracks,
            repostsNextHref = repostsPage.nextHref,
        )
    }

    suspend fun getUserTracksPage(
        userId: Long,
        limit: Int = 50,
        nextHref: String? = null,
    ): SoundCloudTrackPage = withContext(Dispatchers.IO) {
        val body = if (!nextHref.isNullOrBlank()) {
            executeJsonUrl(nextHref)
        } else {
            executeJsonRequest(
                path = "/users/$userId/tracks",
                queryParams = mapOf(
                    "limit" to limit.coerceIn(1, 50).toString(),
                    "linked_partitioning" to "1",
                ),
            )
        }
        val root = soundCloudJson.parseToJsonElement(body).jsonObject
        val collection = root["collection"] as? JsonArray
        val tracks = collection?.mapNotNull { (it as? JsonObject)?.let(::parseTrackObject) }.orEmpty()
        SoundCloudTrackPage(tracks = tracks, nextHref = root.str("next_href"))
    }

    suspend fun getUserTracks(userId: Long, limit: Int = 30): List<SoundCloudTrack> =
        getUserTracksPage(userId, limit).tracks

    suspend fun getStreamFeed(limit: Int = 30): List<SoundCloudStreamItem> = withContext(Dispatchers.IO) {
        ensureConnectedAccount()
        val body = executeJsonRequest(
            path = "/stream",
            queryParams = mapOf("limit" to limit.coerceIn(1, 50).toString()),
            requireAuth = true,
        )
        parseSoundCloudStreamCollection(body)
    }

    suspend fun getLikedTracks(limit: Int = 50): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        val account = ensureConnectedAccount()
        val body = executeJsonRequest(
            path = "/users/${account.userId}/track_likes",
            queryParams = mapOf("limit" to limit.coerceIn(1, 100).toString()),
            requireAuth = true,
        )
        val collection = soundCloudJson.parseToJsonElement(body).jsonObject["collection"] as? JsonArray
            ?: return@withContext emptyList()
        collection.mapNotNull { elem ->
            val itemObj = elem as? JsonObject ?: return@mapNotNull null
            val trackObj = itemObj["track"] as? JsonObject ?: return@mapNotNull null
            parseTrackObject(trackObj)
        }
    }

    suspend fun getUserPlaylists(limit: Int = 30): List<SoundCloudPlaylist> = withContext(Dispatchers.IO) {
        val account = ensureConnectedAccount()
        val byId = LinkedHashMap<Long, SoundCloudPlaylist>()

        runCatching {
            val ownBody = executeJsonRequest(
                path = "/users/${account.userId}/playlists_without_albums",
                queryParams = mapOf("limit" to limit.coerceIn(1, 50).toString()),
                requireAuth = true,
            )
            val ownArr = soundCloudJson.parseToJsonElement(ownBody).jsonObject["collection"] as? JsonArray
            ownArr?.forEach { elem ->
                (elem as? JsonObject)?.let(::parsePlaylistObject)?.let { byId[it.id] = it }
            }
        }.onFailure { err ->
            if (err is SoundCloudAuthExpiredException) throw err
            if (err is CancellationException) currentCoroutineContext().ensureActive()
            Log.w(TAG, "Failed fetching owned SoundCloud playlists: ${err.message}")
        }

        runCatching {
            val likedBody = executeJsonRequest(
                path = "/users/${account.userId}/playlist_likes",
                queryParams = mapOf("limit" to limit.coerceIn(1, 50).toString()),
                requireAuth = true,
            )
            val likedArr = soundCloudJson.parseToJsonElement(likedBody).jsonObject["collection"] as? JsonArray
            likedArr?.forEach { elem ->
                val wrapper = elem as? JsonObject ?: return@forEach
                val plObj = wrapper["playlist"] as? JsonObject ?: return@forEach
                parsePlaylistObject(plObj)?.let { byId.putIfAbsent(it.id, it) }
            }
        }.onFailure { err ->
            if (err is SoundCloudAuthExpiredException) throw err
            if (err is CancellationException) currentCoroutineContext().ensureActive()
            Log.w(TAG, "Failed fetching liked SoundCloud playlists: ${err.message}")
        }

        byId.values.toList()
    }

    suspend fun getPlaylist(playlistId: Long): SoundCloudPlaylist = withContext(Dispatchers.IO) {
        val body = executeJsonRequest(path = "/playlists/$playlistId")
        val obj = soundCloudJson.parseToJsonElement(body).jsonObject
        val parsed = parsePlaylistObject(obj)
            ?: throw IOException("Could not parse SoundCloud playlist $playlistId")
        hydratePlaylist(parsed, obj)
    }

    suspend fun likeTrack(trackId: Long): Boolean = withContext(Dispatchers.IO) {
        setTrackLike(trackId, liked = true)
    }

    suspend fun unlikeTrack(trackId: Long): Boolean = withContext(Dispatchers.IO) {
        setTrackLike(trackId, liked = false)
    }

    private suspend fun setTrackLike(trackId: Long, liked: Boolean): Boolean {
        val account = authManager.awaitLoadedConnection()
        if (!account.isConnected) return false
        return try {
            executeMutation(
                method = if (liked) "PUT" else "DELETE",
                path = "/users/${account.userId}/track_likes/$trackId",
            )
            true
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            false
        } catch (e: Exception) {
            Log.w(TAG, "SoundCloud ${if (liked) "like" else "unlike"} failed for $trackId: ${e.message}")
            false
        }
    }

    private suspend fun hydratePlaylist(
        parsed: SoundCloudPlaylist,
        rawPlaylist: JsonObject,
    ): SoundCloudPlaylist {
        val rawTracks = rawPlaylist["tracks"] as? JsonArray ?: return parsed
        val orderedIds = mutableListOf<Long>()
        val resolvedById = HashMap<Long, SoundCloudTrack>()
        for (elem in rawTracks) {
            val obj = elem as? JsonObject ?: continue
            val id = obj.long("id") ?: continue
            orderedIds += id
            val full = parseTrackObject(obj)
            if (full != null && full.title.isNotBlank()) {
                resolvedById[id] = full
            }
        }
        val missingIds = orderedIds.filter { it !in resolvedById }
        if (missingIds.isNotEmpty()) {
            getTracksByIds(missingIds).forEach { resolvedById[it.id] = it }
        }
        val hydrated = orderedIds.mapNotNull { resolvedById[it] }
        return parsed.copy(
            tracks = hydrated,
            trackCount = maxOf(parsed.trackCount, hydrated.size),
        )
    }

    private suspend fun fetchSignedTranscodingUrl(
        transcodingUrl: String,
        trackAuthorization: String?,
    ): String {
        val authHeader = authManager.authorizationHeader()
        var attempt = 0
        var lastCode = 0
        while (attempt < 2) {
            val clientId = clientIdProvider.getClientId(forceRefresh = attempt > 0)
            val httpUrl = transcodingUrl.toHttpUrl().newBuilder()
                .setQueryParameter("client_id", clientId)
                .apply {
                    if (!trackAuthorization.isNullOrBlank()) {
                        setQueryParameter("track_authorization", trackAuthorization)
                    }
                }
                .build()
            val req = Request.Builder()
                .url(httpUrl)
                .header("User-Agent", SoundCloudClientIdProvider.SOUNDCLOUD_USER_AGENT)
                .apply { if (authHeader != null) header("Authorization", authHeader) }
                .build()
            http.newCall(req).execute().use { res ->
                lastCode = res.code
                val body = res.body?.string().orEmpty()
                if (res.isSuccessful) {
                    val signed = soundCloudJson.parseToJsonElement(body).jsonObject.str("url")
                    if (!signed.isNullOrBlank()) return signed
                    throw IOException("SoundCloud transcoding returned empty stream URL")
                }
                if ((res.code == 401 || res.code == 403) && attempt == 0) {
                    attempt++
                } else {
                    throw IOException("SoundCloud transcoding failed (HTTP ${res.code})")
                }
            }
        }
        throw IOException("SoundCloud transcoding failed after client_id refresh (HTTP $lastCode)")
    }

    private suspend fun expandShortLinkIfNeeded(url: String): String {
        if (!url.contains("on.soundcloud.com", ignoreCase = true)) return url
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", SoundCloudClientIdProvider.SOUNDCLOUD_USER_AGENT)
                .build()
            http.newCall(req).execute().use { res ->
                res.request.url.toString()
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            url
        } catch (e: IOException) {
            Log.w(TAG, "Failed expanding SoundCloud short link $url: ${e.message}")
            url
        }
    }

    private suspend fun ensureConnectedAccount(): SoundCloudConnection {
        val account = authManager.awaitLoadedConnection()
        if (!account.isConnected) throw SoundCloudAuthExpiredException("Connect your SoundCloud account first.")
        return account
    }

    private suspend fun executeJsonUrl(
        fullUrl: String,
        requireAuth: Boolean = false,
    ): String {
        val authHeader = authManager.authorizationHeader()
        if (requireAuth && authHeader == null) throw SoundCloudAuthExpiredException()
        var attempt = 0
        var lastCode = 0
        while (attempt < 2) {
            val clientId = clientIdProvider.getClientId(forceRefresh = attempt > 0)
            val httpUrl = fullUrl.toHttpUrl().newBuilder()
                .setQueryParameter("client_id", clientId)
                .build()
            val request = Request.Builder()
                .url(httpUrl)
                .header("User-Agent", SoundCloudClientIdProvider.SOUNDCLOUD_USER_AGENT)
                .header("Accept", "application/json")
                .apply { if (authHeader != null) header("Authorization", authHeader) }
                .build()
            http.newCall(request).execute().use { response ->
                lastCode = response.code
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) return body
                if ((response.code == 401 || response.code == 403) && attempt == 0) {
                    attempt++
                } else if (response.code == 401 && requireAuth) {
                    throw SoundCloudAuthExpiredException()
                } else {
                    throw IOException("SoundCloud paginated request failed (HTTP ${response.code})")
                }
            }
        }
        throw IOException("SoundCloud paginated request failed after refresh (HTTP $lastCode)")
    }

    private suspend fun executeJsonRequest(
        path: String,
        queryParams: Map<String, String> = emptyMap(),
        explicitOAuthToken: String? = null,
        requireAuth: Boolean = false,
    ): String {
        val authHeader = explicitOAuthToken?.takeIf { it.isNotBlank() }?.let { "OAuth $it" }
            ?: authManager.authorizationHeader()
        if (requireAuth && authHeader == null) {
            throw SoundCloudAuthExpiredException()
        }

        var attempt = 0
        var lastCode = 0
        while (attempt < 2) {
            val clientId = clientIdProvider.getClientId(forceRefresh = attempt > 0)
            val urlBuilder = "$API_BASE$path".toHttpUrl().newBuilder()
                .setQueryParameter("client_id", clientId)
            for ((k, v) in queryParams) {
                urlBuilder.setQueryParameter(k, v)
            }
            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("User-Agent", SoundCloudClientIdProvider.SOUNDCLOUD_USER_AGENT)
                .header("Accept", "application/json")
                .apply { if (authHeader != null) header("Authorization", authHeader) }
                .build()
            http.newCall(request).execute().use { response ->
                lastCode = response.code
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) return body
                if ((response.code == 401 || response.code == 403) && attempt == 0) {
                    attempt++
                } else if (response.code == 401 && requireAuth) {
                    throw SoundCloudAuthExpiredException()
                } else {
                    throw IOException("SoundCloud API $path failed (HTTP ${response.code})")
                }
            }
        }
        if (lastCode == 401 && requireAuth) throw SoundCloudAuthExpiredException()
        throw IOException("SoundCloud API $path failed after refresh (HTTP $lastCode)")
    }

    private suspend fun executeMutation(method: String, path: String) {
        val authHeader = authManager.authorizationHeader() ?: throw SoundCloudAuthExpiredException()
        val clientId = clientIdProvider.getClientId()
        val url = "$API_BASE$path".toHttpUrl().newBuilder()
            .setQueryParameter("client_id", clientId)
            .build()
        val body = if (method == "PUT") "{}".toRequestBody("application/json".toMediaType()) else null
        val request = Request.Builder()
            .url(url)
            .method(method, body)
            .header("User-Agent", SoundCloudClientIdProvider.SOUNDCLOUD_USER_AGENT)
            .header("Authorization", authHeader)
            .build()
        http.newCall(request).execute().use { response ->
            if (response.code == 401) throw SoundCloudAuthExpiredException()
            if (!response.isSuccessful) {
                throw IOException("SoundCloud $method $path failed (HTTP ${response.code})")
            }
        }
    }

    private companion object {
        const val TAG = "SoundCloudApi"
        const val API_BASE = "https://api-v2.soundcloud.com"
    }
}

internal fun parseSoundCloudTrackJson(rawJson: String): SoundCloudTrack? = runCatching {
    parseTrackObject(soundCloudJson.parseToJsonElement(rawJson).jsonObject)
}.getOrNull()

internal fun parseSoundCloudUserJson(rawJson: String): SoundCloudUser? = runCatching {
    parseUserObject(soundCloudJson.parseToJsonElement(rawJson).jsonObject)
}.getOrNull()

internal fun parseSoundCloudStreamCollection(rawJson: String): List<SoundCloudStreamItem> {
    val root = runCatching { soundCloudJson.parseToJsonElement(rawJson).jsonObject }.getOrNull()
        ?: return emptyList()
    val collection = root["collection"] as? JsonArray ?: return emptyList()
    return collection.mapNotNull { elem ->
        val item = elem as? JsonObject ?: return@mapNotNull null
        val type = item.str("type").orEmpty()
        val trackObj = item["track"] as? JsonObject ?: return@mapNotNull null
        val track = parseTrackObject(trackObj) ?: return@mapNotNull null
        val isRepost = type.contains("repost", ignoreCase = true)
        val reposter = if (isRepost) (item["user"] as? JsonObject)?.str("username") else null
        SoundCloudStreamItem(
            track = track,
            isRepost = isRepost,
            reposterName = reposter,
            createdAt = item.str("created_at"),
        )
    }
}

internal fun rankSoundCloudTranscodings(
    transcodings: List<SoundCloudTranscoding>,
): List<SoundCloudTranscoding> {
    if (transcodings.isEmpty()) return emptyList()
    val full = transcodings.filterNot { it.snipped }
    val snipped = transcodings.filter { it.snipped }
    fun priority(t: SoundCloudTranscoding): Int {
        val lowerMime = t.mimeType.lowercase()
        val lowerPreset = t.preset.lowercase()
        val isProg = t.protocol.equals("progressive", ignoreCase = true)
        val isHls = t.protocol.equals("hls", ignoreCase = true)
        // "audio/mpegurl" + "abr_*" are adaptive stub manifests that frequently 404.
        val isAbr = lowerMime.contains("mpegurl") || lowerPreset.startsWith("abr")
        val isOpus = lowerMime.contains("opus") || lowerPreset.contains("opus")
        val isAac = lowerMime.contains("mp4") || lowerMime.contains("aac") || lowerPreset.contains("aac")
        val isMp3 = (!isAbr && lowerMime.contains("audio/mpeg")) || lowerPreset.contains("mp3")
        val isHq = t.quality.equals("hq", ignoreCase = true) || lowerPreset.contains("256")
        val isAac160 = isAac && (lowerPreset.contains("160") || t.quality.equals("sq", ignoreCase = true))
        return when {
            isAbr -> 99
            isProg && isHq -> 0
            isProg && (isMp3 || isAac || isOpus) -> 1
            isProg -> 2
            isHls && isHq -> 3
            isHls && isAac160 -> 4
            isHls && isOpus -> 5
            isHls && isMp3 -> 6
            isHls && isAac -> 7
            isHls -> 8
            else -> 9
        }
    }
    return full.sortedBy(::priority) + snipped.sortedBy(::priority)
}

internal fun selectBestSoundCloudTranscoding(
    transcodings: List<SoundCloudTranscoding>,
): SoundCloudTranscoding? = rankSoundCloudTranscodings(transcodings).firstOrNull()

private fun parseTrackObject(obj: JsonObject): SoundCloudTrack? {
    val id = obj.long("id") ?: return null
    val title = obj.str("title").orEmpty().trim()
    val userObj = obj["user"] as? JsonObject
    val artist = userObj?.str("username").orEmpty().trim().ifBlank { "Unknown artist" }
    val artistId = userObj?.long("id") ?: 0L
    val artwork = obj.str("artwork_url") ?: userObj?.str("avatar_url")
    val permalink = obj.str("permalink_url").orEmpty()
    val duration = obj.long("full_duration") ?: obj.long("duration") ?: 0L
    val policy = obj.str("policy").orEmpty()
    val transcodings = ((obj["media"] as? JsonObject)?.get("transcodings") as? JsonArray)
        ?.mapNotNull { elem -> (elem as? JsonObject)?.let(::parseTranscodingObject) }
        ?: emptyList()
    val isPreview = policy.equals("SNIP", ignoreCase = true) ||
        (transcodings.isNotEmpty() && transcodings.all { it.snipped })
    return SoundCloudTrack(
        id = id,
        title = title,
        artist = artist,
        artistId = artistId,
        artworkUrl = artwork,
        permalinkUrl = permalink,
        durationMs = duration,
        isPreview = isPreview,
        trackAuthorization = obj.str("track_authorization"),
        transcodings = transcodings,
    )
}

private fun parseTranscodingObject(obj: JsonObject): SoundCloudTranscoding? {
    val url = obj.str("url")?.takeIf { it.isNotBlank() } ?: return null
    val format = obj["format"] as? JsonObject
    return SoundCloudTranscoding(
        url = url,
        preset = obj.str("preset").orEmpty(),
        protocol = format?.str("protocol").orEmpty(),
        mimeType = format?.str("mime_type").orEmpty(),
        quality = obj.str("quality").orEmpty().ifBlank { "sq" },
        snipped = obj["snipped"]?.jsonPrimitive?.booleanOrNull ?: false,
    )
}

private fun parseUserObject(obj: JsonObject): SoundCloudUser? {
    val id = obj.long("id") ?: return null
    val username = obj.str("username").orEmpty().trim().ifBlank {
        obj.str("full_name").orEmpty().trim().ifBlank { "SoundCloud Artist" }
    }
    val bannerUrl = ((obj["visuals"] as? JsonObject)?.get("visuals") as? JsonArray)
        ?.firstOrNull()
        ?.let { (it as? JsonObject)?.str("visual_url") }
    return SoundCloudUser(
        id = id,
        username = username,
        fullName = obj.str("full_name"),
        avatarUrl = obj.str("avatar_url"),
        bannerUrl = bannerUrl,
        description = obj.str("description"),
        followersCount = obj["followers_count"]?.jsonPrimitive?.intOrNull ?: 0,
        trackCount = obj["track_count"]?.jsonPrimitive?.intOrNull ?: 0,
        playlistCount = obj["playlist_count"]?.jsonPrimitive?.intOrNull ?: 0,
        permalinkUrl = obj.str("permalink_url").orEmpty(),
        verified = obj["verified"]?.jsonPrimitive?.booleanOrNull ?: false,
    )
}

private fun parsePlaylistObject(obj: JsonObject): SoundCloudPlaylist? {
    val id = obj.long("id") ?: return null
    val title = obj.str("title").orEmpty().trim().ifBlank { "Untitled playlist" }
    val userObj = obj["user"] as? JsonObject
    val creator = userObj?.str("username").orEmpty().trim().ifBlank { "SoundCloud" }
    val tracks = (obj["tracks"] as? JsonArray)
        ?.mapNotNull { elem ->
            (elem as? JsonObject)?.let(::parseTrackObject)?.takeIf { it.title.isNotBlank() }
        }
        ?: emptyList()
    val trackCount = obj["track_count"]?.jsonPrimitive?.intOrNull ?: tracks.size
    return SoundCloudPlaylist(
        id = id,
        title = title,
        creator = creator,
        artworkUrl = obj.str("artwork_url") ?: tracks.firstOrNull()?.artworkUrl ?: userObj?.str("avatar_url"),
        permalinkUrl = obj.str("permalink_url").orEmpty(),
        trackCount = trackCount,
        tracks = tracks,
    )
}

private fun JsonObject.str(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it != "null" && it.isNotBlank() }

private fun JsonObject.long(key: String): Long? =
    this[key]?.jsonPrimitive?.longOrNull
