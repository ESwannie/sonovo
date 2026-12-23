package com.lastwave.app.ui.settings

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.soundcloud.extractSoundCloudOAuthToken
import com.lastwave.app.ui.common.ExpressiveHeader

private const val SOUNDCLOUD_LOGIN_URL = "https://soundcloud.com/signin"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SoundCloudLoginScreen(
    onBack: () -> Unit,
    onConnected: () -> Unit,
    viewModel: SoundCloudLoginViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var popups by remember { mutableStateOf<LoginPopupClient?>(null) }
    var popupOpen by remember { mutableStateOf(false) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var showManualDialog by remember { mutableStateOf(false) }
    var manualTokenInput by remember { mutableStateOf("") }
    var lastCapturedToken by remember { mutableStateOf<String?>(null) }

    fun handleOutcome(outcome: SoundCloudLoginViewModel.Outcome) {
        if (outcome == SoundCloudLoginViewModel.Outcome.CONNECTED) {
            Toast.makeText(context, "SoundCloud connected", Toast.LENGTH_SHORT).show()
            onConnected()
        }
    }

    fun inspectCookies() {
        if (connection.isConnected || uiState.verifying) return
        val cm = CookieManager.getInstance()
        val rawCookies = listOf("https://soundcloud.com", "https://m.soundcloud.com")
            .mapNotNull { cm.getCookie(it)?.takeIf(String::isNotBlank) }
            .joinToString("; ")
        val token = extractSoundCloudOAuthToken(rawCookies) ?: return
        if (token == lastCapturedToken) return
        lastCapturedToken = token
        viewModel.connectWithRawInput(token, ::handleOutcome)
    }

    BackHandler(popupOpen) { popups?.closePopup() }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ExpressiveHeader(
                title = "SoundCloud",
                subtitle = if (connection.isConnected) "Signed in as ${connection.username}" else "Sign in to sync likes, stream & playlists",
                onBack = onBack,
                actions = {
                    if (!connection.isConnected) {
                        IconButton(onClick = { showManualDialog = true }) {
                            Icon(Icons.Rounded.Key, contentDescription = "Paste oauth_token")
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reload sign-in page")
                        }
                    }
                },
            )

            if (uiState.verifying || pageProgress in 1..99) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            uiState.error?.let { message ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::clearError) {
                            Text("Dismiss")
                        }
                    }
                }
            }

            if (connection.isConnected) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = connection.username,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Your SoundCloud Stream, Likes, and Playlists are connected.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(24.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = onConnected) {
                            Text("Done")
                        }
                        OutlinedButton(onClick = {
                            lastCapturedToken = null
                            viewModel.signOut()
                        }) {
                            Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sign out")
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val host = FrameLayout(ctx)
                            val page = WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.databaseEnabled = true
                                settings.userAgentString = browserUserAgent(settings.userAgentString)
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                settings.setSupportMultipleWindows(true)
                                webChromeClient = LoginPopupClient(host, onPopup = { popupOpen = it != null }) { pageProgress = it }
                                    .also { popups = it }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        inspectCookies()
                                        return false
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        inspectCookies()
                                    }

                                    override fun doUpdateVisitedHistory(
                                        view: WebView?,
                                        url: String?,
                                        isReload: Boolean,
                                    ) {
                                        super.doUpdateVisitedHistory(view, url, isReload)
                                        inspectCookies()
                                    }
                                }
                                loadUrl(SOUNDCLOUD_LOGIN_URL)
                                webViewRef = this
                            }
                            host.addView(page, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                            host
                        },
                        onRelease = { host ->
                            popups?.closePopup()
                            popups = null
                            webViewRef?.let { page ->
                                webViewRef = null
                                host.removeView(page)
                                page.stopLoading()
                                page.destroy()
                            }
                        },
                    )

                    if (uiState.verifying) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator()
                                    Spacer(Modifier.height(12.dp))
                                    Text("Verifying SoundCloud session…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showManualDialog) {
        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text("Paste SoundCloud token") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste your SoundCloud oauth_token cookie value from a browser session (e.g. 2-298423-...).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = manualTokenInput,
                        onValueChange = { manualTokenInput = it },
                        label = { Text("oauth_token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = manualTokenInput.isNotBlank() && !uiState.verifying,
                    onClick = {
                        showManualDialog = false
                        viewModel.connectWithRawInput(manualTokenInput, ::handleOutcome)
                    },
                ) {
                    Text("Connect")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
