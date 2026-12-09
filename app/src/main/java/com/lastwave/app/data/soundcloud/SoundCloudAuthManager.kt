package com.lastwave.app.data.soundcloud

import android.util.Log
import android.webkit.CookieManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the connected SoundCloud account's OAuth token and profile identity.
 * Token is captured by [com.lastwave.app.ui.settings.SoundCloudLoginScreen]'s
 * WebView sign-in flow or pasted manually, and persisted via [SoundCloudPreferences].
 */
@Singleton
class SoundCloudAuthManager @Inject constructor(
    private val preferences: SoundCloudPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val connectionLoaded = CompletableDeferred<Unit>()
    private val _connection = MutableStateFlow(SoundCloudConnection.DISCONNECTED)
    val connection: StateFlow<SoundCloudConnection> = _connection.asStateFlow()

    init {
        scope.launch {
            runCatching {
                preferences.connection.collect {
                    _connection.value = it
                    connectionLoaded.complete(Unit)
                }
            }.onFailure {
                connectionLoaded.complete(Unit)
                Log.w(TAG, "Failed to observe SoundCloud connection", it)
            }
        }
    }

    suspend fun awaitLoadedConnection(): SoundCloudConnection {
        connectionLoaded.await()
        return connection.value
    }

    fun authorizationHeader(account: SoundCloudConnection = connection.value): String? =
        account.oauthToken.takeIf { it.isNotBlank() }?.let { "OAuth $it" }

    suspend fun connect(
        oauthToken: String,
        userId: Long,
        username: String,
        permalinkUrl: String?,
        avatarUrl: String?,
    ) {
        val cleanToken = oauthToken.trim()
        if (cleanToken.isBlank() || userId <= 0L) return
        val name = username.ifBlank { "SoundCloud" }
        // Optimistic update avoids racing with DataStore collection right after login.
        _connection.value = SoundCloudConnection(
            oauthToken = cleanToken,
            userId = userId,
            username = name,
            permalinkUrl = permalinkUrl,
            avatarUrl = avatarUrl,
            connectedAtMillis = System.currentTimeMillis(),
        )
        preferences.saveConnection(cleanToken, userId, name, permalinkUrl, avatarUrl)
    }

    /** Clears SoundCloud session without wiping unrelated YouTube/Spotify WebView cookies. */
    suspend fun signOut() {
        _connection.value = SoundCloudConnection.DISCONNECTED
        preferences.clearConnection()
        runCatching {
            withContext(Dispatchers.Main) {
                val cm = CookieManager.getInstance()
                val expire = "oauth_token=; Max-Age=0; Path=/; Domain=.soundcloud.com"
                cm.setCookie("https://soundcloud.com", expire)
                cm.setCookie("https://m.soundcloud.com", expire)
                cm.setCookie("https://soundcloud.com", "oauth_token=; Max-Age=0; Path=/")
                cm.flush()
            }
        }
    }

    private companion object {
        const val TAG = "SoundCloudAuthManager"
    }
}
