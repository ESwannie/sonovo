package com.lastwave.app.data.soundcloud

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.lastwave.app.data.local.readSafely
import com.lastwave.app.data.local.recoverPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SoundCloudPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val connection: Flow<SoundCloudConnection> = dataStore.data
        .recoverPreferences("SoundCloudPreferences")
        .map { prefs ->
            val token = prefs.readSafely(OAUTH_TOKEN_KEY).orEmpty()
            val userId = prefs.readSafely(USER_ID_KEY) ?: 0L
            if (token.isBlank() || userId <= 0L) {
                SoundCloudConnection.DISCONNECTED
            } else {
                SoundCloudConnection(
                    oauthToken = token,
                    userId = userId,
                    username = prefs.readSafely(USERNAME_KEY).orEmpty().ifBlank { "SoundCloud" },
                    permalinkUrl = prefs.readSafely(PERMALINK_KEY)?.takeIf { it.isNotBlank() },
                    avatarUrl = prefs.readSafely(AVATAR_URL_KEY)?.takeIf { it.isNotBlank() },
                    connectedAtMillis = prefs.readSafely(CONNECTED_AT_KEY) ?: 0L,
                )
            }
        }

    suspend fun saveConnection(
        oauthToken: String,
        userId: Long,
        username: String,
        permalinkUrl: String?,
        avatarUrl: String?,
    ) {
        dataStore.edit { prefs ->
            prefs[OAUTH_TOKEN_KEY] = oauthToken
            prefs[USER_ID_KEY] = userId
            prefs[USERNAME_KEY] = username.ifBlank { "SoundCloud" }
            if (!permalinkUrl.isNullOrBlank()) prefs[PERMALINK_KEY] = permalinkUrl else prefs.remove(PERMALINK_KEY)
            if (!avatarUrl.isNullOrBlank()) prefs[AVATAR_URL_KEY] = avatarUrl else prefs.remove(AVATAR_URL_KEY)
            prefs[CONNECTED_AT_KEY] = System.currentTimeMillis()
        }
    }

    suspend fun clearConnection() {
        dataStore.edit { prefs ->
            prefs.remove(OAUTH_TOKEN_KEY)
            prefs.remove(USER_ID_KEY)
            prefs.remove(USERNAME_KEY)
            prefs.remove(PERMALINK_KEY)
            prefs.remove(AVATAR_URL_KEY)
            prefs.remove(CONNECTED_AT_KEY)
        }
    }

    suspend fun cachedClientId(): Pair<String, Long>? {
        val prefs = dataStore.data.recoverPreferences("SoundCloudPreferences").first()
        val id = prefs.readSafely(CLIENT_ID_KEY)?.takeIf { it.isNotBlank() } ?: return null
        val fetchedAt = prefs.readSafely(CLIENT_ID_FETCHED_AT_KEY) ?: 0L
        return id to fetchedAt
    }

    suspend fun saveClientId(clientId: String, fetchedAtMs: Long) {
        dataStore.edit { prefs ->
            prefs[CLIENT_ID_KEY] = clientId
            prefs[CLIENT_ID_FETCHED_AT_KEY] = fetchedAtMs
        }
    }

    private companion object {
        val OAUTH_TOKEN_KEY = stringPreferencesKey("sc_oauth_token")
        val USER_ID_KEY = longPreferencesKey("sc_user_id")
        val USERNAME_KEY = stringPreferencesKey("sc_username")
        val PERMALINK_KEY = stringPreferencesKey("sc_permalink")
        val AVATAR_URL_KEY = stringPreferencesKey("sc_avatar_url")
        val CONNECTED_AT_KEY = longPreferencesKey("sc_connected_at")
        val CLIENT_ID_KEY = stringPreferencesKey("sc_client_id")
        val CLIENT_ID_FETCHED_AT_KEY = longPreferencesKey("sc_client_id_fetched_at")
    }
}
