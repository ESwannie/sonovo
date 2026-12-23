package com.lastwave.app.ui.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.soundcloud.SoundCloudApi
import com.lastwave.app.data.soundcloud.SoundCloudAuthExpiredException
import com.lastwave.app.data.soundcloud.SoundCloudAuthManager
import com.lastwave.app.data.soundcloud.SoundCloudConnection
import com.lastwave.app.data.soundcloud.extractSoundCloudOAuthToken
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SoundCloudLoginUiState(
    val verifying: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class SoundCloudLoginViewModel @Inject constructor(
    private val authManager: SoundCloudAuthManager,
    private val soundCloudApi: SoundCloudApi,
) : ViewModel() {

    enum class Outcome { CONNECTED, INVALID_TOKEN, FAILED }

    val connection: StateFlow<SoundCloudConnection> = authManager.connection

    private val _uiState = MutableStateFlow(SoundCloudLoginUiState())
    val uiState: StateFlow<SoundCloudLoginUiState> = _uiState.asStateFlow()

    fun connectWithRawInput(rawInput: String, onOutcome: (Outcome) -> Unit) {
        val token = extractSoundCloudOAuthToken(rawInput)
        if (token.isNullOrBlank()) {
            _uiState.update { it.copy(error = "Could not find a SoundCloud oauth_token in that input.") }
            onOutcome(Outcome.INVALID_TOKEN)
            return
        }
        if (_uiState.value.verifying) return
        _uiState.update { it.copy(verifying = true, error = null) }
        viewModelScope.launch {
            try {
                val verified = soundCloudApi.verifyToken(token)
                authManager.connect(
                    oauthToken = verified.oauthToken,
                    userId = verified.userId,
                    username = verified.username,
                    permalinkUrl = verified.permalinkUrl,
                    avatarUrl = verified.avatarUrl,
                )
                _uiState.update { it.copy(verifying = false, error = null) }
                onOutcome(Outcome.CONNECTED)
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                _uiState.update { it.copy(verifying = false) }
            } catch (e: SoundCloudAuthExpiredException) {
                Log.w(TAG, "SoundCloud rejected oauth_token", e)
                _uiState.update {
                    it.copy(
                        verifying = false,
                        error = "SoundCloud did not accept that sign-in. Connect it again on your phone.",
                    )
                }
                onOutcome(Outcome.INVALID_TOKEN)
            } catch (e: Exception) {
                Log.w(TAG, "SoundCloud verification failed", e)
                _uiState.update {
                    it.copy(
                        verifying = false,
                        error = e.message ?: "Could not verify SoundCloud session.",
                    )
                }
                onOutcome(Outcome.FAILED)
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            authManager.signOut()
            _uiState.update { SoundCloudLoginUiState() }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    private companion object {
        const val TAG = "SoundCloudLogin"
    }
}
